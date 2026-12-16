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
}

enum class NpcRole {
    TEA_KEEPER,
    SHOPKEEPER,
    FARMER,
    ELDER,
    NEIGHBOR,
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
        else -> R.string.npc_malek_name
    }

    @StringRes
    fun roleRes(role: NpcRole): Int = when (role) {
        NpcRole.TEA_KEEPER -> R.string.npc_role_tea_keeper
        NpcRole.SHOPKEEPER -> R.string.npc_role_shopkeeper
        NpcRole.FARMER -> R.string.npc_role_farmer
        NpcRole.ELDER -> R.string.npc_role_elder
        NpcRole.NEIGHBOR -> R.string.npc_role_neighbor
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
