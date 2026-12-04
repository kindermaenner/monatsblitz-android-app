package de.kindermaenner.monatsblitz.domain.usecase

import de.kindermaenner.monatsblitz.domain.model.GameResult
import de.kindermaenner.monatsblitz.domain.model.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class CreateNewGamesUseCaseTest {

    private val useCase = CreateNewGamesUseCase()
    private val players = listOf(
        Player(1, "A", "A"),
        Player(2, "B", "B"),
        Player(3, "C", "C")
    )

    @Test
    fun `invoke with 1 round generates all pairings once`() {
        val games = useCase(players, 1)
        
        // n*(n-1)/2 = 3*2/2 = 3
        assertEquals(3, games.size)
        assertEquals(1, games.filter { it.player1Id == 1L && it.player2Id == 2L }.size)
        assertEquals(1, games.filter { it.player1Id == 1L && it.player2Id == 3L }.size)
        assertEquals(1, games.filter { it.player1Id == 2L && it.player2Id == 3L }.size)
        games.forEach { assertEquals(1, it.leg) }
        games.forEach { assertEquals(GameResult.Open, it.result) }
    }

    @Test
    fun `invoke with 2 rounds generates all pairings twice`() {
        val games = useCase(players, 2)
        
        assertEquals(6, games.size)
        assertEquals(1, games.filter { it.player1Id == 1L && it.player2Id == 2L && it.leg == 1 }.size)
        assertEquals(1, games.filter { it.player1Id == 1L && it.player2Id == 2L && it.leg == 2 }.size)
        games.forEach { assertEquals(GameResult.Open, it.result) }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invoke with invalid rounds throws exception`() {
        useCase(players, 3)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invoke with zero rounds throws exception`() {
        useCase(players, 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invoke with negative rounds throws exception`() {
        useCase(players, -1)
    }

    @Test
    fun `invoke with zero or one player returns empty game list`() {
        val emptyGames = useCase(emptyList(), 1)
        assertEquals(0, emptyGames.size)

        val singlePlayerGames = useCase(listOf(Player(1, "A", "A")), 1)
        assertEquals(0, singlePlayerGames.size)

        val singlePlayerDoubleRound = useCase(listOf(Player(1, "A", "A")), 2)
        assertEquals(0, singlePlayerDoubleRound.size)
    }

    @Test
    fun `invoke satisfies round-robin invariants for even and odd player counts across 1 and 2 rounds`() {
        val groupSizes = listOf(2, 3, 4, 8, 9)

        for (playerCount in groupSizes) {
            val group = (1L..playerCount.toLong()).map { id ->
                Player(id = id, name = "Nachname$id", vorname = "Vorname$id")
            }

            for (rounds in listOf(1, 2)) {
                val games = useCase(group, rounds)
                val expectedGameCount = (playerCount * (playerCount - 1) / 2) * rounds

                assertEquals(
                    "Unexpected game count for $playerCount players and $rounds rounds",
                    expectedGameCount,
                    games.size
                )

                // No player plays against themselves
                assertEquals(
                    "Self-play found for $playerCount players",
                    0,
                    games.count { it.player1Id == it.player2Id }
                )

                // No duplicate pairings within the same leg
                val uniquePairings = games.map {
                    Triple(minOf(it.player1Id, it.player2Id), maxOf(it.player1Id, it.player2Id), it.leg)
                }.toSet()
                assertEquals(
                    "Duplicate pairings found for $playerCount players and $rounds rounds",
                    expectedGameCount,
                    uniquePairings.size
                )

                // Every player has exactly (n - 1) * rounds games
                val expectedPerPlayer = (playerCount - 1) * rounds
                for (player in group) {
                    val count = games.count { it.player1Id == player.id || it.player2Id == player.id }
                    assertEquals(
                        "Player ${player.id} has wrong game count for $playerCount players, $rounds rounds",
                        expectedPerPlayer,
                        count
                    )
                }
            }
        }
    }
}
