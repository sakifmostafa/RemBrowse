package com.rembrowser.rembrowse.viewmodel

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.data.LatestWriter
import com.rembrowser.rembrowse.data.SharedPrefsBrowserStateRepository
import com.rembrowser.rembrowse.data.SharedPrefsClosedTabStore
import com.rembrowser.rembrowse.data.WriteQueue
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.Workspace
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * What the device has of the tabs while they are closed and opened again. The open ones and the
 * closed ones are two files, and the app can die between any two writes: a tab may then be in both,
 * and never in neither.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ClosedTabsOnTheDeviceTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val files = File(app.dataDir, "shared_prefs")
    private var copies = 0

    /**
     * The app's files as Android writes them: at once what is committed, and later, in another
     * order, what is only applied. Robolectric writes that at once too, so here it isn't allowed.
     */
    private val device = object : ContextWrapper(app) {
        override fun getApplicationContext() = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val saved = super.getSharedPreferences(name, mode)
            return object : SharedPreferences by saved {
                override fun edit() = CommittedOnly(saved.edit())
            }
        }
    }

    private class CommittedOnly(private val editor: SharedPreferences.Editor) : SharedPreferences.Editor by editor {
        override fun putString(key: String?, value: String?) = also { editor.putString(key, value) }
        override fun apply() = throw AssertionError("Applied, so written later and not in its turn")
    }

    /** The app at its next start, were it to die now: with the files as they are, and not as Android has them in memory. */
    private fun nextStart(): Context {
        val copy = "copy${copies++}_"
        files.listFiles { file -> file.name.startsWith("rembrowse_") }!!.forEach { it.copyTo(File(files, copy + it.name)) }
        return object : ContextWrapper(app) {
            override fun getApplicationContext() = this
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences(copy + name, mode)
        }
    }

    private fun pagesAtTheNextStart(): Set<String> {
        val context = nextStart()
        val open = SharedPrefsBrowserStateRepository(context, WriteQueue { }).loadState().tabs.map { it.url }
        return open.toSet() + SharedPrefsClosedTabStore(context, WriteQueue { }).load().map { it.url }
    }

    @Test
    fun inWhateverOrderTabsAreClosedAndReopened_eachIsAlwaysInOneOfTheFiles() = closeAndReopen(listOf(Workspace.FIRST))

    @Test
    fun inWhateverOrderWorkspacesAreDeletedAndBroughtBack_eachOfTheirTabsIsAlwaysInOneOfTheFiles() =
        closeAndReopen(listOf(Workspace.FIRST, Workspace("2", "Work"), Workspace("3", "Reading")))

    private fun closeAndReopen(workspaces: List<Workspace>) {
        var writes = 0
        var deleted = 0
        repeat(30) { seed ->
            val random = Random(seed)
            val tasks = ArrayDeque<Runnable>()
            val queue = WriteQueue { tasks.add(it) }
            val repository = SharedPrefsBrowserStateRepository(device, queue)
            val closedTabs = SharedPrefsClosedTabStore(device, queue)
            val groups = mapOf(6 to "w", 7 to "w", 8 to "w", 11 to "x", 12 to "x")
            val tabs = (1..12).map {
                val workspace = workspaces[it / 5 % workspaces.size]
                BrowserTab("t$it", "https://t$it.example/", "Tab $it", groupId = groups[it], workspaceId = workspace.id)
            }
            repository.saveState(
                PersistedBrowserState(
                    tabs = tabs,
                    paneTabIds = listOf("t1"),
                    tabGroups = listOf(TabGroup("w"), TabGroup("x")),
                    workspaces = workspaces
                )
            )
            closedTabs.save(emptyList())
            closedTabs.flush()
            tasks.clear()
            var ids = 0
            val viewModel = BrowserViewModel(FakeBrowserEngine(), repository, idGenerator = { "n${++ids}" }, closedTabStore = closedTabs)

            val done = mutableListOf<String>()
            fun write() {
                tasks.removeFirst().run()
                writes++
                assertEquals("seed $seed, after $done", emptySet<String>(), tabs.map { it.url }.toSet() - pagesAtTheNextStart())
            }
            repeat(25) {
                val state = viewModel.uiState.value
                val tab = state.tabs.random(random).id
                when (random.nextInt(if (workspaces.size == 1) 7 else 12)) {
                    0, 1 -> viewModel.closeTab(tab).also { done += "close $tab" }
                    2 -> state.tabGroups.randomOrNull(random)?.let { viewModel.closeTabGroup(it.id) }.also { done += "close a group" }
                    3 -> viewModel.closeOtherTabs(tab).also { done += "close all but $tab" }
                    4 -> viewModel.selectTab(tab).also { done += "select $tab" }
                    7, 8 -> state.workspaces.random(random).let {
                        viewModel.deleteWorkspace(it.id)
                        done += "delete ${it.name}"
                        if (it !in viewModel.uiState.value.workspaces) deleted++
                    }
                    9 -> viewModel.createWorkspace(workspaces.random(random).name, "").also { done += "make a workspace" }
                    10 -> state.workspaces.random(random).let { viewModel.moveTabToWorkspace(tab, it.id) }.also { done += "move $tab" }
                    else -> viewModel.reopenClosedTab(viewModel.closedTabs.value.randomOrNull(random)?.id).also { done += "reopen $it" }
                }
                // The thread that writes gets as far as it gets
                while (tasks.isNotEmpty() && random.nextInt(4) > 0) write()
            }
            while (tasks.isNotEmpty()) write()
            val shown = viewModel.uiState.value.tabs.filter { it.isWebPage }.map { it.url }
            assertEquals("seed $seed", shown, SharedPrefsBrowserStateRepository(nextStart(), WriteQueue { }).loadState().tabs.filter { it.isWebPage }.map { it.url })
        }
        assertTrue("$writes writes, $deleted workspaces deleted", writes > 500 && (workspaces.size == 1 || deleted > 40))
    }

    @Test
    fun severalTabsClosedTogether_areSavedOnce_theClosedOnesFirst() {
        val tasks = ArrayDeque<Runnable>()
        val queue = WriteQueue { tasks.add(it) }
        val repository = SharedPrefsBrowserStateRepository(device, queue)
        val tabs = (1..60).map {
            BrowserTab("t$it", "https://t$it.example/", "Tab $it", groupId = "w".takeIf { _ -> it in 11..30 }, workspaceId = if (it > 40) "2" else Workspace.FIRST_ID)
        }
        repository.saveState(
            PersistedBrowserState(
                tabs = tabs,
                paneTabIds = listOf("t1"),
                tabGroups = listOf(TabGroup("w")),
                workspaces = listOf(Workspace.FIRST, Workspace("2", "Work"))
            )
        )
        repository.flush()
        tasks.clear()
        val viewModel = BrowserViewModel(FakeBrowserEngine(), repository, closedTabStore = SharedPrefsClosedTabStore(device, queue))
        while (tasks.isNotEmpty()) tasks.removeFirst().run()

        val ways = listOf({ viewModel.closeTabGroup("w") } to 40, { viewModel.deleteWorkspace("2") } to 20, { viewModel.closeOtherTabs("t1") } to 1)
        for ((close, left) in ways) {
            close()
            assertEquals(left, viewModel.uiState.value.tabs.size)
            assertEquals(2, tasks.size)
            repeat(2) {
                tasks.removeFirst().run()
                assertEquals(tabs.map { it.url }.toSet(), pagesAtTheNextStart())
            }
        }
        assertEquals(1, repository.loadState().tabs.size)
    }

    @Test
    fun byThemselves_theTwoFilesAreWrittenInOneQueue() {
        val repository = SharedPrefsBrowserStateRepository(device)
        val closedTabs = SharedPrefsClosedTabStore(device)
        val hold = CountDownLatch(1)
        // Nothing is written behind the test's back
        LatestWriter.backgroundExecutor().execute { hold.await(20, TimeUnit.SECONDS) }
        try {
            closedTabs.save(listOf(ClosedTab("1", "https://closed.example/", "Closed", 0, desktopMode = false)))
            repository.saveState(PersistedBrowserState(tabs = listOf(BrowserTab("2", "https://open.example/")), paneTabIds = listOf("2")))
            repository.flush()
            assertEquals(setOf("https://open.example/", "https://closed.example/"), pagesAtTheNextStart())
        } finally {
            hold.countDown()
        }
    }
}
