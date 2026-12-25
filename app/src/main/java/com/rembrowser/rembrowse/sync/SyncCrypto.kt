package com.rembrowser.rembrowse.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** AES-256-GCM with a fresh random IV in front, and [about] bound to the sealed bytes. */
internal class SealingKey(key: ByteArray) {
    private val key = SecretKeySpec(key, "AES")

    fun seal(plain: ByteArray, about: String): ByteArray {
        val iv = ByteArray(IV_BYTES).also(SyncCrypto.random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(about.toByteArray())
        return iv + cipher.doFinal(plain)
    }

    /** The bytes sealed as [about], or null when they are damaged, someone else's, or another document's. */
    fun open(sealed: ByteArray, about: String): ByteArray? {
        if (sealed.size < IV_BYTES + TAG_BITS / 8) return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
            cipher.updateAAD(about.toByteArray())
            cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/**
 * What the devices of one person share: from the one [secret] that only they have come the name of
 * their room on the server and the key their documents are encrypted with. The server knows the
 * room's name, from which neither can be worked out.
 */
internal class SyncRoom(secret: ByteArray) : Marker {
    val name: String = SyncCrypto.derive(secret, "room").copyOf(16).toHexString()
    private val key = SealingKey(SyncCrypto.derive(secret, "documents"))

    /**
     * The [SyncedKind]s' documents have a key of their own: 0.17.0 opens every document there is
     * before it looks at its name, and has no use for what is in these.
     */
    private val kindsKey = SealingKey(SyncCrypto.derive(secret, "kinds"))
    private val marksKey = SyncCrypto.derive(secret, "marks")

    fun seal(docId: String, text: String): ByteArray = key.seal(SyncCrypto.zip(text), "$name/$docId")

    fun open(docId: String, sealed: ByteArray): String? = key.open(sealed, "$name/$docId")?.let(SyncCrypto::unzip)

    fun sealKind(docId: String, plain: ByteArray): ByteArray = kindsKey.seal(plain, "$name/$docId")

    fun openKind(docId: String, sealed: ByteArray): ByteArray? = kindsKey.open(sealed, "$name/$docId")

    override fun markOf(text: String): String = SyncCrypto.hmac(marksKey, text.toByteArray()).copyOf(16).toHexString()
}

/** A one-time code a new device is added with: where on the server it finds the secret, and what opens it. */
internal class PairingCode private constructor(val slot: String, private val key: SealingKey) {
    fun seal(text: String): ByteArray = key.seal(text.toByteArray(), "pair/$slot")

    fun open(sealed: ByteArray): String? = key.open(sealed, "pair/$slot")?.decodeToString()

    companion object {
        // Crockford's: no I, L, O or U, which are read as 1, 1 and 0
        private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        const val LENGTH = 12

        /** Slow on purpose: a server could otherwise try out codes on what it is given. */
        private const val ROUNDS = 200_000

        /** Sixty random bits, in groups of four to read out: `7K2M-Q9XD-4RTH`. */
        fun make(random: SecureRandom = SyncCrypto.random): String =
            List(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] }.chunked(4).joinToString("-") { it.joinToString("") }

        /** [typed] with only what counts of it, or null when it can't be a code. */
        fun normalize(typed: String): String? = typed.uppercase()
            .filterNot { it.isWhitespace() || it == '-' }
            .map { if (it == 'O') '0' else if (it == 'I' || it == 'L') '1' else it }
            .joinToString("")
            .takeIf { code -> code.length == LENGTH && code.all { it in ALPHABET } }

        /** Takes a moment (see [ROUNDS]): not for the main thread. Null when [typed] can't be a code. */
        fun of(typed: String): PairingCode? {
            val code = normalize(typed) ?: return null
            val spec = PBEKeySpec(code.toCharArray(), "rembrowse-sync-pair-v1".toByteArray(), ROUNDS, 48 * 8)
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return PairingCode(slot = bytes.copyOf(16).toHexString(), key = SealingKey(bytes.copyOfRange(16, 48)))
        }
    }
}

internal object SyncCrypto {
    val random = SecureRandom()

    fun newSecret(): ByteArray = ByteArray(32).also(random::nextBytes)

    fun newId(): String = ByteArray(8).also(random::nextBytes).toHexString()

    /** HKDF-SHA256 for one block (RFC 5869). */
    fun derive(secret: ByteArray, purpose: String): ByteArray =
        hmac(hmac("rembrowse-sync-v1".toByteArray(), secret), purpose.toByteArray() + 1)

    fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    /** Tells whether something is what it was, without keeping it. */
    fun digest(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    fun zip(text: String): ByteArray = zip(text.toByteArray())

    fun zip(bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    /** Null for what isn't zipped text, or is more than any document holds. */
    fun unzip(bytes: ByteArray): String? = runCatching {
        GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            val plain = input.readNBytes(MAX_PLAIN + 1)
            if (plain.size > MAX_PLAIN) null else plain.decodeToString()
        }
    }.getOrNull()

    /** The most a document holds before it is zipped: devices read no more. */
    const val MAX_PLAIN = 8 * 1024 * 1024
}
