package org.openwild.app.core

import org.json.JSONObject
import java.net.URI

/**
 * Pl@ntNet identify request, without the network call.
 * The key the person types wins. A private build may supply a key that is not in source control;
 * it is used only when the field on the phone is empty.
 */
object PlantNetRequest {
    const val HOST = "my-api.plantnet.org"

    data class IdentifyHit(
        val scientific: String,
        val common: String?,
        val score: Double,
        val imageUrls: List<String> = emptyList(),
        val imageCredit: String? = null,
    )

    data class IdentifyOutcome(
        val hits: List<IdentifyHit>,
        val remaining: Int?,
    )

    fun resolveKey(userField: String, buildSecret: String): String {
        val typed = userField.trim()
        if (typed.isNotEmpty()) return typed
        return buildSecret.trim()
    }

    /** Pl@ntNet organ tag for one photo. Mushrooms have no organ tag; the service is for plants. */
    fun organ(part: String): String = when (part) {
        "LEAF" -> "leaf"
        "FLOWER_FRUIT" -> "flower"
        "BARK" -> "bark"
        else -> "auto"
    }

    /** HTTPS image URLs on plantnet.org hosts only, for suggestion thumbnails. */
    fun isAllowedImageUrl(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return host == "plantnet.org" || host.endsWith(".plantnet.org")
    }

    fun parseIdentify(body: String): IdentifyOutcome? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val arr = json.optJSONArray("results") ?: return null
        val hits = buildList {
            for (i in 0 until minOf(5, arr.length())) {
                val row = arr.optJSONObject(i) ?: continue
                val species = row.optJSONObject("species") ?: continue
                val name = species.optString("scientificNameWithoutAuthor").ifBlank {
                    species.optString("scientificName")
                }.substringBefore(" (").trim()
                if (name.isBlank()) continue
                val commons = species.optJSONArray("commonNames")
                val common = if (commons != null && commons.length() > 0) commons.optString(0).takeIf { it.isNotBlank() } else null
                add(IdentifyHit(name, common, row.optDouble("score", 0.0), imageUrls(row), imageCredit(row)))
            }
        }
        if (hits.isEmpty()) return null
        val remaining = if (json.has("remainingIdentificationRequests")) json.optInt("remainingIdentificationRequests") else null
        return IdentifyOutcome(hits, remaining)
    }

    private fun imageUrls(row: JSONObject): List<String> {
        val images = row.optJSONArray("images") ?: return emptyList()
        return buildList {
            for (j in 0 until minOf(images.length(), 6)) {
                val img = images.optJSONObject(j) ?: continue
                val urlObj = img.optJSONObject("url")
                val url = listOf("m", "s", "o").firstNotNullOfOrNull { key ->
                    urlObj?.optString(key)?.takeIf { it.isNotBlank() }
                } ?: img.optString("url").takeIf { it.isNotBlank() }
                if (url != null && isAllowedImageUrl(url)) add(url)
            }
        }
    }

    private fun imageCredit(row: JSONObject): String? {
        val images = row.optJSONArray("images") ?: return null
        val first = images.optJSONObject(0) ?: return null
        return first.optString("author").takeIf { it.isNotBlank() }
            ?: first.optString("credit").takeIf { it.isNotBlank() }
    }
}
