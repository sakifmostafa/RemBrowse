package com.rembrowser.rembrowse.sync

import com.rembrowser.rembrowse.data.PasswordAccess
import com.rembrowser.rembrowse.data.PasswordStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * The saved passwords as one of the [SyncedKind]s. All there is to remember about them is in the
 * [PasswordStore]'s sealed file, which also brings them together: from here it only gets the other
 * devices' documents, still sealed. The sites never asked for are each device's own.
 */
class PasswordSync(
    private val store: PasswordStore,
    private val worker: CoroutineDispatcher = Dispatchers.IO
) : SyncedKind {
    override val name = SyncDocs.PASSWORDS
    override val changes get() = store.changes
    override val revision get() = store.changes.value
    override val isSecret get() = true

    override fun syncedWith(marker: Marker?) {
        store.isSynced = marker != null
    }

    override suspend fun bringTogether(documents: List<KindDocument>, round: SyncRound) =
        stored { bringTogether(documents, round) }

    override suspend fun document(round: SyncRound): ByteArray? = stored { document(round) }

    override suspend fun hasAllItSent(): Boolean =
        (withContext(worker) { store.wasBroughtTogether() } as? PasswordAccess.Done)?.value == true

    /**
     * Not cancelled before its answer is here, which would be left to nobody to wipe. With both in
     * one context it could be: on the way back from [worker] the caller's own is asked again.
     */
    private suspend fun <T> stored(ask: PasswordStore.() -> PasswordAccess<T>): T =
        when (val access = withContext(NonCancellable) { withContext(worker) { store.ask() } }) {
            is PasswordAccess.Done -> access.value
            PasswordAccess.NotNow -> throw SyncException("Your passwords can't be opened just now.")
            PasswordAccess.Lost -> throw SyncException("Your saved passwords can't be opened any more. See Settings → Passwords.")
        }
}
