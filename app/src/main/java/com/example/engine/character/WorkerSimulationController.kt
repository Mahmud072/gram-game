package com.example.engine.character

import com.example.domain.WorkerAutomationEngine
import com.example.domain.WorkerLiveStatus
import com.example.domain.WorkerSimPhase
import com.example.domain.WorkerSyncEntry
import com.example.domain.WorkerTaskTarget
import com.example.domain.WorkerTasks
import com.example.engine.world.AabbCollider
import com.example.engine.world.VillageCollision
import com.example.engine.world.VillageLayout
import com.example.engine.world.VillageTerrainMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class WorkerTaskCompletionEvent(
    val workerId: String,
    val taskKey: String,
    val targetId: String,
    val x: Float,
    val z: Float,
)

/**
 * Pure, zero-allocation-per-frame runtime controller for the 5 hired permanent workers.
 *
 * State machine per worker:
 * HIDDEN -> IDLE -> WALKING -> WORKING -> (optional DELIVERING -> courtyard granary) -> IDLE
 * (plus PAUSED_REST when user paused, and PAUSED_UNPAID when funds were insufficient for wage).
 *
 * Guarantees:
 * - Target reservation prevents two workers from ever claiming the same plot/animal/tree/job.
 * - Collision & deep-water safe steering with 1.5s anti-stuck recovery.
 */
class WorkerSimulationController(
    val workerIds: List<String> = WorkerAutomationEngine.defaultRoster.map { it.workerId },
) {
    val count: Int = workerIds.size

    val posX = FloatArray(count)
    val posY = FloatArray(count)
    val posZ = FloatArray(count)
    val yawDeg = FloatArray(count)
    val speedRatio = FloatArray(count)
    val stridePhase = FloatArray(count)
    val idleTime = FloatArray(count)
    val workProgress = FloatArray(count)
    val isVisible = BooleanArray(count)

    private val isHiredArr = BooleanArray(count)
    private val isUnpaidArr = BooleanArray(count)
    private val assignedTask = Array(count) { WorkerTasks.WATER_CROPS }
    private val phase = Array(count) { WorkerSimPhase.HIDDEN }
    private val skillLevel = IntArray(count) { 1 }

    private val targetId = Array(count) { "" }
    private val targetTaskKey = Array(count) { "" }
    private val targetLabelArg = Array(count) { "" }
    private val targetX = FloatArray(count)
    private val targetZ = FloatArray(count)
    private val targetNeedsDelivery = BooleanArray(count)

    private val workTimer = FloatArray(count)
    private val workDuration = FloatArray(count) { BASE_WORK_SEC }
    private val decisionTimer = FloatArray(count)
    private val stuckTimer = FloatArray(count)
    private val lastProgressDist = FloatArray(count) { Float.MAX_VALUE }
    private val roamIndex = IntArray(count)
    private val pendingDeliverCommit = BooleanArray(count)

    private var availableTargets: List<WorkerTaskTarget> = emptyList()
    private val reservedTargetIds = HashSet<String>()
    private val completedEvents = mutableListOf<WorkerTaskCompletionEvent>()

    init {
        resetPositions()
    }

    fun resetPositions() {
        for (i in 0 until count) {
            val (hx, hz) = courtyardHomeFor(i)
            posX[i] = hx
            posZ[i] = hz
            posY[i] = VillageTerrainMath.getWalkableHeight(hx, hz)
            yawDeg[i] = 180f
            speedRatio[i] = 0f
            stridePhase[i] = i * 0.8f
            idleTime[i] = i * 1.1f
            workProgress[i] = 0f
            workTimer[i] = 0f
            decisionTimer[i] = i * 0.15f
            stuckTimer[i] = 0f
            lastProgressDist[i] = Float.MAX_VALUE
            roamIndex[i] = i % PATROL_POINTS.size
            clearTarget(i)
        }
    }

    fun syncRoster(entries: List<WorkerSyncEntry>) {
        val byId = entries.associateBy { it.workerId }
        for (i in 0 until count) {
            val id = workerIds[i]
            val entry = byId[id]
            val wasHired = isHiredArr[i]
            val nowHired = entry?.isHired == true
            isHiredArr[i] = nowHired
            isVisible[i] = nowHired
            isUnpaidArr[i] = entry?.isUnpaidPaused == true
            skillLevel[i] = (entry?.skillLevel ?: 1).coerceAtLeast(1)
            val newTask = entry?.assignedTask ?: WorkerTasks.defaultTaskForRole(entry?.role ?: "FARMER")
            val taskChanged = assignedTask[i] != newTask
            assignedTask[i] = newTask

            if (!nowHired) {
                clearTarget(i)
                phase[i] = WorkerSimPhase.HIDDEN
                speedRatio[i] = 0f
                workProgress[i] = 0f
                continue
            }
            if (!wasHired && nowHired) {
                val (hx, hz) = courtyardHomeFor(i)
                posX[i] = hx
                posZ[i] = hz
                posY[i] = VillageTerrainMath.getWalkableHeight(hx, hz)
                decisionTimer[i] = 0.05f
            }
            when {
                WorkerTasks.isPaused(newTask) -> {
                    clearTarget(i)
                    phase[i] = WorkerSimPhase.PAUSED_REST
                    workProgress[i] = 0f
                }
                isUnpaidArr[i] -> {
                    clearTarget(i)
                    phase[i] = WorkerSimPhase.PAUSED_UNPAID
                    workProgress[i] = 0f
                }
                taskChanged -> {
                    clearTarget(i)
                    phase[i] = WorkerSimPhase.IDLE
                    decisionTimer[i] = 0.05f
                }
                phase[i] == WorkerSimPhase.HIDDEN ||
                    phase[i] == WorkerSimPhase.PAUSED_REST ||
                    phase[i] == WorkerSimPhase.PAUSED_UNPAID -> {
                    phase[i] = WorkerSimPhase.IDLE
                    decisionTimer[i] = 0.05f
                }
            }
        }
    }

    fun updateAvailableTargets(targets: List<WorkerTaskTarget>) {
        availableTargets = targets
        // Release any active target that disappeared (e.g. player manually harvested it first).
        for (i in 0 until count) {
            val tid = targetId[i]
            if (tid.isNotEmpty() && !pendingDeliverCommit[i] && targets.none { it.targetId == tid && it.taskKey == targetTaskKey[i] }) {
                clearTarget(i)
                if (phase[i] == WorkerSimPhase.WALKING || phase[i] == WorkerSimPhase.WORKING) {
                    phase[i] = WorkerSimPhase.IDLE
                    decisionTimer[i] = 0.25f
                }
            }
        }
    }

    fun step(
        dt: Float,
        isPaused: Boolean = false,
        colliders: List<AabbCollider> = VillageLayout.staticColliders,
    ): List<WorkerTaskCompletionEvent> {
        completedEvents.clear()
        if (isPaused || dt <= 0f || !dt.isFinite()) return completedEvents
        val safeDt = dt.coerceAtMost(0.05f)

        for (i in 0 until count) {
            if (!isHiredArr[i]) continue
            idleTime[i] += safeDt

            when (phase[i]) {
                WorkerSimPhase.HIDDEN -> {
                    speedRatio[i] = 0f
                    workProgress[i] = 0f
                }
                WorkerSimPhase.PAUSED_REST,
                WorkerSimPhase.PAUSED_UNPAID -> {
                    val (hx, hz) = courtyardHomeFor(i)
                    val dist = hypot(hx - posX[i], hz - posZ[i])
                    if (dist > 0.65f) {
                        moveToward(i, hx, hz, WORKER_WALK_SPEED * 0.85f, safeDt, colliders)
                    } else {
                        speedRatio[i] = 0f
                    }
                    workProgress[i] = 0f
                }
                WorkerSimPhase.IDLE -> {
                    workProgress[i] = 0f
                    decisionTimer[i] -= safeDt
                    if (decisionTimer[i] <= 0f) {
                        decisionTimer[i] = DECISION_INTERVAL_SEC
                        val chosen = pickNearestTargetFor(i)
                        if (chosen != null) {
                            reserveTarget(i, chosen)
                            phase[i] = WorkerSimPhase.WALKING
                            lastProgressDist[i] = hypot(chosen.x - posX[i], chosen.z - posZ[i])
                            stuckTimer[i] = 0f
                        }
                    }
                    if (phase[i] == WorkerSimPhase.IDLE) {
                        // Gentle patrol around farmyard so idle hired workers remain alive and visible.
                        val (px, pz) = PATROL_POINTS[roamIndex[i] % PATROL_POINTS.size]
                        val dist = hypot(px - posX[i], pz - posZ[i])
                        if (dist > 0.8f) {
                            moveToward(i, px, pz, WORKER_WALK_SPEED * 0.68f, safeDt, colliders)
                        } else {
                            speedRatio[i] = 0f
                            if (decisionTimer[i] <= 0.1f) {
                                roamIndex[i] = (roamIndex[i] + 1) % PATROL_POINTS.size
                            }
                        }
                    }
                }
                WorkerSimPhase.WALKING -> {
                    workProgress[i] = 0f
                    val dist = hypot(targetX[i] - posX[i], targetZ[i] - posZ[i])
                    if (dist <= ARRIVE_RADIUS_M) {
                        speedRatio[i] = 0f
                        yawDeg[i] = yawToward(posX[i], posZ[i], targetX[i], targetZ[i])
                        val speedFactor = 1f + (skillLevel[i] - 1) * 0.15f
                        workDuration[i] = (BASE_WORK_SEC / speedFactor).coerceAtLeast(1.0f)
                        workTimer[i] = 0f
                        stuckTimer[i] = 0f
                        phase[i] = WorkerSimPhase.WORKING
                    } else {
                        moveToward(i, targetX[i], targetZ[i], WORKER_WALK_SPEED, safeDt, colliders)
                        if (dist < lastProgressDist[i] - 0.08f) {
                            lastProgressDist[i] = dist
                            stuckTimer[i] = 0f
                        } else {
                            stuckTimer[i] += safeDt
                            if (stuckTimer[i] >= ANTI_STUCK_SEC) {
                                // Smooth safe nudge around obstacle / direct arrival recovery.
                                val sx = targetX[i]
                                val sz = targetZ[i]
                                if (!VillageTerrainMath.isBlockedByDeepWater(sx, sz)) {
                                    posX[i] = sx
                                    posZ[i] = sz
                                    posY[i] = VillageTerrainMath.getWalkableHeight(sx, sz)
                                }
                                stuckTimer[i] = 0f
                            }
                        }
                    }
                }
                WorkerSimPhase.WORKING -> {
                    speedRatio[i] = 0f
                    workTimer[i] += safeDt
                    workProgress[i] = (workTimer[i] / workDuration[i]).coerceIn(0f, 1f)
                    if (workTimer[i] >= workDuration[i]) {
                        workProgress[i] = 0f
                        completedEvents.add(
                            WorkerTaskCompletionEvent(
                                workerId = workerIds[i],
                                taskKey = targetTaskKey[i],
                                targetId = targetId[i],
                                x = targetX[i],
                                z = targetZ[i],
                            )
                        )
                        if (targetNeedsDelivery[i]) {
                            pendingDeliverCommit[i] = true
                            lastProgressDist[i] = hypot(STORAGE_DROP_X - posX[i], STORAGE_DROP_Z - posZ[i])
                            stuckTimer[i] = 0f
                            phase[i] = WorkerSimPhase.DELIVERING
                        } else {
                            clearTarget(i)
                            phase[i] = WorkerSimPhase.IDLE
                            decisionTimer[i] = 0.45f
                        }
                    }
                }
                WorkerSimPhase.DELIVERING -> {
                    workProgress[i] = 0f
                    val dist = hypot(STORAGE_DROP_X - posX[i], STORAGE_DROP_Z - posZ[i])
                    if (dist <= ARRIVE_RADIUS_M) {
                        speedRatio[i] = 0f
                        clearTarget(i)
                        phase[i] = WorkerSimPhase.IDLE
                        decisionTimer[i] = 0.45f
                    } else {
                        moveToward(i, STORAGE_DROP_X, STORAGE_DROP_Z, WORKER_WALK_SPEED * 1.05f, safeDt, colliders)
                        if (dist < lastProgressDist[i] - 0.08f) {
                            lastProgressDist[i] = dist
                            stuckTimer[i] = 0f
                        } else {
                            stuckTimer[i] += safeDt
                            if (stuckTimer[i] >= ANTI_STUCK_SEC) {
                                posX[i] = STORAGE_DROP_X
                                posZ[i] = STORAGE_DROP_Z
                                posY[i] = VillageTerrainMath.getWalkableHeight(STORAGE_DROP_X, STORAGE_DROP_Z)
                                stuckTimer[i] = 0f
                            }
                        }
                    }
                }
            }
        }
        return if (completedEvents.isEmpty()) emptyList() else completedEvents.toList()
    }

    fun snapshotStatuses(): List<WorkerLiveStatus> = List(count) { i ->
        WorkerLiveStatus(
            workerId = workerIds[i],
            phase = phase[i],
            taskKey = assignedTask[i],
            targetId = targetId[i],
            targetLabelArg = targetLabelArg[i],
            posX = posX[i],
            posZ = posZ[i],
        )
    }

    fun isWorkerVisible(workerId: String): Boolean {
        val idx = workerIds.indexOf(workerId)
        return idx in 0 until count && isVisible[idx]
    }

    fun workerPosition(workerId: String): Pair<Float, Float>? {
        val idx = workerIds.indexOf(workerId)
        if (idx !in 0 until count || !isVisible[idx]) return null
        return posX[idx] to posZ[idx]
    }

    private fun pickNearestTargetFor(index: Int): WorkerTaskTarget? {
        val task = assignedTask[index]
        var best: WorkerTaskTarget? = null
        var bestDistSq = Float.MAX_VALUE
        for (t in availableTargets) {
            if (t.taskKey != task) continue
            if (t.targetId in reservedTargetIds) continue
            val dx = t.x - posX[index]
            val dz = t.z - posZ[index]
            val dSq = dx * dx + dz * dz
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                best = t
            }
        }
        return best
    }

    private fun reserveTarget(index: Int, target: WorkerTaskTarget) {
        clearTarget(index)
        targetId[index] = target.targetId
        targetTaskKey[index] = target.taskKey
        targetLabelArg[index] = target.labelArg
        targetX[index] = target.x
        targetZ[index] = target.z
        targetNeedsDelivery[index] = target.requiresStorageDelivery
        pendingDeliverCommit[index] = false
        reservedTargetIds.add(target.targetId)
    }

    private fun clearTarget(index: Int) {
        val prev = targetId[index]
        if (prev.isNotEmpty()) {
            reservedTargetIds.remove(prev)
        }
        targetId[index] = ""
        targetTaskKey[index] = ""
        targetLabelArg[index] = ""
        targetNeedsDelivery[index] = false
        pendingDeliverCommit[index] = false
    }

    private fun moveToward(
        index: Int,
        tx: Float,
        tz: Float,
        speed: Float,
        dt: Float,
        colliders: List<AabbCollider>,
    ) {
        val dx = tx - posX[index]
        val dz = tz - posZ[index]
        val dist = hypot(dx, dz)
        if (dist < 0.01f) {
            speedRatio[index] = 0f
            return
        }
        val stepLen = (speed * dt).coerceAtMost(dist)
        val nx = posX[index] + (dx / dist) * stepLen
        val nz = posZ[index] + (dz / dist) * stepLen

        val resolved = VillageCollision.resolvePlayerPosition(
            prevX = posX[index],
            prevZ = posZ[index],
            desiredX = nx,
            desiredZ = nz,
            radius = WORKER_RADIUS_M,
            colliders = colliders,
        )
        var rx = resolved.x
        var rz = resolved.z
        if (VillageTerrainMath.isBlockedByDeepWater(rx, rz)) {
            // Try perpendicular slide around the water bank
            val perpX = posX[index] - (dz / dist) * stepLen
            val perpZ = posZ[index] + (dx / dist) * stepLen
            if (!VillageTerrainMath.isBlockedByDeepWater(perpX, perpZ)) {
                rx = perpX
                rz = perpZ
            } else {
                rx = posX[index]
                rz = posZ[index]
            }
        }
        val moved = hypot(rx - posX[index], rz - posZ[index])
        posX[index] = rx
        posZ[index] = rz
        posY[index] = VillageTerrainMath.getWalkableHeight(rx, rz)
        val targetYaw = yawToward(0f, 0f, dx, dz)
        yawDeg[index] = lerpAngleDeg(yawDeg[index], targetYaw, (dt * 7.5f).coerceIn(0f, 1f))
        val denom = (speed * dt).coerceAtLeast(0.0001f)
        speedRatio[index] = (moved / denom).coerceIn(0f, 1f)
        stridePhase[index] += dt * (4.8f + speedRatio[index] * 3.8f)
    }

    private fun yawToward(fx: Float, fz: Float, tx: Float, tz: Float): Float =
        normalizeAngle((atan2((tx - fx).toDouble(), (tz - fz).toDouble()) * 180.0 / PI).toFloat())

    private fun lerpAngleDeg(from: Float, to: Float, alpha: Float): Float {
        var delta = (to - from) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return normalizeAngle(from + delta * alpha)
    }

    private fun normalizeAngle(deg: Float): Float {
        var a = deg % 360f
        if (a < 0f) a += 360f
        return a
    }

    companion object {
        const val WORKER_WALK_SPEED = 2.05f
        const val WORKER_RADIUS_M = 0.36f
        const val ARRIVE_RADIUS_M = 1.65f
        const val BASE_WORK_SEC = 1.9f
        const val DECISION_INTERVAL_SEC = 0.70f
        const val ANTI_STUCK_SEC = 1.5f

        // Courtyard granary/storage drop-off spot near Main House porch
        const val STORAGE_DROP_X = -1.6f
        const val STORAGE_DROP_Z = 18.8f

        private val COURTYARD_HOMES = listOf(
            -5.2f to 16.5f,
            -2.4f to 16.2f,
            1.4f to 15.8f,
            6.8f to 18.2f,
            3.8f to 12.6f,
        )

        private val PATROL_POINTS = listOf(
            -8.2f to 7.4f,
            -8.2f to 1.2f,
            -1.4f to 9.8f,
            6.4f to 16.4f,
            -4.6f to 15.8f,
        )

        fun courtyardHomeFor(index: Int): Pair<Float, Float> = COURTYARD_HOMES[index % COURTYARD_HOMES.size]
    }
}
