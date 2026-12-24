package com.example

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lightweight pure-Kotlin ONNX protobuf inspector to verify the bundled
 * dpdfnet2_48khz_hr.onnx input/output tensor names, ranks, shapes, and metadata.
 */
class OnnxModelInspectorTest {

    @Test
    fun verifyBundledDpdfNetOnnxSignature() {
        val modelFile = listOf(
            File("src/main/assets/models/dpdfnet2_48khz_hr.onnx"),
            File("app/src/main/assets/models/dpdfnet2_48khz_hr.onnx"),
        ).firstOrNull { it.exists() }

        assertTrue("Expected dpdfnet2_48khz_hr.onnx in assets/models/", modelFile != null && modelFile.length() > 1_000_000L)
        val bytes = modelFile!!.readBytes()
        val info = parseOnnxModelProto(bytes)
        val specInput = info.inputs.firstOrNull { it.name == "spec" }
        val stateInput = info.inputs.firstOrNull { it.name == "state_in" }
        assertTrue("Expected spec [1, 1, 481, 2]", specInput?.dims == listOf("1", "1", "481", "2"))
        assertTrue("Expected 1D state_in [56436]", stateInput?.dims == listOf("56436"))
        assertTrue("Expected spec_e output", info.outputs.any { it.name == "spec_e" })
        assertTrue("Expected state_out output", info.outputs.any { it.name == "state_out" })
        assertTrue("Expected 481 erb_norm_init floats", (info.metadata["erb_norm_init"]?.split(",")?.size ?: 0) == 481)
        assertTrue("Expected 96 spec_norm_init floats", (info.metadata["spec_norm_init"]?.split(",")?.size ?: 0) == 96)
        assertTrue("Expected internal wnorm input scaling", info.stateSlices.any { it.contains("Mul([spec, wnorm]") })
        assertTrue("Expected internal inv_wnorm output scaling", info.stateSlices.any { it.contains("inv_wnorm] -> [spec_e])") })
    }

    private data class TensorSpec(val name: String, val elemType: Int, val dims: List<String>)
    private data class ModelInfo(
        val irVersion: Long,
        val producer: String,
        val metadata: Map<String, String>,
        val inputs: List<TensorSpec>,
        val outputs: List<TensorSpec>,
        val stateSlices: List<String>,
    )

    private class ProtoReader(private val data: ByteArray, private var pos: Int = 0, private val end: Int = data.size) {
        fun hasNext(): Boolean = pos < end
        fun readVarint(): Long {
            var shift = 0
            var result = 0L
            while (pos < end) {
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            return result
        }
        fun readBytes(): ByteArray {
            val len = readVarint().toInt()
            val out = data.copyOfRange(pos, (pos + len).coerceAtMost(end))
            pos += len
            return out
        }
        fun readFixed32Float(): Float {
            if (pos + 4 > end) { pos = end; return 0f }
            val v = java.nio.ByteBuffer.wrap(data, pos, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).float
            pos += 4
            return v
        }
        fun skipField(wireType: Int) {
            when (wireType) {
                0 -> readVarint()
                1 -> pos += 8
                2 -> { val len = readVarint().toInt(); pos += len }
                5 -> pos += 4
                else -> pos = end
            }
        }
    }

    private fun parseOnnxModelProto(data: ByteArray): ModelInfo {
        val r = ProtoReader(data)
        var irVersion = 0L
        var producer = ""
        val metadata = LinkedHashMap<String, String>()
        val inputs = mutableListOf<TensorSpec>()
        val outputs = mutableListOf<TensorSpec>()
        val stateSlices = mutableListOf<String>()

        while (r.hasNext()) {
            val tag = r.readVarint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            when (field) {
                1 -> irVersion = r.readVarint()
                2 -> producer = String(r.readBytes(), Charsets.UTF_8)
                7 -> { // GraphProto
                    val gBytes = r.readBytes()
                    parseGraphProto(gBytes, inputs, outputs, stateSlices)
                }
                14 -> { // StringStringEntryProto metadata_props
                    val mBytes = r.readBytes()
                    val (k, v) = parseStringStringEntry(mBytes)
                    metadata[k] = v
                }
                else -> r.skipField(wire)
            }
        }
        return ModelInfo(irVersion, producer, metadata, inputs, outputs, stateSlices)
    }

    private fun parseStringStringEntry(data: ByteArray): Pair<String, String> {
        val r = ProtoReader(data)
        var k = ""
        var v = ""
        while (r.hasNext()) {
            val tag = r.readVarint().toInt()
            when (tag ushr 3) {
                1 -> k = String(r.readBytes(), Charsets.UTF_8)
                2 -> v = String(r.readBytes(), Charsets.UTF_8)
                else -> r.skipField(tag and 7)
            }
        }
        return k to v
    }

    private fun parseGraphProto(
        data: ByteArray,
        inputs: MutableList<TensorSpec>,
        outputs: MutableList<TensorSpec>,
        stateSlices: MutableList<String>,
    ) {
        val r = ProtoReader(data)
        val initializers = HashSet<String>()
        val rawInputs = mutableListOf<TensorSpec>()
        val intConstants = HashMap<String, List<Long>>()
        val pendingNodes = mutableListOf<Triple<String, List<String>, List<String>>>()

        while (r.hasNext()) {
            val tag = r.readVarint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            when (field) {
                1 -> { // NodeProto
                    val nBytes = r.readBytes()
                    val (op, nIn, nOut, constVal) = parseNodeProto(nBytes)
                    if (op == "Constant" && nOut.isNotEmpty() && constVal.isNotEmpty()) {
                        intConstants[nOut[0]] = constVal
                    }
                    if (nIn.contains("state_in") || nOut.contains("state_out") || nIn.contains("spec") || nOut.contains("spec_e")) {
                        pendingNodes.add(Triple(op, nIn, nOut))
                    }
                }
                5 -> { // initializer TensorProto
                    val tBytes = r.readBytes()
                    val (name, vals) = extractTensorProtoNameAndInts(tBytes)
                    if (name.isNotEmpty()) {
                        initializers.add(name)
                        if (vals.isNotEmpty()) intConstants[name] = vals
                    }
                    val fVal = extractScalarFloat(tBytes)
                    if (name.isNotEmpty() && fVal != null) {
                        stateSlices.add("FLOAT_INIT($name=$fVal)")
                    }
                }
                11 -> rawInputs.add(parseValueInfoProto(r.readBytes()))
                12 -> outputs.add(parseValueInfoProto(r.readBytes()))
                else -> r.skipField(wire)
            }
        }
        inputs.addAll(rawInputs.filter { it.name !in initializers })
        for ((op, nIn, nOut) in pendingNodes) {
            val resolved = nIn.map { inp -> intConstants[inp]?.let { "$inp=$it" } ?: inp }
            stateSlices.add("$op($resolved -> $nOut)")
        }
    }

    private fun extractScalarFloat(data: ByteArray): Float? {
        val r = ProtoReader(data)
        var dataType = 0
        var floatVal: Float? = null
        var rawData: ByteArray? = null
        while (r.hasNext()) {
            val tag = r.readVarint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            when {
                field == 2 && wire == 0 -> dataType = r.readVarint().toInt()
                field == 4 && wire == 5 -> { // float_data unpacked (fixed32)
                    floatVal = r.readFixed32Float()
                }
                field == 4 && wire == 2 -> { // float_data packed
                    val b = r.readBytes()
                    if (b.size == 4) floatVal = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).float
                }
                field == 9 && wire == 2 -> rawData = r.readBytes()
                else -> r.skipField(wire)
            }
        }
        if (floatVal != null) return floatVal
        if (dataType == 1 && rawData != null && rawData.size == 4) {
            return java.nio.ByteBuffer.wrap(rawData).order(java.nio.ByteOrder.LITTLE_ENDIAN).float
        }
        return null
    }

    private data class ParsedNode(
        val op: String,
        val inputs: List<String>,
        val outputs: List<String>,
        val constInts: List<Long>,
    )

    private fun parseNodeProto(data: ByteArray): ParsedNode {
        val r = ProtoReader(data)
        val nIn = mutableListOf<String>()
        val nOut = mutableListOf<String>()
        var op = ""
        val constInts = mutableListOf<Long>()
        while (r.hasNext()) {
            val tag = r.readVarint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            when (field) {
                1 -> nIn.add(String(r.readBytes(), Charsets.UTF_8))
                2 -> nOut.add(String(r.readBytes(), Charsets.UTF_8))
                4 -> op = String(r.readBytes(), Charsets.UTF_8)
                5 -> { // AttributeProto: field 5 is TensorProto t
                    val ar = ProtoReader(r.readBytes())
                    while (ar.hasNext()) {
                        val atag = ar.readVarint().toInt()
                        if ((atag ushr 3) == 5 && (atag and 7) == 2) {
                            val (_, vals) = extractTensorProtoNameAndInts(ar.readBytes())
                            constInts.addAll(vals)
                        } else {
                            ar.skipField(atag and 7)
                        }
                    }
                }
                else -> r.skipField(wire)
            }
        }
        return ParsedNode(op, nIn, nOut, constInts)
    }

    private fun extractTensorProtoNameAndInts(data: ByteArray): Pair<String, List<Long>> {
        val r = ProtoReader(data)
        var name = ""
        var dataType = 0
        val ints = mutableListOf<Long>()
        var rawData: ByteArray? = null
        while (r.hasNext()) {
            val tag = r.readVarint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            when {
                field == 2 && wire == 0 -> dataType = r.readVarint().toInt()
                field == 7 && wire == 0 -> ints.add(r.readVarint())
                field == 7 && wire == 2 -> {
                    val pr = ProtoReader(r.readBytes())
                    while (pr.hasNext()) ints.add(pr.readVarint())
                }
                field == 8 && wire == 2 -> name = String(r.readBytes(), Charsets.UTF_8)
                field == 9 && wire == 2 -> rawData = r.readBytes()
                else -> r.skipField(wire)
            }
        }
        if (ints.isEmpty() && rawData != null && dataType == 7 && rawData.size <= 32) {
            val bb = java.nio.ByteBuffer.wrap(rawData).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            while (bb.remaining() >= 8) ints.add(bb.long)
        }
        return name to ints
    }

    private fun parseValueInfoProto(data: ByteArray): TensorSpec {
        val r = ProtoReader(data)
        var name = ""
        var elemType = 0
        val dims = mutableListOf<String>()
        while (r.hasNext()) {
            val tag = r.readVarint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            when (field) {
                1 -> name = String(r.readBytes(), Charsets.UTF_8)
                2 -> { // TypeProto -> field 1 is tensor_type (Tensor)
                    val tr = ProtoReader(r.readBytes())
                    while (tr.hasNext()) {
                        val ttag = tr.readVarint().toInt()
                        if ((ttag ushr 3) == 1 && (ttag and 7) == 2) {
                            val ttr = ProtoReader(tr.readBytes())
                            while (ttr.hasNext()) {
                                val tttag = ttr.readVarint().toInt()
                                when (tttag ushr 3) {
                                    1 -> elemType = ttr.readVarint().toInt()
                                    2 -> { // TensorShapeProto -> repeated Dimension field 1
                                        val sr = ProtoReader(ttr.readBytes())
                                        while (sr.hasNext()) {
                                            val stag = sr.readVarint().toInt()
                                            if ((stag ushr 3) == 1 && (stag and 7) == 2) {
                                                val dr = ProtoReader(sr.readBytes())
                                                var dimStr = "?"
                                                while (dr.hasNext()) {
                                                    val dtag = dr.readVarint().toInt()
                                                    when (dtag ushr 3) {
                                                        1 -> dimStr = dr.readVarint().toString()
                                                        2 -> dimStr = String(dr.readBytes(), Charsets.UTF_8)
                                                        else -> dr.skipField(dtag and 7)
                                                    }
                                                }
                                                dims.add(dimStr)
                                            } else {
                                                sr.skipField(stag and 7)
                                            }
                                        }
                                    }
                                    else -> ttr.skipField(tttag and 7)
                                }
                            }
                        } else {
                            tr.skipField(ttag and 7)
                        }
                    }
                }
                else -> r.skipField(wire)
            }
        }
        return TensorSpec(name, elemType, dims)
    }
}
