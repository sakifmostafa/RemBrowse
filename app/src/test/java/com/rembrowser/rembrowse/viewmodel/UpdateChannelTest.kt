package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.InMemoryUpdatePreferences
import com.rembrowser.rembrowse.data.UpdateApk
import com.rembrowser.rembrowse.data.UpdateChannel
import com.rembrowser.rembrowse.data.UpdateManifest
import com.rembrowser.rembrowse.fakes.FakeUpdateInstaller
import com.rembrowser.rembrowse.fakes.FakeUpdateSource
import com.rembrowser.rembrowse.model.UpdateStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Stable and Nightly: which source a check reads, and leaving Nightly for Stable. */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdateChannelTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val stable = FakeUpdateSource()
    private val nightly = FakeUpdateSource()
    private val installer = FakeUpdateInstaller()

    private fun channelTest(
        preferences: InMemoryUpdatePreferences,
        installedChannel: UpdateChannel,
        currentVersionCode: Int,
        block: suspend TestScope.(UpdatesViewModel) -> Unit
    ) = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            block(
                UpdatesViewModel(
                    source = stable,
                    installer = installer,
                    preferences = preferences,
                    updatesDir = folder.root.resolve("updates"),
                    currentVersionCode = currentVersionCode,
                    supportedAbis = listOf("x86_64"),
                    deviceSdk = 34,
                    baseUrl = STABLE_URL,
                    scope = scope,
                    nightlySource = nightly,
                    nightlyBaseUrl = NIGHTLY_URL,
                    installedChannel = installedChannel,
                    ioDispatcher = dispatcher,
                    clock = { 1_000_000L }
                )
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun onNightly_theCheckReadsTheNightlyAddress() = channelTest(
        InMemoryUpdatePreferences(channel = UpdateChannel.NIGHTLY), UpdateChannel.NIGHTLY, currentVersionCode = 160301
    ) { vm ->
        nightly.manifest = Result.success(manifest("0.16.3-nightly.2", 160302))
        stable.manifest = Result.success(manifest("0.16.2", 39))
        assertEquals(UpdateChannel.NIGHTLY, vm.uiState.value.channel)
        vm.checkNow()
        advanceUntilIdle()

        assertEquals(1, nightly.fetches)
        assertEquals(0, stable.fetches)
        val update = (vm.uiState.value.status as UpdateStatus.Available).update
        assertEquals("0.16.3-nightly.2", update.versionName)
        assertEquals("$NIGHTLY_URL/RemBrowse-x86_64.apk", update.url)

        vm.downloadAndInstall()
        advanceUntilIdle()
        assertEquals("Size and SHA-256 checks as before, then the installer", 1, installer.installed.size)
    }

    @Test
    fun switchingStableToNightly_checksRightAway() = channelTest(
        InMemoryUpdatePreferences(), UpdateChannel.STABLE, currentVersionCode = 39
    ) { vm ->
        stable.manifest = Result.success(manifest("0.16.2", 39))
        nightly.manifest = Result.success(manifest("0.16.3-nightly.1", 160301))
        vm.checkNow()
        advanceUntilIdle()
        assertEquals(UpdateStatus.UpToDate, vm.uiState.value.status)

        vm.setChannel(UpdateChannel.NIGHTLY)
        assertEquals(UpdateChannel.NIGHTLY, vm.uiState.value.channel)
        advanceUntilIdle()
        assertEquals("Read straight away, not at the next daily check", 1, nightly.fetches)
        assertEquals(1, stable.fetches)
        assertEquals(160301, (vm.uiState.value.status as UpdateStatus.Available).update.versionCode)
        assertNull("A check the user started shows no notice", vm.uiState.value.notice)
    }

    @Test
    fun switchingDuringACheck_checksTheNewChannelOnceItEnds() = channelTest(
        InMemoryUpdatePreferences(), UpdateChannel.STABLE, currentVersionCode = 39
    ) { vm ->
        val gate = CompletableDeferred<Unit>()
        stable.beforeAnswering = gate
        stable.manifest = Result.success(manifest("0.16.2", 39))
        nightly.manifest = Result.success(manifest("0.16.3-nightly.1", 160301))
        vm.checkNow()
        advanceUntilIdle()
        assertEquals(UpdateStatus.Checking, vm.uiState.value.status)

        vm.setChannel(UpdateChannel.NIGHTLY)
        advanceUntilIdle()
        assertEquals("Waits for the stable check", 0, nightly.fetches)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, nightly.fetches)
        assertEquals(160301, (vm.uiState.value.status as UpdateStatus.Available).update.versionCode)
    }

    @Test
    fun switchingDuringADownload_keepsTheDownloadAndDoesNotCheck() = channelTest(
        InMemoryUpdatePreferences(), UpdateChannel.STABLE, currentVersionCode = 39
    ) { vm ->
        stable.manifest = Result.success(manifest("0.16.3", 160399))
        vm.checkNow()
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        stable.beforeFinishing = gate
        vm.downloadAndInstall()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.status is UpdateStatus.Downloading)

        vm.setChannel(UpdateChannel.NIGHTLY)
        advanceUntilIdle()
        assertEquals(0, nightly.fetches)
        assertTrue(vm.uiState.value.status is UpdateStatus.Downloading)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, installer.installed.size)
        assertEquals(0, nightly.fetches)
    }

    @Test
    fun leavingNightlyForStable_waitsForAStableVersionAboveTheNightly() {
        val preferences = InMemoryUpdatePreferences(channel = UpdateChannel.NIGHTLY)
        channelTest(preferences, UpdateChannel.NIGHTLY, currentVersionCode = 160304) { vm ->
            assertFalse(vm.uiState.value.waitingForStable)
            vm.setChannel(UpdateChannel.STABLE)
            assertEquals(UpdateChannel.STABLE, preferences.channel)
            assertTrue(vm.uiState.value.waitingForStable)

            // 0.16.2 is older than the nightly: Android can't go back to it, so nothing is offered
            stable.manifest = Result.success(manifest("0.16.2", 39))
            vm.checkNow()
            advanceUntilIdle()
            assertEquals(UpdateStatus.UpToDate, vm.uiState.value.status)
            assertNull(vm.uiState.value.notice)

            // The stable 0.16.3 is numbered above all its nightlies
            stable.manifest = Result.success(manifest("0.16.3", 160399))
            vm.checkNow()
            advanceUntilIdle()
            assertEquals("0.16.3", (vm.uiState.value.status as UpdateStatus.Available).update.versionName)
        }
    }

    @Test
    fun aStableBuildOnStable_hasNoWaitingNote() = channelTest(
        InMemoryUpdatePreferences(), UpdateChannel.STABLE, currentVersionCode = 39
    ) { vm ->
        assertFalse(vm.uiState.value.waitingForStable)
        vm.setChannel(UpdateChannel.NIGHTLY)
        assertFalse(vm.uiState.value.waitingForStable)
    }

    private fun manifest(name: String, code: Int) = UpdateManifest(
        versionName = name,
        versionCode = code,
        apks = mapOf("x86_64" to UpdateApk("RemBrowse-x86_64.apk", 1_000_000L, "a".repeat(64)))
    )

    private companion object {
        const val STABLE_URL = "https://downloads.test"
        const val NIGHTLY_URL = "https://downloads.test/nightly"
    }
}
