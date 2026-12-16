package com.example.engine.render

import kotlin.math.cos
import kotlin.math.sin

/**
 * Column-major 4x4 transform matrix builders compatible with Filament's TransformManager.
 */
object Matrix4Util {
    fun trsYaw(
        tx: Float,
        ty: Float,
        tz: Float,
        yawDegrees: Float = 0f,
        scale: Float = 1f,
        out: FloatArray = FloatArray(16),
    ): FloatArray {
        val rad = Math.toRadians(yawDegrees.toDouble())
        val c = cos(rad).toFloat() * scale
        val s = sin(rad).toFloat() * scale
        out[0] = c; out[4] = 0f; out[8] = s; out[12] = tx
        out[1] = 0f; out[5] = scale; out[9] = 0f; out[13] = ty
        out[2] = -s; out[6] = 0f; out[10] = c; out[14] = tz
        out[3] = 0f; out[7] = 0f; out[11] = 0f; out[15] = 1f
        return out
    }

    fun trsRotX(
        tx: Float,
        ty: Float,
        tz: Float,
        rotXRad: Float,
        rotYRad: Float = 0f,
        rotZRad: Float = 0f,
        out: FloatArray = FloatArray(16),
        scale: Float = 1f,
    ): FloatArray {
        val cx = cos(rotXRad); val sx = sin(rotXRad)
        val cy = cos(rotYRad); val sy = sin(rotYRad)
        val cz = cos(rotZRad); val sz = sin(rotZRad)

        // R = Ry * Rx * Rz (column-major)
        out[0] = (cy * cz + sy * sx * sz) * scale
        out[1] = (cx * sz) * scale
        out[2] = (-sy * cz + cy * sx * sz) * scale
        out[3] = 0f

        out[4] = (-cy * sz + sy * sx * cz) * scale
        out[5] = (cx * cz) * scale
        out[6] = (sy * sz + cy * sx * cz) * scale
        out[7] = 0f

        out[8] = (sy * cx) * scale
        out[9] = (-sx) * scale
        out[10] = (cy * cx) * scale
        out[11] = 0f

        out[12] = tx
        out[13] = ty
        out[14] = tz
        out[15] = 1f
        return out
    }

    fun multiply(
        a: FloatArray,
        b: FloatArray,
        out: FloatArray = FloatArray(16),
    ): FloatArray {
        for (col in 0 until 4) {
            val b0 = b[col * 4]
            val b1 = b[col * 4 + 1]
            val b2 = b[col * 4 + 2]
            val b3 = b[col * 4 + 3]
            out[col * 4] = a[0] * b0 + a[4] * b1 + a[8] * b2 + a[12] * b3
            out[col * 4 + 1] = a[1] * b0 + a[5] * b1 + a[9] * b2 + a[13] * b3
            out[col * 4 + 2] = a[2] * b0 + a[6] * b1 + a[10] * b2 + a[14] * b3
            out[col * 4 + 3] = a[3] * b0 + a[7] * b1 + a[11] * b2 + a[15] * b3
        }
        return out
    }
}
