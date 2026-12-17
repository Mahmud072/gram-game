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

    fun isFiniteMatrix(m: FloatArray?): Boolean {
        if (m == null || m.size < 16) return false
        for (i in 0 until 16) {
            if (!m[i].isFinite()) return false
        }
        return true
    }

    /**
     * Builds a right-handed column-major matrix mapping a unit +Y cylinder (y in 0..1)
     * from point A to point B with uniform radial thickness scale [radiusScale].
     * Returns false and writes a zero-scale matrix if the segment is degenerate or non-finite.
     */
    fun trsSegment(
        ax: Float,
        ay: Float,
        az: Float,
        bx: Float,
        by: Float,
        bz: Float,
        radiusScale: Float = 1f,
        out: FloatArray = FloatArray(16),
    ): Boolean {
        val dx = bx - ax
        val dy = by - ay
        val dz = bz - az
        val lenSq = dx * dx + dy * dy + dz * dz
        if (!lenSq.isFinite() || lenSq < 1e-8f || !radiusScale.isFinite()) {
            for (i in 0 until 15) out[i] = 0f
            out[15] = 1f
            return false
        }
        val len = kotlin.math.sqrt(lenSq)
        val uyx = dx / len
        val uyy = dy / len
        val uyz = dz / len

        val refX: Float
        val refY: Float
        val refZ: Float
        if (kotlin.math.abs(uyy) < 0.92f) {
            refX = 0f; refY = 1f; refZ = 0f
        } else {
            refX = 1f; refY = 0f; refZ = 0f
        }
        // ux = normalize(uy x ref)
        var uxx = uyy * refZ - uyz * refY
        var uxy = uyz * refX - uyx * refZ
        var uxz = uyx * refY - uyy * refX
        val uxLen = kotlin.math.sqrt(uxx * uxx + uxy * uxy + uxz * uxz).coerceAtLeast(1e-6f)
        uxx /= uxLen; uxy /= uxLen; uxz /= uxLen

        // uz = ux x uy (guarantees det([ux, uy, uz]) == +1)
        val uzx = uxy * uyz - uxz * uyy
        val uzy = uxz * uyx - uxx * uyz
        val uzz = uxx * uyy - uxy * uyx

        val r = radiusScale.coerceAtLeast(0.01f)
        out[0] = uxx * r; out[1] = uxy * r; out[2] = uxz * r; out[3] = 0f
        out[4] = dx; out[5] = dy; out[6] = dz; out[7] = 0f
        out[8] = uzx * r; out[9] = uzy * r; out[10] = uzz * r; out[11] = 0f
        out[12] = ax; out[13] = ay; out[14] = az; out[15] = 1f
        return true
    }
}
