package com.neo.downloader.android.pages.browser

import java.util.Locale

class AdBlocker {
    private val blockedHostsCache = android.util.LruCache<String, Boolean>(2048)
    @Volatile
    private var lastDynamicHostsIdentity: Int = 0

    fun shouldBlock(
        requestUrl: String,
        pageUrl: String?,
        isMainFrame: Boolean,
        dynamicHosts: Set<String> = emptySet(),
    ): Boolean {
        if (isMainFrame) return false

        val hostsId = System.identityHashCode(dynamicHosts)
        if (hostsId != lastDynamicHostsIdentity) {
            synchronized(this) {
                if (hostsId != lastDynamicHostsIdentity) {
                    blockedHostsCache.evictAll()
                    lastDynamicHostsIdentity = hostsId
                }
            }
        }

        val requestHost = requestUrl.toHost() ?: return false
        val requestHostNoWww = requestHost.removePrefix("www.")
        val pageHostNoWww = pageUrl?.toHost()?.removePrefix("www.")
        val normalizedUrl = requestUrl.lowercase(Locale.US)

        // Block known first-party ad endpoints even on youtube.com / google.com.
        if (isFirstPartyAdEndpoint(requestHostNoWww, normalizedUrl)) {
            return true
        }

        // Never block first-party resources; this prevents page/video/image load deadlocks.
        if (pageHostNoWww != null && pageHostNoWww == requestHostNoWww) {
            return false
        }

        // Check host-level cache (keyed by pageHost + requestHost, never poisoned by URL markers)
        val cacheKey = "${pageHostNoWww.orEmpty()}|$requestHostNoWww"
        blockedHostsCache.get(cacheKey)?.let { if (it) return true }

        if (hostInSetOrParent(requestHost, alwaysBlockedHosts)) {
            blockedHostsCache.put(cacheKey, true)
            return true
        }

        // Apply downloaded host lists when request is third-party or page context is missing.
        if (hostInSetOrParent(requestHost, dynamicHosts)) {
            blockedHostsCache.put(cacheKey, true)
            return true
        }

        // Skip non-ad static asset types only after checking explicit host blocklists
        if (isLikelyNonAdResource(requestUrl)) {
            blockedHostsCache.put(cacheKey, false)
            return false
        }

        val isThirdParty = pageHostNoWww != null && pageHostNoWww != requestHostNoWww
        return isThirdParty && adUrlMarkers.any { marker -> marker in normalizedUrl }
    }

    private fun isFirstPartyAdEndpoint(hostNoWww: String, normalizedUrl: String): Boolean {
        val isYoutubeOrGoogle = hostNoWww == "youtube.com" ||
            hostNoWww.endsWith(".youtube.com") ||
            hostNoWww == "google.com" ||
            hostNoWww.endsWith(".google.com")
        if (!isYoutubeOrGoogle) return false
        return firstPartyAdPathMarkers.any { marker -> marker in normalizedUrl }
    }

    private fun isLikelyNonAdResource(url: String): Boolean {
        val path = url.substringBefore('#').substringBefore('?').lowercase(Locale.US)
        return path.endsWith(".png") || path.endsWith(".jpg") ||
               path.endsWith(".jpeg") || path.endsWith(".gif") ||
               path.endsWith(".webp") || path.endsWith(".css") ||
               path.endsWith(".woff") || path.endsWith(".woff2") ||
               path.endsWith(".ttf") || path.endsWith(".ico")
    }

    private fun String.toHost(): String? {
        return runCatching { java.net.URI(this).host?.lowercase(Locale.US) }.getOrNull()
    }

    private fun hostInSetOrParent(host: String, hostSet: Set<String>): Boolean {
        if (hostSet.isEmpty()) return false
        var candidate = host
        while (true) {
            if (hostSet.contains(candidate)) return true
            val nextDot = candidate.indexOf('.')
            if (nextDot < 0 || nextDot == candidate.lastIndex) return false
            candidate = candidate.substring(nextDot + 1)
        }
    }

    companion object {
        private val firstPartyAdPathMarkers = listOf(
            "/pagead/",
            "/api/stats/ads",
            "/ptracking",
            "/youtubei/v1/player/ad_break",
            "/get_midroll_info",
            "/pcs/activeview",
        )

        private val alwaysBlockedHosts = setOf(
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "adservice.google.com",
            "adservice.google.co.in",
            "adsystem.amazon.com",
            "adnxs.com",
            "criteo.com",
            "taboola.com",
            "outbrain.com",
            "scorecardresearch.com",
            "googletagservices.com",
            "facebook.net",
            "appsflyer.com",
            "adjust.com",
        )

        private val adUrlMarkers = listOf(
            "/ads/",
            "adservice",
            "doubleclick",
            "googlesyndication",
            "googletagmanager",
            "google-analytics",
            "analytics",
            "tracking",
            "tracker",
            "pixel",
            "beacon",
        )
    }
}
