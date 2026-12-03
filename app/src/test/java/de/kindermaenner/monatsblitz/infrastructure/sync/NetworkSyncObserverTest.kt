package de.kindermaenner.monatsblitz.infrastructure.sync

import android.net.ConnectivityManager
import de.kindermaenner.monatsblitz.domain.sync.TournamentSyncService
import de.kindermaenner.monatsblitz.infrastructure.TournamentState
import de.kindermaenner.monatsblitz.infrastructure.TournamentStorage
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkSyncObserverTest {

    private val connectivityManager = mockk<ConnectivityManager>(relaxed = true)
    private val tournamentStorage = mockk<TournamentStorage>(relaxed = true)
    private val tournamentSyncService = mockk<TournamentSyncService>(relaxed = true)

    @Test
    fun `start and stop register and unregister network callback`() {
        val observer = NetworkSyncObserver(
            connectivityManager = connectivityManager,
            tournamentStorage = tournamentStorage,
            tournamentSyncService = tournamentSyncService
        )

        observer.start()
        verify { connectivityManager.registerDefaultNetworkCallback(any()) }

        observer.stop()
        verify { connectivityManager.unregisterNetworkCallback(any<ConnectivityManager.NetworkCallback>()) }
    }

    @Test
    fun `onNetworkAvailable triggers checkInitialStatus when open tournament exists`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 42L, finalized = false))
        val observer = NetworkSyncObserver(
            connectivityManager = connectivityManager,
            tournamentStorage = tournamentStorage,
            tournamentSyncService = tournamentSyncService
        )

        observer.onNetworkAvailable().join()

        coVerify { tournamentSyncService.checkInitialStatus(42L) }
    }

    @Test
    fun `onNetworkAvailable does nothing when tournament is finalized or null`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 42L, finalized = true))
        val observer = NetworkSyncObserver(
            connectivityManager = connectivityManager,
            tournamentStorage = tournamentStorage,
            tournamentSyncService = tournamentSyncService
        )

        observer.onNetworkAvailable().join()

        coVerify(exactly = 0) { tournamentSyncService.checkInitialStatus(any()) }
    }

    @Test
    fun `registered networkCallback onAvailable triggers checkInitialStatus`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 77L, finalized = false))
        val callbackSlot = io.mockk.slot<ConnectivityManager.NetworkCallback>()
        io.mockk.every { connectivityManager.registerDefaultNetworkCallback(capture(callbackSlot)) } returns Unit

        val observer = NetworkSyncObserver(
            connectivityManager = connectivityManager,
            tournamentStorage = tournamentStorage,
            tournamentSyncService = tournamentSyncService,
            scope = kotlinx.coroutines.CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        )

        observer.start()
        callbackSlot.captured.onAvailable(mockk())

        coVerify(exactly = 1) { tournamentSyncService.checkInitialStatus(77L) }
    }

    @Test
    fun `onNetworkAvailable does nothing when tournamentState is null`() = runTest {
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(null)
        val observer = NetworkSyncObserver(
            connectivityManager = connectivityManager,
            tournamentStorage = tournamentStorage,
            tournamentSyncService = tournamentSyncService,
            scope = kotlinx.coroutines.CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        )

        observer.onNetworkAvailable().join()

        coVerify(exactly = 0) { tournamentSyncService.checkInitialStatus(any()) }
    }

    @Test
    fun `start and stop handle null connectivityManager and exceptions gracefully`() {
        val nullObserver = NetworkSyncObserver(
            connectivityManager = null,
            tournamentStorage = tournamentStorage,
            tournamentSyncService = tournamentSyncService
        )
        nullObserver.start()
        nullObserver.stop()

        io.mockk.every { connectivityManager.registerDefaultNetworkCallback(any()) } throws SecurityException("No permission")
        io.mockk.every { connectivityManager.unregisterNetworkCallback(any<ConnectivityManager.NetworkCallback>()) } throws IllegalArgumentException("Not registered")

        val throwingObserver = NetworkSyncObserver(
            connectivityManager = connectivityManager,
            tournamentStorage = tournamentStorage,
            tournamentSyncService = tournamentSyncService
        )
        throwingObserver.start()
        throwingObserver.stop()
    }

    @Test
    fun `onNetworkAvailable skips checkInitialStatus when standaloneOfflineMode is enabled`() = runTest {
        val settingsRepo = mockk<de.kindermaenner.monatsblitz.domain.repository.SettingsRepository>()
        io.mockk.every { settingsRepo.standaloneOfflineMode } returns flowOf(true)
        coEvery { tournamentStorage.getTournamentState() } returns flowOf(TournamentState(tournamentId = 42L, finalized = false))

        val observer = NetworkSyncObserver(
            connectivityManager = connectivityManager,
            tournamentStorage = tournamentStorage,
            tournamentSyncService = tournamentSyncService,
            settingsRepository = settingsRepo
        )

        observer.onNetworkAvailable().join()

        coVerify(exactly = 0) { tournamentSyncService.checkInitialStatus(any()) }
    }
}
