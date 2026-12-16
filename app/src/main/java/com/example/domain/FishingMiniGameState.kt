package com.example.domain

import kotlin.math.abs

enum class FishingMiniGamePhase {
    ACTIVE,
    CAUGHT,
    ESCAPED,
}

data class FishingMiniGameState(
    val fishPos: Float = 0.52f,
    val fishVel: Float = 0.16f,
    val fishTarget: Float = 0.72f,
    val zonePos: Float = 0.50f,
    val zoneVel: Float = 0f,
    val zoneHalfWidth: Float = 0.16f,
    val progress: Float = 0.24f,
    val elapsedSec: Float = 0f,
    val isOverlapping: Boolean = true,
    val phase: FishingMiniGamePhase = FishingMiniGamePhase.ACTIVE,
    val isPerfect: Boolean = false,
) {
    val remainingSec: Float
        get() = (FishingMiniGameEngine.TIMEOUT_SECONDS - elapsedSec).coerceAtLeast(0f)
}

/**
 * Pure, calm timing physics for the pond rod-fishing mini-game.
 * Hold to gently lift/reel the green bamboo capture zone toward the moving fish;
 * reaching 100% catches a fresh pond fish (fast catch earns a bonus fish).
 */
object FishingMiniGameEngine {
    const val ENERGY_COST = 6
    const val TIMEOUT_SECONDS = 12.0f
    const val PERFECT_CATCH_SECONDS = 5.5f

    private const val REEL_ACCEL = 2.65f
    private const val DRIFT_DOWN_ACCEL = -2.15f
    private const val ZONE_DAMPING = 2.4f
    private const val ZONE_MAX_SPEED = 0.95f
    private const val FISH_ACCEL = 1.45f
    private const val FISH_MAX_SPEED = 0.42f
    private const val PROGRESS_GAIN_PER_SEC = 0.30f
    private const val PROGRESS_DRAIN_PER_SEC = 0.14f

    fun initial(): FishingMiniGameState = FishingMiniGameState()

    fun step(
        state: FishingMiniGameState,
        dtSec: Float,
        isReeling: Boolean,
        targetRoll0To1: Float,
    ): FishingMiniGameState {
        if (state.phase != FishingMiniGamePhase.ACTIVE) return state
        val dt = if (dtSec.isFinite()) dtSec.coerceIn(0f, 0.08f) else 0f
        if (dt <= 0f) return state

        val nextElapsed = state.elapsedSec + dt

        // Move green capture zone smoothly
        val accel = if (isReeling) REEL_ACCEL else DRIFT_DOWN_ACCEL
        var nextZoneVel = (state.zoneVel + accel * dt) * (1f - (ZONE_DAMPING * dt).coerceAtMost(0.5f))
        nextZoneVel = nextZoneVel.coerceIn(-ZONE_MAX_SPEED, ZONE_MAX_SPEED)
        val minZone = state.zoneHalfWidth
        val maxZone = 1f - state.zoneHalfWidth
        var nextZonePos = state.zonePos + nextZoneVel * dt
        if (nextZonePos < minZone) {
            nextZonePos = minZone
            nextZoneVel = -nextZoneVel * 0.25f
        } else if (nextZonePos > maxZone) {
            nextZonePos = maxZone
            nextZoneVel = -nextZoneVel * 0.25f
        }

        // Smooth fish darting between deterministic target points
        var nextTarget = state.fishTarget
        if (abs(state.fishTarget - state.fishPos) < 0.055f) {
            val safeRoll = if (targetRoll0To1.isFinite()) targetRoll0To1.coerceIn(0f, 1f) else 0.5f
            nextTarget = 0.12f + safeRoll * 0.76f
        }
        val dir = (nextTarget - state.fishPos).coerceIn(-1f, 1f)
        var nextFishVel = (state.fishVel + dir * FISH_ACCEL * dt) * (1f - (1.8f * dt).coerceAtMost(0.4f))
        nextFishVel = nextFishVel.coerceIn(-FISH_MAX_SPEED, FISH_MAX_SPEED)
        var nextFishPos = state.fishPos + nextFishVel * dt
        if (nextFishPos < 0.08f) {
            nextFishPos = 0.08f
            nextFishVel = abs(nextFishVel) * 0.5f
        } else if (nextFishPos > 0.92f) {
            nextFishPos = 0.92f
            nextFishVel = -abs(nextFishVel) * 0.5f
        }

        val overlapping = abs(nextFishPos - nextZonePos) <= (state.zoneHalfWidth + 0.025f)
        val deltaProgress = if (overlapping) PROGRESS_GAIN_PER_SEC * dt else -PROGRESS_DRAIN_PER_SEC * dt
        val nextProgress = (state.progress + deltaProgress).coerceIn(0f, 1f)

        val nextPhase = when {
            nextProgress >= 1f -> FishingMiniGamePhase.CAUGHT
            nextElapsed >= TIMEOUT_SECONDS -> FishingMiniGamePhase.ESCAPED
            else -> FishingMiniGamePhase.ACTIVE
        }
        val perfect = nextPhase == FishingMiniGamePhase.CAUGHT && nextElapsed <= PERFECT_CATCH_SECONDS

        return state.copy(
            fishPos = nextFishPos,
            fishVel = nextFishVel,
            fishTarget = nextTarget,
            zonePos = nextZonePos,
            zoneVel = nextZoneVel,
            progress = nextProgress,
            elapsedSec = nextElapsed,
            isOverlapping = overlapping,
            phase = nextPhase,
            isPerfect = perfect,
        )
    }
}
