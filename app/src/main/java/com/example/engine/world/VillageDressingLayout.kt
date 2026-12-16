package com.example.engine.world

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class BoatPlacement(
    val x: Float,
    val z: Float,
    val waterY: Float,
    val yawDegrees: Float,
    val scale: Float = 1f,
    val phaseOffset: Float = 0f,
)

data class LanternPlacement(
    val x: Float,
    val z: Float,
    val yawDegrees: Float,
    /** Lower rank = higher priority for receiving a real Filament point light on MEDIUM/HIGH. */
    val pointLightPriority: Int,
)

data class WindowGlowPlacement(
    val buildingX: Float,
    val buildingZ: Float,
    val buildingYawDegrees: Float,
    val localX: Float,
    val localY: Float,
    val localZ: Float,
    val facingOffsetYaw: Float,
    val scale: Float,
)

/**
 * Curated Milestone 4 rural Bangladeshi village dressing, wooden dingi boats, 8 bamboo lantern
 * posts, and flush dusk-to-dawn window glow placements. Every coordinate is verified clear of
 * existing buildings, player spawn (-3.0, 17.5), crop plots, ghat steps, bridge, fish swim zone,
 * and NPC patrol paths.
 */
object VillageDressingLayout {
    // 2 gently bobbing wooden dingi boats (eastern pond & northern canal west of the bridge)
    val dingiBoats: List<BoatPlacement> = listOf(
        BoatPlacement(
            x = 24.8f,
            z = 12.6f,
            waterY = VillageTerrainMath.POND_WATER_Y,
            yawDegrees = -28f,
            scale = 1.0f,
            phaseOffset = 0.0f,
        ),
        BoatPlacement(
            x = -10.5f,
            z = VillageTerrainMath.canalCenterZ(-10.5f),
            waterY = VillageTerrainMath.CANAL_WATER_Y,
            yawDegrees = 78f,
            scale = 0.92f,
            phaseOffset = 2.15f,
        ),
    )

    // 8 bamboo hanging hariken lantern posts at key village landmarks
    val lanternPosts: List<LanternPlacement> = listOf(
        LanternPlacement(x = -0.1f, z = 23.6f, yawDegrees = 180f, pointLightPriority = 1),  // Hero courtyard veranda
        LanternPlacement(x = 6.0f, z = 10.6f, yawDegrees = 90f, pointLightPriority = 2),    // Pond ghat approach
        LanternPlacement(x = 5.4f, z = -27.9f, yawDegrees = 45f, pointLightPriority = 3),   // Tea stall front corner
        LanternPlacement(x = 18.6f, z = -27.8f, yawDegrees = -45f, pointLightPriority = 4), // Rural Bazar corner
        LanternPlacement(x = -1.8f, z = -20.8f, yawDegrees = 90f, pointLightPriority = 5),  // Bamboo bridge north end
        LanternPlacement(x = 2.2f, z = 10.2f, yawDegrees = -135f, pointLightPriority = 6),  // Courtyard front gate
        LanternPlacement(x = 1.7f, z = -12.6f, yawDegrees = -90f, pointLightPriority = 7),  // Bamboo bridge south end
        LanternPlacement(x = -6.2f, z = -29.8f, yawDegrees = 45f, pointLightPriority = 8),  // Mosque west corner
    )

    val haystacks: List<ModelPlacement> = listOf(
        ModelPlacement(x = -19.8f, z = 10.8f, yawDegrees = 15f, scale = 1.0f),
        ModelPlacement(x = -19.8f, z = -4.5f, yawDegrees = 110f, scale = 0.94f),
        ModelPlacement(x = 20.2f, z = 24.8f, yawDegrees = 225f, scale = 1.05f),
        ModelPlacement(x = -25.8f, z = 25.0f, yawDegrees = 50f, scale = 0.98f),
    )

    val clayPots: List<ModelPlacement> = listOf(
        ModelPlacement(x = -8.3f, z = 24.2f, yawDegrees = 20f),
        ModelPlacement(x = -6.8f, z = 24.1f, yawDegrees = -35f),
        ModelPlacement(x = 6.5f, z = 10.1f, yawDegrees = 110f),
        ModelPlacement(x = -17.8f, z = 23.4f, yawDegrees = 45f),
        ModelPlacement(x = 12.6f, z = 27.3f, yawDegrees = -20f),
        ModelPlacement(x = 10.6f, z = -29.2f, yawDegrees = 10f),
    )

    val tubeWells: List<ModelPlacement> = listOf(
        ModelPlacement(x = -8.8f, z = 19.6f, yawDegrees = 90f),
        ModelPlacement(x = -8.4f, z = -29.0f, yawDegrees = 0f),
    )

    val woodenBenches: List<ModelPlacement> = listOf(
        ModelPlacement(x = 3.4f, z = -4.4f, yawDegrees = -40f),
        ModelPlacement(x = -3.8f, z = -29.2f, yawDegrees = 0f),
        ModelPlacement(x = 2.9f, z = -29.2f, yawDegrees = 0f),
        ModelPlacement(x = -14.2f, z = -28.0f, yawDegrees = 0f),
    )

    val marketBaskets: List<ModelPlacement> = listOf(
        ModelPlacement(x = 12.8f, z = -28.0f, yawDegrees = 18f),
        ModelPlacement(x = 17.6f, z = -28.0f, yawDegrees = -24f),
        ModelPlacement(x = 18.4f, z = -30.5f, yawDegrees = 75f),
        ModelPlacement(x = 5.6f, z = -30.4f, yawDegrees = -80f),
        ModelPlacement(x = 1.5f, z = 24.0f, yawDegrees = 15f),
    )

    // Compact non-camera-blocking AABB colliders for solid new dressing props
    val propColliders: List<AabbCollider> = buildList {
        for (h in haystacks) {
            add(AabbCollider.centered(h.x, h.z, 1.75f * h.scale, 1.75f * h.scale, 2.2f, blocksCamera = false))
        }
        for (w in tubeWells) {
            add(AabbCollider.centered(w.x, w.z, 1.05f, 1.05f, 1.25f, blocksCamera = false))
        }
        for (b in woodenBenches) {
            add(AabbCollider.centered(b.x, b.z, 1.45f, 0.55f, 0.85f, blocksCamera = false))
        }
    }

    // Flush warm-amber glowing window accents on fixed village buildings (hidden during daylight)
    val fixedWindowGlows: List<WindowGlowPlacement> = listOf(
        // West neighbor mud house (-20.2, 26.5, yaw 10 deg, front -Z)
        WindowGlowPlacement(-20.2f, 26.5f, 10f, -1.65f, 1.62f, -1.34f, 180f, 0.88f),
        WindowGlowPlacement(-20.2f, 26.5f, 10f, 1.65f, 1.62f, -1.34f, 180f, 0.88f),
        // East neighbor mud house (14.5, 30.2, yaw -18 deg, front -Z)
        WindowGlowPlacement(14.5f, 30.2f, -18f, -1.65f, 1.62f, -1.34f, 180f, 0.88f),
        WindowGlowPlacement(14.5f, 30.2f, -18f, 1.65f, 1.62f, -1.34f, 180f, 0.88f),
        // Neighbor brick house (24.5, -31.8, yaw 0 deg, front +Z)
        WindowGlowPlacement(24.5f, -31.8f, 0f, -2.05f, 1.86f, 2.55f, 0f, 1.20f),
        WindowGlowPlacement(24.5f, -31.8f, 0f, 2.05f, 1.86f, 2.55f, 0f, 1.20f),
        // Village mosque (-0.5, -34.8, yaw 0 deg, front +Z)
        WindowGlowPlacement(-0.5f, -34.8f, 0f, -2.2f, 1.98f, 3.90f, 0f, 1.18f),
        WindowGlowPlacement(-0.5f, -34.8f, 0f, 0.0f, 1.98f, 3.90f, 0f, 1.18f),
        WindowGlowPlacement(-0.5f, -34.8f, 0f, 2.2f, 1.98f, 3.90f, 0f, 1.18f),
        // Primary school (-17.8, -32.2, yaw 0 deg, front +Z)
        WindowGlowPlacement(-17.8f, -32.2f, 0f, -2.1f, 2.02f, 1.40f, 0f, 1.26f),
        WindowGlowPlacement(-17.8f, -32.2f, 0f, 2.1f, 2.02f, 1.40f, 0f, 1.26f),
    )

    fun mainHouseWindowGlows(level: Int): List<WindowGlowPlacement> = when {
        level >= 3 -> listOf(
            // L3 reuses brick_house.glb rotated 180 deg at MAIN_HOUSE
            WindowGlowPlacement(VillageLayout.MAIN_HOUSE_X, VillageLayout.MAIN_HOUSE_Z, 180f, -2.05f, 1.86f, 2.55f, 0f, 1.20f),
            WindowGlowPlacement(VillageLayout.MAIN_HOUSE_X, VillageLayout.MAIN_HOUSE_Z, 180f, 2.05f, 1.86f, 2.55f, 0f, 1.20f),
        )
        level == 2 -> listOf(
            WindowGlowPlacement(VillageLayout.MAIN_HOUSE_X, VillageLayout.MAIN_HOUSE_Z, 0f, -2.22f, 1.98f, -1.29f, 180f, 0.96f),
            WindowGlowPlacement(VillageLayout.MAIN_HOUSE_X, VillageLayout.MAIN_HOUSE_Z, 0f, 2.22f, 1.98f, -1.29f, 180f, 0.96f),
        )
        else -> listOf(
            WindowGlowPlacement(VillageLayout.MAIN_HOUSE_X, VillageLayout.MAIN_HOUSE_Z, 0f, -2.20f, 1.92f, -1.26f, 180f, 0.94f),
            WindowGlowPlacement(VillageLayout.MAIN_HOUSE_X, VillageLayout.MAIN_HOUSE_Z, 0f, 2.20f, 1.92f, -1.26f, 180f, 0.94f),
        )
    }

    /** Matches Matrix4Util.trsYaw rotation convention without allocating. */
    fun writeLocalToWorld(
        bx: Float,
        bz: Float,
        yawDeg: Float,
        lx: Float,
        lz: Float,
        outXZ: FloatArray,
    ) {
        val rad = yawDeg * (PI / 180.0)
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        outXZ[0] = bx + c * lx + s * lz
        outXZ[1] = bz - s * lx + c * lz
    }
}
