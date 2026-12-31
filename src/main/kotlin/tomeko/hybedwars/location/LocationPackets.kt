package tomeko.hybedwars.location

import net.hypixel.data.type.ServerType
import net.hypixel.modapi.HypixelModAPI
import net.hypixel.modapi.packet.impl.clientbound.ClientboundHelloPacket
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
//? if 1.8.9 {
import net.minecraft.client.Minecraft
import net.minecraft.scoreboard.ScorePlayerTeam
//?}
//? if ornithe {
import net.ornithemc.osl.lifecycle.api.client.MinecraftClientEvents
import net.ornithemc.osl.networking.api.client.ClientConnectionEvents
//?} else {
/*import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
*///?}
import tomeko.hybedwars.compmc.CompMCNames
import tomeko.hybedwars.compmc.MatchState
import tomeko.hybedwars.compmc.TeamMessage
import tomeko.hybedwars.config.HyBedWarsConfig
import tomeko.hybedwars.restylers.HeightLimitData
import tomeko.hybedwars.utils.Debug

object LocationPackets {
    var onHypixel = false
        get() = HyBedWarsConfig.enabled && field
        private set

    var onCompMC = false
        get() = HyBedWarsConfig.enabled && field
        private set

    var onBedwarsPractice = false
        get() = HyBedWarsConfig.enabled && field
        private set

    var currentServerHost: String? = null
        private set

    var currentServerName: String? = null
        private set

    var currentServerType: ServerType? = null
        private set

    var inGame = false
        private set

    var inLobby = false
        private set

    var inBedwars = false
        get() = HyBedWarsConfig.enabled && field
        private set

    var currentMode: String? = null
        private set

    var currentMapName: String? = null
        private set

    var practiceSubMode: String? = null
        private set

    var practiceMapName: String? = null
        private set

    private var scoreboardPollTicks = 0

    val compMCMatch = MatchState()

    private var compMCJoins = 0

    val compMCData: TeamMessage?
        get() = if (onCompMC) compMCMatch.data(now()) else null

    val compMCClock: Int
        get() = compMCMatch.clockAt(now())

    val showTeamModules: Boolean
        get() = !onCompMC || compMCData != null

    fun isHeightLimitActive(): Boolean =
        HyBedWarsConfig.enabled && (inBedwars || (onBedwarsPractice && inGame))

    private fun now(): Long = System.nanoTime() / 1_000_000L

    fun onJoinGame(address: String?) {
        currentServerHost = ScoreboardLocationParser.normalizeServerHost(address)
        onCompMC = CompMCNames.isCompMC(address)
        onBedwarsPractice = ScoreboardLocationParser.isBedwarsPracticeHost(address)
        practiceSubMode = null
        practiceMapName = null
        scoreboardPollTicks = 0
        HeightLimitData.clearSessionOverride()

        compMCJoins++
        compMCMatch.leftWorld()
        updateCompMC()

        if (onBedwarsPractice) {
            inBedwars = false
            inGame = false
            inLobby = true
            currentServerName = "bedwarspractice"
            currentMode = null
            currentMapName = null
        }
    }

    fun onTeamMessage(message: TeamMessage) {
        compMCMatch.accept(message, now())
        updateCompMC()
    }

    private fun updateCompMC() {
        if (!onCompMC) return

        val inMatch = compMCMatch.isInMatch
        inBedwars = true
        inGame = inMatch
        inLobby = !inMatch
        currentServerName = if (inMatch) "compmc-match-${compMCMatch.matchId()}" else "compmc-lobby-$compMCJoins"
        val solo = compMCData?.gens == "solo"
        currentMode = if (!inMatch) null else if (solo) "BEDWARS_EIGHT_ONE" else "BEDWARS_FOUR_FOUR"
    }

    fun updateFromScoreboard(title: String?, lines: List<String>) {
        if (onBedwarsPractice) {
            val state = ScoreboardLocationParser.parseBedwarsPracticeClub(title, lines)
            val changed = inLobby != state.inLobby ||
                practiceSubMode != state.mode ||
                practiceMapName != state.map
            inLobby = state.inLobby
            inGame = !state.inLobby
            practiceSubMode = state.mode
            practiceMapName = state.map
            currentMode = state.mode
            currentMapName = state.map ?: state.mode
            if (changed) {
                HeightLimitData.clearSessionOverride()
            }
            return
        }

        if (onHypixel && currentMode.equals("BEDWARS_PRACTICE", ignoreCase = true)) {
            val subMode = ScoreboardLocationParser.parseHypixelPracticeSubMode(lines)
            if (subMode != null && subMode != practiceSubMode) {
                practiceSubMode = subMode
                HeightLimitData.clearSessionOverride()
                Debug.log("practiceSubMode: $subMode <")
            }
        }
    }

    fun register() {
        HypixelModAPI.getInstance().createHandler(ClientboundHelloPacket::class.java) { onHypixel = true }
//? if ornithe {
        ClientConnectionEvents.DISCONNECT.register { disableServers() }
        MinecraftClientEvents.TICK_END.register { pollScoreboard() }
        //?} else {
        /*ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> disableServers() }
        *///?}
        HypixelModAPI.getInstance().createHandler(ClientboundLocationPacket::class.java, ::onLocationPacket)
        HypixelModAPI.getInstance().subscribeToEventPacket(ClientboundLocationPacket::class.java)
    }

    //? if 1.8.9 {
    private fun pollScoreboard() {
        val shouldPoll = onBedwarsPractice || (onHypixel && currentMode.equals("BEDWARS_PRACTICE", ignoreCase = true))
        if (!shouldPoll) {
            scoreboardPollTicks = 0
            return
        }
        scoreboardPollTicks++
        if (scoreboardPollTicks < 10) return
        scoreboardPollTicks = 0

        val scoreboard = Minecraft.getMinecraft().theWorld?.scoreboard ?: return
        val objective = scoreboard.getObjectiveInDisplaySlot(1) ?: return
        val title = objective.displayName
        val lines = scoreboard.getSortedScores(objective)
            .filter { it.playerName != null && !it.playerName.startsWith("#") }
            .let { if (it.size > 15) it.drop(it.size - 15) else it }
            .map { score ->
                val team = scoreboard.getPlayersTeam(score.playerName)
                ScorePlayerTeam.formatPlayerName(team, score.playerName)
            }
        updateFromScoreboard(title, lines)
    }
    //?}

    fun disableServers(
    ) {
        onHypixel = false
        onCompMC = false
        onBedwarsPractice = false
        currentServerHost = null
        practiceSubMode = null
        practiceMapName = null
        scoreboardPollTicks = 0
        HeightLimitData.clearSessionOverride()
        compMCMatch.leftWorld()
        disableAll()
    }

    private fun onLocationPacket(packet: ClientboundLocationPacket) {
        Debug.log("onHypixel: $onHypixel")

        if (!packet.serverType.isPresent) {
            disableAll()
            return
        }

        val previousMap = currentMapName
        val previousMode = currentMode

        currentServerName = packet.serverName
        currentServerType = packet.serverType.get()
        inGame = !packet.lobbyName.isPresent

        val serverTypeName = packet.serverType.get().name
        val modeName = packet.mode.orElse(null)
        Debug.log("serverTypeName: $serverTypeName <")

        inLobby = packet.lobbyName.isPresent

        inBedwars = ScoreboardLocationParser.isBedwarsLocation(serverTypeName, modeName)

        if (!packet.map.isPresent) {
            disableMaps()
        } else {
            currentMapName = packet.map.orElse(null)
            Debug.log("mapName: $currentMapName <")
        }

        if (modeName == null) {
            disableModes()
            practiceSubMode = null
        } else {
            currentMode = modeName
            if (!modeName.equals("BEDWARS_PRACTICE", ignoreCase = true)) {
                practiceSubMode = null
            }
            Debug.log("modeName: $modeName <")
        }

        if (currentMapName != previousMap || currentMode != previousMode) {
            HeightLimitData.clearSessionOverride()
        }
    }

    private fun disableAll() {
        currentServerName = null
        disableServerTypes()
        disableMaps()
        disableModes()
    }

    private fun disableServerTypes() {
        currentServerType = null
        inGame = false
        inLobby = false
        inBedwars = false
    }

    private fun disableMaps() {
        currentMapName = null
    }

    private fun disableModes() {
        currentMode = null
    }
}