package com.example.engine.render

import com.example.domain.CharacterSlotConfigCodec
import kotlin.math.cos
import kotlin.math.sin

/**
 * Local-space scale, grounding/centering offset, and yaw adjustment applied to externally imported
 * `.glb` character models so exports authored in meters, centimeters, or millimeters stand cleanly
 * on the village ground and face forward. Built-in starter characters always use [IDENTITY].
 */
data class RigNormalization(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val offsetZ: Float = 0f,
    val yawOffsetDeg: Float = 0f,
) {
    companion object {
        val IDENTITY = RigNormalization()
    }
}

object CharacterRigNormalizer {
    private const val MIN_RAW_HEIGHT = 1e-4f
    private const val MIN_SCALE = 0.0005f
    private const val MAX_SCALE = 100f

    fun computeFromBounds(
        centerX: Float,
        centerY: Float,
        centerZ: Float,
        halfX: Float,
        halfY: Float,
        halfZ: Float,
        targetHeightMeters: Float,
        heightMultiplier: Float = 1.0f,
        yawOffsetDeg: Float = 0f,
    ): RigNormalization {
        if (!centerX.isFinite() || !centerY.isFinite() || !centerZ.isFinite() ||
            !halfX.isFinite() || !halfY.isFinite() || !halfZ.isFinite() ||
            !targetHeightMeters.isFinite() || targetHeightMeters <= 0f
        ) {
            return RigNormalization.IDENTITY
        }
        val rawHeight = kotlin.math.abs(halfY) * 2f
        if (rawHeight < MIN_RAW_HEIGHT) {
            return RigNormalization.IDENTITY
        }
        val safeMult = CharacterSlotConfigCodec.sanitizeHeightMultiplier(heightMultiplier)
        val scale = ((targetHeightMeters * safeMult) / rawHeight).coerceIn(MIN_SCALE, MAX_SCALE)
        val minY = centerY - kotlin.math.abs(halfY)
        val safeYaw = if (yawOffsetDeg.isFinite()) {
            (((yawOffsetDeg % 360f) + 360f) % 360f)
        } else {
            0f
        }
        return RigNormalization(
            scale = scale,
            offsetX = -centerX * scale,
            offsetY = -minY * scale,
            offsetZ = -centerZ * scale,
            yawOffsetDeg = safeYaw,
        )
    }

    /**
     * Composes `T(world) * Ry(worldYaw + yawOffset) * T(offset) * S(scale)` into a column-major 4x4
     * matrix so rotated custom models remain centered over `(worldX, worldZ)` and grounded at `worldY`.
     */
    fun composeWorldTransform(
        worldX: Float,
        worldY: Float,
        worldZ: Float,
        worldYawDeg: Float,
        norm: RigNormalization,
        out: FloatArray = FloatArray(16),
    ): FloatArray {
        val totalYawRad = Math.toRadians((worldYawDeg + norm.yawOffsetDeg).toDouble())
        val c = cos(totalYawRad).toFloat()
        val s = sin(totalYawRad).toFloat()
        val sc = norm.scale

        val rx = c * norm.offsetX + s * norm.offsetZ
        val ry = norm.offsetY
        val rz = -s * norm.offsetX + c * norm.offsetZ

        out[0] = c * sc; out[4] = 0f; out[8] = s * sc; out[12] = worldX + rx
        out[1] = 0f; out[5] = sc; out[9] = 0f; out[13] = worldY + ry
        out[2] = -s * sc; out[6] = 0f; out[10] = c * sc; out[14] = worldZ + rz
        out[3] = 0f; out[7] = 0f; out[11] = 0f; out[15] = 1f
        return out
    }
}
