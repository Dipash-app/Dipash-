package com.dipash.app.core.data.addons

/**
 * One-tap install links from add-on setup pages: the page's "Install" button opens Dipash with the add-on's address,
 * and Dipash asks before adding it (never silently). Understood:
 *  - stremio://host/path/manifest.json (the Stremio button most add-on pages have)
 *  - dipash://install?url=https%3A%2F%2Fhost%2Fmanifest.json (or dipash://addon?url=…)
 *  - dipash://install/host/path/manifest.json
 * Same rules on iOS (`InstallLink.swift`).
 */
object InstallLink {
    /** The add-on's https manifest address, or null when the link isn't an install link. */
    fun manifestUrl(link: String?): String? {
        val l = link?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val scheme = l.substringBefore("://", "").lowercase()
        val rest = l.substringAfter("://", "")
        val raw = when (scheme) {
            "stremio" -> "https://$rest"
            "dipash" -> {
                val host = rest.substringBefore('/').substringBefore('?').lowercase()
                if (host != "install" && host != "addon") return null
                val query = rest.substringAfter('?', "")
                val param = query.split('&').firstNotNullOfOrNull { kv ->
                    if (kv.substringBefore('=').equals("url", true)) decode(kv.substringAfter('=', "")) else null
                }
                when {
                    param != null -> param
                    rest.contains('/') -> "https://" + rest.substringAfter('/').substringBefore('?')
                    else -> return null
                }
            }
            else -> return null
        }.trim().replace(Regex("^stremio://", RegexOption.IGNORE_CASE), "https://")
        if (!raw.startsWith("https://", true) && !raw.startsWith("http://", true)) return null
        val host = raw.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
        if (host.isEmpty() || !host.contains('.') && host != "localhost") return null
        var u = raw.substringBefore('#')
        if (!u.substringBefore('?').endsWith("/manifest.json")) u = u.trimEnd('/') + "/manifest.json"
        return u
    }

    /** "comet.example.com" for the confirmation, so it's clear who the add-on talks to. */
    fun host(url: String): String = url.substringAfter("://").substringBefore('/').substringBefore('?')

    private fun decode(s: String): String = runCatching { java.net.URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
}
