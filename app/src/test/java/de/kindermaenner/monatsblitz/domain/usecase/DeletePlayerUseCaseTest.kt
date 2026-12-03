package de.kindermaenner.monatsblitz.domain.usecase

import de.kindermaenner.monatsblitz.domain.repository.PlayerRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DeletePlayerUseCaseTest {

    private val repository = mockk<PlayerRepository>()
    private val useCase = DeletePlayerUseCase(repository)

    @Test
    fun `invoke delegates deletion to playerRepository`() = runTest {
        coEvery { repository.deletePlayer(42L) } returns Unit

        useCase(42L)

        coVerify(exactly = 1) { repository.deletePlayer(42L) }
    }
}
