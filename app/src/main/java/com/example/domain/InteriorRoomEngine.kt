package com.example.domain

import kotlin.math.PI
import kotlin.math.sin

enum class RoomId {
    OUTSIDE,
    MAIN_HOUSE,
    KITCHEN,
}

enum class DoorState {
    CLOSED,
    OPEN,
}

data class ZzzGlyphState(
    val label: String,
    val offsetX: Float,
    val offsetY: Float,
    val scale: Float,
    val alpha: Float,
)

data class InteriorRoomState(
    val currentRoom: RoomId = RoomId.OUTSIDE,
    val mainHouseDoor: DoorState = DoorState.CLOSED,
    val kitchenDoor: DoorState = DoorState.CLOSED,
    val returnX: Float = 0f,
    val returnZ: Float = 0f,
    val returnYawDeg: Float = 0f,
    val isSleepingOnBed: Boolean = false,
    val zzzPhase: Float = 0f,
    val stoveSimmerPhase: Float = 0f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val zoom: Float = 1f,
) {
    fun doorStateFor(room: RoomId): DoorState = when (room) {
        RoomId.MAIN_HOUSE -> mainHouseDoor
        RoomId.KITCHEN -> kitchenDoor
        RoomId.OUTSIDE -> DoorState.OPEN
    }
}

/**
 * Pure, deterministic state machine for enterable village rooms (Zomidar Bari & Kitchen),
 * open/close wooden doors, safe return coordinates, and animated floating Zzz sleep visuals.
 */
object InteriorRoomEngine {
    const val MAIN_HOUSE_SAFE_EXIT_X = 0f
    const val MAIN_HOUSE_SAFE_EXIT_Z = 22.8f
    const val KITCHEN_SAFE_EXIT_X = -10.0f
    const val KITCHEN_SAFE_EXIT_Z = 21.8f

    fun toggleDoor(state: InteriorRoomState, target: RoomId): InteriorRoomState = when (target) {
        RoomId.MAIN_HOUSE -> state.copy(
            mainHouseDoor = if (state.mainHouseDoor == DoorState.OPEN) DoorState.CLOSED else DoorState.OPEN
        )
        RoomId.KITCHEN -> state.copy(
            kitchenDoor = if (state.kitchenDoor == DoorState.OPEN) DoorState.CLOSED else DoorState.OPEN
        )
        RoomId.OUTSIDE -> state
    }

    fun setDoor(state: InteriorRoomState, target: RoomId, doorState: DoorState): InteriorRoomState =
        when (target) {
            RoomId.MAIN_HOUSE -> state.copy(mainHouseDoor = doorState)
            RoomId.KITCHEN -> state.copy(kitchenDoor = doorState)
            RoomId.OUTSIDE -> state
        }

    fun enterRoom(
        state: InteriorRoomState,
        target: RoomId,
        outdoorX: Float,
        outdoorZ: Float,
        outdoorYawDeg: Float,
    ): InteriorRoomState {
        if (target == RoomId.OUTSIDE) return exitToOutside(state)
        val safeX = if (outdoorX.isFinite()) outdoorX else defaultExitX(target)
        val safeZ = if (outdoorZ.isFinite()) outdoorZ else defaultExitZ(target)
        val safeYaw = if (outdoorYawDeg.isFinite()) outdoorYawDeg else 0f
        return when (target) {
            RoomId.MAIN_HOUSE -> state.copy(
                currentRoom = RoomId.MAIN_HOUSE,
                mainHouseDoor = DoorState.OPEN,
                returnX = safeX,
                returnZ = safeZ,
                returnYawDeg = safeYaw,
                isSleepingOnBed = false,
            )
            RoomId.KITCHEN -> state.copy(
                currentRoom = RoomId.KITCHEN,
                kitchenDoor = DoorState.OPEN,
                returnX = safeX,
                returnZ = safeZ,
                returnYawDeg = safeYaw,
                isSleepingOnBed = false,
            )
            RoomId.OUTSIDE -> state
        }
    }

    /**
     * Guarantees the player can never become trapped inside a room even if they closed the door.
     */
    fun exitToOutside(state: InteriorRoomState): InteriorRoomState {
        val exited = state.currentRoom
        return state.copy(
            currentRoom = RoomId.OUTSIDE,
            mainHouseDoor = if (exited == RoomId.MAIN_HOUSE) DoorState.OPEN else state.mainHouseDoor,
            kitchenDoor = if (exited == RoomId.KITCHEN) DoorState.OPEN else state.kitchenDoor,
            isSleepingOnBed = false,
            zzzPhase = 0f,
            panX = 0f,
            panY = 0f,
            zoom = 1f,
        )
    }

    /**
     * Bounded parallax pan & zoom inside 3D-perspective rooms so walls never clip out of frame.
     */
    fun applyPanZoom(
        state: InteriorRoomState,
        dxNormalized: Float,
        dyNormalized: Float,
        zoomFactor: Float = 1f,
    ): InteriorRoomState {
        if (state.currentRoom == RoomId.OUTSIDE || state.isSleepingOnBed) return state
        val safeDx = if (dxNormalized.isFinite()) dxNormalized else 0f
        val safeDy = if (dyNormalized.isFinite()) dyNormalized else 0f
        val safeZoom = if (zoomFactor.isFinite() && zoomFactor > 0.1f) zoomFactor else 1f
        val nextZoom = (state.zoom * safeZoom).coerceIn(1f, 1.45f)
        val maxPan = 1f
        return state.copy(
            panX = (state.panX + safeDx).coerceIn(-maxPan, maxPan),
            panY = (state.panY + safeDy).coerceIn(-maxPan, maxPan),
            zoom = nextZoom,
        )
    }

    fun startBedSleep(state: InteriorRoomState): InteriorRoomState {
        if (state.currentRoom != RoomId.MAIN_HOUSE) return state
        return state.copy(isSleepingOnBed = true, zzzPhase = 0f)
    }

    fun finishBedSleep(state: InteriorRoomState): InteriorRoomState =
        state.copy(isSleepingOnBed = false, zzzPhase = 0f)

    fun stepAnimation(state: InteriorRoomState, dtSec: Float): InteriorRoomState {
        val dt = dtSec.coerceIn(0f, 0.1f)
        val nextZzz = if (state.isSleepingOnBed) (state.zzzPhase + dt * 0.68f) % 1f else 0f
        val nextStove = if (state.currentRoom == RoomId.KITCHEN) {
            (state.stoveSimmerPhase + dt * 1.4f) % 1f
        } else state.stoveSimmerPhase
        return state.copy(zzzPhase = nextZzz, stoveSimmerPhase = nextStove)
    }

    fun zzzGlyphs(phase: Float): List<ZzzGlyphState> {
        val labels = listOf("z", "Z", "Z")
        return labels.mapIndexed { idx, label ->
            val p = ((phase + idx * 0.33f) % 1f + 1f) % 1f
            val sway = sin((p * 2f * PI).toFloat()) * (0.04f + idx * 0.015f)
            val rise = p
            val fade = when {
                p < 0.18f -> p / 0.18f
                p > 0.78f -> ((1f - p) / 0.22f).coerceIn(0f, 1f)
                else -> 1f
            }
            ZzzGlyphState(
                label = label,
                offsetX = sway + idx * 0.03f,
                offsetY = rise,
                scale = 0.72f + p * 0.68f,
                alpha = fade,
            )
        }
    }

    fun defaultExitX(room: RoomId): Float = when (room) {
        RoomId.KITCHEN -> KITCHEN_SAFE_EXIT_X
        RoomId.MAIN_HOUSE, RoomId.OUTSIDE -> MAIN_HOUSE_SAFE_EXIT_X
    }

    fun defaultExitZ(room: RoomId): Float = when (room) {
        RoomId.KITCHEN -> KITCHEN_SAFE_EXIT_Z
        RoomId.MAIN_HOUSE, RoomId.OUTSIDE -> MAIN_HOUSE_SAFE_EXIT_Z
    }
}
