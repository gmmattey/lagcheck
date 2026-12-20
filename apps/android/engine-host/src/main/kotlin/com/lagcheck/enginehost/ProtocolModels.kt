package com.lagcheck.enginehost

import com.lagcheck.catalog.Platform
import com.lagcheck.domain.model.GameReadinessVerdict
import com.lagcheck.domain.model.RadioTelemetrySnapshot
import com.lagcheck.domain.presentation.ReadinessLanguage
import com.lagcheck.session.CheckEnvironment
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal enum class ProtocolVersion {
    V1,
    V2
}

internal object ErrorCodes {
    const val INVALID_JSON = "INVALID_JSON"
    const val UNKNOWN_COMMAND = "UNKNOWN_COMMAND"
    const val INVALID_REQUEST = "INVALID_REQUEST"
    const val INVALID_SESSION_ID = "INVALID_SESSION_ID"
    const val SESSION_ACTIVE = "SESSION_ACTIVE"
    const val SESSION_NOT_FOUND = "SESSION_NOT_FOUND"
    const val CANCELLED = "CANCELLED"
    const val ENGINE_FAILURE = "ENGINE_FAILURE"

    const val CATALOG_UNAVAILABLE = "CATALOG_UNAVAILABLE"
    const val CATALOG_STALE_EMPTY = "CATALOG_STALE_EMPTY"
    const val UNSUPPORTED_GAME = "UNSUPPORTED_GAME"
    const val NO_REGIONAL_CANDIDATES = "NO_REGIONAL_CANDIDATES"
    const val NO_VIABLE_ROUTE = "NO_VIABLE_ROUTE"
    const val METERED_CONSENT_REQUIRED = "METERED_CONSENT_REQUIRED"
    const val INVALID_REGION_CHOICE = "INVALID_REGION_CHOICE"
    const val INVALID_ARTWORK_REQUEST = "INVALID_ARTWORK_REQUEST"
    const val GAME_NOT_FOUND = "GAME_NOT_FOUND"

    const val INVALID_TARGET = "INVALID_TARGET"
    const val INVALID_SETTINGS = "INVALID_SETTINGS"
    const val QUICK_ACCESS_FULL = "QUICK_ACCESS_FULL"
    const val HISTORY_ENTRY_NOT_FOUND = "HISTORY_ENTRY_NOT_FOUND"
    const val DUEL_INVALID_URI = "DUEL_INVALID_URI"
    const val DUEL_EXPIRED = "DUEL_EXPIRED"
    const val DUEL_UNSUPPORTED_GAME = "DUEL_UNSUPPORTED_GAME"
    const val DUEL_INCONCLUSIVE_SOURCE = "DUEL_INCONCLUSIVE_SOURCE"
    const val INVALID_LIBRARY_COMMAND = "INVALID_LIBRARY_COMMAND"
    const val INCONCLUSIVE_V1 = "INCONCLUSIVE"
}

internal object HostJson {
    private val json = Json { explicitNulls = false }
    fun parse(line: String): JsonObject = json.parseToJsonElement(line).jsonObject
    fun encode(value: JsonObject): String = json.encodeToString(JsonObject.serializer(), value)
    fun message(
        type: String,
        requestId: String? = null,
        sessionId: String? = null,
        extra: JsonObjectBuilder.() -> Unit = {},
    ): JsonObject = buildJsonObject {
        put("type", type)
        requestId?.let { put("requestId", it) }
        sessionId?.let { put("sessionId", it) }
        extra()
    }
}

internal fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.strictString(name: String): String? =
    (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.boolean(name: String): Boolean? = (this[name] as? JsonPrimitive)?.booleanOrNull
internal fun JsonObject.strictBoolean(name: String): Boolean? =
    (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

internal fun JsonObject.strictInt(name: String): Int? =
    (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

internal fun JsonObject.strictLong(name: String): Long? =
    (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull

internal fun JsonObject.strictDouble(name: String): Double? =
    (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

internal fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject
internal fun JsonObject.isExplicitNull(name: String): Boolean = this[name] is JsonNull

internal fun JsonObject.withoutNulls(): JsonObject = buildJsonObject {
    for ((key, value) in this@withoutNulls) {
        when (value) {
            is JsonNull -> Unit
            is JsonObject -> put(key, value.withoutNulls())
            is JsonArray -> put(key, value.withoutNulls())
            else -> put(key, value)
        }
    }
}

private fun JsonArray.withoutNulls(): JsonArray = buildJsonArray {
    for (item in this@withoutNulls) {
        when (item) {
            is JsonNull -> Unit
            is JsonObject -> add(item.withoutNulls())
            is JsonArray -> add(item.withoutNulls())
            else -> add(item)
        }
    }
}

internal fun String?.isValidId(): Boolean =
    !isNullOrBlank() &&
        length <= 128 &&
        all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in "._-" }

internal data class ParsedEnvironment(
    val transportType: String,
    val checkEnvironment: CheckEnvironment,
    val consentGiven: Boolean,
)

private val VALID_TRANSPORTS = setOf("ethernet", "wifi", "cellular", "unknown")

internal fun parseEnvironment(obj: JsonObject?): ParsedEnvironment? {
    if (obj == null) return null
    val transportType = obj.strictString("transportType")?.takeIf { it in VALID_TRANSPORTS } ?: return null
    val isMetered = obj.strictBoolean("isMetered") ?: return null
    val consentGiven = obj.strictBoolean("consentGiven") ?: return null

    if (obj.containsKey("gatewayAddress") && !obj.isExplicitNull("gatewayAddress") && obj.strictString("gatewayAddress") == null) {
        return null
    }
    if (obj.containsKey("localIp") && !obj.isExplicitNull("localIp") && obj.strictString("localIp") == null) {
        return null
    }

    val rawGateway = obj.strictString("gatewayAddress")?.trim()?.takeIf { it.isNotEmpty() }
    val localIp = obj.strictString("localIp")?.trim()?.takeIf { it.isNotEmpty() }
    val effectiveGateway = if (transportType == "unknown") null else rawGateway

    return ParsedEnvironment(
        transportType = transportType,
        checkEnvironment = CheckEnvironment(
            isWiFi = transportType == "wifi",
            gatewayAddress = effectiveGateway,
            localIp = localIp,
            isMetered = isMetered,
            isEthernet = transportType == "ethernet",
        ),
        consentGiven = consentGiven,
    )
}

internal data class ParsedLocalEnvironment(
    val transportType: String,
    val radioTransport: RadioTelemetrySnapshot.TransportType,
    val gatewayAddress: String?,
    val localIp: String?,
)

internal fun parseLocalEnvironment(obj: JsonObject?): ParsedLocalEnvironment? {
    if (obj == null) return null
    val transportType = obj.strictString("transportType")?.takeIf { it in VALID_TRANSPORTS } ?: return null
    if (obj.containsKey("gatewayAddress") && !obj.isExplicitNull("gatewayAddress") && obj.strictString("gatewayAddress") == null) {
        return null
    }
    if (obj.containsKey("localIp") && !obj.isExplicitNull("localIp") && obj.strictString("localIp") == null) {
        return null
    }
    val rawGateway = obj.strictString("gatewayAddress")?.trim()?.takeIf { it.isNotEmpty() }
    val localIp = obj.strictString("localIp")?.trim()?.takeIf { it.isNotEmpty() }
    val effectiveGateway = if (transportType == "unknown") null else rawGateway
    val radioTransport = when (transportType) {
        "wifi" -> RadioTelemetrySnapshot.TransportType.WIFI
        "ethernet" -> RadioTelemetrySnapshot.TransportType.ETHERNET
        "cellular" -> RadioTelemetrySnapshot.TransportType.CELLULAR
        else -> RadioTelemetrySnapshot.TransportType.OTHER
    }
    return ParsedLocalEnvironment(
        transportType = transportType,
        radioTransport = radioTransport,
        gatewayAddress = effectiveGateway,
        localIp = localIp,
    )
}

internal fun parseOptionalObservedTransport(command: JsonObject): String? {
    if (command.containsKey("observedTransport") && !command.isExplicitNull("observedTransport")) {
        return command.strictString("observedTransport")?.takeIf { it in VALID_TRANSPORTS }
    }
    if (command.containsKey("environment") && !command.isExplicitNull("environment")) {
        val envObj = command.obj("environment") ?: return null
        return envObj.strictString("transportType")?.takeIf { it in VALID_TRANSPORTS }
    }
    return "unknown"
}

internal fun toReadinessLanguage(language: String): ReadinessLanguage = when {
    language.equals("en", ignoreCase = true) -> ReadinessLanguage.EN
    language.equals("es", ignoreCase = true) -> ReadinessLanguage.ES
    else -> ReadinessLanguage.PT_BR
}

internal fun preferredPlatformFor(platformKeys: List<String>): Pair<Platform, String> {
    if (platformKeys.any { it.equals("pc", ignoreCase = true) }) return Platform.PC to "pc"
    for (key in platformKeys) {
        when (key.lowercase()) {
            "pc" -> return Platform.PC to "pc"
            "iphone" -> return Platform.MOBILE to "iphone"
            "android" -> return Platform.MOBILE to "android"
            "playstation" -> return Platform.PLAYSTATION to "playstation"
            "xbox" -> return Platform.XBOX to "xbox"
            "nintendo" -> return Platform.NINTENDO to "nintendo"
        }
    }
    return Platform.PC to "pc"
}

internal fun GameReadinessVerdict.toV2Wire(): String = when (this) {
    GameReadinessVerdict.READY -> "ready"
    GameReadinessVerdict.CAUTION -> "caution"
    GameReadinessVerdict.NOT_READY -> "not_ready"
    GameReadinessVerdict.INCONCLUSIVE -> "inconclusive"
}
