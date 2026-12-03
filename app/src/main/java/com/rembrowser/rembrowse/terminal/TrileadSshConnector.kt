package com.rembrowser.rembrowse.terminal

import com.rembrowser.rembrowse.model.DEFAULT_SSH_PORT
import com.trilead.ssh2.Connection
import com.trilead.ssh2.InteractiveCallback
import com.trilead.ssh2.ProxyData
import com.trilead.ssh2.ServerHostKeyVerifier
import com.trilead.ssh2.Session
import com.trilead.ssh2.crypto.Base64
import com.trilead.ssh2.crypto.fingerprint.KeyFingerprint
import com.trilead.ssh2.crypto.keys.Ed25519Provider
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.Socket
import java.net.InetSocketAddress
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * SSH through ConnectBot's client library (`org.connectbot:sshlib`, BSD 3-Clause), which is made
 * for Android: Ed25519 and modern key exchange without the platform's crypto providers.
 */
class TrileadSshConnector(
    private val connectTimeoutMillis: Int = 15_000,
    private val keyExchangeTimeoutMillis: Int = 30_000
) : SshConnector {

    init {
        Ed25519Provider.insertIfNeeded()
    }

    override fun connect(
        request: SshConnectRequest,
        prompts: SshPrompts,
        hostKeys: HostKeyStore,
        onOutput: (ByteArray, Int) -> Unit,
        onClosed: (String?) -> Unit
    ): SshShell {
        val connection = Connection(request.hostname, request.port)
        connection.setClient2ServerCiphers(CIPHERS)
        connection.setServer2ClientCiphers(CIPHERS)
        // The socket is opened here (the library's proxy hook) so the time limit below can close
        // it: the library's own close() waits for connect() to finish, which a silent server
        // never lets happen
        val socket = OwnSocket()
        connection.setProxyData(socket)
        var refusedKey = false
        // The library's own time limit for the key exchange would also run while the user reads
        // the server's fingerprint, and fail a connection they then accept. This one stops for that.
        val watchdog = KeyExchangeWatchdog(keyExchangeTimeoutMillis.toLong()) { socket.close() }
        val verifier = ServerHostKeyVerifier { hostname, port, keyType, key ->
            val check = hostKeyCheck(request.hostname, port, keyType, key, hostKeys.knownKey(request.hostname, port))
                ?: return@ServerHostKeyVerifier true
            watchdog.disarm()
            val accepted = try {
                prompts.confirmHostKey(check)
            } finally {
                watchdog.arm()
            }
            if (accepted) hostKeys.remember(check) else refusedKey = true
            accepted
        }
        try {
            try {
                watchdog.arm()
                connection.connect(verifier, connectTimeoutMillis, 0)
            } catch (e: IOException) {
                if (refusedKey) throw SshConnectException("Not connected: the server's identity was not accepted.", e)
                if (watchdog.fired) throw SshConnectException("${request.hostname}:${request.port} didn't answer in time.", e)
                throw SshConnectException(connectFailure(request, e), e)
            } finally {
                watchdog.stop()
            }
            signIn(connection, request, prompts)
            val session = connection.openSession()
            session.requestPTY("xterm-256color", request.columns, request.rows, request.widthPx, request.heightPx, null)
            session.startShell()
            return TrileadShell(connection, session, socket, onOutput, onClosed)
        } catch (e: Exception) {
            connection.close()
            throw e as? SshConnectException ?: SshConnectException(e.message ?: "The connection failed.", e)
        }
    }

    private fun signIn(connection: Connection, request: SshConnectRequest, prompts: SshPrompts) {
        val user = request.username
        // Some servers sign in without a password or key: Tailscale SSH knows the device by its
        // tailnet identity. Asking with no method first is how OpenSSH's client finds out too;
        // other servers refuse it and say which methods they take.
        if (connection.authenticateWithNone(user)) return
        when (val credentials = request.credentials) {
            is SshCredentials.Key -> {
                if (!connection.isAuthMethodAvailable(user, "publickey")) {
                    throw SshConnectException("The server doesn't accept keys for $user.")
                }
                val accepted = try {
                    connection.authenticateWithPublicKey(user, credentials.privateKeyPem.toCharArray(), null)
                } catch (e: IOException) {
                    throw SshConnectException("The key couldn't be used: ${e.message}", e)
                }
                if (!accepted) {
                    throw SshConnectException(
                        "The server refused the key. Add its public key to ~/.ssh/authorized_keys for $user on the server."
                    )
                }
            }
            is SshCredentials.Password -> signInWithPassword(connection, user, credentials.saved, prompts)
        }
    }

    private fun signInWithPassword(connection: Connection, user: String, saved: String?, prompts: SshPrompts) {
        val password = connection.isAuthMethodAvailable(user, "password")
        val interactive = connection.isAuthMethodAvailable(user, "keyboard-interactive")
        if (!password && !interactive) {
            throw SshConnectException("The server doesn't accept passwords for $user. Use a key instead.")
        }
        var attempt = 0
        var candidate = saved
        while (attempt < MAX_PASSWORD_ATTEMPTS) {
            val typed = candidate ?: prompts.askPassword(retry = attempt > 0, prompt = null)
                ?: throw SshConnectException("Not connected: no password was given.")
            candidate = null
            val accepted = if (password) {
                connection.authenticateWithPassword(user, typed)
            } else {
                connection.authenticateWithKeyboardInteractive(user, PasswordAnswers(typed))
            }
            if (accepted) {
                prompts.passwordAccepted(typed)
                return
            }
            attempt++
        }
        throw SshConnectException("Wrong password for $user.")
    }

    /** Answers a keyboard-interactive sign-in's hidden prompts with the password. */
    private class PasswordAnswers(private val password: String) : InteractiveCallback {
        override fun replyToChallenge(
            name: String?,
            instruction: String?,
            numPrompts: Int,
            prompt: Array<out String>?,
            echo: BooleanArray?
        ): Array<String> = Array(numPrompts) { i -> if (echo?.getOrNull(i) == true) "" else password }
    }

    private fun connectFailure(request: SshConnectRequest, e: IOException): String = connectFailureMessage(request.hostname, request.port, e)

    companion object {
        /**
         * What went wrong connecting to [hostname]:[port], in words. Android reports a refused
         * connection, an unreachable network and a connection the device itself blocked (a VPN
         * or firewall) all as ConnectException; the system's error code in the message tells
         * them apart.
         */
        fun connectFailureMessage(hostname: String, port: Int, e: IOException): String {
            val where = "$hostname:$port"
            val cause = generateSequence<Throwable>(e) { it.cause }.toList()
            val detail = cause.joinToString(" ") { it.message.orEmpty() }
            val tailscale = if (isTailscaleAddress(hostname)) {
                " It's a Tailscale address: check Tailscale is connected on this device, and that RemBrowse isn't excluded from it."
            } else {
                ""
            }
            val unreachable = listOf("ENETUNREACH", "Network is unreachable", "EHOSTUNREACH", "Host is unreachable")
            val blocked = listOf("EACCES", "EPERM", "Permission denied", "Operation not permitted")
            return when {
                cause.any { it is UnknownHostException } -> "Couldn't find $hostname. Check the host name.$tailscale"
                cause.any { it is NoRouteToHostException } || unreachable.any { it in detail } ->
                    "Can't reach $where from this device: there's no network route to it.$tailscale"
                cause.any { it is ConnectException } && blocked.any { it in detail } ->
                    "This device didn't let RemBrowse connect to $where. A VPN or firewall setting may be blocking it."
                cause.any { it is ConnectException } ->
                    "$where refused the connection: nothing there is accepting SSH connections on port $port." +
                        if (port != DEFAULT_SSH_PORT) " SSH usually uses port $DEFAULT_SSH_PORT; check the port in the host's settings." else " Is the SSH server running?"
                cause.any { it is SocketTimeoutException } -> "$where didn't answer in time.$tailscale"
                else -> "Couldn't connect to $where: ${e.message ?: "the connection failed"}."
            }
        }

        /** A tailnet address: 100.64.0.0/10, or a MagicDNS name. */
        fun isTailscaleAddress(hostname: String): Boolean {
            val host = hostname.trim().lowercase().trimEnd('.')
            if (host.endsWith(".ts.net")) return true
            val parts = host.split('.')
            if (parts.size != 4) return false
            val octets = parts.map { it.toIntOrNull() ?: return false }
            return octets[0] == 100 && octets[1] in 64..127
        }

        const val MAX_PASSWORD_ATTEMPTS = 3

        /**
         * The ciphers offered, in order. AES-GCM and AES-CTR (with the library's encrypt-then-MAC
         * HMACs) are what every OpenSSH server accepts by default, and Googlebook processors do
         * AES in hardware.
         *
         * Left out: the library's ChaCha20-Poly1305, which OpenSSH would otherwise pick first. It
         * hands Android's crypto provider (Conscrypt) the cipher's counter in a form Conscrypt
         * doesn't apply, and every packet then fails its MAC check; tested against OpenSSH 9.6
         * with Conscrypt installed, where AES-GCM and AES-CTR work and ChaCha20 does not. Also
         * left out: CBC modes, Blowfish and 3DES, which nothing current needs.
         */
        val CIPHERS = arrayOf("aes256-gcm@openssh.com", "aes128-gcm@openssh.com", "aes256-ctr", "aes128-ctr")

        /**
         * The check to put to the user for [key], given what was accepted for this server before
         * ([known]); null when it is the key accepted before.
         */
        fun hostKeyCheck(hostname: String, port: Int, keyType: String, key: ByteArray, known: Pair<String, String>?): HostKeyCheck? {
            val base64 = String(Base64.encode(key))
            if (known != null && known.second == base64) return null
            val previous = known?.let { (_, previousKey) ->
                runCatching { fingerprint(Base64.decode(previousKey.toCharArray())) }.getOrNull()
            }
            return HostKeyCheck(
                hostname = hostname,
                port = port,
                keyType = keyType,
                keyBase64 = base64,
                fingerprint = fingerprint(key),
                changed = known != null,
                previousFingerprint = previous
            )
        }

        /** `SHA256:…` without padding, as OpenSSH prints it. */
        fun fingerprint(key: ByteArray): String {
            val raw = KeyFingerprint.createSHA256Fingerprint(key)
            return if (raw.startsWith("SHA256:")) raw else "SHA256:${raw.trimEnd('=')}"
        }
    }
}

/** A running shell: one thread reads its output, one does everything that writes. */
private class TrileadShell(
    private val connection: Connection,
    private val session: Session,
    private val socket: OwnSocket,
    private val onOutput: (ByteArray, Int) -> Unit,
    private val onClosed: (String?) -> Unit
) : SshShell {

    private val writer: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ssh-writer").apply { isDaemon = true }
    }
    private val closed = AtomicBoolean(false)

    // The library's ping is a request the server must answer (OpenSSH answers it as it does its
    // own keepalive@openssh.com). Connection is marked deprecated in sshlib 2.2.53 but is still
    // the library's way in.
    @Suppress("DEPRECATION")
    private val keepalive = SshKeepalive(
        intervalMillis = SshKeepalive.INTERVAL_MILLIS,
        maxUnanswered = SshKeepalive.MAX_UNANSWERED,
        ping = { connection.ping() },
        onDead = { finish("The server stopped answering.") }
    )

    init {
        Thread({ readUntilClosed() }, "ssh-reader").apply { isDaemon = true }.start()
        keepalive.start()
    }

    private fun readUntilClosed() {
        val buffer = ByteArray(8192)
        var reason: String? = null
        try {
            val stdout = session.stdout
            while (true) {
                val read = stdout.read(buffer)
                if (read < 0) break
                if (read > 0) onOutput(buffer, read)
            }
        } catch (e: IOException) {
            if (!closed.get()) reason = e.message ?: "The connection was lost."
        } finally {
            finish(reason)
        }
    }

    override fun write(bytes: ByteArray) {
        if (closed.get()) return
        val copy = bytes.copyOf()
        runCatching {
            writer.execute {
                try {
                    session.stdin.write(copy)
                    session.stdin.flush()
                } catch (e: IOException) {
                    finish(e.message ?: "The connection was lost.")
                }
            }
        }
    }

    override fun resize(columns: Int, rows: Int, widthPx: Int, heightPx: Int) {
        if (closed.get()) return
        runCatching { writer.execute { runCatching { session.resizePTY(columns, rows, widthPx, heightPx) } } }
    }

    override fun close() {
        finish(null)
    }

    private fun finish(reason: String?) {
        if (!closed.compareAndSet(false, true)) return
        keepalive.stop()
        writer.shutdown()
        // Closing sends the server a goodbye on the calling thread, and Android refuses network
        // use on the main thread (where Disconnect and closing a tab come from): without a thread
        // of its own the socket and the server's session were left open
        // A clean goodbye can wait without limit on a dead server: closing the channel waits out
        // a key exchange in progress or a full send buffer, and the library's close() waits for a
        // ping still out (both hold the connection's lock). So it gets a few seconds, and then
        // the socket is closed under it, which ends whatever it waits for.
        Thread({
            val goodbye = Thread({
                runCatching { session.close() }
                runCatching { connection.close() }
            }, "ssh-goodbye").apply {
                isDaemon = true
                start()
            }
            goodbye.join(CLOSE_WAIT_MILLIS)
            if (goodbye.isAlive) socket.close()
        }, "ssh-close").apply { isDaemon = true }.start()
        onClosed(reason)
    }

    private companion object {
        /** How long a clean goodbye may take before the socket is simply closed. */
        const val CLOSE_WAIT_MILLIS = 3_000L
    }
}

/**
 * Opens a connection's socket for the library (its proxy hook, used here for a direct
 * connection), trying each of the host's addresses in turn, and keeps it so it can be closed
 * from another thread whatever the library is doing.
 */
internal class OwnSocket : ProxyData {
    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var closed = false

    override fun openConnection(hostname: String, port: Int, connectTimeout: Int): Socket {
        var failure: IOException? = null
        // An unknown host fails here, as the library's own connection would
        for (address in InetAddress.getAllByName(hostname)) {
            if (closed) throw SocketException("Socket closed")
            val attempt = Socket()
            socket = attempt
            try {
                attempt.connect(InetSocketAddress(address, port), connectTimeout)
                attempt.tcpNoDelay = true
                if (closed) attempt.close()
                return attempt
            } catch (e: IOException) {
                runCatching { attempt.close() }
                failure = e
            }
        }
        throw failure ?: ConnectException("No address for $hostname")
    }

    /** Closes the socket, ending whatever the library is waiting for on it. */
    fun close() {
        closed = true
        runCatching { socket?.close() }
    }
}

/**
 * Closes a connection whose key exchange takes longer than [timeoutMillis], not counting the time
 * a question about the server's key is open. [arm] starts (or restarts) the clock, [disarm]
 * stops it.
 */
internal class KeyExchangeWatchdog(private val timeoutMillis: Long, private val onTimeout: () -> Unit) {
    private val timer = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "ssh-kex-watchdog").apply { isDaemon = true }
    }
    private var pending: ScheduledFuture<*>? = null
    private var stopped = false

    @Volatile
    var fired = false
        private set

    @Synchronized
    fun arm() {
        pending?.cancel(false)
        if (stopped || timeoutMillis <= 0) return
        pending = timer.schedule({
            fired = true
            runCatching(onTimeout)
        }, timeoutMillis, TimeUnit.MILLISECONDS)
    }

    @Synchronized
    fun disarm() {
        pending?.cancel(false)
        pending = null
    }

    @Synchronized
    fun stop() {
        stopped = true
        disarm()
        timer.shutdownNow()
    }
}
