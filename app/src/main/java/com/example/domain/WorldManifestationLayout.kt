package com.example.domain

/**
 * Pure placement & budget layout for live 3D manifestations of:
 * - Smart Sprinkler Irrigation nozzle rigs
 * - Solar Power Grid panel arrays
 * - Placed Homestead Courtyard & Interior Decor props
 *
 * Uses emissive procedural geometry ONLY — adds 0 extra Filament dynamic lights
 * so the strict <= 20 light budget is never exceeded.
 */
data class WorldPropSlot(
    val id: String,
    val x: Float,
    val z: Float,
    val minTier: Int = 1,
    val furnitureId: String? = null,
)

object WorldManifestationLayout {
    const val EXTRA_DYNAMIC_LIGHTS_ADDED = 0
    const val MAX_SPRINKLER_BURST_PARTICLES = 16

    // Placed along real farmland edges so walking lanes & crop sub-cells stay unobstructed
    val sprinklerSlots: List<WorldPropSlot> = listOf(
        WorldPropSlot("spr_1", -24f, 6f, minTier = 1),
        WorldPropSlot("spr_2", -12f, 6f, minTier = 1),
        WorldPropSlot("spr_3", -24f, 18f, minTier = 2),
        WorldPropSlot("spr_4", -12f, 18f, minTier = 2),
        WorldPropSlot("spr_5", -18f, 12f, minTier = 3),
        WorldPropSlot("spr_6", -6f, 12f, minTier = 3),
    )

    // Placed neatly along the sunlit Home yard rim
    val solarSlots: List<WorldPropSlot> = listOf(
        WorldPropSlot("sol_1", 10f, -12f, minTier = 1),
        WorldPropSlot("sol_2", 13f, -12f, minTier = 1),
        WorldPropSlot("sol_3", 10f, -15f, minTier = 2),
        WorldPropSlot("sol_4", 13f, -15f, minTier = 2),
        WorldPropSlot("sol_5", 16f, -12f, minTier = 3),
        WorldPropSlot("sol_6", 16f, -15f, minTier = 3),
    )

    // Tangible homestead decor markers synced directly from Room `furniture_items`
    val decorSlots: List<WorldPropSlot> = listOf(
        WorldPropSlot("dec_pot", 4.2f, -3.5f, furnitureId = "furn_flower_pot"),
        WorldPropSlot("dec_gazebo", -5.2f, -4.2f, furnitureId = "furn_gazebo_bench"),
        WorldPropSlot("dec_bed_glow", 1.8f, -6.2f, furnitureId = "furn_wooden_bed"),
        WorldPropSlot("dec_sofa", -1.8f, -6.2f, furnitureId = "furn_sofa_set"),
        WorldPropSlot("dec_chandelier", 0f, -6.5f, furnitureId = "furn_chandelier"),
    )

    fun activeSprinklers(tier: Int): List<WorldPropSlot> {
        val safe = tier.coerceIn(0, 3)
        return if (safe <= 0) emptyList() else sprinklerSlots.filter { it.minTier <= safe }
    }

    fun activeSolarPanels(tier: Int): List<WorldPropSlot> {
        val safe = tier.coerceIn(0, 3)
        return if (safe <= 0) emptyList() else solarSlots.filter { it.minTier <= safe }
    }

    fun activeDecor(placedFurnitureIds: Set<String>): List<WorldPropSlot> =
        decorSlots.filter { it.furnitureId != null && it.furnitureId in placedFurnitureIds }
}
