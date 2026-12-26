package com.rembrowser.rembrowse.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncCryptoTest {
    private val secret = ByteArray(32) { it.toByte() }

    @Test
    fun aDocumentOpensOnlyWithTheSecretUnderItsOwnNameAndUntouched() {
        val room = SyncRoom(secret)
        val sealed = room.seal("a-device", "héllo".repeat(100))
        assertEquals("héllo".repeat(100), SyncRoom(secret).open("a-device", sealed))
        assertNull(room.open("b-device", sealed))
        assertNull(SyncRoom(ByteArray(32)).open("a-device", sealed))
        assertNull(room.open("a-device", sealed.copyOf().also { it[20] = (it[20] + 1).toByte() }))
        assertNull(room.open("a-device", sealed.copyOf(10)))
        // Never the same bytes twice
        assertFalse(sealed.contentEquals(room.seal("a-device", "héllo".repeat(100))))
    }

    @Test
    fun aKindsDocumentIsSealedInAnotherWay_so0170CanDoNothingWithIt() {
        val secret = SyncCrypto.newSecret()
        val plain = SyncCrypto.zip("""{"v":1}""")
        val sealed = SyncRoom(secret).sealKind("aa-readinglist", plain)
        assertArrayEquals(plain, SyncRoom(secret).openKind("aa-readinglist", sealed))
        assertNull(SyncRoom(secret).open("aa-readinglist", sealed))
        assertNull(SyncRoom(secret).openKind("bb-readinglist", sealed))
        assertNull(SyncRoom(SyncCrypto.newSecret()).openKind("aa-readinglist", sealed))
        assertNull(SyncRoom(secret).openKind("aa-readinglist", sealed.copyOf(sealed.size - 1)))
    }

    @Test
    fun theRoomsNameIsOneTheServerTakesAndSaysNothingOfTheSecret() {
        val name = SyncRoom(secret).name
        assertTrue(Regex("[a-f0-9]{32}").matches(name))
        assertNotEquals(name, secret.toHexString().take(32))
        assertNotEquals(name, SyncRoom(ByteArray(32)).name)
    }

    // RFC 5869's method, worked out with Python's hmac: salt "rembrowse-sync-v1", info "room"
    @Test
    fun keysAreDerivedTheSameOnEveryVersion() {
        assertEquals("c7068d7dbd3efacadfc58ffe355d8a74689deaeacbf20986c20ce97309c0c8c8", SyncCrypto.derive(secret, "room").toHexString())
    }

    @Test
    fun aCodeIsReadHoweverItIsTyped() {
        assertEquals("01AB23CD45EF", PairingCode.normalize(" oiab-23cd 45ef "))
        assertNull(PairingCode.normalize("01AB-23CD-45E"))
        assertNull(PairingCode.normalize("01AB-23CD-45E!"))
        assertNull(PairingCode.normalize("UUUU-UUUU-UUUU"))
        repeat(20) { assertTrue(Regex("(\\w{4}-){2}\\w{4}").matches(PairingCode.make())) }
        assertNotEquals(PairingCode.make(), PairingCode.make())
    }

    @Test
    fun whatOneDeviceSealsWithACodeAnotherOpensWithIt() {
        val code = PairingCode.make()
        val sealed = PairingCode.of(code)!!.seal("the keys")
        val typed = PairingCode.of(code.lowercase().replace("-", ""))!!
        assertEquals(PairingCode.of(code)!!.slot, typed.slot)
        assertEquals("the keys", typed.open(sealed))
        val other = PairingCode.of(PairingCode.make())!!
        assertNotEquals(typed.slot, other.slot)
        assertNull(other.open(sealed))
    }

    @Test
    fun whatIsNotZippedTextOrIsFarTooMuchIsNothing() {
        assertNull(SyncCrypto.unzip(ByteArray(40)))
        assertNull(SyncCrypto.unzip(SyncCrypto.zip("a".repeat(9 * 1024 * 1024))))
    }

    @Test
    fun aServerAddressIsEncryptedUnlessItIsInTheSameNetwork() {
        assertEquals("https://sync.example.com", SyncAddress.normalize(" sync.example.com/ "))
        assertEquals("https://example.com/sync", SyncAddress.normalize("https://example.com/sync/"))
        assertEquals("https://example.com:8443", SyncAddress.normalize("example.com:8443"))
        for (local in listOf("192.168.1.5:8475", "10.0.0.2", "172.20.1.1", "100.100.1.2", "localhost:8475", "homeserver:8475", "nas.local")) {
            assertEquals("http://$local", SyncAddress.normalize(local))
        }
        assertEquals("https://box.tail1.ts.net", SyncAddress.normalize("box.tail1.ts.net"))
        assertEquals("https://nas.local", SyncAddress.normalize("https://nas.local"))
        for (bad in listOf("", "http://example.com", "http://8.8.8.8", "http://172.32.0.1", "http://100.128.0.1", "ftp://example.com",
            "https://user:pass@example.com", "http://192.168.1.5.example.com", "http://box.tail1.ts.net", "two words")) {
            assertNull(bad, SyncAddress.normalize(bad))
        }
    }
}
