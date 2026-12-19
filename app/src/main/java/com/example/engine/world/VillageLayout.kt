package com.example.engine.world

import com.example.data.db.BuildingEntity
import com.example.data.db.ConstructionStatus
import com.example.domain.BuildingIds
import com.example.domain.InteractableType
import com.example.domain.InteractableZone

data class ModelPlacement(
    val x: Float,
    val z: Float,
    val yOffset: Float = 0f,
    val yawDegrees: Float = 0f,
    val scale: Float = 1f,
)

data class AabbCollider(
    val minX: Float,
    val minY: Float,
    val minZ: Float,
    val maxX: Float,
    val maxY: Float,
    val maxZ: Float,
    val blocksCamera: Boolean = true,
) {
    companion object {
        fun centered(
            cx: Float,
            cz: Float,
            widthX: Float,
            depthZ: Float,
            heightY: Float,
            baseY: Float = -0.2f,
            blocksCamera: Boolean = true,
        ): AabbCollider = AabbCollider(
            minX = cx - widthX * 0.5f,
            minY = baseY,
            minZ = cz - depthZ * 0.5f,
            maxX = cx + widthX * 0.5f,
            maxY = baseY + heightY,
            maxZ = cz + depthZ * 0.5f,
            blocksCamera = blocksCamera,
        )
    }
}

/**
 * Curated compact (~90m x 90m) rural Bangladeshi starter village layout.
 * All coordinates are grounded dynamically against [VillageTerrainMath.terrainHeight].
 */
object VillageLayout {
    const val MAIN_HOUSE_X = -3.5f
    const val MAIN_HOUSE_Z = 27.6f

    const val CHICKEN_SITE_X = 10.5f
    const val CHICKEN_SITE_Z = 22.0f
    const val CHICKEN_SITE_YAW = 0f

    const val COW_SITE_X = 16.5f
    const val COW_SITE_Z = 24.5f
    const val COW_SITE_YAW = 90f

    // Centered over VehicleStateEntity.DEFAULT_BIKE_X/Z (1.2, 20.0), open on -Z/+X/-X sides
    const val BIKE_SHED_X = 1.2f
    const val BIKE_SHED_Z = 20.0f
    const val BIKE_SHED_YAW = 0f

    const val FUEL_PUMP_X = 50.0f
    const val FUEL_PUMP_Z = -56.0f
    const val MELA_PLAZA_X = -51.5f
    const val MELA_PLAZA_Z = -53.5f
    const val RIVER_VIEWPOINT_X = -52.5f
    const val RIVER_VIEWPOINT_Z = -7.2f

    // 8 playable farmland plot beds (2 columns x 4 rows) west of the muddy lane
    val cropPlotPositions: List<Pair<Float, Float>> = listOf(
        -11.5f to 7.2f,
        -16.3f to 7.2f,
        -11.5f to 3.8f,
        -16.3f to 3.8f,
        -11.5f to -0.4f,
        -16.3f to -0.4f,
        -11.5f to -3.8f,
        -16.3f to -3.8f,
    )

    val paddyFieldPlacements: List<ModelPlacement> = listOf(
        ModelPlacement(-29.5f, 1.5f, yawDegrees = 0f),
        ModelPlacement(-29.5f, 11.2f, yawDegrees = 0f),
        ModelPlacement(-29.5f, -8.2f, yawDegrees = 0f),
        ModelPlacement(35.0f, 2.0f, yawDegrees = 90f),
        ModelPlacement(35.0f, -8.8f, yawDegrees = 90f),
    )

    val buildSitePlacements: List<ModelPlacement> = listOf(
        ModelPlacement(CHICKEN_SITE_X, CHICKEN_SITE_Z, yawDegrees = CHICKEN_SITE_YAW),
        ModelPlacement(COW_SITE_X, COW_SITE_Z, yawDegrees = COW_SITE_YAW),
    )

    val signpostPlacements: List<ModelPlacement> = listOf(
        ModelPlacement(-8.2f, 5.2f, yawDegrees = 90f),
        ModelPlacement(6.2f, 6.8f, yawDegrees = -90f),
        ModelPlacement(12.2f, -27.2f, yawDegrees = 0f),
        ModelPlacement(8.2f, 20.6f, yawDegrees = 180f),
    )

    val fencePlacements: List<ModelPlacement> = listOf(
        // Courtyard west edge
        ModelPlacement(-11.8f, 13.0f, yawDegrees = 90f),
        ModelPlacement(-11.8f, 16.0f, yawDegrees = 90f),
        ModelPlacement(-11.8f, 19.0f, yawDegrees = 90f),
        // Courtyard front flanking lane opening
        ModelPlacement(-9.8f, 11.4f, yawDegrees = 0f),
        ModelPlacement(-6.8f, 11.4f, yawDegrees = 0f),
        ModelPlacement(-3.8f, 11.4f, yawDegrees = 0f),
        ModelPlacement(3.2f, 11.4f, yawDegrees = 0f),
        // Courtyard east edge
        ModelPlacement(4.7f, 13.0f, yawDegrees = 90f),
        ModelPlacement(4.7f, 16.0f, yawDegrees = 90f),
        ModelPlacement(4.7f, 22.8f, yawDegrees = 90f),
    )

    val coconutTrees: List<ModelPlacement> = listOf(
        ModelPlacement(-9.2f, 29.8f, yawDegrees = 25f, scale = 1.05f),
        ModelPlacement(2.8f, 29.5f, yawDegrees = 140f, scale = 0.96f),
        ModelPlacement(8.6f, 16.2f, yawDegrees = 60f, scale = 1.12f),
        ModelPlacement(24.5f, 18.8f, yawDegrees = 210f, scale = 1.02f),
        ModelPlacement(28.5f, 13.5f, yawDegrees = 310f, scale = 0.94f),
        ModelPlacement(14.0f, -1.5f, yawDegrees = 85f, scale = 1.08f),
        ModelPlacement(25.2f, -1.2f, yawDegrees = 175f, scale = 0.98f),
        ModelPlacement(-21.5f, 14.5f, yawDegrees = 15f, scale = 1.06f),
        ModelPlacement(-6.5f, -10.5f, yawDegrees = 120f, scale = 0.92f),
        ModelPlacement(19.5f, -20.5f, yawDegrees = 250f, scale = 1.10f),
        ModelPlacement(-26.0f, -29.5f, yawDegrees = 40f, scale = 1.04f),
        ModelPlacement(31.5f, -28.0f, yawDegrees = 190f, scale = 1.00f),
    )

    val betelNutTrees: List<ModelPlacement> = listOf(
        ModelPlacement(-13.5f, 27.0f, yawDegrees = 10f, scale = 0.95f),
        ModelPlacement(-14.6f, 28.4f, yawDegrees = 90f, scale = 1.05f),
        ModelPlacement(-12.6f, 29.5f, yawDegrees = 180f, scale = 0.90f),
        ModelPlacement(5.2f, 28.2f, yawDegrees = 45f, scale = 1.02f),
        ModelPlacement(6.4f, 29.4f, yawDegrees = 135f, scale = 0.96f),
        ModelPlacement(26.8f, 3.2f, yawDegrees = 70f, scale = 1.08f),
        ModelPlacement(28.0f, 5.1f, yawDegrees = 160f, scale = 0.94f),
        ModelPlacement(-7.8f, -31.5f, yawDegrees = 30f, scale = 1.04f),
        ModelPlacement(-6.4f, -32.8f, yawDegrees = 110f, scale = 0.98f),
    )

    val bananaTrees: List<ModelPlacement> = listOf(
        ModelPlacement(6.2f, 24.8f, yawDegrees = 20f, scale = 1.05f),
        ModelPlacement(7.4f, 26.2f, yawDegrees = 150f, scale = 0.88f),
        ModelPlacement(-14.2f, 21.8f, yawDegrees = 75f, scale = 0.96f),
        ModelPlacement(-15.6f, 23.0f, yawDegrees = 240f, scale = 0.85f),
        ModelPlacement(11.8f, 1.4f, yawDegrees = 40f, scale = 1.00f),
        ModelPlacement(26.2f, 16.4f, yawDegrees = 200f, scale = 0.94f),
        ModelPlacement(-8.5f, -6.8f, yawDegrees = 115f, scale = 0.92f),
        ModelPlacement(18.8f, -11.4f, yawDegrees = 290f, scale = 1.02f),
        ModelPlacement(4.8f, -30.5f, yawDegrees = 55f, scale = 0.90f),
    )

    val shadeTrees: List<ModelPlacement> = listOf(
        // Inner iconic mango/jackfruit/banyan trees
        ModelPlacement(-16.5f, 16.5f, yawDegrees = 20f, scale = 1.05f),
        ModelPlacement(5.4f, -5.5f, yawDegrees = 130f, scale = 1.15f),
        ModelPlacement(22.5f, -5.8f, yawDegrees = 220f, scale = 0.95f),
        ModelPlacement(-1.5f, 34.5f, yawDegrees = 65f, scale = 1.18f),
        ModelPlacement(23.0f, 30.5f, yawDegrees = 300f, scale = 1.08f),
        ModelPlacement(11.8f, -36.5f, yawDegrees = 85f, scale = 1.22f),
        ModelPlacement(-27.0f, -36.0f, yawDegrees = 170f, scale = 1.15f),
        // Perimeter horizon framing trees
        ModelPlacement(-39.5f, -20.0f, yawDegrees = 45f, scale = 1.25f),
        ModelPlacement(-41.0f, 24.0f, yawDegrees = 120f, scale = 1.30f),
        ModelPlacement(-34.0f, 37.5f, yawDegrees = 210f, scale = 1.28f),
        ModelPlacement(-16.0f, 41.0f, yawDegrees = 30f, scale = 1.35f),
        ModelPlacement(10.0f, 40.5f, yawDegrees = 95f, scale = 1.25f),
        ModelPlacement(36.0f, 34.0f, yawDegrees = 180f, scale = 1.30f),
        ModelPlacement(42.0f, 18.0f, yawDegrees = 260f, scale = 1.28f),
        ModelPlacement(42.5f, -21.0f, yawDegrees = 15f, scale = 1.32f),
        ModelPlacement(35.0f, -39.0f, yawDegrees = 140f, scale = 1.28f),
        ModelPlacement(2.0f, -45.0f, yawDegrees = 230f, scale = 1.35f),
        ModelPlacement(-14.0f, -44.0f, yawDegrees = 310f, scale = 1.30f),
    )

    val bambooGroves: List<ModelPlacement> = listOf(
        ModelPlacement(31.0f, 21.5f, yawDegrees = 15f, scale = 1.05f),
        ModelPlacement(33.5f, 24.0f, yawDegrees = 140f, scale = 0.95f),
        ModelPlacement(-24.5f, 33.5f, yawDegrees = 60f, scale = 1.10f),
        ModelPlacement(-22.0f, 35.5f, yawDegrees = 200f, scale = 0.98f),
        ModelPlacement(29.0f, -15.5f, yawDegrees = 95f, scale = 1.08f),
        ModelPlacement(-35.5f, -28.0f, yawDegrees = 250f, scale = 1.12f),
        ModelPlacement(37.5f, -32.0f, yawDegrees = 30f, scale = 1.04f),
        ModelPlacement(-8.0f, 39.5f, yawDegrees = 175f, scale = 1.15f),
    )

    // Outer perimeter horizon framing beyond the ±68m ring road (all outside [-74, +74] and clear of canal)
    val outerShadeTrees: List<ModelPlacement> = listOf(
        ModelPlacement(-84.0f, -82.0f, yawDegrees = 20f, scale = 1.38f),
        ModelPlacement(-54.0f, -86.0f, yawDegrees = 105f, scale = 1.42f),
        ModelPlacement(-22.0f, -88.0f, yawDegrees = 190f, scale = 1.36f),
        ModelPlacement(12.0f, -87.0f, yawDegrees = 45f, scale = 1.45f),
        ModelPlacement(44.0f, -85.0f, yawDegrees = 260f, scale = 1.40f),
        ModelPlacement(78.0f, -82.0f, yawDegrees = 140f, scale = 1.38f),
        ModelPlacement(86.0f, -52.0f, yawDegrees = 310f, scale = 1.44f),
        ModelPlacement(88.0f, -31.0f, yawDegrees = 75f, scale = 1.35f),
        ModelPlacement(86.0f, 4.0f, yawDegrees = 165f, scale = 1.42f),
        ModelPlacement(87.0f, 38.0f, yawDegrees = 230f, scale = 1.38f),
        ModelPlacement(82.0f, 76.0f, yawDegrees = 15f, scale = 1.46f),
        ModelPlacement(48.0f, 86.0f, yawDegrees = 120f, scale = 1.40f),
        ModelPlacement(14.0f, 88.0f, yawDegrees = 205f, scale = 1.44f),
        ModelPlacement(-20.0f, 87.0f, yawDegrees = 290f, scale = 1.36f),
        ModelPlacement(-56.0f, 85.0f, yawDegrees = 60f, scale = 1.42f),
        ModelPlacement(-84.0f, 78.0f, yawDegrees = 150f, scale = 1.40f),
        ModelPlacement(-87.0f, 42.0f, yawDegrees = 240f, scale = 1.38f),
        ModelPlacement(-86.0f, 6.0f, yawDegrees = 325f, scale = 1.42f),
        ModelPlacement(-88.0f, -32.0f, yawDegrees = 85f, scale = 1.36f),
        ModelPlacement(-86.0f, -60.0f, yawDegrees = 175f, scale = 1.40f),
    )

    val outerCoconutTrees: List<ModelPlacement> = listOf(
        ModelPlacement(-70.0f, -82.0f, yawDegrees = 35f, scale = 1.18f),
        ModelPlacement(-36.0f, -83.0f, yawDegrees = 145f, scale = 1.12f),
        ModelPlacement(28.0f, -83.0f, yawDegrees = 250f, scale = 1.20f),
        ModelPlacement(64.0f, -82.0f, yawDegrees = 80f, scale = 1.15f),
        ModelPlacement(82.0f, -66.0f, yawDegrees = 195f, scale = 1.16f),
        ModelPlacement(83.0f, 20.0f, yawDegrees = 305f, scale = 1.22f),
        ModelPlacement(82.0f, 58.0f, yawDegrees = 50f, scale = 1.14f),
        ModelPlacement(32.0f, 83.0f, yawDegrees = 160f, scale = 1.18f),
        ModelPlacement(-4.0f, 84.0f, yawDegrees = 270f, scale = 1.12f),
        ModelPlacement(-40.0f, 82.0f, yawDegrees = 100f, scale = 1.20f),
        ModelPlacement(-82.0f, 60.0f, yawDegrees = 215f, scale = 1.16f),
        ModelPlacement(-83.0f, 24.0f, yawDegrees = 15f, scale = 1.18f),
        ModelPlacement(-82.0f, -46.0f, yawDegrees = 130f, scale = 1.15f),
    )

    val outerBambooGroves: List<ModelPlacement> = listOf(
        ModelPlacement(-6.0f, -83.0f, yawDegrees = 25f, scale = 1.24f),
        ModelPlacement(84.0f, -39.0f, yawDegrees = 115f, scale = 1.20f),
        ModelPlacement(84.0f, -2.0f, yawDegrees = 205f, scale = 1.22f),
        ModelPlacement(66.0f, 82.0f, yawDegrees = 295f, scale = 1.26f),
        ModelPlacement(-72.0f, 82.0f, yawDegrees = 70f, scale = 1.20f),
        ModelPlacement(-84.0f, -1.0f, yawDegrees = 165f, scale = 1.24f),
        ModelPlacement(-84.0f, -39.0f, yawDegrees = 255f, scale = 1.22f),
    )

    val bushes: List<ModelPlacement> = listOf(
        ModelPlacement(5.4f, 10.6f, yawDegrees = 10f, scale = 0.95f),
        ModelPlacement(-5.5f, 10.6f, yawDegrees = 80f, scale = 0.85f),
        ModelPlacement(-13.2f, 12.2f, yawDegrees = 140f, scale = 1.10f),
        ModelPlacement(9.2f, 14.2f, yawDegrees = 210f, scale = 0.90f),
        ModelPlacement(20.5f, 19.5f, yawDegrees = 30f, scale = 1.15f),
        ModelPlacement(13.5f, 0.2f, yawDegrees = 115f, scale = 1.00f),
        ModelPlacement(27.5f, 9.2f, yawDegrees = 260f, scale = 1.05f),
        ModelPlacement(3.2f, -11.5f, yawDegrees = 45f, scale = 0.88f),
        ModelPlacement(-3.4f, -11.8f, yawDegrees = 190f, scale = 0.92f),
        ModelPlacement(-3.2f, -22.2f, yawDegrees = 70f, scale = 0.86f),
        ModelPlacement(3.4f, -22.2f, yawDegrees = 155f, scale = 0.94f),
        ModelPlacement(11.8f, -28.8f, yawDegrees = 290f, scale = 0.85f),
        ModelPlacement(-10.2f, -29.8f, yawDegrees = 12f, scale = 1.02f),
        ModelPlacement(-20.2f, 6.2f, yawDegrees = 130f, scale = 0.96f),
    )

    val staticColliders: List<AabbCollider> = listOf(
        // Player's hero tin house (body + porch)
        AabbCollider.centered(MAIN_HOUSE_X, MAIN_HOUSE_Z + 0.1f, 8.6f, 6.0f, 4.8f),
        // Outdoor kitchen
        AabbCollider.centered(-10.8f, 24.5f, 3.8f, 2.9f, 2.7f),
        // Neighbor mud houses
        AabbCollider.centered(-20.2f, 26.5f, 6.6f, 4.8f, 4.2f),
        AabbCollider.centered(14.5f, 30.2f, 6.6f, 4.8f, 4.2f),
        // Neighbor brick house
        AabbCollider.centered(24.5f, -31.8f, 7.8f, 5.6f, 4.1f),
        // Tea stall & market stall
        AabbCollider.centered(8.2f, -30.2f, 4.5f, 3.0f, 2.8f),
        AabbCollider.centered(15.2f, -30.2f, 5.5f, 3.4f, 3.3f),
        // Mosque & primary school
        AabbCollider.centered(-0.5f, -34.8f, 10.4f, 8.8f, 9.0f),
        AabbCollider.centered(-17.8f, -32.2f, 14.0f, 6.0f, 4.8f),
        // Courtyard bamboo fences (do not pull camera aggressively)
        AabbCollider.centered(-11.8f, 16.0f, 0.35f, 9.0f, 1.3f, blocksCamera = false),
        AabbCollider.centered(-6.8f, 11.4f, 9.0f, 0.35f, 1.3f, blocksCamera = false),
        AabbCollider.centered(3.2f, 11.4f, 3.0f, 0.35f, 1.3f, blocksCamera = false),
        AabbCollider.centered(4.7f, 14.5f, 0.35f, 6.0f, 1.3f, blocksCamera = false),
        AabbCollider.centered(4.7f, 22.8f, 0.35f, 3.0f, 1.3f, blocksCamera = false),
        // Bridge handrails (keeps player safely on the bamboo deck)
        AabbCollider.centered(-1.12f, -16.5f, 0.24f, 7.6f, 1.5f, blocksCamera = false),
        AabbCollider.centered(1.12f, -16.5f, 0.24f, 7.6f, 1.5f, blocksCamera = false),
        // East & West culvert bridge concrete parapets
        AabbCollider.centered(VillageTerrainMath.EAST_CULVERT_X - 2.66f, VillageTerrainMath.EAST_CULVERT_Z, 0.36f, 10.6f, 1.6f, blocksCamera = false),
        AabbCollider.centered(VillageTerrainMath.EAST_CULVERT_X + 2.66f, VillageTerrainMath.EAST_CULVERT_Z, 0.36f, 10.6f, 1.6f, blocksCamera = false),
        AabbCollider.centered(VillageTerrainMath.WEST_CULVERT_X - 2.66f, VillageTerrainMath.WEST_CULVERT_Z, 0.36f, 10.6f, 1.6f, blocksCamera = false),
        AabbCollider.centered(VillageTerrainMath.WEST_CULVERT_X + 2.66f, VillageTerrainMath.WEST_CULVERT_Z, 0.36f, 10.6f, 1.6f, blocksCamera = false),
        // Mini fuel pump station (central dispenser island + NW price pylon; both ±Z lanes open)
        AabbCollider.centered(FUEL_PUMP_X, FUEL_PUMP_Z, 9.8f, 1.6f, 4.0f),
        AabbCollider.centered(FUEL_PUMP_X - 4.65f, FUEL_PUMP_Z - 3.55f, 1.0f, 0.6f, 3.0f),
        // Mela plaza (central dais + twin south gate pillars)
        AabbCollider.centered(MELA_PLAZA_X, MELA_PLAZA_Z, 4.0f, 4.0f, 0.5f, blocksCamera = false),
        AabbCollider.centered(MELA_PLAZA_X - 2.45f, MELA_PLAZA_Z + 7.5f, 1.0f, 1.0f, 4.3f),
        AabbCollider.centered(MELA_PLAZA_X + 2.45f, MELA_PLAZA_Z + 7.5f, 1.0f, 1.0f, 4.3f),
        // River viewpoint perimeter balustrades (leaving south & west entry steps open)
        AabbCollider.centered(RIVER_VIEWPOINT_X, RIVER_VIEWPOINT_Z - 2.25f, 7.4f, 0.35f, 1.3f, blocksCamera = false),
        AabbCollider.centered(RIVER_VIEWPOINT_X + 3.55f, RIVER_VIEWPOINT_Z, 0.35f, 4.5f, 1.3f, blocksCamera = false),
        AabbCollider.centered(RIVER_VIEWPOINT_X - 2.55f, RIVER_VIEWPOINT_Z + 2.25f, 2.3f, 0.35f, 1.3f, blocksCamera = false),
        AabbCollider.centered(RIVER_VIEWPOINT_X + 2.55f, RIVER_VIEWPOINT_Z + 2.25f, 2.3f, 0.35f, 1.3f, blocksCamera = false),
        AabbCollider.centered(RIVER_VIEWPOINT_X - 3.55f, RIVER_VIEWPOINT_Z - 1.65f, 0.35f, 1.2f, 1.3f, blocksCamera = false),
        AabbCollider.centered(RIVER_VIEWPOINT_X - 3.55f, RIVER_VIEWPOINT_Z + 1.65f, 0.35f, 1.2f, 1.3f, blocksCamera = false),
    ) + VillageDressingLayout.propColliders

    val chickenShelterCollider: AabbCollider =
        AabbCollider.centered(CHICKEN_SITE_X, CHICKEN_SITE_Z, 3.9f, 2.7f, 2.5f)

    // World-space footprint rotated 90 degrees to match COW_SITE_YAW
    val cowShedCollider: AabbCollider =
        AabbCollider.centered(COW_SITE_X, COW_SITE_Z, 2.9f, 4.0f, 3.0f)

    // Upper-story extension for L4 duplex (same XZ footprint as MAIN_HOUSE ground collider)
    val duplexUpperCollider: AabbCollider =
        AabbCollider.centered(MAIN_HOUSE_X, MAIN_HOUSE_Z + 0.1f, 8.6f, 6.0f, 3.2f, baseY = 4.6f)

    // Slender corner posts + low rear lattice rail around the open bike parking bay (leaves spawn & ride-out clear)
    val bikeShedColliders: List<AabbCollider> = listOf(
        AabbCollider.centered(BIKE_SHED_X - 1.35f, BIKE_SHED_Z - 1.50f, 0.34f, 0.34f, 2.5f, blocksCamera = false),
        AabbCollider.centered(BIKE_SHED_X + 1.35f, BIKE_SHED_Z - 1.50f, 0.34f, 0.34f, 2.5f, blocksCamera = false),
        AabbCollider.centered(BIKE_SHED_X - 1.35f, BIKE_SHED_Z + 1.50f, 0.34f, 0.34f, 2.2f, blocksCamera = false),
        AabbCollider.centered(BIKE_SHED_X + 1.35f, BIKE_SHED_Z + 1.50f, 0.34f, 0.34f, 2.2f, blocksCamera = false),
        AabbCollider.centered(BIKE_SHED_X, BIKE_SHED_Z + 1.52f, 2.72f, 0.28f, 2.1f, blocksCamera = false),
    )

    fun activeCollidersFor(buildings: List<BuildingEntity>): List<AabbCollider> {
        var hasChicken = false
        var hasCow = false
        var hasDuplex = false
        var hasBikeShed = false
        for (b in buildings) {
            if (b.constructionStatus != ConstructionStatus.BUILT || b.upgradeLevel < 1) continue
            when (b.buildingId) {
                BuildingIds.CHICKEN_SHELTER -> hasChicken = true
                BuildingIds.COW_SHED -> hasCow = true
                BuildingIds.MAIN_HOUSE -> if (b.upgradeLevel >= 4) hasDuplex = true
                BuildingIds.BIKE_SHED -> hasBikeShed = true
            }
        }
        if (!hasChicken && !hasCow && !hasDuplex && !hasBikeShed) return staticColliders
        return buildList(staticColliders.size + 8) {
            addAll(staticColliders)
            if (hasChicken) add(chickenShelterCollider)
            if (hasCow) add(cowShedCollider)
            if (hasDuplex) add(duplexUpperCollider)
            if (hasBikeShed) addAll(bikeShedColliders)
        }
    }

    val interactableZones: List<InteractableZone> = buildList {
        add(InteractableZone("home_door", InteractableType.HOME_DOOR, MAIN_HOUSE_X, MAIN_HOUSE_Z - 3.9f, radius = 3.2f))
        add(InteractableZone("outdoor_kitchen", InteractableType.KITCHEN, -10.0f, 21.8f, radius = 3.2f))
        cropPlotPositions.forEachIndexed { index, (x, z) ->
            add(
                InteractableZone(
                    id = "plot_${index + 1}",
                    type = InteractableType.CROP_PLOT,
                    x = x,
                    z = z,
                    radius = 2.95f,
                    plotId = index + 1,
                )
            )
        }
        add(InteractableZone("pond_ghat", InteractableType.POND_GHAT, 7.2f, 8.8f, radius = 3.5f))
        add(InteractableZone("chicken_site", InteractableType.CHICKEN_SITE, CHICKEN_SITE_X, CHICKEN_SITE_Z, radius = 3.6f))
        add(InteractableZone("cow_site", InteractableType.COW_SITE, COW_SITE_X, COW_SITE_Z, radius = 3.8f))
        add(InteractableZone("tea_stall", InteractableType.TEA_STALL, 8.2f, -27.2f, radius = 3.4f))
        add(InteractableZone("market_stall", InteractableType.MARKET_STALL, 15.2f, -27.2f, radius = 3.6f))
        add(InteractableZone("mosque", InteractableType.MOSQUE, -0.5f, -29.0f, radius = 4.0f))
        add(InteractableZone("school", InteractableType.SCHOOL, -17.8f, -27.8f, radius = 4.2f))
        add(InteractableZone("fuel_pump", InteractableType.FUEL_PUMP, FUEL_PUMP_X, FUEL_PUMP_Z, radius = 6.2f))
        VillageDressingLayout.tubeWells.forEachIndexed { index, well ->
            add(
                InteractableZone(
                    id = "tube_well_${index + 1}",
                    type = InteractableType.TUBE_WELL,
                    x = well.x,
                    z = well.z,
                    radius = 2.6f,
                )
            )
        }
        VillageDressingLayout.woodenBenches.forEachIndexed { index, bench ->
            add(
                InteractableZone(
                    id = "bench_${index + 1}",
                    type = InteractableType.BENCH,
                    x = bench.x,
                    z = bench.z,
                    radius = 2.3f,
                )
            )
        }
        add(
            InteractableZone(
                id = "mela_ground",
                type = InteractableType.MELA_GROUND,
                x = MELA_PLAZA_X,
                z = MELA_PLAZA_Z + 4.0f,
                radius = 6.5f,
            )
        )
    }
}
