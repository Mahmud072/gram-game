package com.example.engine.render

import com.example.data.db.GraphicsQuality

/**
 * Distance-based LOD and rendering budgets tuned for mobile Filament GPUs.
 * Major village silhouettes (buildings, terrain, water, bridge, horizon shade trees, and NPCs)
 * stay visible across the playable 90m x 90m village; only fine props, bushes, shadow-caster
 * draws, distant animation cadence, fog/far-clip, and night point lights scale with quality.
 */
data class LodProfile(
    val finePropCullDist: Float,
    val bushCullDist: Float,
    val mediumPropCullDist: Float,
    val shadowCasterCutoffDist: Float,
    val animThrottleDist: Float,
    val cameraFarClip: Float,
    val fogDistanceScale: Float,
    val maxNightPointLights: Int,
    val enableNightBloom: Boolean,
    val maxClouds: Int = 9,
    val maxFireflies: Int = 10,
    val windSwayDist: Float = 42f,
    val maxParticles: Int = 24,
    val maxRipples: Int = 6,
    val maxTrafficVehicles: Int = 3,
)

enum class LodTier {
    FINE_PROP,
    BUSH,
    MEDIUM_PROP,
}

object VillageLodPolicy {
    const val HYSTERESIS_METERS = 3.0f
    const val UPDATE_INTERVAL_SECONDS = 0.25f
    const val CAMERA_MOVE_THRESHOLD_SQ = 1.4f * 1.4f

    private val low = LodProfile(
        finePropCullDist = 28f,
        bushCullDist = 32f,
        mediumPropCullDist = 44f,
        shadowCasterCutoffDist = 0f,
        animThrottleDist = 18f,
        cameraFarClip = 260f,
        fogDistanceScale = 1.15f,
        maxNightPointLights = 0,
        enableNightBloom = false,
        maxClouds = 5,
        maxFireflies = 0,
        windSwayDist = 24f,
        maxParticles = 12,
        maxRipples = 3,
        maxTrafficVehicles = 1,
    )

    private val medium = LodProfile(
        finePropCullDist = 44f,
        bushCullDist = 50f,
        mediumPropCullDist = 64f,
        shadowCasterCutoffDist = 34f,
        animThrottleDist = 28f,
        cameraFarClip = 290f,
        fogDistanceScale = 1.35f,
        maxNightPointLights = 3,
        enableNightBloom = false,
        maxClouds = 9,
        maxFireflies = 12,
        windSwayDist = 42f,
        maxParticles = 24,
        maxRipples = 6,
        maxTrafficVehicles = 3,
    )

    private val high = LodProfile(
        finePropCullDist = 68f,
        bushCullDist = 78f,
        mediumPropCullDist = 92f,
        shadowCasterCutoffDist = 52f,
        animThrottleDist = 42f,
        cameraFarClip = 330f,
        fogDistanceScale = 1.55f,
        maxNightPointLights = 5,
        enableNightBloom = true,
        maxClouds = 14,
        maxFireflies = 20,
        windSwayDist = 64f,
        maxParticles = 40,
        maxRipples = 10,
        maxTrafficVehicles = 5,
    )

    fun profileFor(quality: GraphicsQuality): LodProfile = when (quality) {
        GraphicsQuality.LOW -> low
        GraphicsQuality.MEDIUM -> medium
        GraphicsQuality.HIGH -> high
    }

    fun cutoffFor(profile: LodProfile, tier: LodTier): Float = when (tier) {
        LodTier.FINE_PROP -> profile.finePropCullDist
        LodTier.BUSH -> profile.bushCullDist
        LodTier.MEDIUM_PROP -> profile.mediumPropCullDist
    }

    /**
     * Evaluates visibility using a symmetric hysteresis band so objects never pop rapidly in and
     * out while the player stands near a culling boundary.
     */
    fun shouldBeVisible(
        distSq: Float,
        currentlyVisible: Boolean,
        cutoffMeters: Float,
        hysteresis: Float = HYSTERESIS_METERS,
    ): Boolean {
        if (cutoffMeters <= 0f) return false
        val threshold = if (currentlyVisible) {
            cutoffMeters + hysteresis
        } else {
            (cutoffMeters - hysteresis).coerceAtLeast(0f)
        }
        return distSq <= threshold * threshold
    }

    /**
     * Returns true when a distant animated actor (NPC or animal) should skip updating this tick
     * to save CPU matrix work on alternate frames.
     */
    fun shouldSkipAnimationFrame(distSq: Float, frameTick: Int, profile: LodProfile): Boolean {
        val cutoff = profile.animThrottleDist
        return distSq > cutoff * cutoff && (frameTick and 1) == 1
    }
}
