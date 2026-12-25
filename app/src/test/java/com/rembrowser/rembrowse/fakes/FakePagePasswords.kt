package com.rembrowser.rembrowse.fakes

import com.rembrowser.rembrowse.data.PasswordSettings
import com.rembrowser.rembrowse.data.PasswordSettingsStore
import com.rembrowser.rembrowse.engine.LoginField
import com.rembrowser.rembrowse.engine.PagePasswords
import com.rembrowser.rembrowse.model.LoginWithPassword

/** The sign-in forms of pages that aren't there. */
class FakePagePasswords : PagePasswords {
    override var isOn = false
    override var onFieldEntered: (LoginField) -> Unit = {}
    override var onFieldLeft: (LoginField) -> Unit = {}
    override var onSignedIn: (tabId: String, login: LoginWithPassword, isChange: Boolean) -> Unit = { _, _, _ -> }
    override var onTabClosed: (tabId: String) -> Unit = {}

    /** What went into which field. */
    val filledIn = mutableListOf<Pair<LoginField, LoginWithPassword>>()
    val closed = mutableListOf<LoginField>()

    override fun fillIn(field: LoginField, login: LoginWithPassword): Boolean = filledIn.add(field to login)

    override fun close(field: LoginField) {
        closed += field
    }

    fun enter(origin: String, tabId: String = "a") = LoginField(tabId, origin).also { onFieldEntered(it) }
}

class InMemoryPasswordSettingsStore(var settings: PasswordSettings = PasswordSettings()) : PasswordSettingsStore {
    override fun load() = settings
    override fun save(settings: PasswordSettings) {
        this.settings = settings
    }
}
