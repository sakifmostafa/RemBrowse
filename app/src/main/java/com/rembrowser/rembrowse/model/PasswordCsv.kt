package com.rembrowser.rembrowse.model

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * The CSV file browsers pass passwords on with. Chrome writes `name,url,username,password,note`,
 * Firefox quotes everything and has columns of its own. Both go by the names of the columns, need
 * `url`, `username` and `password`, and pass over those they don't know.
 */
object PasswordCsv {
    /**
     * What a file holds: one login for each site and user name, any number for a site if they have
     * no user name but different passwords, and how many lines were left out.
     */
    class Content(val logins: List<LoginWithPassword>, val leftOut: Int)

    /** A file with thousands of logins is well below this. */
    const val MAX_BYTES = 10 * 1024 * 1024

    /** More logins than this are left out. */
    const val MAX_LOGINS = 10_000

    /**
     * The logins in [file], or null when it is no such file or too large for one, or in another
     * encoding than UTF-8: guessing would change passwords without a word.
     */
    fun read(file: ByteArray): Content? {
        if (file.size > MAX_BYTES) return null
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(file)).toString().removePrefix("\uFEFF")
        } catch (_: CharacterCodingException) {
            return null
        }
        var columns: Columns? = null
        var leftOut = 0
        val logins = LinkedHashMap<Any, LoginWithPassword>()
        forEachLine(text) { fields ->
            val known = columns
            if (known == null) {
                columns = Columns.of(fields)
                return@forEachLine columns != null
            }
            val login = known.login(fields)
            if (login == null) {
                leftOut++
                return@forEachLine true
            }
            val key = Triple(login.origin, login.username, login.password.takeIf { login.username.isEmpty() })
            val earlier = logins[key]
            if (earlier != null || logins.size == MAX_LOGINS) leftOut++
            // The same one twice: the one changed last stays, or else the one further down
            val takesPlace = earlier != null && (login.changedMillis ?: 0) >= (earlier.changedMillis ?: 0)
            if (takesPlace || earlier == null && logins.size < MAX_LOGINS) logins[key] = login
            true
        }
        return if (columns == null) null else Content(logins.values.toList(), leftOut)
    }

    private class Columns(
        private val url: Int,
        private val username: Int,
        private val password: Int,
        private val realm: Int,
        private val changed: Int
    ) {
        /** The login in a line, or null when it is none for a web page's form. */
        fun login(fields: List<String>): LoginWithPassword? {
            // A sign-in the browser itself asks for, not a page (Firefox's httpRealm)
            if (!fields.getOrNull(realm).isNullOrEmpty()) return null
            return LoginWithPassword(
                // Null for apps (android://…) and anything else that is no website
                origin = SiteOrigins.originOf(fields.getOrNull(url)) ?: return null,
                username = fields.getOrNull(username).orEmpty(),
                password = fields.getOrNull(password).orEmpty(),
                changedMillis = fields.getOrNull(changed)?.toLongOrNull()?.takeIf { it > 0 }
            ).takeIf { it.isSavable }
        }

        companion object {
            fun of(header: List<String>): Columns? {
                val names = header.map { it.trim().lowercase() }
                val columns = Columns(
                    url = names.indexOf("url"),
                    username = names.indexOf("username"),
                    password = names.indexOf("password"),
                    realm = names.indexOf("httprealm"),
                    changed = names.indexOf("timepasswordchanged")
                )
                return columns.takeIf { it.url >= 0 && it.username >= 0 && it.password >= 0 }
            }
        }
    }

    /**
     * Gives each line's fields to [onLine] until that returns false. A quoted field may hold commas,
     * line breaks and, doubled, quotes. Lines with nothing on them are passed over.
     */
    private fun forEachLine(text: String, onLine: (List<String>) -> Boolean) {
        val fields = mutableListOf<String>()
        val field = StringBuilder()
        var isQuoted = false
        var at = 0

        fun endField() {
            // A file that never closes a quote makes one field of all the rest
            fields += field.substring(0, minOf(field.length, MAX_FIELD))
            field.clear()
        }

        fun endLine(): Boolean {
            endField()
            val isEmpty = fields.size == 1 && fields[0].isEmpty()
            val goesOn = isEmpty || onLine(fields.toList())
            fields.clear()
            return goesOn
        }

        while (at < text.length) {
            val char = text[at++]
            when {
                isQuoted && char == '"' && text.getOrNull(at) == '"' -> {
                    field.append('"')
                    at++
                }
                char == '"' && (isQuoted || field.isEmpty()) -> isQuoted = !isQuoted
                isQuoted -> field.append(char)
                char == ',' -> if (fields.size < MAX_COLUMNS) endField() else field.clear()
                char == '\n' || char == '\r' -> {
                    if (char == '\r' && text.getOrNull(at) == '\n') at++
                    if (!endLine()) return
                }
                else -> field.append(char)
            }
        }
        if (field.isNotEmpty() || fields.isNotEmpty()) endLine()
    }

    /** A login to write, its [password] in UTF-8: bytes can be wiped after use, a string can't. */
    class Line(val login: SavedLogin, val password: ByteArray)

    /**
     * A file with [lines]. For the caller to wipe, so it is made in one piece of just its size:
     * one that grows leaves copies of itself behind.
     */
    fun write(lines: List<Line>): ByteArray {
        val rows = lines.map { line ->
            with(line.login) {
                listOf(origin.toByteArray(), username.toByteArray(), line.password, changedMillis?.toString().orEmpty().toByteArray())
            }
        }
        // Each field with its quotes and what follows it: a comma, or the two bytes that end the line
        val size = rows.sumOf { row -> row.sumOf { field -> field.size + field.count { it == QUOTE } + 3 } + 1 }
        val file = ByteBuffer.allocate(HEADER.size + size).put(HEADER)
        for (row in rows) {
            row.forEachIndexed { i, field ->
                if (i > 0) file.put(','.code.toByte())
                file.put(QUOTE)
                // In UTF-8 a byte like the quote's is never part of another character
                field.forEach { if (it == QUOTE) file.put(QUOTE).put(it) else file.put(it) }
                file.put(QUOTE)
            }
            file.put("\r\n".toByteArray())
        }
        return file.array()
    }

    /**
     * With Firefox's column for the date, so that an old file doesn't replace newer passwords when
     * it is read again. An empty one is no date, for Firefox too.
     */
    private val HEADER = "url,username,password,timePasswordChanged\r\n".toByteArray()

    private const val QUOTE = '"'.code.toByte()
    private const val MAX_COLUMNS = 100

    /** Longer than anything that can be saved, so what is cut short here is left out, never saved shortened. */
    private const val MAX_FIELD = 100_000
}
