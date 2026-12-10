package com.pendock.core.profile

import com.pendock.core.action.TargetMapping
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.serialization.json.Json

object ProfileJson {
    const val SCHEMA_VERSION = 1
    const val MAX_BYTES = 1024 * 1024
    private val packageName = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)*")
    private val viewId = Regex("[A-Za-z][A-Za-z0-9_.]*:id/[A-Za-z0-9_]+")
    private val version = Regex("[A-Za-z0-9][A-Za-z0-9.+_-]{0,63}")
    private val json = Json { prettyPrint = true }

    fun empty(appVersion: String) = ProfileFile(SCHEMA_VERSION, appVersion, emptyList())

    fun read(stream: InputStream): ProfileFile {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = stream.read(buffer, 0, minOf(buffer.size, MAX_BYTES + 1 - bytes.size()))
            if (count < 0) break
            bytes.write(buffer, 0, count)
            require(bytes.size() <= MAX_BYTES) { "Profile file exceeds 1 MB." }
        }
        val utf8 = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val text = utf8.decode(ByteBuffer.wrap(bytes.toByteArray())).toString().removePrefix("\uFEFF")
        return json.decodeFromString<ProfileFile>(text).also(::validate)
    }

    fun encode(file: ProfileFile): ByteArray {
        validate(file)
        return json.encodeToString(file).encodeToByteArray().also {
            require(it.size <= MAX_BYTES) { "Profiles exceed 1 MB after encoding." }
        }
    }

    fun isPackage(value: String): Boolean = value.length <= 255 && packageName.matches(value)
    fun isViewId(value: String): Boolean = value.length <= 255 && viewId.matches(value)

    private fun validate(file: ProfileFile) {
        require(file.schemaVersion == SCHEMA_VERSION) { "Unsupported profile schema." }
        require(version.matches(file.appVersion)) { "Invalid app version." }
        require(file.profiles.size <= 250) { "Too many app profiles." }
        require(file.profiles.distinctBy { it.packageName }.size == file.profiles.size) { "Duplicate app profile." }
        for (profile in file.profiles) {
            require(isPackage(profile.packageName)) { "Invalid package name." }
            for (plan in profile.actions.values) {
                validateTarget(plan.direct)
                plan.macro.forEach { validateTarget(it.target) }
            }
        }
    }

    private fun validateTarget(mapping: TargetMapping) {
        val coordinates = mapping.coordinates
        require(coordinates.size <= 9 && coordinates.distinctBy { it.match }.size == coordinates.size) {
            "Duplicate or invalid window variants."
        }
        for ((_, target, capturedId) in coordinates) {
            require(target.offsetXdp in -8192.0..8192.0 && target.offsetYdp in -8192.0..8192.0) {
                "Coordinate offset is outside the supported range."
            }
            require(capturedId == null || isViewId(capturedId)) { "Invalid captured resource ID." }
        }
        mapping.node?.let { selector ->
            require(selector.viewId == null || isViewId(selector.viewId)) { "Invalid accessibility resource ID." }
            for (group in listOf(selector.descriptions, selector.labels)) {
                require(group.size <= 16 && group.all { label ->
                    label.isNotBlank() && label.length <= 100 && label.none(Char::isISOControl)
                }) { "Invalid selector labels." }
            }
        }
    }
}
