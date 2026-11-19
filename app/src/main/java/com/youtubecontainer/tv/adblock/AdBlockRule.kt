package com.youtubecontainer.tv.adblock

sealed interface ParsedRule {
    val raw: String
}

data class DomainRule(
    val domain: String,
    val pathPrefix: String?,
    val isException: Boolean,
    override val raw: String
) : ParsedRule

data class SubstringRule(
    val pattern: String,
    val isException: Boolean,
    override val raw: String
) : ParsedRule

data class RegexRule(
    val regex: Regex,
    val isException: Boolean,
    override val raw: String
) : ParsedRule

data class CosmeticRule(
    val domains: Set<String>,
    val selector: String,
    override val raw: String
) : ParsedRule

data class MatchResult(
    val blocked: Boolean,
    val matchedRule: String? = null
)

object AdBlockRuleParser {

    fun parseLine(rawLine: String): ParsedRule? {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() ||
            trimmed.startsWith("!") ||
            trimmed.startsWith("[") ||
            (trimmed.startsWith("#") && !trimmed.startsWith("##"))
        ) {
            return null
        }

        // Element hiding / cosmetic rule: ##selector or youtube.com##selector
        val cosmeticIdx = trimmed.indexOf("##")
        if (cosmeticIdx != -1 && !trimmed.contains("#@#") && !trimmed.contains("#?#")) {
            val domainPart = trimmed.substring(0, cosmeticIdx).trim()
            val selector = trimmed.substring(cosmeticIdx + 2).trim()
            if (selector.isEmpty() || selector.contains(":has(") || selector.contains(":-abp-")) {
                return null
            }
            val domains = if (domainPart.isEmpty()) {
                emptySet()
            } else {
                domainPart.split(",")
                    .map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() && !it.startsWith("~") }
                    .toSet()
            }
            // Only keep universal or YouTube-scoped cosmetic rules to avoid bloated CSS
            if (domains.isEmpty() || domains.any { it.contains("youtube.com") }) {
                return CosmeticRule(domains = domains, selector = selector, raw = trimmed)
            }
            return null
        }

        // Ignore unsupported extended cosmetic exceptions
        if (trimmed.contains("#@#") || trimmed.contains("#?#")) {
            return null
        }

        var isException = false
        var body = trimmed
        if (body.startsWith("@@")) {
            isException = true
            body = body.substring(2)
        }

        // Strip option modifiers ($script,third-party,domain=...) for lightweight URL engine
        // Skip rules with domain= restrictions that don't target YouTube
        val optionIdx = body.lastIndexOf('$')
        if (optionIdx > 0 && !body.startsWith("/")) {
            val options = body.substring(optionIdx + 1)
            if (options.contains("domain=")) {
                val domainOpt = options.substringAfter("domain=").substringBefore(",")
                val targetsYoutube = domainOpt.split("|").any {
                    it == "youtube.com" || it.endsWith(".youtube.com") || it.startsWith("~")
                }
                if (!targetsYoutube) return null
            }
            if (options.contains("badfilter") || options.contains("csp=") || options.contains("redirect=")) {
                return null
            }
            body = body.substring(0, optionIdx)
        }

        body = body.trim()
        if (body.isEmpty()) return null

        // Regex rule: /.../
        if (body.length > 2 && body.startsWith("/") && body.endsWith("/") && body.count { it == '/' } >= 2 &&
            (body.contains("(") || body.contains("[") || body.contains("\\") || body.contains(".*") || body.contains("^"))
        ) {
            val pattern = body.substring(1, body.length - 1)
            return runCatching {
                RegexRule(Regex(pattern, RegexOption.IGNORE_CASE), isException, trimmed)
            }.getOrNull()
        }

        // Domain anchor rule: ||example.com^ or ||example.com/path^
        if (body.startsWith("||")) {
            val stripped = body.substring(2).removeSuffix("^")
            if (stripped.isEmpty()) return null
            val slashIdx = stripped.indexOf('/')
            val rawDomain = if (slashIdx == -1) stripped else stripped.substring(0, slashIdx)
            val pathPrefix = if (slashIdx == -1) null else stripped.substring(slashIdx).lowercase()

            // Remove trailing wildcard or separator from domain
            val cleanDomain = rawDomain.substringBefore("^").substringBefore("*").lowercase()
            if (cleanDomain.isEmpty() || !cleanDomain.contains('.')) {
                return SubstringRule(stripped.lowercase(), isException, trimmed)
            }
            return DomainRule(
                domain = cleanDomain,
                pathPrefix = pathPrefix?.takeIf { it.isNotEmpty() && !it.contains("*") },
                isException = isException,
                raw = trimmed
            )
        }

        // Plain substring / wildcard fallback
        val cleanPattern = body.removePrefix("|").removeSuffix("|").removeSuffix("^").lowercase()
        if (cleanPattern.length < 3) return null
        if (cleanPattern.contains('*')) {
            val regexStr = cleanPattern.split('*').joinToString(".*") { Regex.escape(it) }
            return runCatching {
                RegexRule(Regex(regexStr, RegexOption.IGNORE_CASE), isException, trimmed)
            }.getOrNull()
        }

        return SubstringRule(cleanPattern, isException, trimmed)
    }
}
