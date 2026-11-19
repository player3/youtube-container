package com.youtubecontainer.tv.adblock

import java.net.URI
import java.util.concurrent.atomic.AtomicReference

class AdBlockEngine {

    private data class CompiledRuleSet(
        val allowDomains: Set<String> = emptySet(),
        val allowDomainPaths: List<DomainRule> = emptyList(),
        val allowSubstrings: List<SubstringRule> = emptyList(),
        val allowRegexes: List<RegexRule> = emptyList(),
        val blockDomains: Set<String> = emptySet(),
        val blockDomainPaths: List<DomainRule> = emptyList(),
        val blockSubstrings: List<SubstringRule> = emptyList(),
        val blockRegexes: List<RegexRule> = emptyList(),
        val cosmeticSelectors: List<String> = emptyList(),
        val totalRuleCount: Int = 0
    )

    private val snapshot = AtomicReference(CompiledRuleSet())

    fun loadRuleTexts(ruleSources: List<String>): Int {
        val allowDomains = HashSet<String>()
        val allowDomainPaths = ArrayList<DomainRule>()
        val allowSubstrings = ArrayList<SubstringRule>()
        val allowRegexes = ArrayList<RegexRule>()

        val blockDomains = HashSet<String>()
        val blockDomainPaths = ArrayList<DomainRule>()
        val blockSubstrings = ArrayList<SubstringRule>()
        val blockRegexes = ArrayList<RegexRule>()
        val cosmeticSelectors = LinkedHashSet<String>()

        var count = 0
        for (source in ruleSources) {
            source.lineSequence().forEach { line ->
                val parsed = AdBlockRuleParser.parseLine(line) ?: return@forEach
                count++
                when (parsed) {
                    is DomainRule -> {
                        if (parsed.isException) {
                            if (parsed.pathPrefix == null) {
                                allowDomains.add(parsed.domain)
                            } else {
                                allowDomainPaths.add(parsed)
                            }
                        } else {
                            if (parsed.pathPrefix == null) {
                                blockDomains.add(parsed.domain)
                            } else {
                                blockDomainPaths.add(parsed)
                            }
                        }
                    }

                    is SubstringRule -> {
                        if (parsed.isException) allowSubstrings.add(parsed)
                        else blockSubstrings.add(parsed)
                    }

                    is RegexRule -> {
                        if (parsed.isException) allowRegexes.add(parsed)
                        else blockRegexes.add(parsed)
                    }

                    is CosmeticRule -> {
                        if (cosmeticSelectors.size < MAX_COSMETIC_SELECTORS) {
                            cosmeticSelectors.add(parsed.selector)
                        }
                    }
                }
            }
        }

        snapshot.set(
            CompiledRuleSet(
                allowDomains = allowDomains,
                allowDomainPaths = allowDomainPaths,
                allowSubstrings = allowSubstrings,
                allowRegexes = allowRegexes,
                blockDomains = blockDomains,
                blockDomainPaths = blockDomainPaths,
                blockSubstrings = blockSubstrings,
                blockRegexes = blockRegexes,
                cosmeticSelectors = cosmeticSelectors.toList(),
                totalRuleCount = count
            )
        )
        return count
    }

    fun getTotalRuleCount(): Int = snapshot.get().totalRuleCount

    fun getCosmeticSelectors(): List<String> = snapshot.get().cosmeticSelectors

    fun evaluate(url: String): MatchResult {
        if (url.isBlank()) return MatchResult(false)
        val rules = snapshot.get()
        if (rules.totalRuleCount == 0) return MatchResult(false)

        val lowerUrl = url.lowercase()
        val parsedUri = runCatching { URI(url) }.getOrNull()
        val host = parsedUri?.host?.lowercase().orEmpty()
        val pathAndQuery = buildString {
            append(parsedUri?.rawPath?.lowercase().orEmpty())
            val q = parsedUri?.rawQuery?.lowercase()
            if (!q.isNullOrEmpty()) {
                append('?')
                append(q)
            }
        }

        // 1. Check allowlist exceptions first
        if (host.isNotEmpty() && matchesDomainSet(host, rules.allowDomains)) {
            return MatchResult(false)
        }
        for (rule in rules.allowDomainPaths) {
            if (hostMatches(host, rule.domain) && pathAndQuery.startsWith(rule.pathPrefix.orEmpty())) {
                return MatchResult(false)
            }
        }
        for (rule in rules.allowSubstrings) {
            if (lowerUrl.contains(rule.pattern)) {
                return MatchResult(false)
            }
        }
        for (rule in rules.allowRegexes) {
            if (rule.regex.containsMatchIn(lowerUrl)) {
                return MatchResult(false)
            }
        }

        // 2. Check blocklist rules
        if (host.isNotEmpty()) {
            val matchedDomain = findMatchingDomain(host, rules.blockDomains)
            if (matchedDomain != null) {
                return MatchResult(true, "||$matchedDomain^")
            }
            for (rule in rules.blockDomainPaths) {
                if (hostMatches(host, rule.domain) && pathAndQuery.startsWith(rule.pathPrefix.orEmpty())) {
                    return MatchResult(true, rule.raw)
                }
            }
        }
        for (rule in rules.blockSubstrings) {
            if (lowerUrl.contains(rule.pattern)) {
                return MatchResult(true, rule.raw)
            }
        }
        for (rule in rules.blockRegexes) {
            if (rule.regex.containsMatchIn(lowerUrl)) {
                return MatchResult(true, rule.raw)
            }
        }

        return MatchResult(false)
    }

    fun shouldBlock(url: String): Boolean = evaluate(url).blocked

    private fun hostMatches(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }

    private fun matchesDomainSet(host: String, domains: Set<String>): Boolean =
        findMatchingDomain(host, domains) != null

    private fun findMatchingDomain(host: String, domains: Set<String>): String? {
        if (domains.isEmpty()) return null
        var candidate = host
        while (true) {
            if (domains.contains(candidate)) return candidate
            val dotIdx = candidate.indexOf('.')
            if (dotIdx == -1 || dotIdx >= candidate.length - 1) return null
            candidate = candidate.substring(dotIdx + 1)
        }
    }

    companion object {
        private const val MAX_COSMETIC_SELECTORS = 150
    }
}
