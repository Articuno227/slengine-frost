package com.slesdrafts.slengine.model

enum class TeamColor(val apiValue: String) {
    BLUE("blau"),
    RED("rot");

    val opponent: TeamColor get() = if (this == BLUE) RED else BLUE
}


data class DraftMapInfo(val key: String,val name:String,val modeKey:String,val gamesCount:Int=1000)
object MapCatalog {
    val defaultMaps: List<DraftMapInfo> = listOf(
        DraftMapInfo("BELLESROCK", "Belle's Rock", "KNOCKOUT", 20_000),
        DraftMapInfo("BRIDGETOOFAR", "Bridge Too Far", "HEIST", 20_000),
        DraftMapInfo("CENTERSTAGE", "Center Stage", "BRAWLBALL", 20_000),
        DraftMapInfo("DOUBLESWOOSH", "Double Swoosh", "GEMGRAB", 20_000),
        DraftMapInfo("DRYSEASON", "Dry Season", "BOUNTY", 20_000),
        DraftMapInfo("DUELINGBEETLES", "Dueling Beetles", "HOTZONE", 20_000),
        DraftMapInfo("FLARINGPHOENIX", "Flaring Phoenix", "KNOCKOUT", 20_000),
        DraftMapInfo("FLOWINGSPRINGS", "Flowing Springs", "KNOCKOUT", 20_000),
        DraftMapInfo("GEMFORT", "Gem Fort", "GEMGRAB", 20_000),
        DraftMapInfo("GOLDARMGULCH", "Goldarm Gulch", "KNOCKOUT", 20_000),
        DraftMapInfo("HARDROCKMINE", "Hard Rock Mine", "GEMGRAB", 20_000),
        DraftMapInfo("HIDEOUT", "Hideout", "BOUNTY", 20_000),
        DraftMapInfo("HOTPOTATO", "Hot Potato", "HEIST", 20_000),
        DraftMapInfo("INTHELIMINAL", "In the Liminal", "HOTZONE", 34),
        DraftMapInfo("KABOOMCANYON", "Kaboom Canyon", "HEIST", 20_000),
        DraftMapInfo("LAYERCAKE", "Layer Cake", "BOUNTY", 20_000),
        DraftMapInfo("NEWHORIZONS", "New Horizons", "KNOCKOUT", 20_000),
        DraftMapInfo("OPENBUSINESS", "Open Business", "HOTZONE", 20_000),
        DraftMapInfo("OUTINTHEOPEN", "Out in the Open", "KNOCKOUT", 20_000),
        DraftMapInfo("PARALLELPLAYS", "Parallel Plays", "HOTZONE", 20_000),
        DraftMapInfo("PINBALLDREAMS", "Pinball Dreams", "BRAWLBALL", 20_000),
        DraftMapInfo("PITSTOP", "Pit Stop", "HEIST", 155),
        DraftMapInfo("QUICKTRAVEL", "Quick Travel", "HOTZONE", 21),
        DraftMapInfo("RINGOFFIRE", "Ring of Fire", "HOTZONE", 20_000),
        DraftMapInfo("RUSTICARCADE", "Rustic Arcade", "GEMGRAB", 182),
        DraftMapInfo("SAFERZONE", "Safe(r) Zone", "HEIST", 154),
        DraftMapInfo("SAFEZONE", "Safe Zone", "HEIST", 20_000),
        DraftMapInfo("SHOOTINGSTAR", "Shooting Star", "BOUNTY", 20_000),
        DraftMapInfo("SNEAKYFIELDS", "Sneaky Fields", "BRAWLBALL", 20_000),
        DraftMapInfo("SPIRALINGOUT", "Spiraling Out", "BRAWLBALL", 128),
        DraftMapInfo("TRIPLEDRIBBLE", "Triple Dribble", "BRAWLBALL", 20_000),
        DraftMapInfo("UNDERMINE", "Undermine", "GEMGRAB", 20_000)
    )


private val mapsStorage=defaultMaps
    fun mapForKey(rawKey: String): DraftMapInfo? {
        val norm = BrawlerCatalog.normalizeKey(rawKey)
        return mapsStorage.firstOrNull {
            it.key == norm || BrawlerCatalog.normalizeKey(it.name) == norm
        }
    }

}
