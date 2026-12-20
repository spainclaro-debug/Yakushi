package dev.spainclaro.tanoshi.extensions.keiyoushi

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses both Keiyoushi repository formats:
 *  - Keiyoushi's current protobuf `index.pb` (Mihon 0.20.1+ / `index.proto`);
 *  - traditional JSON `index.json` (and legacy Tachiyomi `index.min.json` arrays).
 *
 * Pure Kotlin (no Android APIs) so it can be unit-tested on the JVM.
 */
object KeiyoushiIndexParser {

    const val CONTENT_WARNING_UNSPECIFIED = "CONTENT_WARNING_UNSPECIFIED"
    const val CONTENT_WARNING_SAFE = "CONTENT_WARNING_SAFE"
    const val CONTENT_WARNING_MIXED = "CONTENT_WARNING_MIXED"
    const val CONTENT_WARNING_NSFW = "CONTENT_WARNING_NSFW"

    fun parse(body: String): KeiyoushiIndex {
        val trimmed = body.trimStart()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return parseJson(trimmed)
        }
        return parseProtobuf(body.toByteArray(StandardCharsets.UTF_8))
    }

    fun parseBytes(rawBytes: ByteArray): KeiyoushiIndex {
        val bytes = decompressIfGzip(rawBytes)
        val trimmed = bytes.toString(StandardCharsets.UTF_8).trimStart()
        return if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            parseJson(trimmed)
        } else {
            parseProtobuf(bytes)
        }
    }

    fun parseExtensionList(body: String): List<KeiyoushiExtension> =
        parseExtensionListBytes(body.toByteArray(StandardCharsets.UTF_8))

    fun parseExtensionListBytes(rawBytes: ByteArray): List<KeiyoushiExtension> {
        val bytes = decompressIfGzip(rawBytes)
        val trimmed = bytes.toString(StandardCharsets.UTF_8).trimStart()
        return if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            parseJsonExtensions(Json.parseToJsonElement(trimmed))
        } else {
            parseProtobufExtensions(bytes)
        }
    }

    private fun decompressIfGzip(bytes: ByteArray): ByteArray {
        if (bytes.size < 2 || bytes[0] != 0x1f.toByte() || bytes[1] != 0x8b.toByte()) {
            return bytes
        }
        return GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            val output = ByteArrayOutputStream()
            input.copyTo(output)
            output.toByteArray()
        }
    }

    private fun parseJson(body: String): KeiyoushiIndex {
        val root = Json.parseToJsonElement(body)
        if (root is JsonArray) {
            // Legacy Tachiyomi/Mihon index.min.json: bare array of extensions.
            return KeiyoushiIndex(
                name = "Keiyoushi",
                badgeLabel = "",
                signingKey = "",
                iconUrl = null,
                extensions = parseJsonExtensions(root),
            )
        }
        val obj = root.jsonObject
        val rootExtensions = obj["extensions"]
        val extensionList = obj["extensionList"]
        val extensions = when {
            extensionList != null -> parseJsonExtensions(extensionList)
            rootExtensions != null -> parseJsonExtensions(rootExtensions)
            else -> emptyList()
        }
        return KeiyoushiIndex(
            name = obj.string("name"),
            badgeLabel = obj.string("badgeLabel"),
            signingKey = obj.string("signingKey"),
            iconUrl = obj.stringOrNull("iconUrl"),
            extensions = extensions,
            extensionListUrl = obj.stringOrNull("extensionListUrl"),
        )
    }

    private fun parseJsonExtensions(element: JsonElement): List<KeiyoushiExtension> {
        val array = when (element) {
            is JsonArray -> element
            is JsonObject -> element["extensions"]?.jsonArray ?: return emptyList()
            else -> return emptyList()
        }
        return array.mapNotNull { item ->
            runCatching {
                val obj = item.jsonObject
                val resources = obj["resources"]?.jsonObject
                val apkUrl = resources?.stringOrNull("apkUrl").orEmpty()
                if (apkUrl.isEmpty()) return@runCatching null
                KeiyoushiExtension(
                    name = obj.string("name"),
                    packageName = obj.string("packageName"),
                    apkUrl = apkUrl,
                    iconUrl = resources?.stringOrNull("iconUrl"),
                    jarUrl = resources?.stringOrNull("jarUrl"),
                    extensionLib = obj.stringOrNull("extensionLib").orEmpty(),
                    versionCode = obj.long("versionCode"),
                    versionName = obj.stringOrNull("versionName").orEmpty(),
                    contentWarning = obj.stringOrNull("contentWarning").orEmpty(),
                    sources = (obj["sources"] as? JsonArray)?.mapNotNull { source ->
                        runCatching {
                            val s = source.jsonObject
                            KeiyoushiSource(
                                id = s.long("id"),
                                name = s.string("name"),
                                language = s.stringOrNull("language").orEmpty(),
                                homeUrl = s.stringOrNull("homeUrl").orEmpty(),
                                mirrorUrls = (s["mirrorUrls"] as? JsonArray)
                                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                                    .orEmpty(),
                                message = s.stringOrNull("message"),
                            )
                        }.getOrNull()
                    }.orEmpty(),
                )
            }.getOrNull()
        }
    }

    // ---------------------------------------------------------------------
    // Protobuf wire-format parser for index.proto. Only the fields used by
    // the Keiyoushi index are decoded; unknown fields are skipped.
    // ---------------------------------------------------------------------

    private fun parseProtobuf(bytes: ByteArray): KeiyoushiIndex {
        val reader = ProtoReader(bytes)
        var name = ""
        var badgeLabel = ""
        var signingKey = ""
        var iconUrl: String? = null
        var extensionListUrl: String? = null
        var extensions: List<KeiyoushiExtension> = emptyList()
        while (reader.hasMore()) {
            val tag = reader.varint().toInt()
            val field = tag ushr 3
            when (tag and 7) {
                2 -> {
                    val value = reader.bytes()
                    when (field) {
                        1 -> name = value.toString(StandardCharsets.UTF_8)
                        2 -> badgeLabel = value.toString(StandardCharsets.UTF_8)
                        3 -> signingKey = value.toString(StandardCharsets.UTF_8)
                        5 -> iconUrl = value.toString(StandardCharsets.UTF_8)
                        101 -> extensions = parseProtobufExtensionList(value)
                        102 -> extensionListUrl = value.toString(StandardCharsets.UTF_8)
                        else -> Unit
                    }
                }
                0 -> reader.varint()
                1 -> reader.skip(8)
                5 -> reader.skip(4)
                else -> reader.skip(0)
            }
        }
        return KeiyoushiIndex(
            name = name,
            badgeLabel = badgeLabel,
            signingKey = signingKey,
            iconUrl = iconUrl,
            extensions = extensions,
            extensionListUrl = extensionListUrl,
        )
    }

    private fun parseProtobufExtensionList(bytes: ByteArray): List<KeiyoushiExtension> {
        val reader = ProtoReader(bytes)
        val extensions = ArrayList<KeiyoushiExtension>()
        while (reader.hasMore()) {
            val tag = reader.varint().toInt()
            when (tag and 7) {
                2 -> {
                    val value = reader.bytes()
                    if ((tag ushr 3) == 1) {
                        parseProtobufExtension(value)?.let(extensions::add)
                    }
                }
                0 -> reader.varint()
                1 -> reader.skip(8)
                5 -> reader.skip(4)
                else -> reader.skip(0)
            }
        }
        return extensions
    }

    private fun parseProtobufExtensions(bytes: ByteArray): List<KeiyoushiExtension> =
        parseProtobufExtensionList(bytes)

    private fun parseProtobufExtension(bytes: ByteArray): KeiyoushiExtension? {
        val reader = ProtoReader(bytes)
        var name = ""
        var packageName = ""
        var apkUrl: String? = null
        var iconUrl: String? = null
        var jarUrl: String? = null
        var extensionLib = ""
        var versionCode = 0L
        var versionName = ""
        var contentWarning = CONTENT_WARNING_UNSPECIFIED
        val sources = ArrayList<KeiyoushiSource>()
        while (reader.hasMore()) {
            val tag = reader.varint().toInt()
            val field = tag ushr 3
            when (tag and 7) {
                2 -> {
                    val value = reader.bytes()
                    when (field) {
                        1 -> name = value.toString(StandardCharsets.UTF_8)
                        2 -> packageName = value.toString(StandardCharsets.UTF_8)
                        3 -> {
                            val resources = parseProtobufResources(value)
                            apkUrl = resources.first
                            iconUrl = resources.second
                            jarUrl = resources.third
                        }
                        4 -> extensionLib = value.toString(StandardCharsets.UTF_8)
                        6 -> versionName = value.toString(StandardCharsets.UTF_8)
                        8 -> parseProtobufSource(value)?.let(sources::add)
                    }
                }
                0 -> {
                    val value = reader.varint()
                    when (field) {
                        5 -> versionCode = value
                        7 -> contentWarning = contentWarningName(value.toInt())
                    }
                }
                1 -> reader.skip(8)
                5 -> reader.skip(4)
                else -> reader.skip(0)
            }
        }
        if (apkUrl.isNullOrBlank()) return null
        return KeiyoushiExtension(
            name = name,
            packageName = packageName,
            apkUrl = apkUrl,
            iconUrl = iconUrl,
            jarUrl = jarUrl,
            extensionLib = extensionLib,
            versionCode = versionCode,
            versionName = versionName,
            contentWarning = contentWarning,
            sources = sources,
        )
    }

    private fun parseProtobufResources(bytes: ByteArray): Triple<String, String?, String?> {
        val reader = ProtoReader(bytes)
        var apkUrl = ""
        var iconUrl: String? = null
        var jarUrl: String? = null
        while (reader.hasMore()) {
            val tag = reader.varint().toInt()
            val field = tag ushr 3
            when (tag and 7) {
                2 -> {
                    val value = reader.bytes().toString(StandardCharsets.UTF_8)
                    when (field) {
                        1 -> apkUrl = value
                        2 -> iconUrl = value
                        501 -> jarUrl = value
                    }
                }
                0 -> reader.varint()
                1 -> reader.skip(8)
                5 -> reader.skip(4)
                else -> reader.skip(0)
            }
        }
        return Triple(apkUrl, iconUrl, jarUrl)
    }

    private fun parseProtobufSource(bytes: ByteArray): KeiyoushiSource? {
        val reader = ProtoReader(bytes)
        var id = 0L
        var name = ""
        var language = ""
        var homeUrl = ""
        val mirrors = ArrayList<String>()
        var message: String? = null
        while (reader.hasMore()) {
            val tag = reader.varint().toInt()
            val field = tag ushr 3
            when (tag and 7) {
                0 -> {
                    val value = reader.varint()
                    if (field == 1) id = value
                }
                2 -> {
                    val value = reader.bytes().toString(StandardCharsets.UTF_8)
                    when (field) {
                        2 -> name = value
                        3 -> language = value
                        4 -> homeUrl = value
                        5 -> mirrors.add(value)
                        7 -> message = value
                    }
                }
                1 -> reader.skip(8)
                5 -> reader.skip(4)
                else -> reader.skip(0)
            }
        }
        if (name.isEmpty()) return null
        return KeiyoushiSource(
            id = id,
            name = name,
            language = language,
            homeUrl = homeUrl,
            mirrorUrls = mirrors,
            message = message,
        )
    }

    private fun contentWarningName(value: Int): String = when (value) {
        1 -> CONTENT_WARNING_SAFE
        2 -> CONTENT_WARNING_MIXED
        3 -> CONTENT_WARNING_NSFW
        else -> CONTENT_WARNING_UNSPECIFIED
    }

    private fun JsonObject.string(key: String): String = stringOrNull(key).orEmpty()

    private fun JsonObject.stringOrNull(key: String): String? {
        val value = this[key] as? JsonPrimitive ?: return null
        return value.contentOrNull
    }

    private fun JsonObject.long(key: String): Long {
        val value = this[key] as? JsonPrimitive ?: return 0L
        return value.contentOrNull?.toLongOrNull() ?: 0L
    }

    private class ProtoReader(private val bytes: ByteArray) {
        private var position = 0

        fun hasMore(): Boolean = position < bytes.size

        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (position < bytes.size && shift < 64) {
                val byte = bytes[position++].toInt() and 0xFF
                result = result or ((byte and 0x7F).toLong() shl shift)
                if (byte and 0x80 == 0) return result
                shift += 7
            }
            return result
        }

        fun bytes(): ByteArray {
            val length = varint().toInt()
            if (length < 0 || position + length > bytes.size) {
                position = bytes.size
                return ByteArray(0)
            }
            val result = bytes.copyOfRange(position, position + length)
            position += length
            return result
        }

        fun skip(count: Int) {
            position = (position + count).coerceAtMost(bytes.size)
        }
    }
}
