package de.kindermaenner.monatsblitz.domain.usecase

import de.kindermaenner.monatsblitz.domain.model.Player
import de.kindermaenner.monatsblitz.domain.repository.PlayerRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class UpdatePlayerUseCaseTest {

    private val repository = mockk<PlayerRepository>()
    private val useCase = UpdatePlayerUseCase(repository)

    @Test
    fun `invoke trims fields and updates player successfully`() = runTest {
        val expected = Player(id = 1L, name = "Mustermann", vorname = "Max", rufname = "Mäx")
        coEvery { repository.findPlayersByNameAndRufname("Max", "Mustermann", "Mäx") } returns emptyList()
        coEvery { repository.updatePlayer(1L, "Max", "Mustermann", "Mäx") } returns expected

        val result = useCase(1L, "  Max  ", "  Mustermann  ", "  Mäx  ")

        assertEquals(expected, result)
        coVerify { repository.updatePlayer(1L, "Max", "Mustermann", "Mäx") }
    }

    @Test
    fun `invoke allows keeping own name when only player itself matches`() = runTest {
        val selfPlayer = Player(id = 5L, name = "Meier", vorname = "Alice", rufname = null)
        coEvery { repository.findPlayersByNameAndRufname("Alice", "Meier", "") } returns listOf(selfPlayer)
        coEvery { repository.updatePlayer(5L, "Alice", "Meier", null) } returns selfPlayer

        val result = useCase(5L, "Alice", "Meier", "   ")

        assertEquals(selfPlayer, result)
        coVerify { repository.updatePlayer(5L, "Alice", "Meier", null) }
    }

    @Test
    fun `invoke throws when another player with same name and rufname exists`() = runTest {
        val otherPlayer = Player(id = 9L, name = "Meier", vorname = "Alice", rufname = "Ali")
        coEvery { repository.findPlayersByNameAndRufname("Alice", "Meier", "Ali") } returns listOf(otherPlayer)

        try {
            useCase(5L, "Alice", "Meier", "Ali")
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertEquals(
                "Ein anderer Spieler mit dem Namen 'Alice Meier' (Rufname: Ali) existiert bereits.",
                e.message
            )
        }

        coVerify(exactly = 0) { repository.updatePlayer(any(), any(), any(), any()) }
    }

    @Test
    fun `invoke throws when vorname or name is blank`() = runTest {
        try {
            useCase(1L, "   ", "Meier")
            fail("Expected IllegalArgumentException for blank vorname")
        } catch (e: IllegalArgumentException) {
            assertEquals("Vorname und Nachname dürfen nicht leer sein.", e.message)
        }

        try {
            useCase(1L, "Alice", "")
            fail("Expected IllegalArgumentException for blank name")
        } catch (e: IllegalArgumentException) {
            assertEquals("Vorname und Nachname dürfen nicht leer sein.", e.message)
        }

        coVerify(exactly = 0) { repository.updatePlayer(any(), any(), any(), any()) }
    }
}
