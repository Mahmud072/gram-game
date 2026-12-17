package com.example

import com.example.engine.render.CharacterAnimator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.util.jar.JarFile

class ConstructorInitOrderAndAnimatorTest {

    @Test
    fun extractBindTranslation_returnsMatrixTranslationOrSafeDefaults() {
        val valid = FloatArray(16).apply {
            this[12] = 0.25f
            this[13] = 0.92f
            this[14] = -0.14f
        }
        assertArrayEquals(
            floatArrayOf(0.25f, 0.92f, -0.14f),
            CharacterAnimator.extractBindTranslation(valid, 1f, 2f, 3f),
            1e-6f
        )

        assertArrayEquals(
            floatArrayOf(1f, 2f, 3f),
            CharacterAnimator.extractBindTranslation(null, 1f, 2f, 3f),
            1e-6f
        )

        assertArrayEquals(
            floatArrayOf(1f, 2f, 3f),
            CharacterAnimator.extractBindTranslation(FloatArray(8), 1f, 2f, 3f),
            1e-6f
        )

        val nonFiniteSamples = listOf(
            12 to Float.NaN,
            13 to Float.POSITIVE_INFINITY,
            14 to Float.NEGATIVE_INFINITY,
            12 to Float.NEGATIVE_INFINITY,
            13 to Float.NaN
        )
        for ((index, badValue) in nonFiniteSamples) {
            val matrix = valid.copyOf().apply { this[index] = badValue }
            assertArrayEquals(
                "Expected fallback defaults for index=$index value=$badValue",
                floatArrayOf(-0.5f, 0.8f, 0.1f),
                CharacterAnimator.extractBindTranslation(matrix, -0.5f, 0.8f, 0.1f),
                1e-6f
            )
        }
    }

    @Test
    fun sanitizeClipDuration_clampsInvalidAndTinyDurations() {
        val min = CharacterAnimator.MIN_CLIP_DURATION_SEC
        assertEquals(0.05f, min, 1e-6f)
        assertEquals(min, CharacterAnimator.sanitizeClipDuration(Float.NaN), 1e-6f)
        assertEquals(min, CharacterAnimator.sanitizeClipDuration(Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(min, CharacterAnimator.sanitizeClipDuration(Float.NEGATIVE_INFINITY), 1e-6f)
        assertEquals(min, CharacterAnimator.sanitizeClipDuration(-2.0f), 1e-6f)
        assertEquals(min, CharacterAnimator.sanitizeClipDuration(0.0f), 1e-6f)
        assertEquals(min, CharacterAnimator.sanitizeClipDuration(0.01f), 1e-6f)
        assertEquals(0.05f, CharacterAnimator.sanitizeClipDuration(0.05f), 1e-6f)
        assertEquals(2.4f, CharacterAnimator.sanitizeClipDuration(2.4f), 1e-6f)
    }

    @Test
    fun bytecodeScanner_detectsForwardFieldReadThroughConstructorHelper() {
        val sampleResource = BrokenInitOrderSample::class.java.name.replace('.', '/') + ".class"
        val stream = javaClass.classLoader!!.getResourceAsStream(sampleResource)
        requireNotNull(stream) { "Could not load $sampleResource" }
        val violations = stream.use { scanClassBytecode(it) }
        assertTrue(
            "Expected scanner to flag laterScratch forward read, got: $violations",
            violations.any { it.contains("laterScratch") && it.contains("readLater") }
        )
    }

    @Test
    fun bytecodeScanner_allowsProperlyOrderedFieldsBeforeHelper() {
        val sampleResource = ValidInitOrderSample::class.java.name.replace('.', '/') + ".class"
        val stream = javaClass.classLoader!!.getResourceAsStream(sampleResource)
        requireNotNull(stream) { "Could not load $sampleResource" }
        val violations = stream.use { scanClassBytecode(it) }
        assertTrue("Expected zero violations for valid sample, got: $violations", violations.isEmpty())
    }

    @Test
    fun coreAppClasses_haveNoConstructorForwardFieldReads() {
        val packages = listOf(
            "com/example/engine/",
            "com/example/viewmodel/",
            "com/example/data/",
            "com/example/audio/",
            "com/example/domain/",
            "com/example/ui/"
        )
        val anchorClasses = listOf(
            CharacterAnimator::class.java,
            com.example.data.repository.StartupSafetyGuard::class.java,
            com.example.viewmodel.GameViewModel::class.java,
            com.example.MainActivity::class.java
        )
        val appRoots = linkedSetOf<File>()
        for (anchor in anchorClasses) {
            val loc = anchor.protectionDomain?.codeSource?.location ?: continue
            if (loc.protocol == "file") {
                appRoots += File(loc.toURI())
            }
        }
        val discovered = linkedMapOf<String, ByteArray>()
        for (root in appRoots) {
            if (root.isDirectory) {
                collectClassesFromDir("", root, packages, discovered)
            } else if (root.isFile && root.name.endsWith(".jar")) {
                java.util.jar.JarFile(root).use { jar ->
                    val entries = jar.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val name = entry.name
                        if (!entry.isDirectory &&
                            name.endsWith(".class") &&
                            (packages.any { name.startsWith(it) } ||
                                (name.startsWith("com/example/") && '/' !in name.removePrefix("com/example/")))
                        ) {
                            val internalName = name.removeSuffix(".class")
                            if (shouldScanClass(internalName) && internalName !in discovered) {
                                jar.getInputStream(entry).use { discovered[internalName] = it.readBytes() }
                            }
                        }
                    }
                }
            }
        }

        val scannedNames = mutableSetOf<String>()
        val violations = mutableListOf<String>()
        for ((internalName, bytes) in discovered) {
            val fqcn = internalName.replace('/', '.')
            scannedNames += fqcn
            bytes.inputStream().use { input ->
                violations += scanClassBytecode(input)
            }
        }

        assertTrue(
            "Expected at least 30 scanned classes (roots=$appRoots), found ${scannedNames.size}",
            scannedNames.size >= 30
        )
        assertTrue("CharacterAnimator must be scanned", "com.example.engine.render.CharacterAnimator" in scannedNames)
        assertTrue("NpcRenderer must be scanned", "com.example.engine.render.NpcRenderer" in scannedNames)
        assertTrue("FilamentVillageEngine must be scanned", "com.example.engine.render.FilamentVillageEngine" in scannedNames)
        assertTrue("GameViewModel must be scanned", "com.example.viewmodel.GameViewModel" in scannedNames)
        assertTrue(
            "Found ${violations.size} constructor initialization-order violation(s):\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    private fun collectClassesFromDir(
        relativePrefix: String,
        dir: File,
        packages: List<String>,
        out: MutableMap<String, ByteArray>
    ) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            val rel = if (relativePrefix.isEmpty()) child.name else "$relativePrefix/${child.name}"
            if (child.isDirectory) {
                collectClassesFromDir(rel, child, packages, out)
            } else if (child.name.endsWith(".class") &&
                (packages.any { rel.startsWith(it) } ||
                    (rel.startsWith("com/example/") && '/' !in rel.removePrefix("com/example/")))
            ) {
                val internalName = rel.removeSuffix(".class")
                if (shouldScanClass(internalName) && internalName !in out) {
                    out[internalName] = child.readBytes()
                }
            }
        }
    }

    private fun shouldScanClass(internalName: String): Boolean {
        val simple = internalName.substringAfterLast('/')
        if (simple == "R" || simple.startsWith("R\$") || simple == "BuildConfig") return false
        if (simple.endsWith("_Impl") || simple.contains("_Impl\$")) return false
        if (simple.endsWith("_Factory") || simple.endsWith("_MembersInjector")) return false
        return true
    }

    // --- Minimal zero-dependency JVM classfile <init> init-order verifier ---

    private sealed class CpEntry {
        data class Utf8(val value: String) : CpEntry()
        data class ClassInfo(val nameIndex: Int) : CpEntry()
        data class NameAndType(val nameIndex: Int, val descriptorIndex: Int) : CpEntry()
        data class MemberRef(val classIndex: Int, val nameAndTypeIndex: Int) : CpEntry()
        object Other : CpEntry()
    }

    private data class MethodInfo(
        val accessFlags: Int,
        val name: String,
        val descriptor: String,
        val code: ByteArray?
    )

    private fun scanClassBytecode(input: InputStream): List<String> {
        val data = DataInputStream(input)
        val magic = data.readInt()
        if (magic != 0xCAFEBABE.toInt()) return emptyList()
        data.readUnsignedShort() // minor
        data.readUnsignedShort() // major

        val cpCount = data.readUnsignedShort()
        val cp = arrayOfNulls<CpEntry>(cpCount)
        var i = 1
        while (i < cpCount) {
            when (val tag = data.readUnsignedByte()) {
                1 -> cp[i] = CpEntry.Utf8(data.readUTF())
                3, 4 -> {
                    data.readInt()
                    cp[i] = CpEntry.Other
                }
                5, 6 -> {
                    data.readLong()
                    cp[i] = CpEntry.Other
                    i += 1 // takes two constant pool slots
                }
                7 -> cp[i] = CpEntry.ClassInfo(data.readUnsignedShort())
                8, 16, 19, 20 -> {
                    data.readUnsignedShort()
                    cp[i] = CpEntry.Other
                }
                9, 10, 11 -> cp[i] = CpEntry.MemberRef(data.readUnsignedShort(), data.readUnsignedShort())
                12 -> cp[i] = CpEntry.NameAndType(data.readUnsignedShort(), data.readUnsignedShort())
                15 -> {
                    data.readUnsignedByte()
                    data.readUnsignedShort()
                    cp[i] = CpEntry.Other
                }
                17, 18 -> {
                    data.readUnsignedShort()
                    data.readUnsignedShort()
                    cp[i] = CpEntry.Other
                }
                else -> error("Unsupported constant pool tag $tag")
            }
            i += 1
        }

        fun utf8(index: Int): String = (cp.getOrNull(index) as? CpEntry.Utf8)?.value ?: ""
        fun className(index: Int): String {
            val ci = cp.getOrNull(index) as? CpEntry.ClassInfo ?: return ""
            return utf8(ci.nameIndex)
        }
        fun memberRef(index: Int): Triple<String, String, String>? {
            val mr = cp.getOrNull(index) as? CpEntry.MemberRef ?: return null
            val nat = cp.getOrNull(mr.nameAndTypeIndex) as? CpEntry.NameAndType ?: return null
            return Triple(className(mr.classIndex), utf8(nat.nameIndex), utf8(nat.descriptorIndex))
        }

        val classFlags = data.readUnsignedShort()
        val isInterface = (classFlags and 0x0200) != 0
        val isAnnotation = (classFlags and 0x2000) != 0
        val thisClass = className(data.readUnsignedShort())
        data.readUnsignedShort() // superClass

        val interfacesCount = data.readUnsignedShort()
        repeat(interfacesCount) { data.readUnsignedShort() }

        val trackedRefFields = mutableSetOf<String>()
        val fieldsCount = data.readUnsignedShort()
        repeat(fieldsCount) {
            val flags = data.readUnsignedShort()
            val name = utf8(data.readUnsignedShort())
            val desc = utf8(data.readUnsignedShort())
            skipAttributes(data)
            val isStatic = (flags and 0x0008) != 0
            val isSynthetic = (flags and 0x1000) != 0
            if (!isStatic && !isSynthetic && (desc.startsWith("[") || desc.startsWith("L"))) {
                trackedRefFields += name
            }
        }

        if (isInterface || isAnnotation || trackedRefFields.isEmpty()) {
            return emptyList()
        }

        val methods = mutableListOf<MethodInfo>()
        val methodsCount = data.readUnsignedShort()
        repeat(methodsCount) {
            val flags = data.readUnsignedShort()
            val name = utf8(data.readUnsignedShort())
            val desc = utf8(data.readUnsignedShort())
            val code = readCodeAttribute(data, ::utf8)
            methods += MethodInfo(flags, name, desc, code)
        }

        val instanceHelpers = mutableMapOf<String, MethodInfo>()
        for (m in methods) {
            val isStatic = (m.accessFlags and 0x0008) != 0
            val isSyntheticOrBridge = (m.accessFlags and (0x1000 or 0x0040)) != 0
            if (!isStatic && !isSyntheticOrBridge && m.name != "<init>" && m.name != "<clinit>" && m.code != null) {
                instanceHelpers["${m.name}${m.descriptor}"] = m
            }
        }

        val helperReadsCache = mutableMapOf<String, Map<String, String>>()
        fun collectReadsBeforeWrite(
            helperKey: String,
            callChain: String,
            visiting: MutableSet<String>
        ): Map<String, String> {
            helperReadsCache[helperKey]?.let { return it }
            if (!visiting.add(helperKey)) return emptyMap()
            val helper = instanceHelpers[helperKey] ?: return emptyMap()
            val code = helper.code ?: return emptyMap()

            val writtenLocally = mutableSetOf<String>()
            val reads = linkedMapOf<String, String>()
            walkInstructions(code) { _, opcode, u2, prevOpcode ->
                when (opcode) {
                    0xB5 -> { // putfield
                        val ref = memberRef(u2)
                        if (ref != null && ref.first == thisClass) {
                            writtenLocally += ref.second
                        }
                    }
                    0xB4 -> { // getfield
                        val ref = memberRef(u2)
                        if (ref != null &&
                            ref.first == thisClass &&
                            prevOpcode == 0x2A && // aload_0
                            ref.second in trackedRefFields &&
                            ref.second !in writtenLocally
                        ) {
                            reads.putIfAbsent(ref.second, callChain)
                        }
                    }
                    0xB6, 0xB7 -> { // invokevirtual, invokespecial
                        val ref = memberRef(u2)
                        if (ref != null && ref.first == thisClass && ref.second != "<init>") {
                            val targetKey = "${ref.second}${ref.third}"
                            val nested = collectReadsBeforeWrite(
                                targetKey,
                                "$callChain -> ${ref.second}",
                                visiting
                            )
                            for ((field, chain) in nested) {
                                if (field !in writtenLocally) {
                                    reads.putIfAbsent(field, chain)
                                }
                            }
                        }
                    }
                }
            }
            visiting.remove(helperKey)
            if (visiting.isEmpty()) {
                helperReadsCache[helperKey] = reads
            }
            return reads
        }

        val violations = mutableListOf<String>()
        for (ctor in methods) {
            if (ctor.name != "<init>") continue
            val isSynthetic = (ctor.accessFlags and 0x1000) != 0
            val code = ctor.code ?: continue
            if (isSynthetic) continue

            val fieldsWrittenInCtor = mutableSetOf<String>()
            walkInstructions(code) { _, opcode, u2, _ ->
                if (opcode == 0xB5) { // putfield
                    val ref = memberRef(u2)
                    if (ref != null && ref.first == thisClass && ref.second in trackedRefFields) {
                        fieldsWrittenInCtor += ref.second
                    }
                }
            }
            if (fieldsWrittenInCtor.isEmpty()) continue

            val initialized = mutableSetOf<String>()
            val reported = mutableSetOf<String>()
            walkInstructions(code) { pc, opcode, u2, prevOpcode ->
                when (opcode) {
                    0xB5 -> { // putfield
                        val ref = memberRef(u2)
                        if (ref != null && ref.first == thisClass) {
                            initialized += ref.second
                        }
                    }
                    0xB7 -> { // invokespecial
                        val ref = memberRef(u2)
                        if (ref != null && ref.first == thisClass) {
                            if (ref.second == "<init>") {
                                // Delegating constructor initializes all instance fields declared by the target.
                                initialized.addAll(trackedRefFields)
                            } else {
                                val targetKey = "${ref.second}${ref.third}"
                                val reads = collectReadsBeforeWrite(targetKey, ref.second, mutableSetOf())
                                for ((field, chain) in reads) {
                                    if (field in fieldsWrittenInCtor && field !in initialized) {
                                        val key = "$field@$chain"
                                        if (reported.add(key)) {
                                            violations += "${thisClass.replace('/', '.')}.<init>${ctor.descriptor} " +
                                                "at pc=$pc reads uninitialized field '$field' via $chain()"
                                        }
                                    }
                                }
                            }
                        }
                    }
                    0xB6 -> { // invokevirtual
                        val ref = memberRef(u2)
                        if (ref != null && ref.first == thisClass && ref.second != "<init>") {
                            val targetKey = "${ref.second}${ref.third}"
                            val reads = collectReadsBeforeWrite(targetKey, ref.second, mutableSetOf())
                            for ((field, chain) in reads) {
                                if (field in fieldsWrittenInCtor && field !in initialized) {
                                    val key = "$field@$chain"
                                    if (reported.add(key)) {
                                        violations += "${thisClass.replace('/', '.')}.<init>${ctor.descriptor} " +
                                            "at pc=$pc reads uninitialized field '$field' via $chain()"
                                    }
                                }
                            }
                        }
                    }
                    0xB4 -> { // getfield
                        val ref = memberRef(u2)
                        if (ref != null &&
                            ref.first == thisClass &&
                            prevOpcode == 0x2A && // aload_0
                            ref.second in fieldsWrittenInCtor &&
                            ref.second !in initialized
                        ) {
                            if (reported.add(ref.second)) {
                                violations += "${thisClass.replace('/', '.')}.<init>${ctor.descriptor} " +
                                    "at pc=$pc directly reads uninitialized field '${ref.second}'"
                            }
                        }
                    }
                }
            }
        }
        return violations
    }

    private fun skipAttributes(data: DataInputStream) {
        val count = data.readUnsignedShort()
        repeat(count) {
            data.readUnsignedShort() // nameIndex
            val length = data.readInt()
            skipExact(data, length)
        }
    }

    private fun readCodeAttribute(data: DataInputStream, utf8: (Int) -> String): ByteArray? {
        var code: ByteArray? = null
        val count = data.readUnsignedShort()
        repeat(count) {
            val name = utf8(data.readUnsignedShort())
            val length = data.readInt()
            if (name == "Code") {
                data.readUnsignedShort() // maxStack
                data.readUnsignedShort() // maxLocals
                val codeLength = data.readInt()
                val bytes = ByteArray(codeLength)
                data.readFully(bytes)
                code = bytes
                val remaining = length - 8 - codeLength
                skipExact(data, remaining)
            } else {
                skipExact(data, length)
            }
        }
        return code
    }

    private fun skipExact(data: DataInputStream, count: Int) {
        var remaining = count.toLong()
        while (remaining > 0) {
            val skipped = data.skip(remaining)
            if (skipped <= 0) {
                if (data.read() == -1) error("Unexpected EOF while skipping $remaining bytes")
                remaining -= 1
            } else {
                remaining -= skipped
            }
        }
    }

    private inline fun walkInstructions(
        code: ByteArray,
        visitor: (pc: Int, opcode: Int, u2Operand: Int, prevOpcode: Int) -> Unit
    ) {
        var pc = 0
        var prevOpcode = -1
        while (pc < code.size) {
            val opcode = code[pc].toInt() and 0xFF
            val u2 = if (pc + 2 < code.size) readU2(code, pc + 1) else 0
            visitor(pc, opcode, u2, prevOpcode)
            val length = when (opcode) {
                0x10, 0x12, in 0x15..0x19, in 0x36..0x3A, 0xA9, 0xBC -> 2
                0x11, 0x13, 0x14, 0x84, in 0x99..0xA8, in 0xB2..0xB8, 0xBB, 0xBD, 0xC0, 0xC1, 0xC6, 0xC7 -> 3
                0xC5 -> 4
                0xB9, 0xBA, 0xC8, 0xC9 -> 5
                0xC4 -> {
                    val sub = code[pc + 1].toInt() and 0xFF
                    if (sub == 0x84) 6 else 4
                }
                0xAA -> { // tableswitch
                    val pad = (4 - ((pc + 1) % 4)) % 4
                    val base = pc + 1 + pad
                    val low = readS4(code, base + 4)
                    val high = readS4(code, base + 8)
                    val tableBytes = (high - low + 1) * 4
                    (base + 12 + tableBytes) - pc
                }
                0xAB -> { // lookupswitch
                    val pad = (4 - ((pc + 1) % 4)) % 4
                    val base = pc + 1 + pad
                    val npairs = readS4(code, base + 4)
                    (base + 8 + npairs * 8) - pc
                }
                else -> 1
            }
            prevOpcode = opcode
            pc += length
        }
    }

    private fun readU2(code: ByteArray, offset: Int): Int =
        ((code[offset].toInt() and 0xFF) shl 8) or (code[offset + 1].toInt() and 0xFF)

    private fun readS4(code: ByteArray, offset: Int): Int =
        ((code[offset].toInt() and 0xFF) shl 24) or
            ((code[offset + 1].toInt() and 0xFF) shl 16) or
            ((code[offset + 2].toInt() and 0xFF) shl 8) or
            (code[offset + 3].toInt() and 0xFF)
}

@Suppress("unused")
private class BrokenInitOrderSample {
    val early: Float = readLater()
    private val laterScratch: FloatArray = FloatArray(16)
    private fun readLater(): Float = laterScratch[0]
}

@Suppress("unused")
private class ValidInitOrderSample {
    private val earlierScratch: FloatArray = FloatArray(16)
    val safe: Float = readEarlier()
    private fun readEarlier(): Float = earlierScratch[0]
}
