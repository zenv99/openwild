package org.openwild.app.pack

import android.content.Context
import org.json.JSONObject
import org.openwild.app.BuildConfig
import org.openwild.app.ml.Embedder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Downloads, verifies and stores region packs in app-private storage (filesDir/packs). */
class PackManager(private val context: Context) {
    companion object {
        /** The newer download for an installed pack of the same kind (essentials stays essentials), if any. */
        fun updateFor(p: InstalledPack, r: RemotePack): RemotePack? =
            if (p.light && r.essentials != null) r.essentials.takeIf { it.version > p.version }
            else r.takeIf { it.version > p.version }

        /** The only hosts the app will ever contact: GitHub release downloads and the CDN they redirect to. */
        val ALLOWED_HOSTS = listOf("github.com", "githubusercontent.com")
        private const val ENABLED = "enabled_regions"
        private const val BRAIN = "brain_on"
        private const val BRAIN_CHOICE = "brain_choice"
        private const val BRAIN_MODEL = "brain_model"
        private const val SCAN_DETAIL = "scan_detail"
        const val BRAIN_STANDARD = "standard"
        const val BRAIN_CAREFUL = "careful"
        const val BRAIN_FAST = "fast"
        const val BRAIN_BIOCLIP = "bioclip"
    }


    data class RemotePack(
        val regionId: String,
        val name: String,
        val version: Int,
        val url: String,
        val sha256: String,
        val size: Long,
        val speciesCount: Int,
        /** Smaller first download for big regions: every plant, all deadly-plant photos, fewer of the rest. */
        val essentials: RemotePack? = null,
        /** Plants that have at least one real photo in this download (shown as "what's new" on updates). */
        val photoSpecies: Int = 0,
    ) {
        /** What a first download of this region fetches. */
        val first: RemotePack get() = essentials ?: this
    }

    data class InstalledPack(
        val regionId: String, val name: String, val version: Int, val file: File, val compatible: Boolean,
        /** Installed from the "essentials" download (fewer photos); the full set is offered as an upgrade. */
        val light: Boolean = false,
        val speciesCount: Int = 0,
        /** True when the pack has photo fingerprints, so Identify can match a picture. */
        val photoId: Boolean = false,
    )


    /** A pack shipped inside the APK. It is not copied onto the device until the user chooses that region. */
    data class BundledPack(
        val regionId: String,
        val version: Int,
        val fileName: String,
        val speciesCount: Int,
        val complete: Boolean,
    )

    private val dir = File(context.filesDir, "packs").apply { mkdirs() }
    private val indexCache = File(context.filesDir, "index.json")
    private val prefs = context.getSharedPreferences("openwild", Context.MODE_PRIVATE)

    var activeRegionId: String?
        get() = prefs.getString("active_region", null)
        set(v) = prefs.edit().putString("active_region", v).apply()

    /** Regions included in Identify and eligible for Explore. Empty means the preference was never set. */
    fun enabledRegionIds(): Set<String> = prefs.getStringSet(ENABLED, null)?.toSet() ?: emptySet()

    fun hasEnabledPreference(): Boolean = prefs.contains(ENABLED)

    fun setEnabledRegions(ids: Set<String>) {
        prefs.edit().putStringSet(ENABLED, ids.toSet()).apply()
    }

    /** Photo identification model. Off still leaves search and browse working. */
    var brainOn: Boolean
        get() = prefs.getBoolean(BRAIN, true)
        set(v) = prefs.edit().putBoolean(BRAIN, v).apply()

    /**
     * Which model Identify uses. "standard" is the model built into the app.
     * "bioclip" is the optional download, and only runs when that file and a matching
     * boost for the open pack are on the phone.
     */
    var brainModel: String
        get() {
            val raw = prefs.getString(BRAIN_MODEL, null)
            if (raw == BRAIN_STANDARD || raw == BRAIN_BIOCLIP) return raw
            val old = prefs.getString(BRAIN_CHOICE, null)
            return if (old == BRAIN_BIOCLIP || betterRecognition) BRAIN_BIOCLIP else BRAIN_STANDARD
        }
        set(v) {
            val model = if (v == BRAIN_BIOCLIP) BRAIN_BIOCLIP else BRAIN_STANDARD
            prefs.edit().putString(BRAIN_MODEL, model).apply()
        }

    /** Several looks at the photo, or one. Independent of which model is selected. */
    var scanCareful: Boolean
        get() {
            val raw = prefs.getString(SCAN_DETAIL, null)
            if (raw == BRAIN_FAST) return false
            if (raw == BRAIN_CAREFUL) return true
            return prefs.getString(BRAIN_CHOICE, null) != BRAIN_FAST
        }
        set(v) {
            prefs.edit().putString(SCAN_DETAIL, if (v) BRAIN_CAREFUL else BRAIN_FAST).apply()
        }

    /** Bytes of the model shipped inside the app. Zero when this build has no model file. */
    fun brainAssetBytes(): Long = try {
        context.assets.openFd("embedder.tflite").use { it.declaredLength }
    } catch (e: Exception) {
        0L
    }

    fun installed(): List<InstalledPack> =
        dir.listFiles { f -> f.extension == "owpack" }.orEmpty().mapNotNull { f ->
            val meta = RegionPack.readMeta(f) ?: return@mapNotNull null
            InstalledPack(
                regionId = meta["region_id"] ?: f.nameWithoutExtension,
                name = meta["region_name"] ?: f.nameWithoutExtension,
                version = meta["pack_version"]?.toIntOrNull() ?: 0,
                file = f,
                // Guide-only packs (no photo fingerprints) work with any model.
                compatible = meta["model_id"] == Embedder.modelId(context) || RegionPack.prototypeCount(f) == 0,
                light = meta["light"] == "1",
                speciesCount = RegionPack.speciesCount(f),
                photoId = RegionPack.prototypeCount(f) > 0,
            )
        }.sortedBy { it.name }

    fun fileFor(regionId: String) = File(dir, "$regionId.owpack")

    /** Packs the APK can install. Empty when assets/packs/catalog.json is absent. Nothing is copied here. */
    fun bundledCatalog(): List<BundledPack> = runCatching {
        val text = context.assets.open("packs/catalog.json").bufferedReader().use { it.readText() }
        val arr = org.json.JSONArray(text)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val file = o.getString("file")
            if (file.contains('/') || file.contains('\\') || file.contains("..")) return@mapNotNull null
            BundledPack(
                regionId = o.getString("region_id"),
                version = o.getInt("version"),
                fileName = file,
                speciesCount = o.optInt("species_count"),
                complete = o.optBoolean("complete", false),
            )
        }
    }.getOrDefault(emptyList())

    /**
     * Copy one bundled pack into app storage. Called only after the user chooses that region
     * (or taps update). Does not run on launch.
     */
    fun installBundled(regionId: String, onProgress: (TransferProgress) -> Unit = {}): Boolean {
        val entry = bundledCatalog().firstOrNull { it.regionId == regionId && it.complete } ?: return false
        val tmp = File(dir, "${entry.regionId}.bundled")
        val assetPath = "packs/${entry.fileName}"
        val total = runCatching { context.assets.openFd(assetPath).use { it.length } }.getOrDefault(0L).coerceAtLeast(0L)
        context.assets.open(assetPath).use { input ->
            tmp.outputStream().use { out -> copyWithProgress(input, out, total, installing = true, onProgress = onProgress) }
        }
        val meta = RegionPack.readMeta(tmp)
        if (meta?.get("region_id") != regionId) {
            tmp.delete()
            return false
        }
        val dest = fileFor(regionId)
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        return dest.exists()
    }

    /**
     * Install a region pack from a file the user picked (Files app, USB, Bluetooth, SD card...).
     * Validated before install. This is how new regions arrive: the app never goes online.
     */
    fun importPack(uri: android.net.Uri): String {
        val tmp = File(dir, "import.tmp")
        context.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            ?: throw IOException("Can't read that file")
        val meta = RegionPack.readMeta(tmp)
        val region = meta?.get("region_id")
        if (meta == null || region == null || meta["schema_version"] == null) {
            tmp.delete()
            throw IOException("That isn't an OpenWild region file")
        }
        if (meta["model_id"] != Embedder.modelId(context) && RegionPack.prototypeCount(tmp) > 0) {
            tmp.delete()
            throw IOException("That region file needs a newer app version")
        }
        val dest = fileFor(region)
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        return region
    }

    /** Fetch the list of downloadable region packs (GitHub release "packs", index.json). */
    fun fetchIndex(): List<RemotePack> {
        if (!BuildConfig.ALLOW_NETWORK) throw IOException("Network disabled in this build")
        val text = try {
            httpGet(BuildConfig.PACK_INDEX_URL).also { indexCache.writeText(it) }
        } catch (e: IOException) {
            if (indexCache.exists()) indexCache.readText() else throw e
        }
        val root = JSONObject(text)
        val packs = root.getJSONArray("packs")
        return (0 until packs.length()).map { i ->
            val p = packs.getJSONObject(i)
            val e = p.optJSONObject("essentials")
            RemotePack(
                regionId = p.getString("region_id"),
                name = p.getString("name"),
                version = p.getInt("version"),
                url = p.getString("url"),
                sha256 = p.getString("sha256"),
                size = p.optLong("size"),
                speciesCount = p.optInt("species_count"),
                photoSpecies = p.optInt("photo_species"),
                essentials = e?.let {
                    RemotePack(
                        regionId = p.getString("region_id"), name = p.getString("name"), version = it.getInt("version"),
                        url = it.getString("url"), sha256 = it.getString("sha256"), size = it.optLong("size"),
                        speciesCount = p.optInt("species_count"),
                    )
                },
            )
        }
    }

    /** Download, verify checksum and model compatibility, then atomically install. */
    fun download(pack: RemotePack, onProgress: (TransferProgress) -> Unit) {
        if (!BuildConfig.ALLOW_NETWORK) throw IOException("Network disabled in this build")
        val tmp = File(dir, "${pack.regionId}.download")
        val digest = MessageDigest.getInstance("SHA-256")
        onProgress(TransferProgress(0, pack.size))
        val conn = open(pack.url)
        try {
            val total = if (conn.contentLengthLong > 0) conn.contentLengthLong else pack.size
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    copyWithProgress(input, out, total, digest, onProgress = onProgress)
                }
            }
        } finally {
            conn.disconnect()
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        if (!hex.equals(pack.sha256, ignoreCase = true)) {
            tmp.delete()
            throw IOException("Checksum mismatch for ${pack.regionId}")
        }
        val meta = RegionPack.readMeta(tmp)
        if (meta == null || (meta["model_id"] != Embedder.modelId(context) && RegionPack.prototypeCount(tmp) > 0)) {
            tmp.delete()
            throw IOException("Pack ${pack.regionId} was built for a different model; update the app")
        }
        val dest = fileFor(pack.regionId)
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }

    // ---------------- Optional "Better recognition" upgrade (BioCLIP 2) ----------------

    data class Upgrade(val modelUrl: String, val modelSha256: String, val modelSize: Long, val boosts: Map<String, RemoteBoost>)
    data class RemoteBoost(val regionId: String, val url: String, val sha256: String, val size: Long, val packVersion: Int)

    val upgradeDir: File get() = File(context.filesDir, "upgrade").apply { mkdirs() }
    val upgradeModel: File get() = File(upgradeDir, "bioclip2.tflite")
    fun boostFile(regionId: String) = File(upgradeDir, "$regionId.bioclip2.owboost")

    private val upgradePrefs get() = context.getSharedPreferences("upgrade", Context.MODE_PRIVATE)
    var betterRecognition: Boolean
        get() = upgradePrefs.getBoolean("on", false)
        set(v) = upgradePrefs.edit().putBoolean("on", v).apply()

    /** Model and per-region boost files available on GitHub (release "models" and "packs"). */
    fun fetchUpgrade(): Upgrade {
        if (!BuildConfig.ALLOW_NETWORK) throw IOException("Network disabled in this build")
        // The BioCLIP 2 model still lives on the private source repo. This build does not
        // call that URL (it 404s for public users). Turn on BIOCLIP_UPGRADE_ENABLED only
        // when a public model host exists.
        if (!BuildConfig.BIOCLIP_UPGRADE_ENABLED) {
            throw IOException("BioCLIP 2 model is not available in this build")
        }
        val packsBase = BuildConfig.PACK_INDEX_URL.substringBeforeLast("/")
        val modelsBase = BuildConfig.REPO_URL + "/releases/download"
        val m = JSONObject(httpGet("$modelsBase/models/bioclip2.json"))
        val arr = org.json.JSONArray(runCatching { httpGet("$packsBase/boosts.json") }.getOrDefault("[]"))
        val boosts = (0 until arr.length()).map { arr.getJSONObject(it) }.associate { b ->
            b.getString("region_id") to RemoteBoost(
                b.getString("region_id"), b.getString("url"), b.getString("sha256"), b.optLong("size"),
                b.optString("pack_version").toIntOrNull() ?: 0,
            )
        }
        return Upgrade("$modelsBase/models/bioclip2.tflite", m.getString("sha256"), m.optLong("bytes"), boosts)
    }

    /** Download a file from GitHub, verify its SHA-256, then move it into place. */
    fun downloadVerified(url: String, sha256: String, size: Long, dest: File, onProgress: (TransferProgress) -> Unit) {
        if (!BuildConfig.ALLOW_NETWORK) throw IOException("Network disabled in this build")
        val tmp = File(dest.parentFile, dest.name + ".download")
        val digest = MessageDigest.getInstance("SHA-256")
        onProgress(TransferProgress(0, size))
        val conn = open(url)
        try {
            val total = if (conn.contentLengthLong > 0) conn.contentLengthLong else size
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    copyWithProgress(input, out, total, digest, onProgress = onProgress)
                }
            }
        } finally {
            conn.disconnect()
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        if (!hex.equals(sha256, ignoreCase = true)) {
            tmp.delete()
            throw IOException("Checksum mismatch for ${dest.name}")
        }
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }

    fun removeUpgrade() {
        upgradeDir.listFiles()?.forEach { it.delete() }
        betterRecognition = false
        if (brainModel == BRAIN_BIOCLIP) brainModel = BRAIN_STANDARD
    }

    fun delete(regionId: String) {
        fileFor(regionId).delete()
        if (activeRegionId == regionId) activeRegionId = null
        if (hasEnabledPreference()) setEnabledRegions(enabledRegionIds() - regionId)
    }


    /** Copy [input] to [output], reporting bytes even when [total] is 0 (unknown size). */
    private fun copyWithProgress(
        input: InputStream,
        output: OutputStream,
        total: Long,
        digest: MessageDigest? = null,
        installing: Boolean = false,
        onProgress: (TransferProgress) -> Unit,
    ): Long {
        val buf = ByteArray(1 shl 16)
        var done = 0L
        var lastDone = 0L
        var lastTick = 0L
        onProgress(TransferProgress(0, total, installing))
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            output.write(buf, 0, n)
            digest?.update(buf, 0, n)
            done += n
            val now = System.nanoTime()
            if (done - lastDone >= 256 * 1024 || now - lastTick >= 200_000_000L) {
                lastDone = done
                lastTick = now
                onProgress(TransferProgress(done, total, installing))
            }
        }
        onProgress(TransferProgress(done, total, installing))
        return done
    }

    private fun checkHost(u: URL) {
        if (u.protocol != "https" || ALLOWED_HOSTS.none { u.host == it || u.host.endsWith(".$it") }) {
            throw IOException("Blocked: OpenWild only downloads region packs from GitHub (${u.host})")
        }
    }

    private fun open(url: String): HttpURLConnection {
        var current = URL(url)
        repeat(5) { // follow redirects (GitHub Releases redirects to its CDN)
            checkHost(current)
            val c = (current.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = false // we follow redirects ourselves, checking each host
                setRequestProperty("User-Agent", "OpenWild-Android")
            }
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: throw IOException("Redirect without location")
                c.disconnect()
                current = URL(current, loc)
            } else if (code == 200) {
                return c
            } else {
                c.disconnect()
                throw IOException("HTTP $code for $current")
            }
        }
        throw IOException("Too many redirects for $url")
    }

    private fun httpGet(url: String): String {
        val c = open(url)
        return try { c.inputStream.bufferedReader().readText() } finally { c.disconnect() }
    }
}
