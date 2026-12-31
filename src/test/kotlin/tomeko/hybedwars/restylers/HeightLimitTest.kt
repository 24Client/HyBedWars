package tomeko.hybedwars.restylers

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tomeko.hybedwars.location.ScoreboardLocationParser
import java.nio.file.Path

class HeightLimitTest {

    @Test
    fun `isBedwarsLocation matches Bed Wars server type and BEDWARS_ modes`() {
        assertTrue(ScoreboardLocationParser.isBedwarsLocation("Bed Wars", null))
        assertTrue(ScoreboardLocationParser.isBedwarsLocation("Duels", "BEDWARS_TWO_ONE_DUELS"))
        assertTrue(ScoreboardLocationParser.isBedwarsLocation("Duels", "bedwars_two_one_duels_rush"))
        assertTrue(ScoreboardLocationParser.isBedwarsLocation("Bed Wars", "BEDWARS_PRACTICE"))
        assertFalse(ScoreboardLocationParser.isBedwarsLocation("Duels", "DUELS_BRIDGE_DUEL"))
        assertFalse(ScoreboardLocationParser.isBedwarsLocation("SkyWars", "solo_normal"))
    }

    @Test
    fun `isBedwarsPracticeHost handles ports and subdomains`() {
        assertTrue(ScoreboardLocationParser.isBedwarsPracticeHost("bedwarspractice.club"))
        assertTrue(ScoreboardLocationParser.isBedwarsPracticeHost("EU.BedwarsPractice.CLUB:25565"))
        assertTrue(ScoreboardLocationParser.isBedwarsPracticeHost("play.bedwarspractice.club."))
        assertFalse(ScoreboardLocationParser.isBedwarsPracticeHost("mc.hypixel.net"))
        assertFalse(ScoreboardLocationParser.isBedwarsPracticeHost("notbedwarspractice.club"))
        assertFalse(ScoreboardLocationParser.isBedwarsPracticeHost(null))
    }

    @Test
    fun `parseHypixelPracticeSubMode extracts explicit mode and keyword fallbacks`() {
        val explicit = listOf(
            "§e§lBED WARS PRACTICE",
            "§fMode: §aFireball/TNT Jumping",
            "§ewww.hypixel.net",
        )
        assertEquals("Fireball/TNT Jumping", ScoreboardLocationParser.parseHypixelPracticeSubMode(explicit))

        val fallback = listOf(
            "§e§lBED WARS",
            "§fBridging Practice",
            "§fBest: §a12.34s",
        )
        assertEquals("Bridging", ScoreboardLocationParser.parseHypixelPracticeSubMode(fallback))

        val lobby = listOf(
            "§e§lBED WARS",
            "§fPractice Lobby",
            "§fBridging",
        )
        assertNull(ScoreboardLocationParser.parseHypixelPracticeSubMode(lobby))
    }

    @Test
    fun `parseBedwarsPracticeClub distinguishes lobby and active arenas`() {
        val lobby = ScoreboardLocationParser.parseBedwarsPracticeClub(
            "§b§lBedwars Practice",
            listOf("§7Online: §f1234", "§fLobby #1", "§ebedwarspractice.club"),
        )
        assertTrue(lobby.inLobby)
        assertNull(lobby.mode)
        assertNull(lobby.map)

        val active = ScoreboardLocationParser.parseBedwarsPracticeClub(
            "§b§lBED FIGHT",
            listOf("§fMode: §aBed Fight", "§fMap: §eOasis", "§fTime: §a0:12"),
        )
        assertFalse(active.inLobby)
        assertEquals("Bed Fight", active.mode)
        assertEquals("Oasis", active.map)

        val keywordActive = ScoreboardLocationParser.parseBedwarsPracticeClub(
            "§b§lBedwars Practice",
            listOf("§fTop Bridge", "§fBlocks: §a24", "§ebedwarspractice.club"),
        )
        assertFalse(keywordActive.inLobby)
        assertEquals("Top Bridge", keywordActive.mode)
        assertNull(keywordActive.map)
    }

    @Test
    fun `store resolves priority order and isolates mode-specific contexts`(@TempDir tempDir: Path) {
        val file = tempDir.resolve("limits.json")
        val store = HeightLimitStore(file)
        val remote = mapOf(
            "dreamgrove" to HeightLimitData.Limits(80, 116),
            "archipelago" to HeightLimitData.Limits(60, 100),
        )

        val dreamCtx = HeightLimitStore.HeightContext("hypixel", "bedwars_four_four_rush", "dreamgrove", "Dreamgrove (Rush)")
        val soloCtx = HeightLimitStore.HeightContext("hypixel", "bedwars_eight_one", "dreamgrove", "Dreamgrove (Solo)")
        val rushDuelCtx = HeightLimitStore.HeightContext("hypixel", "bedwars_two_one_duels_rush", "archipelago", "Archipelago (Rush Duel)")
        val duelCtx = HeightLimitStore.HeightContext("hypixel", "bedwars_two_one_duels", "archipelago", "Archipelago (Duel)")
        val practiceClubCtx = HeightLimitStore.HeightContext("bedwarspractice", "bed_fight", "oasis", "bedwarspractice.club")

        // Remote fallback for normal/dream mode
        val remoteResolved = store.resolve(dreamCtx, remote, compMCActive = false, debugEnabled = false, debugHeight = 100)
        assertNotNull(remoteResolved)
        assertEquals(116, remoteResolved!!.maxBuild)
        assertEquals(HeightLimitStore.LimitSource.REMOTE, remoteResolved.source)

        // Dream mode differing from remote saves as mode-specific override
        store.save(dreamCtx, 110, HeightLimitStore.LimitSource.LEARNED, remote)
        assertEquals(110, store.resolve(dreamCtx, remote, false, false, 100)!!.maxBuild)
        assertEquals(116, store.resolve(soloCtx, remote, false, false, 100)!!.maxBuild)

        // Rush Duels ignores remote and stays isolated from regular Duels
        assertNull(store.resolve(rushDuelCtx, remote, false, false, 100))
        store.save(rushDuelCtx, 94, HeightLimitStore.LimitSource.MANUAL, remote)
        assertEquals(94, store.resolve(rushDuelCtx, remote, false, false, 100)!!.maxBuild)
        assertEquals(100, store.resolve(duelCtx, remote, false, false, 100)!!.maxBuild)

        // Learned cannot overwrite manual
        assertNull(store.save(rushDuelCtx, 99, HeightLimitStore.LimitSource.LEARNED, remote))
        assertEquals(94, store.resolve(rushDuelCtx, remote, false, false, 100)!!.maxBuild)

        // Unknown map shared across Dream and Solo saves map-wide
        val newDream = HeightLimitStore.HeightContext("hypixel", "bedwars_eight_two_lucky", "brand_new_map", "Brand New Map")
        val newSolo = HeightLimitStore.HeightContext("hypixel", "bedwars_eight_one", "brand_new_map", "Brand New Map")
        store.save(newDream, 104, HeightLimitStore.LimitSource.LEARNED, remote)
        assertEquals(104, store.resolve(newSolo, remote, false, false, 100)!!.maxBuild)

        // Practice club persists across reload
        store.save(practiceClubCtx, 88, HeightLimitStore.LimitSource.MANUAL, remote)
        val reloaded = HeightLimitStore(file).also { it.load() }
        assertEquals(88, reloaded.resolve(practiceClubCtx, remote, false, false, 100)!!.maxBuild)
        assertEquals(104, reloaded.resolve(newSolo, remote, false, false, 100)!!.maxBuild)
        assertEquals(94, reloaded.resolve(rushDuelCtx, remote, false, false, 100)!!.maxBuild)

        // Debug mode overrides everything
        assertEquals(76, reloaded.resolve(practiceClubCtx, remote, false, true, 75)!!.maxBuild)

        // Clear removes saved entries
        assertTrue(reloaded.clear(rushDuelCtx))
        assertNull(reloaded.resolve(rushDuelCtx, remote, false, false, 100))
    }

    @Test
    fun `store supports session override on unknown map`() {
        val store = HeightLimitStore()
        val unknownCtx = HeightLimitStore.HeightContext("play.example.com", null, null, "play.example.com")
        store.save(unknownCtx, 95, HeightLimitStore.LimitSource.MANUAL, emptyMap())
        val resolved = store.resolve(unknownCtx, emptyMap(), false, false, 100)
        assertNotNull(resolved)
        assertEquals(95, resolved!!.maxBuild)
        assertEquals(HeightLimitStore.LimitSource.SESSION, resolved.source)
        store.clearSessionOverride()
        assertNull(store.resolve(unknownCtx, emptyMap(), false, false, 100))
    }

    @Test
    fun `learner recognizes height limit messages and rejects spoofed or downward ones`() {
        assertTrue(HeightLimitLearner.isHeightLimitRejectionMessage("§cYou have reached the build height limit!"))
        assertTrue(HeightLimitLearner.isHeightLimitRejectionMessage("Build height limit reached!"))
        assertTrue(HeightLimitLearner.isHeightLimitRejectionMessage("§cYou cannot build any higher!"))
        assertTrue(HeightLimitLearner.isHeightLimitRejectionMessage("§cHeight limit for building is 100 blocks"))
        assertTrue(HeightLimitLearner.isHeightLimitRejectionMessage("You can't place blocks above the build limit"))

        // Downward / void exclusions
        assertFalse(HeightLimitLearner.isHeightLimitRejectionMessage("§cYou can't build any further down!"))
        assertFalse(HeightLimitLearner.isHeightLimitRejectionMessage("§cCannot build below minimum build height"))

        // Anti-spoof: player chat formats
        assertFalse(HeightLimitLearner.isHeightLimitRejectionMessage("<Steve> You have reached the build height limit!"))
        assertFalse(HeightLimitLearner.isHeightLimitRejectionMessage("[VIP] Steve: build height limit reached"))
        assertFalse(HeightLimitLearner.isHeightLimitRejectionMessage("Steve: You cannot build any higher"))
    }

    @Test
    fun `learner infers maxBuild from recent placement attempts with burst protection`() {
        HeightLimitLearner.clearAttempts()
        HeightLimitLearner.recordBlockPlacementAttempt(102, nowMs = 1000L)
        HeightLimitLearner.recordBlockPlacementAttempt(103, nowMs = 1150L)
        assertEquals(102, HeightLimitLearner.inferMaxBuildFromRecentAttempts(nowMs = 1200L))

        // Older attempt expires after 1500ms
        assertNull(HeightLimitLearner.inferMaxBuildFromRecentAttempts(nowMs = 3000L))

        // Single fresh attempt
        HeightLimitLearner.recordBlockPlacementAttempt(97, nowMs = 5000L)
        assertEquals(97, HeightLimitLearner.inferMaxBuildFromRecentAttempts(nowMs = 5500L))
    }
}
