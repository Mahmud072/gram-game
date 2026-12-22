package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.domain.InteractableType
import com.example.domain.SimulationHudSnapshot
import kotlinx.coroutines.delay

/**
 * Timing and opacity constants for the Smart Clean context-aware HUD.
 */
object SmartHudDefaults {
    const val TOOLBELT_LINGER_MS = 1_800L
    const val MANUAL_TOOLBELT_MS = 4_000L
    const val IDLE_FADE_DELAY_MS = 2_800L
    const val IDLE_GHOST_ALPHA = 0.32f
    const val ACTIVE_ALPHA = 1.0f
    const val WAKE_FADE_MS = 110
    const val IDLE_FADE_MS = 320
    const val LOW_ENERGY_THRESHOLD = 20
    const val LOW_FUEL_THRESHOLD_PCT = 20f
}

/**
 * True when the player is near a farming plot, targeting a soil sub-cell, or near pond/fishing water.
 */
fun isNearFarmOrPondContext(hud: SimulationHudSnapshot): Boolean {
    val nearbyType = hud.nearbyInteractable?.type
    return nearbyType == InteractableType.FARMLAND ||
        nearbyType == InteractableType.CROP_PLOT ||
        nearbyType == InteractableType.POND_GHAT ||
        hud.targetedSubCell != null ||
        hud.canCastFishingRod
}

/**
 * True when critical vitals warrant surfacing a temporary warning chip and pausing idle fade.
 */
fun isCriticalVitalWarning(
    energyCondition: Int,
    hud: SimulationHudSnapshot,
): Boolean {
    val lowEnergy = energyCondition < SmartHudDefaults.LOW_ENERGY_THRESHOLD
    val lowFuel = hud.isRidingBike && hud.fuelPercent < SmartHudDefaults.LOW_FUEL_THRESHOLD_PCT
    return lowEnergy || lowFuel
}

/**
 * Idle auto-fade is suspended during active modes, prompts, open menus, or urgent warnings.
 */
fun shouldSuppressIdleFade(
    smartCleanHud: Boolean,
    isFishing: Boolean,
    isRidingBike: Boolean,
    isBoating: Boolean,
    hasGatePrompt: Boolean,
    hasCriticalWarning: Boolean,
    isMenuExpanded: Boolean,
    isControlsPressed: Boolean = false,
): Boolean {
    if (!smartCleanHud) return true
    return isFishing ||
        isRidingBike ||
        isBoating ||
        hasGatePrompt ||
        hasCriticalWarning ||
        isMenuExpanded ||
        isControlsPressed
}

@Stable
class SmartHudState(
    initialToolbeltVisible: Boolean,
) {
    var effectiveToolbeltVisible by mutableStateOf(initialToolbeltVisible)
        internal set

    var isIdleDimmed by mutableStateOf(false)
        internal set

    internal var lastTouchTick by mutableLongStateOf(0L)
    internal var manualPeekTick by mutableLongStateOf(0L)
    internal var isManualPeekActive by mutableStateOf(false)

    /**
     * Immediately wakes dimmed controls on pointer down (non-consuming pass) without dropping the touch.
     */
    fun wakeControls() {
        isIdleDimmed = false
        lastTouchTick += 1L
    }

    /**
     * Temporarily reveals the toolbelt from anywhere for [SmartHudDefaults.MANUAL_TOOLBELT_MS].
     */
    fun peekToolbelt() {
        isManualPeekActive = true
        effectiveToolbeltVisible = true
        manualPeekTick += 1L
        wakeControls()
    }
}

/**
 * Remembers state-driven hysteresis timers for the context-aware toolbelt and idle control auto-fade.
 * Uses event-driven coroutine delays (no busy polling loop).
 */
@Composable
fun rememberSmartHudState(
    smartCleanHud: Boolean,
    nearFarmOrPond: Boolean,
    suppressIdleFade: Boolean,
): SmartHudState {
    val state = remember {
        SmartHudState(initialToolbeltVisible = !smartCleanHud || nearFarmOrPond)
    }

    // Context-aware toolbelt with anti-flicker hysteresis linger delay
    LaunchedEffect(smartCleanHud, nearFarmOrPond, state.isManualPeekActive) {
        if (nearFarmOrPond && state.isManualPeekActive) {
            state.isManualPeekActive = false
        }
        if (!smartCleanHud || nearFarmOrPond || state.isManualPeekActive) {
            state.effectiveToolbeltVisible = true
        } else {
            delay(SmartHudDefaults.TOOLBELT_LINGER_MS)
            state.effectiveToolbeltVisible = false
        }
    }

    // Auto-close manual peek after 4s unless the player is near a farm/pond
    LaunchedEffect(state.manualPeekTick) {
        if (state.manualPeekTick > 0L) {
            delay(SmartHudDefaults.MANUAL_TOOLBELT_MS)
            state.isManualPeekActive = false
        }
    }

    // Event-driven idle fade timer (resets whenever touch occurs or suppression changes)
    LaunchedEffect(suppressIdleFade, state.lastTouchTick) {
        if (suppressIdleFade) {
            state.isIdleDimmed = false
        } else {
            state.isIdleDimmed = false
            delay(SmartHudDefaults.IDLE_FADE_DELAY_MS)
            state.isIdleDimmed = true
        }
    }

    return state
}
