package com.rembrowser.rembrowse.model

/*
 * Every type here that carries a site, a user name or a password says nothing in toString: what is
 * printed ends up in logs, and in the messages of exceptions.
 */

/** A saved login as lists show it: without its password. */
data class SavedLogin(
    val id: String,
    /** The one site it belongs to, as [SiteOrigins.originOf] writes it. */
    val origin: String,
    /** Empty when the page it was saved on had no field for one. */
    val username: String,
    /** When the password was last changed. Null when nobody knows: it came from a file that didn't say. */
    val changedMillis: Long?
) {
    override fun toString() = "SavedLogin"
}

/** A login with its password: one a page sent, one on its way into a page, or a line of a file. */
data class LoginWithPassword(
    val origin: String,
    val username: String,
    val password: String,
    /** When the password was last changed, where that is known. */
    val changedMillis: Long? = null
) {
    /** Whether it can be saved: a page or a file can hold anything, of any length. */
    val isSavable: Boolean
        get() = password.isNotEmpty() && password.length <= MAX_LENGTH && username.length <= MAX_LENGTH &&
            pageOrigin.matches(origin)

    /** Whether the password is a short number, which may be a code instead (see [isShortNumber]). */
    val isShortNumber: Boolean
        get() {
            val bytes = password.toByteArray()
            return isShortNumber(bytes).also { bytes.fill(0) }
        }

    override fun toString() = "LoginWithPassword"

    companion object {
        const val MAX_LENGTH = 4_096

        /** A file can name hosts no page has, with characters that make them look like another in a list. */
        private val pageOrigin = Regex("https?://(\\[[0-9a-f:.]+]|[a-z0-9._-]+)(:[0-9]{1,5})?")
    }
}

/**
 * Whether [password], in UTF-8, is a number of eight digits at most. The codes sites send are, and
 * many are asked for in a field for passwords, where the engine takes them for one. So are some
 * real passwords, such as a PIN.
 */
fun isShortNumber(password: ByteArray): Boolean {
    val digits = password.count { it in '0'.code..'9'.code }
    val gaps = password.count { it.toInt() == ' '.code || it.toInt() == '-'.code }
    return digits in 1..8 && digits + gaps == password.size
}

/** What is saved, without the passwords. */
data class PasswordList(
    val logins: List<SavedLogin> = emptyList(),
    /** The sites whose sign-ins are not to be offered for saving. */
    val neverSites: List<String> = emptyList()
) {
    override fun toString() = "PasswordList"
}

/** What came, or would come, of an import. */
data class ImportCounts(
    val added: Int = 0,
    /** Saved here with another password, which the file's replaces. */
    val changed: Int = 0,
    /** Those of [changed] that may be older than what they replace: one of the two has no date. */
    val undated: Int = 0,
    /** Saved here just the same. */
    val unchanged: Int = 0,
    val leftOut: Int = 0
)

/** What to ask the user after a sign-in. */
sealed interface SaveOffer {
    /** Nothing is saved for this user name. */
    data object Save : SaveOffer

    /**
     * [login] is saved with another password, or without the user name that is known now.
     *
     * [sameAs] is another login of the site that has the password just used. A login chosen in the
     * password field fills in its password alone, beside whatever user name is there, so this may
     * be a slip, and [login] would lose its own password: the user has to be told.
     */
    data class Update(val login: SavedLogin, val sameAs: SavedLogin? = null) : SaveOffer {
        /** The password stays as it is: only the user name is added to it. */
        val addsUsername: Boolean get() = login.username.isEmpty()

        override fun toString() = "Update"
    }

    /**
     * The page had no user name (the second step of a sign-in, a form to change the password), so
     * only the user knows which of [logins] the password is for: updating the wrong one would lose
     * its password.
     */
    data class Which(val logins: List<SavedLogin>) : SaveOffer {
        /** Whether it can also be saved beside them: not if one has no user name either, or they would look the same. */
        val canSaveAsNew: Boolean get() = logins.none { it.username.isEmpty() }

        override fun toString() = "Which"
    }

    /**
     * A login saved for the site signed in to, and what its password is like: the one just used,
     * and a short number (see [isShortNumber]).
     */
    class Known(val login: SavedLogin, val hasSamePassword: Boolean, val isShortNumber: Boolean)

    companion object {
        /**
         * What to ask after a sign-in with [username], empty when the page had none; null for nothing.
         *
         * A short number is never to replace a password that is none: more likely it is a code, and
         * would take the place of the only copy of the password. Somebody who did change theirs to a
         * number can do so in Settings.
         */
        fun after(username: String, isShortNumber: Boolean, known: List<Known>): SaveOffer? {
            fun keepsItsPassword(login: Known) = login.hasSamePassword || isShortNumber && !login.isShortNumber
            if (username.isEmpty()) {
                return when {
                    known.any(::keepsItsPassword) -> null
                    known.isEmpty() -> Save
                    else -> Which(known.map { it.login })
                }
            }
            known.firstOrNull { it.login.username == username }?.let { same ->
                if (keepsItsPassword(same)) return null
                return Update(same.login, sameAs = known.firstOrNull { it.hasSamePassword }?.login)
            }
            val unnamed = known.firstOrNull { it.login.username.isEmpty() && it.hasSamePassword }
            return if (unnamed != null) Update(unnamed.login) else Save
        }
    }
}
