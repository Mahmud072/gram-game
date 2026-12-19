package com.example.domain

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class PetSpecies(
    val id: String,
    val adoptionCostTaka: Long,
    val assetPath: String,
) {
    DOG(
        id = "dog",
        adoptionCostTaka = PetCatalog.PET_DOG_PRICE_TAKA,
        assetPath = "models/animals/pet_dog.glb",
    ),
    CAT(
        id = "cat",
        adoptionCostTaka = PetCatalog.PET_CAT_PRICE_TAKA,
        assetPath = "models/animals/pet_cat.glb",
    ),
    ;

    companion object {
        fun fromId(raw: String?): PetSpecies? = when (raw?.trim()?.lowercase()) {
            "dog" -> DOG
            "cat" -> CAT
            else -> null
        }
    }
}

/**
 * Pure Kotlin catalog and courtyard wander simulation for the player's companion dog or cat.
 * Roam box stays strictly on dry courtyard ground clear of MAIN_HOUSE, BIKE_SHED,
 * CHICKEN_SHELTER, and the courtyard tube well.
 */
object PetCatalog {
    const val PET_DOG_ID = "dog"
    const val PET_CAT_ID = "cat"

    const val PET_DOG_PRICE_TAKA = 350L
    const val PET_CAT_PRICE_TAKA = 250L

    const val PET_FEED_ENERGY_BONUS = 5
    const val PET_CUDDLE_ENERGY_BONUS = 5

    const val ROAM_MIN_X = -7.6f
    const val ROAM_MAX_X = -1.4f
    const val ROAM_MIN_Z = 18.8f
    const val ROAM_MAX_Z = 22.8f

    const val HOME_X = -4.8f
    const val HOME_Z = 21.0f

    const val PET_RADIUS = 0.28f
    const val PET_INTERACT_RADIUS = 2.8f
    const val GREET_DISTANCE = 4.2f
    const val WANDER_SPEED_MPS = 0.95f

    fun normalizeId(raw: String?): String = PetSpecies.fromId(raw)?.id ?: ""

    fun priceFor(petType: String): Long = PetSpecies.fromId(petType)?.adoptionCostTaka ?: 0L

    fun isInsideRoamBox(x: Float, z: Float): Boolean =
        x in ROAM_MIN_X..ROAM_MAX_X && z in ROAM_MIN_Z..ROAM_MAX_Z

    fun clampToRoamBox(x: Float, z: Float): Pair<Float, Float> =
        x.coerceIn(ROAM_MIN_X, ROAM_MAX_X) to z.coerceIn(ROAM_MIN_Z, ROAM_MAX_Z)
}

/**
 * Lightweight deterministic courtyard wander state for the adopted dog or cat.
 */
class PetCompanionController {
    var activeType: String = ""
        private set
    var x: Float = PetCatalog.HOME_X
        private set
    var z: Float = PetCatalog.HOME_Z
        private set
    var yawDegrees: Float = 180f
        private set
    var tailWagPhase: Float = 0f
        private set
    var headBobPhase: Float = 0f
        private set

    private var excitedTimerSec: Float = 0f
    private var wanderTimeSec: Float = 0f
    private var targetX: Float = PetCatalog.HOME_X
    private var targetZ: Float = PetCatalog.HOME_Z
    private var pauseTimerSec: Float = 1.5f
    private var stepCounter: Int = 0

    val isAdopted: Boolean get() = PetSpecies.fromId(activeType) != null

    fun setPetType(rawType: String) {
        val next = PetCatalog.normalizeId(rawType)
        if (next == activeType) return
        activeType = next
        x = PetCatalog.HOME_X
        z = PetCatalog.HOME_Z
        targetX = PetCatalog.HOME_X
        targetZ = PetCatalog.HOME_Z
        yawDegrees = 180f
        excitedTimerSec = if (next.isNotEmpty()) 2.5f else 0f
    }

    fun triggerExcited(durationSec: Float = 3.0f) {
        if (!isAdopted) return
        excitedTimerSec = maxOf(excitedTimerSec, durationSec.coerceIn(0.5f, 8.0f))
    }

    fun tailWagAngleRad(): Float {
        val amp = if (excitedTimerSec > 0f) 0.58f else 0.24f
        return sin(tailWagPhase) * amp
    }

    fun headPitchRad(): Float =
        if (excitedTimerSec > 0f) -0.14f + sin(headBobPhase) * 0.08f else sin(headBobPhase) * 0.03f

    fun step(dtSec: Float, playerX: Float, playerZ: Float) {
        if (!isAdopted || !dtSec.isFinite() || dtSec <= 0f) return
        val dt = dtSec.coerceAtMost(0.1f)
        wanderTimeSec += dt
        if (excitedTimerSec > 0f) {
            excitedTimerSec = (excitedTimerSec - dt).coerceAtLeast(0f)
        }

        val wagFreq = if (excitedTimerSec > 0f) 15.0f else 5.0f
        tailWagPhase = (tailWagPhase + dt * wagFreq) % (Math.PI.toFloat() * 2f)
        headBobPhase = (headBobPhase + dt * (if (excitedTimerSec > 0f) 6.5f else 1.8f)) % (Math.PI.toFloat() * 2f)

        val distToPlayer = hypot(playerX - x, playerZ - z)
        if (distToPlayer <= PetCatalog.GREET_DISTANCE) {
            // Turn gently toward the player while staying parked inside the courtyard
            val desiredYaw = Math.toDegrees(atan2((playerX - x).toDouble(), (playerZ - z).toDouble())).toFloat()
            yawDegrees = lerpAngleDeg(yawDegrees, desiredYaw, (dt * 6f).coerceIn(0f, 1f))
            return
        }

        if (pauseTimerSec > 0f) {
            pauseTimerSec -= dt
            if (pauseTimerSec <= 0f) {
                pickNextTarget()
            }
            return
        }

        val dx = targetX - x
        val dz = targetZ - z
        val dist = hypot(dx, dz)
        if (dist < 0.12f) {
            pauseTimerSec = 2.0f + ((stepCounter % 3) * 0.9f)
            return
        }
        val move = (PetCatalog.WANDER_SPEED_MPS * dt).coerceAtMost(dist)
        val nx = x + (dx / dist) * move
        val nz = z + (dz / dist) * move
        val clamped = PetCatalog.clampToRoamBox(nx, nz)
        x = clamped.first
        z = clamped.second
        val desiredYaw = Math.toDegrees(atan2(dx.toDouble(), dz.toDouble())).toFloat()
        yawDegrees = lerpAngleDeg(yawDegrees, desiredYaw, (dt * 5f).coerceIn(0f, 1f))
    }

    private fun pickNextTarget() {
        stepCounter += 1
        val angle = stepCounter * 2.39996f + wanderTimeSec * 0.13f
        val rx = (PetCatalog.ROAM_MAX_X - PetCatalog.ROAM_MIN_X) * 0.42f
        val rz = (PetCatalog.ROAM_MAX_Z - PetCatalog.ROAM_MIN_Z) * 0.42f
        val cx = (PetCatalog.ROAM_MIN_X + PetCatalog.ROAM_MAX_X) * 0.5f
        val cz = (PetCatalog.ROAM_MIN_Z + PetCatalog.ROAM_MAX_Z) * 0.5f
        val clamped = PetCatalog.clampToRoamBox(
            cx + cos(angle) * rx,
            cz + sin(angle) * rz,
        )
        targetX = clamped.first
        targetZ = clamped.second
    }

    private fun lerpAngleDeg(from: Float, to: Float, alpha: Float): Float {
        var delta = ((to - from + 540f) % 360f) - 180f
        return from + delta * alpha
    }
}
