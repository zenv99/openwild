package org.openwild.app.pack

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import org.json.JSONObject
import org.openwild.app.core.RegionInfo

/** Offline region detection: last known coarse location + bundled region boxes. No Google Play Services. */
object Location {

    /** (lon, lat) or null. Caller must hold ACCESS_COARSE_LOCATION. Location never leaves the phone. */
    @SuppressLint("MissingPermission")
    fun lastKnown(context: Context): Pair<Double, Double>? = try {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        lm.getProviders(true)
            .mapNotNull { lm.getLastKnownLocation(it) }
            .maxByOrNull { it.time }
            ?.let { it.longitude to it.latitude }
    } catch (e: SecurityException) {
        null
    }

    /** A last known fix with its accuracy in metres (null when unknown). */
    data class Fix(val lat: Double, val lon: Double, val accuracyM: Double?)

    /**
     * The freshest last known fix, preferring the most accurate among recent ones. Precise only when the person
     * allowed precise location; with approximate permission Android returns a coarse fix. Caller must hold a
     * location permission. Used only for the photo inbox, when the person leaves location on.
     */
    @SuppressLint("MissingPermission")
    fun lastKnownFix(context: Context): Fix? = try {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val all = lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }
        val newest = all.maxOfOrNull { it.time } ?: 0L
        all.filter { newest - it.time < 2 * 60_000 }
            .minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE }
            ?.let { Fix(it.latitude, it.longitude, if (it.hasAccuracy()) it.accuracy.toDouble() else null) }
    } catch (e: SecurityException) {
        null
    }

    fun bundledRegions(context: Context): List<RegionInfo> = try {
        val root = JSONObject(context.assets.open("regions.json").bufferedReader().readText())
        val arr = root.getJSONArray("regions")
        (0 until arr.length()).map { i ->
            val r = arr.getJSONObject(i)
            val boxes = r.getJSONArray("bbox")
            RegionInfo(
                id = r.getString("id"),
                name = r.getString("name"),
                boxes = (0 until boxes.length()).map { j ->
                    val b = boxes.getJSONArray(j)
                    DoubleArray(4) { k -> b.getDouble(k) }
                },
                continent = r.optString("continent", ""),
                parentId = r.optString("parent", "").ifBlank { null },
                hidden = r.optBoolean("hidden", false),
            )
        }
    } catch (e: Exception) {
        emptyList()
    }
}
