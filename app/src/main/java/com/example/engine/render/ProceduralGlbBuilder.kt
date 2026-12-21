package com.example.engine.render

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Lightweight, zero-dependency binary glTF 2.0 (.glb) generator for procedural 3D world geometry
 * (4x outer terrain ring, paved/asphalt roads, terraces, and brick-gold zone gate arches).
 *
 * Produces self-contained GLB buffers using Filament gltfio's built-in UbershaderProvider so
 * zero new `.glb` asset files or `.filamat` shader compiles are required.
 */
class ProceduralGlbBuilder {

    data class MaterialSpec(
        val name: String,
        val r: Float,
        val g: Float,
        val b: Float,
        val a: Float = 1.0f,
        val metallic: Float = 0.0f,
        val roughness: Float = 0.86f,
        val emissiveR: Float = 0.0f,
        val emissiveG: Float = 0.0f,
        val emissiveB: Float = 0.0f,
    )

    private class PrimitiveData(val materialIndex: Int) {
        val positions = ArrayList<Float>()
        val normals = ArrayList<Float>()
        val indices = ArrayList<Int>()
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY

        fun addVertex(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float): Int {
            val idx = positions.size / 3
            positions.add(x)
            positions.add(y)
            positions.add(z)
            normals.add(nx)
            normals.add(ny)
            normals.add(nz)
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (z < minZ) minZ = z
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
            if (z > maxZ) maxZ = z
            return idx
        }

        fun addTriangle(a: Int, b: Int, c: Int) {
            indices.add(a)
            indices.add(b)
            indices.add(c)
        }
    }

    private val materials = ArrayList<MaterialSpec>()
    private val primitives = ArrayList<PrimitiveData>()

    fun addMaterial(spec: MaterialSpec): Int {
        val idx = materials.size
        materials.add(spec)
        return idx
    }

    private fun primitiveFor(materialIndex: Int): PrimitiveData {
        primitives.firstOrNull { it.materialIndex == materialIndex }?.let { return it }
        val p = PrimitiveData(materialIndex)
        primitives.add(p)
        return p
    }

    /**
     * Adds an upward-facing quad (`(x0,y0,z0)` -> `(x1,y1,z1)` -> `(x2,y2,z2)` -> `(x3,y3,z3)`)
     * wound counter-clockwise when viewed from above (`+Y`).
     */
    fun addQuadUp(
        materialIndex: Int,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
    ) {
        val ux = x1 - x0
        val uy = y1 - y0
        val uz = z1 - z0
        val vx = x2 - x0
        val vy = y2 - y0
        val vz = z2 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 1e-5f) {
            nx /= len
            ny /= len
            nz /= len
        } else {
            nx = 0f; ny = 1f; nz = 0f
        }
        // Ensure upward orientation
        if (ny < 0f) {
            nx = -nx; ny = -ny; nz = -nz
            val p = primitiveFor(materialIndex)
            val i0 = p.addVertex(x0, y0, z0, nx, ny, nz)
            val i1 = p.addVertex(x1, y1, z1, nx, ny, nz)
            val i2 = p.addVertex(x2, y2, z2, nx, ny, nz)
            val i3 = p.addVertex(x3, y3, z3, nx, ny, nz)
            p.addTriangle(i0, i2, i1)
            p.addTriangle(i0, i3, i2)
        } else {
            val p = primitiveFor(materialIndex)
            val i0 = p.addVertex(x0, y0, z0, nx, ny, nz)
            val i1 = p.addVertex(x1, y1, z1, nx, ny, nz)
            val i2 = p.addVertex(x2, y2, z2, nx, ny, nz)
            val i3 = p.addVertex(x3, y3, z3, nx, ny, nz)
            p.addTriangle(i0, i1, i2)
            p.addTriangle(i0, i2, i3)
        }
    }

    /**
     * Adds a horizontal axis-aligned flat slab at elevation [y] (with optional slight thickness
     * skirt skipped for terrain-hugging pads).
     */
    fun addFlatRect(
        materialIndex: Int,
        minX: Float,
        maxX: Float,
        minZ: Float,
        maxZ: Float,
        y: Float,
    ) {
        addQuadUp(
            materialIndex,
            minX, y, maxZ,
            maxX, y, maxZ,
            maxX, y, minZ,
            minX, y, minZ,
        )
    }

    /**
     * Adds a solid axis-aligned box with proper per-face flat normals.
     */
    fun addBox(
        materialIndex: Int,
        cx: Float,
        cy: Float,
        cz: Float,
        sizeX: Float,
        sizeY: Float,
        sizeZ: Float,
    ) {
        val hx = sizeX * 0.5f
        val hy = sizeY * 0.5f
        val hz = sizeZ * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz
        val p = primitiveFor(materialIndex)

        fun face(
            nx: Float, ny: Float, nz: Float,
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            dx: Float, dy: Float, dz: Float,
            ex: Float, ey: Float, ez: Float,
        ) {
            val i0 = p.addVertex(ax, ay, az, nx, ny, nz)
            val i1 = p.addVertex(bx, by, bz, nx, ny, nz)
            val i2 = p.addVertex(dx, dy, dz, nx, ny, nz)
            val i3 = p.addVertex(ex, ey, ez, nx, ny, nz)
            p.addTriangle(i0, i1, i2)
            p.addTriangle(i0, i2, i3)
        }

        // +Y top
        face(0f, 1f, 0f, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0)
        // -Y bottom
        face(0f, -1f, 0f, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1)
        // +Z front
        face(0f, 0f, 1f, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1)
        // -Z back
        face(0f, 0f, -1f, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0)
        // +X right
        face(1f, 0f, 0f, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1)
        // -X left
        face(-1f, 0f, 0f, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0)
    }

    /**
     * Serializes accumulated meshes into a valid little-endian direct [ByteBuffer] GLB v2 asset.
     */
    fun buildGlbDirectBuffer(): ByteBuffer {
        val bin = ByteArrayOutputStream()
        val bufferViews = JSONArray()
        val accessors = JSONArray()
        val primArray = JSONArray()

        fun align4() {
            while (bin.size() % 4 != 0) bin.write(0)
        }

        fun writeFloats(values: List<Float>): Int {
            align4()
            val offset = bin.size()
            val bb = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (v in values) bb.putFloat(v)
            val bytes = bb.array()
            bin.write(bytes)
            val bvIndex = bufferViews.length()
            bufferViews.put(
                JSONObject()
                    .put("buffer", 0)
                    .put("byteOffset", offset)
                    .put("byteLength", bytes.size)
                    .put("target", 34962) // ARRAY_BUFFER
            )
            return bvIndex
        }

        fun writeIndices(values: List<Int>): Int {
            align4()
            val offset = bin.size()
            val bb = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (v in values) bb.putInt(v)
            val bytes = bb.array()
            bin.write(bytes)
            val bvIndex = bufferViews.length()
            bufferViews.put(
                JSONObject()
                    .put("buffer", 0)
                    .put("byteOffset", offset)
                    .put("byteLength", bytes.size)
                    .put("target", 34963) // ELEMENT_ARRAY_BUFFER
            )
            return bvIndex
        }

        for (prim in primitives) {
            if (prim.indices.isEmpty()) continue
            val posBv = writeFloats(prim.positions)
            val normBv = writeFloats(prim.normals)
            val idxBv = writeIndices(prim.indices)
            val vertCount = prim.positions.size / 3

            val posAcc = accessors.length()
            accessors.put(
                JSONObject()
                    .put("bufferView", posBv)
                    .put("componentType", 5126) // FLOAT
                    .put("count", vertCount)
                    .put("type", "VEC3")
                    .put("min", JSONArray(listOf(prim.minX, prim.minY, prim.minZ)))
                    .put("max", JSONArray(listOf(prim.maxX, prim.maxY, prim.maxZ)))
            )

            val normAcc = accessors.length()
            accessors.put(
                JSONObject()
                    .put("bufferView", normBv)
                    .put("componentType", 5126) // FLOAT
                    .put("count", vertCount)
                    .put("type", "VEC3")
            )

            val idxAcc = accessors.length()
            accessors.put(
                JSONObject()
                    .put("bufferView", idxBv)
                    .put("componentType", 5125) // UNSIGNED_INT
                    .put("count", prim.indices.size)
                    .put("type", "SCALAR")
            )

            primArray.put(
                JSONObject()
                    .put(
                        "attributes",
                        JSONObject()
                            .put("POSITION", posAcc)
                            .put("NORMAL", normAcc)
                    )
                    .put("indices", idxAcc)
                    .put("material", prim.materialIndex)
            )
        }

        align4()
        val binBytes = bin.toByteArray()

        val matArray = JSONArray()
        for (m in materials) {
            val matObj = JSONObject()
                .put("name", m.name)
                .put(
                    "pbrMetallicRoughness",
                    JSONObject()
                        .put("baseColorFactor", JSONArray(listOf(m.r, m.g, m.b, m.a)))
                        .put("metallicFactor", m.metallic)
                        .put("roughnessFactor", m.roughness)
                )
            if (m.emissiveR > 0f || m.emissiveG > 0f || m.emissiveB > 0f) {
                matObj.put("emissiveFactor", JSONArray(listOf(m.emissiveR, m.emissiveG, m.emissiveB)))
            }
            matArray.put(matObj)
        }

        val root = JSONObject()
            .put("asset", JSONObject().put("version", "2.0").put("generator", "AmarGramProcedural"))
            .put("scene", 0)
            .put("scenes", JSONArray().put(JSONObject().put("nodes", JSONArray().put(0))))
            .put("nodes", JSONArray().put(JSONObject().put("mesh", 0)))
            .put("meshes", JSONArray().put(JSONObject().put("primitives", primArray)))
            .put("materials", matArray)
            .put("buffers", JSONArray().put(JSONObject().put("byteLength", binBytes.size)))
            .put("bufferViews", bufferViews)
            .put("accessors", accessors)

        var jsonBytes = root.toString().toByteArray(Charsets.UTF_8)
        val jsonPad = (4 - (jsonBytes.size % 4)) % 4
        if (jsonPad > 0) {
            val padded = ByteArray(jsonBytes.size + jsonPad) { 0x20 }
            System.arraycopy(jsonBytes, 0, padded, 0, jsonBytes.size)
            jsonBytes = padded
        }

        val totalLength = 12 + 8 + jsonBytes.size + 8 + binBytes.size
        val out = ByteBuffer.allocateDirect(totalLength).order(ByteOrder.LITTLE_ENDIAN)
        // GLB Header
        out.putInt(0x46546C67) // magic "glTF"
        out.putInt(2)          // version 2
        out.putInt(totalLength)
        // JSON Chunk
        out.putInt(jsonBytes.size)
        out.putInt(0x4E4F534A) // "JSON"
        out.put(jsonBytes)
        // BIN Chunk
        out.putInt(binBytes.size)
        out.putInt(0x004E4942) // "BIN\0"
        out.put(binBytes)
        out.flip()
        return out
    }
}
