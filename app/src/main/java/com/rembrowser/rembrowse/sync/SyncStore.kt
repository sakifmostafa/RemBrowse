package com.rembrowser.rembrowse.sync

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.rembrowser.rembrowse.data.LatestWriter
import com.rembrowser.rembrowse.data.logUnreadable
import java.util.concurrent.Executor
import org.json.JSONArray
import org.json.JSONObject

/** This device's part in syncing. Its keys are kept apart, encrypted (SecretStore). */
data class SyncConfig(
    val address: String,
    val deviceId: String,
    val deviceName: String,
    val syncBookmarks: Boolean = true,
    val shareTabs: Boolean = true,
    /** The [SyncedKind]s that are on, by name. */
    val rounds: Map<String, SyncRound> = emptyMap()
)

/**
 * The time a [SyncedKind] is on, from being turned on to being turned off. Each has an [id] of its
 * own, by which what is stored here is known to be of an earlier one.
 */
data class SyncRound(val id: String)

/** What this device knows of what is synced. [records] is null until it has synced its bookmarks once. */
data class SyncMemory(
    val records: BookmarkRecords? = null,
    /** Pages sent from here that the other devices may not have fetched yet. */
    val sent: List<SentPage> = emptyList(),
    /** The ids of pages sent here that were opened already. */
    val opened: List<String> = emptyList(),
    /** When documents were last sent that aren't to be sent often ([SyncedKinds.sentAt]). */
    val sentAt: Map<String, Long> = emptyMap()
)

interface SyncStore {
    fun loadConfig(): SyncConfig?
    fun saveConfig(config: SyncConfig?)
    fun loadMemory(): SyncMemory
    fun saveMemory(memory: SyncMemory)

    /** Writes now anything [saveMemory] has not written yet. */
    fun flush() = Unit
}

class InMemorySyncStore(private var config: SyncConfig? = null, private var memory: SyncMemory = SyncMemory()) : SyncStore {
    override fun loadConfig() = config
    override fun saveConfig(config: SyncConfig?) { this.config = config }
    override fun loadMemory() = memory
    override fun saveMemory(memory: SyncMemory) { this.memory = memory }
}

class SharedPrefsSyncStore(
    context: Context,
    writer: Executor = LatestWriter.backgroundExecutor()
) : SyncStore {
    private val prefs: SharedPreferences = context.getSharedPreferences("sync", Context.MODE_PRIVATE)

    private val latest = LatestWriter<SyncMemory>(writer) { memory ->
        val json = JSONObject()
            .put("sent", JSONArray(memory.sent.map(::sentJson)))
            .put("opened", JSONArray(memory.opened))
            .put("sentAt", JSONObject(memory.sentAt))
        memory.records?.let { json.put("records", it.toJson()) }
        prefs.edit { putString("memory", json.toString()) }
    }

    override fun loadConfig(): SyncConfig? {
        val address = prefs.getString("address", null) ?: return null
        val deviceId = prefs.getString("deviceId", null) ?: return null
        return SyncConfig(
            address = address,
            deviceId = deviceId,
            deviceName = prefs.getString("deviceName", null).orEmpty(),
            syncBookmarks = prefs.getBoolean("syncBookmarks", true),
            shareTabs = prefs.getBoolean("shareTabs", true),
            rounds = loadRounds(deviceId)
        )
    }

    /**
     * Only this device id's: 0.17.0 leaves them behind when it turns sync off, and nothing may be
     * synced with other devices because it once was with some.
     */
    private fun loadRounds(deviceId: String): Map<String, SyncRound> {
        val json = prefs.getString("kinds", null)?.let { raw ->
            runCatching { JSONObject(raw) }.onFailure { logUnreadable("Sync", "what is synced", it) }.getOrNull()
        }
        val rounds = json?.takeIf { it.optString("device") == deviceId }?.optJSONObject("rounds") ?: return emptyMap()
        return rounds.keys().asSequence().associateWith { kind -> SyncRound(rounds.optString(kind)) }.filterValues { it.id.isNotEmpty() }
    }

    override fun saveConfig(config: SyncConfig?) {
        prefs.edit {
            if (config == null) {
                remove("address")
                remove("deviceId")
                remove("kinds")
            } else {
                putString("address", config.address)
                putString("deviceId", config.deviceId)
                putString("deviceName", config.deviceName)
                putBoolean("syncBookmarks", config.syncBookmarks)
                putBoolean("shareTabs", config.shareTabs)
                val rounds = JSONObject(config.rounds.mapValues { it.value.id })
                putString("kinds", JSONObject().put("device", config.deviceId).put("rounds", rounds).toString())
            }
        }
    }

    override fun loadMemory(): SyncMemory {
        latest.flush()
        val json = prefs.getString("memory", null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return SyncMemory()
        return SyncMemory(
            records = json.optJSONObject("records")?.let(BookmarkRecords::fromJson),
            sent = json.objects("sent").mapNotNull(::sentOf),
            opened = json.strings("opened"),
            sentAt = json.optJSONObject("sentAt")?.let { times -> times.keys().asSequence().associateWith(times::optLong) }.orEmpty()
        )
    }

    override fun saveMemory(memory: SyncMemory) = latest.submit(memory)

    override fun flush() = latest.flush()
}
