package com.lagcheck.domain.rules

import kotlinx.serialization.Serializable

/** Classificação do destino validado para DX-01 (servidor personalizado). */
@Serializable
enum class DiagnosticsHostKind {
    IPV4,
    IPV6,
    HOSTNAME
}

/** Motivo tipado de rejeição na validação de alvo antes de abrir socket. */
@Serializable
enum class DiagnosticsTargetError {
    EMPTY_HOST,
    INVALID_HOST,
    UNSPECIFIED_HOST,
    INVALID_PORT
}

/** Alvo normalizado (host sem colchetes/ponto final, em minúsculas, e porta estrita 1..65535). */
@Serializable
data class DiagnosticsTarget(
    val host: String,
    val port: Int,
    val kind: DiagnosticsHostKind
)

/** Resultado da validação de alvo em Kotlin Multiplatform puro. */
@Serializable
data class DiagnosticsTargetValidationResult(
    val valid: Boolean,
    val target: DiagnosticsTarget? = null,
    val error: DiagnosticsTargetError? = null
)

/**
 * Valida e normaliza destinos de servidor personalizado (IPv4, IPv6 ou hostname + porta)
 * em Kotlin Multiplatform puro, sem dependência de `java.net.*`.
 */
object DiagnosticsTargetValidator {

    /** Porta usada quando a pessoa não informa: site responde em 443; IP de servidor de jogo, em 27015 (Decisão 199). */
    fun suggestedPort(rawHost: String): Int =
        if (validate(rawHost, defaultPort = 443).target?.kind == DiagnosticsHostKind.HOSTNAME) 443 else 27015

    fun validate(
        rawHost: String,
        rawPort: String? = null,
        defaultPort: Int? = null
    ): DiagnosticsTargetValidationResult {
        val trimmedHost = rawHost.trim()
        if (trimmedHost.isEmpty()) {
            return failure(DiagnosticsTargetError.EMPTY_HOST)
        }
        if (hasForbiddenHostCharacters(trimmedHost)) {
            return failure(DiagnosticsTargetError.INVALID_HOST)
        }

        val parsedHost = splitHostAndPort(trimmedHost)
            ?: return failure(DiagnosticsTargetError.INVALID_HOST)

        val classified = classifyHost(parsedHost.host, parsedHost.bracketed)
            ?: return failure(DiagnosticsTargetError.INVALID_HOST)

        if (classified.unspecified) {
            return failure(DiagnosticsTargetError.UNSPECIFIED_HOST)
        }

        val resolvedPort = resolvePort(
            embeddedPort = parsedHost.embeddedPort,
            rawPort = rawPort?.trim()?.takeIf { it.isNotEmpty() },
            defaultPort = defaultPort
        ) ?: return failure(DiagnosticsTargetError.INVALID_PORT)

        return DiagnosticsTargetValidationResult(
            valid = true,
            target = DiagnosticsTarget(
                host = classified.normalizedHost,
                port = resolvedPort,
                kind = classified.kind
            ),
            error = null
        )
    }

    private data class SplitHost(
        val host: String,
        val embeddedPort: String?,
        val bracketed: Boolean
    )

    private data class ClassifiedHost(
        val normalizedHost: String,
        val kind: DiagnosticsHostKind,
        val unspecified: Boolean
    )

    private fun failure(error: DiagnosticsTargetError) =
        DiagnosticsTargetValidationResult(valid = false, target = null, error = error)

    private fun hasForbiddenHostCharacters(value: String): Boolean =
        value.contains("://") ||
            value.any { it.isWhitespace() || it == '/' || it == '?' || it == '#' || it == '@' }

    private fun splitHostAndPort(trimmedHost: String): SplitHost? {
        if (trimmedHost.startsWith('[')) {
            val closeIdx = trimmedHost.indexOf(']')
            if (closeIdx <= 1) return null
            val inside = trimmedHost.substring(1, closeIdx)
            val suffix = trimmedHost.substring(closeIdx + 1)
            val embeddedPort = when {
                suffix.isEmpty() -> null
                suffix.startsWith(':') -> suffix.substring(1)
                else -> return null
            }
            return SplitHost(host = inside, embeddedPort = embeddedPort, bracketed = true)
        }

        if (trimmedHost.contains('[') || trimmedHost.contains(']')) {
            return null
        }

        val firstColon = trimmedHost.indexOf(':')
        if (firstColon == -1) {
            return SplitHost(host = trimmedHost, embeddedPort = null, bracketed = false)
        }

        val secondColon = trimmedHost.indexOf(':', startIndex = firstColon + 1)
        return if (secondColon == -1) {
            // Um único ':' indica host:port ou ipv4:port; qualquer IPv6 válido tem ao menos dois ':'.
            val hostPart = trimmedHost.substring(0, firstColon)
            if (hostPart.isEmpty()) return null
            SplitHost(
                host = hostPart,
                embeddedPort = trimmedHost.substring(firstColon + 1),
                bracketed = false
            )
        } else {
            SplitHost(host = trimmedHost, embeddedPort = null, bracketed = false)
        }
    }

    private fun classifyHost(host: String, bracketed: Boolean): ClassifiedHost? {
        if (bracketed) {
            return classifyIpv6(host)
        }
        if (':' in host) {
            return classifyIpv6(host)
        }
        parseIpv4Octets(host)?.let { octets ->
            return ClassifiedHost(
                normalizedHost = host,
                kind = DiagnosticsHostKind.IPV4,
                unspecified = octets.all { it == 0 }
            )
        }
        return classifyHostname(host)
    }

    private fun parseIpv4Octets(value: String): List<Int>? {
        val parts = value.split('.')
        if (parts.size != 4) return null
        val octets = ArrayList<Int>(4)
        for (part in parts) {
            if (part.isEmpty() || part.length > 3) return null
            if (!part.all { it in '0'..'9' }) return null
            if (part.length > 1 && part[0] == '0') return null
            val number = part.toIntOrNull() ?: return null
            if (number !in 0..255) return null
            octets += number
        }
        return octets
    }

    private fun classifyIpv6(value: String): ClassifiedHost? {
        if (value.isEmpty() || '%' in value || ':' !in value) return null
        val doubleColonIdx = value.indexOf("::")
        if (doubleColonIdx != -1 && value.indexOf("::", startIndex = doubleColonIdx + 1) != -1) {
            return null
        }

        val leftGroups: List<String>
        val rightGroups: List<String>
        if (doubleColonIdx == -1) {
            if (value.startsWith(':') || value.endsWith(':')) return null
            leftGroups = value.split(':')
            rightGroups = emptyList()
        } else {
            val leftStr = value.substring(0, doubleColonIdx)
            val rightStr = value.substring(doubleColonIdx + 2)
            if (leftStr.startsWith(':') || leftStr.endsWith(':')) return null
            if (rightStr.startsWith(':') || rightStr.endsWith(':')) return null
            leftGroups = if (leftStr.isEmpty()) emptyList() else leftStr.split(':')
            rightGroups = if (rightStr.isEmpty()) emptyList() else rightStr.split(':')
        }

        var groupCount = 0
        var allZero = true

        fun validateHexGroup(group: String): Boolean {
            if (group.length !in 1..4) return false
            if (!group.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return false
            val parsed = group.toInt(16)
            if (parsed != 0) allZero = false
            groupCount += 1
            return true
        }

        val hasCompressedSuffix = doubleColonIdx != -1 && rightGroups.isEmpty()
        for (i in leftGroups.indices) {
            val group = leftGroups[i]
            val isLastOverall = doubleColonIdx == -1 && i == leftGroups.lastIndex
            if ('.' in group) {
                if (!isLastOverall || hasCompressedSuffix) return null
                val octets = parseIpv4Octets(group) ?: return null
                if (octets.any { it != 0 }) allZero = false
                groupCount += 2
            } else {
                if (!validateHexGroup(group)) return null
            }
        }

        for (i in rightGroups.indices) {
            val group = rightGroups[i]
            val isLastOverall = i == rightGroups.lastIndex
            if ('.' in group) {
                if (!isLastOverall) return null
                val octets = parseIpv4Octets(group) ?: return null
                if (octets.any { it != 0 }) allZero = false
                groupCount += 2
            } else {
                if (!validateHexGroup(group)) return null
            }
        }

        val validGroupCount = if (doubleColonIdx == -1) groupCount == 8 else groupCount < 8
        if (!validGroupCount) return null

        return ClassifiedHost(
            normalizedHost = value.lowercase(),
            kind = DiagnosticsHostKind.IPV6,
            unspecified = allZero
        )
    }

    private fun classifyHostname(host: String): ClassifiedHost? {
        val lowered = host.lowercase()
        val normalized = if (lowered.endsWith('.')) lowered.dropLast(1) else lowered
        if (normalized.isEmpty() || normalized.length > 253) return null

        val labels = normalized.split('.')
        for (label in labels) {
            if (label.length !in 1..63) return null
            if (label.first() == '-' || label.last() == '-') return null
            if (!label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }) return null
        }

        // Impede que números isolados ou IPs parciais como "1234" ou "192.168.1" passem como hostname.
        if (labels.last().all { it in '0'..'9' }) return null

        return ClassifiedHost(
            normalizedHost = normalized,
            kind = DiagnosticsHostKind.HOSTNAME,
            unspecified = false
        )
    }

    private fun resolvePort(embeddedPort: String?, rawPort: String?, defaultPort: Int?): Int? {
        val parsedEmbedded = embeddedPort?.let { parseStrictPort(it) ?: return null }
        val parsedRaw = rawPort?.let { parseStrictPort(it) ?: return null }

        if (parsedEmbedded != null && parsedRaw != null) {
            return if (parsedEmbedded == parsedRaw) parsedRaw else null
        }
        if (parsedEmbedded != null) return parsedEmbedded
        if (parsedRaw != null) return parsedRaw
        return defaultPort?.takeIf { it in 1..65535 }
    }

    private fun parseStrictPort(value: String): Int? {
        if (value.isEmpty() || !value.all { it in '0'..'9' }) return null
        return value.toIntOrNull()?.takeIf { it in 1..65535 }
    }
}
