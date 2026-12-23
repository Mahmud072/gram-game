package com.example.domain

import androidx.annotation.StringRes
import com.example.R
import com.example.data.db.WeatherType

object NpcIds {
    const val KARIM_TEA = "npc_karim_tea"
    const val RAHIM_BAZAR = "npc_rahim_bazar"
    const val MALEK_FARMER = "npc_malek_farmer"
    const val SHAMSUL_ELDER = "npc_shamsul_elder"
    const val AMINA_NEIGHBOR = "npc_amina_neighbor"
    const val JASHIM_FISHERMAN = "npc_jashim_fisherman"
    const val FATEMA_WEAVER = "npc_fatema_weaver"
    const val KADER_HAWKER = "npc_kader_hawker"
    const val RABEYA_GRANDMA = "npc_rabeya_grandma"
    const val SALMA_HOMEMAKER = "npc_salma_homemaker"
    const val RAFI_STUDENT = "npc_rafi_student"
    const val HARUN_BAMBOO = "npc_harun_bamboo"
    const val NOOR_BOATMAN = "npc_noor_boatman"
    const val BOSHIR_MILKMAN = "npc_boshir_milkman"
    const val TANIA_FLORIST = "npc_tania_florist"
    const val KALU_BLACKSMITH = "npc_kalu_blacksmith"
    const val MONIR_HERDER = "npc_monir_herder"
}

enum class NpcRole {
    TEA_KEEPER,
    SHOPKEEPER,
    FARMER,
    ELDER,
    NEIGHBOR,
    FISHERMAN,
    WEAVER,
    HAWKER,
    STUDENT,
    ARTISAN,
    BOATMAN,
    MILKMAN,
    FLORIST,
    BLACKSMITH,
    HERDER,
}

enum class DialogueTopic {
    GREETING,
    STORY,
    TIP,
    GIFT,
}

data class NpcWaypoint(
    val x: Float,
    val z: Float,
    val lookYawDegrees: Float? = null,
)

data class NpcDefinition(
    val id: String,
    val role: NpcRole,
    val modelPath: String,
    val isStationary: Boolean,
    val homeX: Float,
    val homeZ: Float,
    val homeYOffset: Float = 0f,
    val homeYawDegrees: Float = 0f,
    val walkSpeedMps: Float = 1.15f,
    val strideSwingScale: Float = 1.0f,
    val linkedInteractableId: String? = null,
    val waypoints: List<NpcWaypoint> = emptyList(),
    val talkRadius: Float = 2.9f,
    val isRandomRoamer: Boolean = false,
)

data class NpcDialogueContext(
    val dayPeriod: DayPeriod,
    val weather: WeatherType,
    val currentDay: Int,
    val energyCondition: Int,
    val emptyPlotCount: Int,
    val dryPlotCount: Int,
    val readyPlotCount: Int,
    val hasPondFish: Boolean,
    val pondFishReady: Boolean,
    val chickenShelterBuilt: Boolean,
    val cowShedBuilt: Boolean,
    val hungryAnimalCount: Int,
    val readyAnimalCount: Int,
    val claimableMissionCount: Int,
    val mainHouseLevel: Int,
)

/**
 * Curated offline cast of 5 rural Bangladeshi villagers:
 * 2 stationary shopkeepers behind their stalls and 3 strolling neighbors along verified safe paths.
 */
object NpcCatalog {
    /**
     * Verified safe open walkable village road & courtyard anchors shared by the 12
     * random-roaming villagers so they wander organically across the entire village map.
     */
    val VILLAGE_ROAM_WAYPOINTS: List<NpcWaypoint> = listOf(
        NpcWaypoint(-11.5f, -24.6f),
        NpcWaypoint(-5.2f, -24.6f),
        NpcWaypoint(0.4f, -24.6f),
        NpcWaypoint(5.8f, -24.6f),
        NpcWaypoint(12.2f, -24.6f),
        NpcWaypoint(17.8f, -24.6f),
        NpcWaypoint(0.4f, -18.0f),
        NpcWaypoint(0.4f, -11.5f),
        NpcWaypoint(0.4f, -5.8f),
        NpcWaypoint(5.2f, -8.2f),
        NpcWaypoint(-2.0f, -4.8f),
        NpcWaypoint(-6.6f, -4.2f),
        NpcWaypoint(-6.6f, 2.5f),
        NpcWaypoint(-2.0f, 3.2f),
        NpcWaypoint(0.8f, 3.8f),
        NpcWaypoint(4.2f, 8.6f),
        NpcWaypoint(0.0f, 9.8f),
        NpcWaypoint(-3.5f, 10.8f),
    )

    val allNpcs: List<NpcDefinition> = listOf(
        NpcDefinition(
            id = NpcIds.KARIM_TEA,
            role = NpcRole.TEA_KEEPER,
            modelPath = "models/characters/npc_tea_keeper.glb",
            isStationary = true,
            homeX = 8.2f,
            homeZ = -30.05f,
            homeYOffset = 0.20f,
            homeYawDegrees = 0f,
            linkedInteractableId = "tea_stall",
        ),
        NpcDefinition(
            id = NpcIds.RAHIM_BAZAR,
            role = NpcRole.SHOPKEEPER,
            modelPath = "models/characters/npc_shopkeeper.glb",
            isStationary = true,
            homeX = 15.85f,
            homeZ = -31.18f,
            homeYOffset = 0.28f,
            homeYawDegrees = 0f,
            linkedInteractableId = "market_stall",
        ),
        NpcDefinition(
            id = NpcIds.MALEK_FARMER,
            role = NpcRole.FARMER,
            modelPath = "models/characters/npc_farmer.glb",
            isStationary = false,
            homeX = -6.8f,
            homeZ = 7.4f,
            homeYawDegrees = -90f,
            walkSpeedMps = 1.18f,
            waypoints = listOf(
                NpcWaypoint(-6.8f, 7.4f, lookYawDegrees = -90f),
                NpcWaypoint(-6.8f, 1.5f, lookYawDegrees = -90f),
                NpcWaypoint(-6.8f, -5.2f, lookYawDegrees = -45f),
                NpcWaypoint(-2.0f, -5.2f, lookYawDegrees = 180f),
                NpcWaypoint(-2.0f, 3.0f, lookYawDegrees = -90f),
                NpcWaypoint(-3.6f, 9.4f, lookYawDegrees = 200f),
            ),
        ),
        NpcDefinition(
            id = NpcIds.SHAMSUL_ELDER,
            role = NpcRole.ELDER,
            modelPath = "models/characters/npc_villager_elder.glb",
            isStationary = false,
            homeX = -2.2f,
            homeZ = -24.6f,
            homeYawDegrees = 90f,
            walkSpeedMps = 0.96f,
            strideSwingScale = 0.82f,
            waypoints = listOf(
                NpcWaypoint(-11.5f, -24.6f, lookYawDegrees = 180f),
                NpcWaypoint(-2.2f, -24.6f, lookYawDegrees = 180f),
                NpcWaypoint(5.8f, -24.6f, lookYawDegrees = 160f),
                NpcWaypoint(18.0f, -24.6f, lookYawDegrees = 180f),
                NpcWaypoint(5.8f, -24.6f, lookYawDegrees = 0f),
                NpcWaypoint(-2.2f, -24.6f, lookYawDegrees = 0f),
            ),
        ),
        NpcDefinition(
            id = NpcIds.AMINA_NEIGHBOR,
            role = NpcRole.NEIGHBOR,
            modelPath = "models/characters/npc_villager_woman.glb",
            isStationary = false,
            homeX = 4.4f,
            homeZ = 8.8f,
            homeYawDegrees = 90f,
            walkSpeedMps = 1.06f,
            strideSwingScale = 0.42f, // Gentle step keeps feet neatly inside the draped saree skirt
            waypoints = listOf(
                NpcWaypoint(0.0f, 9.6f, lookYawDegrees = 90f),
                NpcWaypoint(4.4f, 8.8f, lookYawDegrees = 90f),
                NpcWaypoint(0.8f, 3.6f, lookYawDegrees = 180f),
                NpcWaypoint(0.4f, -6.5f, lookYawDegrees = 90f),
                NpcWaypoint(7.4f, -8.5f, lookYawDegrees = 12f),
                NpcWaypoint(0.4f, -6.5f, lookYawDegrees = 0f),
            ),
        ),
        // --- 12 new autonomous random-roaming villagers across verified safe village lanes ---
        NpcDefinition(
            id = NpcIds.JASHIM_FISHERMAN,
            role = NpcRole.FISHERMAN,
            modelPath = "models/characters/npc_farmer.glb",
            isStationary = false,
            homeX = 6.2f,
            homeZ = -10.5f,
            walkSpeedMps = 1.12f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
        NpcDefinition(
            id = NpcIds.FATEMA_WEAVER,
            role = NpcRole.WEAVER,
            modelPath = "models/characters/npc_villager_woman.glb",
            isStationary = false,
            homeX = -4.2f,
            homeZ = -16.0f,
            walkSpeedMps = 0.98f,
            strideSwingScale = 0.42f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
        NpcDefinition(
            id = NpcIds.KADER_HAWKER,
            role = NpcRole.HAWKER,
            modelPath = "models/characters/npc_shopkeeper.glb",
            isStationary = false,
            homeX = 11.4f,
            homeZ = -24.6f,
            walkSpeedMps = 1.24f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
        NpcDefinition(
            id = NpcIds.RABEYA_GRANDMA,
            role = NpcRole.ELDER,
            modelPath = "models/characters/npc_villager_woman.glb",
            isStationary = false,
            homeX = 2.4f,
            homeZ = 10.6f,
            walkSpeedMps = 0.80f,
            strideSwingScale = 0.36f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
        NpcDefinition(
            id = NpcIds.SALMA_HOMEMAKER,
            role = NpcRole.NEIGHBOR,
            modelPath = "models/characters/npc_villager_woman.glb",
            isStationary = false,
            homeX = -3.4f,
            homeZ = 12.2f,
            walkSpeedMps = 0.96f,
            strideSwingScale = 0.42f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
        NpcDefinition(
            id = NpcIds.RAFI_STUDENT,
            role = NpcRole.STUDENT,
            modelPath = "models/characters/npc_tea_keeper.glb",
            isStationary = false,
            homeX = 0.6f,
            homeZ = -12.0f,
            walkSpeedMps = 1.38f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
        NpcDefinition(
            id = NpcIds.HARUN_BAMBOO,
            role = NpcRole.ARTISAN,
            modelPath = "models/characters/npc_villager_elder.glb",
            isStationary = false,
            homeX = -9.4f,
            homeZ = -24.6f,
            walkSpeedMps = 0.94f,
            strideSwingScale = 0.84f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
        NpcDefinition(
            id = NpcIds.NOOR_BOATMAN,
            role = NpcRole.BOATMAN,
            modelPath = "models/characters/npc_farmer.glb",
            isStationary = false,
            homeX = 1.8f,
            homeZ = -20.5f,
            walkSpeedMps = 1.14f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
        NpcDefinition(
            id = NpcIds.BOSHIR_MILKMAN,
            role = NpcRole.MILKMAN,
            modelPath = "models/characters/npc_shopkeeper.glb",
            isStationary = false,
            homeX = -5.6f,
            homeZ = 4.0f,
            walkSpeedMps = 1.18f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
        NpcDefinition(
            id = NpcIds.TANIA_FLORIST,
            role = NpcRole.FLORIST,
            modelPath = "models/characters/npc_villager_woman.glb",
            isStationary = false,
            homeX = 4.2f,
            homeZ = -24.6f,
            walkSpeedMps = 1.04f,
            strideSwingScale = 0.42f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
        NpcDefinition(
            id = NpcIds.KALU_BLACKSMITH,
            role = NpcRole.BLACKSMITH,
            modelPath = "models/characters/npc_villager_elder.glb",
            isStationary = false,
            homeX = 15.6f,
            homeZ = -24.6f,
            walkSpeedMps = 0.92f,
            strideSwingScale = 0.86f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
        NpcDefinition(
            id = NpcIds.MONIR_HERDER,
            role = NpcRole.HERDER,
            modelPath = "models/characters/npc_tea_keeper.glb",
            isStationary = false,
            homeX = -1.6f,
            homeZ = 6.2f,
            walkSpeedMps = 1.22f,
            waypoints = VILLAGE_ROAM_WAYPOINTS,
            isRandomRoamer = true,
        ),
    )

    private val byIdMap: Map<String, NpcDefinition> = allNpcs.associateBy { it.id }
    private val byLinkedZoneMap: Map<String, NpcDefinition> =
        allNpcs.mapNotNull { npc -> npc.linkedInteractableId?.let { it to npc } }.toMap()

    fun byId(npcId: String): NpcDefinition? = byIdMap[npcId]

    fun byLinkedInteractableId(zoneId: String?): NpcDefinition? =
        if (zoneId == null) null else byLinkedZoneMap[zoneId]

    fun indexOf(npcId: String): Int = allNpcs.indexOfFirst { it.id == npcId }
}

/**
 * Resolves offline bilingual string resources for villager greetings (time-of-day + weather),
 * rotating rural micro-stories, and live progress-aware practical tips.
 */
object NpcDialogueCatalog {
    @StringRes
    fun nameRes(npcId: String): Int = when (npcId) {
        NpcIds.KARIM_TEA -> R.string.npc_karim_name
        NpcIds.RAHIM_BAZAR -> R.string.npc_rahim_name
        NpcIds.MALEK_FARMER -> R.string.npc_malek_name
        NpcIds.SHAMSUL_ELDER -> R.string.npc_shamsul_name
        NpcIds.AMINA_NEIGHBOR -> R.string.npc_amina_name
        NpcIds.JASHIM_FISHERMAN -> R.string.npc_jashim_name
        NpcIds.FATEMA_WEAVER -> R.string.npc_fatema_name
        NpcIds.KADER_HAWKER -> R.string.npc_kader_name
        NpcIds.RABEYA_GRANDMA -> R.string.npc_rabeya_name
        NpcIds.SALMA_HOMEMAKER -> R.string.npc_salma_name
        NpcIds.RAFI_STUDENT -> R.string.npc_rafi_name
        NpcIds.HARUN_BAMBOO -> R.string.npc_harun_name
        NpcIds.NOOR_BOATMAN -> R.string.npc_noor_name
        NpcIds.BOSHIR_MILKMAN -> R.string.npc_boshir_name
        NpcIds.TANIA_FLORIST -> R.string.npc_tania_name
        NpcIds.KALU_BLACKSMITH -> R.string.npc_kalu_name
        NpcIds.MONIR_HERDER -> R.string.npc_monir_name
        else -> R.string.npc_malek_name
    }

    @StringRes
    fun roleRes(role: NpcRole): Int = when (role) {
        NpcRole.TEA_KEEPER -> R.string.npc_role_tea_keeper
        NpcRole.SHOPKEEPER -> R.string.npc_role_shopkeeper
        NpcRole.FARMER -> R.string.npc_role_farmer
        NpcRole.ELDER -> R.string.npc_role_elder
        NpcRole.NEIGHBOR -> R.string.npc_role_neighbor
        NpcRole.FISHERMAN -> R.string.npc_role_fisherman
        NpcRole.WEAVER -> R.string.npc_role_weaver
        NpcRole.HAWKER -> R.string.npc_role_hawker
        NpcRole.STUDENT -> R.string.npc_role_student
        NpcRole.ARTISAN -> R.string.npc_role_artisan
        NpcRole.BOATMAN -> R.string.npc_role_boatman
        NpcRole.MILKMAN -> R.string.npc_role_milkman
        NpcRole.FLORIST -> R.string.npc_role_florist
        NpcRole.BLACKSMITH -> R.string.npc_role_blacksmith
        NpcRole.HERDER -> R.string.npc_role_herder
    }

    @StringRes
    fun resolveGreetingRes(npcId: String, dayPeriod: DayPeriod, weather: WeatherType): Int {
        if (weather == WeatherType.RAINY) {
            return when (npcId) {
                NpcIds.KARIM_TEA -> R.string.npc_karim_greet_rain
                NpcIds.RAHIM_BAZAR -> R.string.npc_rahim_greet_rain
                NpcIds.MALEK_FARMER -> R.string.npc_malek_greet_rain
                NpcIds.SHAMSUL_ELDER -> R.string.npc_shamsul_greet_rain
                NpcIds.AMINA_NEIGHBOR -> R.string.npc_amina_greet_rain
                else -> R.string.npc_malek_greet_rain
            }
        }
        return when (npcId) {
            NpcIds.KARIM_TEA -> when (dayPeriod) {
                DayPeriod.MORNING -> R.string.npc_karim_greet_morning
                DayPeriod.NOON -> R.string.npc_karim_greet_noon
                DayPeriod.AFTERNOON -> R.string.npc_karim_greet_afternoon
                DayPeriod.EVENING -> R.string.npc_karim_greet_evening
                DayPeriod.NIGHT -> R.string.npc_karim_greet_night
            }
            NpcIds.RAHIM_BAZAR -> when (dayPeriod) {
                DayPeriod.MORNING -> R.string.npc_rahim_greet_morning
                DayPeriod.NOON -> R.string.npc_rahim_greet_noon
                DayPeriod.AFTERNOON -> R.string.npc_rahim_greet_afternoon
                DayPeriod.EVENING -> R.string.npc_rahim_greet_evening
                DayPeriod.NIGHT -> R.string.npc_rahim_greet_night
            }
            NpcIds.MALEK_FARMER -> when (dayPeriod) {
                DayPeriod.MORNING -> R.string.npc_malek_greet_morning
                DayPeriod.NOON -> R.string.npc_malek_greet_noon
                DayPeriod.AFTERNOON -> R.string.npc_malek_greet_afternoon
                DayPeriod.EVENING -> R.string.npc_malek_greet_evening
                DayPeriod.NIGHT -> R.string.npc_malek_greet_night
            }
            NpcIds.SHAMSUL_ELDER -> when (dayPeriod) {
                DayPeriod.MORNING -> R.string.npc_shamsul_greet_morning
                DayPeriod.NOON -> R.string.npc_shamsul_greet_noon
                DayPeriod.AFTERNOON -> R.string.npc_shamsul_greet_afternoon
                DayPeriod.EVENING -> R.string.npc_shamsul_greet_evening
                DayPeriod.NIGHT -> R.string.npc_shamsul_greet_night
            }
            NpcIds.AMINA_NEIGHBOR -> when (dayPeriod) {
                DayPeriod.MORNING -> R.string.npc_amina_greet_morning
                DayPeriod.NOON -> R.string.npc_amina_greet_noon
                DayPeriod.AFTERNOON -> R.string.npc_amina_greet_afternoon
                DayPeriod.EVENING -> R.string.npc_amina_greet_evening
                DayPeriod.NIGHT -> R.string.npc_amina_greet_night
            }
            else -> R.string.npc_malek_greet_morning
        }
    }

    fun storiesFor(npcId: String): List<Int> = when (npcId) {
        NpcIds.KARIM_TEA -> listOf(
            R.string.npc_karim_story_1,
            R.string.npc_karim_story_2,
            R.string.npc_karim_story_3,
        )
        NpcIds.RAHIM_BAZAR -> listOf(
            R.string.npc_rahim_story_1,
            R.string.npc_rahim_story_2,
            R.string.npc_rahim_story_3,
        )
        NpcIds.MALEK_FARMER -> listOf(
            R.string.npc_malek_story_1,
            R.string.npc_malek_story_2,
            R.string.npc_malek_story_3,
        )
        NpcIds.SHAMSUL_ELDER -> listOf(
            R.string.npc_shamsul_story_1,
            R.string.npc_shamsul_story_2,
            R.string.npc_shamsul_story_3,
        )
        NpcIds.AMINA_NEIGHBOR -> listOf(
            R.string.npc_amina_story_1,
            R.string.npc_amina_story_2,
            R.string.npc_amina_story_3,
        )
        else -> listOf(R.string.npc_malek_story_1)
    }

    @StringRes
    fun resolveStoryRes(npcId: String, index: Int): Int {
        val list = storiesFor(npcId)
        val safe = ((index % list.size) + list.size) % list.size
        return list[safe]
    }

    /**
     * Prioritizes practical tips matching the player's live world state, followed by the
     * villager's evergreen signature tips, so cycling always surfaces helpful guidance.
     */
    fun tipsFor(npcId: String, context: NpcDialogueContext): List<Int> = buildList {
        if (context.claimableMissionCount > 0) add(R.string.npc_tip_ctx_claim_mission)
        if (context.energyCondition <= 35) add(R.string.npc_tip_ctx_low_energy)
        if (context.readyPlotCount > 0) add(R.string.npc_tip_ctx_harvest_ready)
        if (context.pondFishReady) add(R.string.npc_tip_ctx_fish_ready)
        if (context.readyAnimalCount > 0) add(R.string.npc_tip_ctx_produce_ready)
        if (context.dryPlotCount > 0) add(R.string.npc_tip_ctx_water_plots)
        if (context.hungryAnimalCount > 0) add(R.string.npc_tip_ctx_feed_animals)
        if (context.emptyPlotCount >= 6) add(R.string.npc_tip_ctx_plant_plots)
        if (!context.hasPondFish) add(R.string.npc_tip_ctx_stock_pond)
        if (!context.chickenShelterBuilt) add(R.string.npc_tip_ctx_build_coop)
        if (context.chickenShelterBuilt && !context.cowShedBuilt) add(R.string.npc_tip_ctx_build_cowshed)
        if (context.chickenShelterBuilt && context.cowShedBuilt && context.mainHouseLevel < 3) {
            add(R.string.npc_tip_ctx_upgrade_house)
        }

        val evergreen = when (npcId) {
            NpcIds.KARIM_TEA -> listOf(R.string.npc_karim_tip_1, R.string.npc_karim_tip_2)
            NpcIds.RAHIM_BAZAR -> listOf(R.string.npc_rahim_tip_1, R.string.npc_rahim_tip_2)
            NpcIds.MALEK_FARMER -> listOf(R.string.npc_malek_tip_1, R.string.npc_malek_tip_2)
            NpcIds.SHAMSUL_ELDER -> listOf(R.string.npc_shamsul_tip_1, R.string.npc_shamsul_tip_2)
            NpcIds.AMINA_NEIGHBOR -> listOf(R.string.npc_amina_tip_1, R.string.npc_amina_tip_2)
            else -> listOf(R.string.npc_malek_tip_1)
        }
        // Lead with a villager-flavored evergreen if everything is already thriving, else blend after top context tip
        if (isEmpty()) {
            addAll(evergreen)
        } else {
            val insertAt = minOf(2, size)
            addAll(insertAt, evergreen)
        }
    }

    @StringRes
    fun resolveTipRes(npcId: String, context: NpcDialogueContext, index: Int): Int {
        val list = tipsFor(npcId, context)
        val safe = ((index % list.size) + list.size) % list.size
        return list[safe]
    }
}
