plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Project links and settings. Override any with -P<name>=... when building.
val repoUrl: String = (findProperty("repoUrl") as String?) ?: "https://github.com/zenv99/openwild"
// Public pack host (source repo stays private).
val packsRepoUrl: String = (findProperty("packsRepoUrl") as String?) ?: "https://github.com/zenv99/openwild-packs"
val packIndexUrl: String = (findProperty("packIndexUrl") as String?) ?: "$packsRepoUrl/releases/download/packs-2026-12-06/index.json"
// Bitcoin Lightning address for tips.
val lightningAddress: String = (findProperty("lightningAddress") as String?) ?: "zenv9@cake.cash"
// App feedback inbox. Used instead of GitHub issues, because the source repo is private.
val feedbackEmail: String = (findProperty("feedbackEmail") as String?) ?: "zenv9@proton.me"
// Google Play restricts in-app donation links; build Play releases with -PshowDonations=false.
val showDonations: Boolean = ((findProperty("showDonations") as String?) ?: "false").toBoolean()

// Private release key, supplied by CI from GitHub secrets (never committed).
// Debug builds use the default Android debug key. A release task that needs
// signing fails if the private key is missing (no fallback). CI pull requests
// can package an unsigned release with -PunsignedRelease=true.
val releaseStorePath = System.getenv("OW_KEYSTORE")?.takeIf { it.isNotBlank() && file(it).exists() }
val releaseStorePassword = System.getenv("OW_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
val releaseKeyAlias = System.getenv("OW_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val releaseKeyPassword = System.getenv("OW_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val hasReleaseSigning = releaseStorePath != null &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null
val allowUnsignedRelease = (findProperty("unsignedRelease") as String?) == "true"

android {
    namespace = "org.openwild.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.openwild.app"
        minSdk = 26
        targetSdk = 35
        // CI stamps every build with a rising number so updaters (Obtainium, F-Droid clients) see new versions.
        // versionCode stays on that run number. v0.7.89 shipped as 189, and later runs are higher,
        // so a 1.0 build still installs over it. The displayed name is 1.0.N (1.0.0-dev locally).
        val build = (System.getenv("OW_BUILD_NUMBER") ?: "0").toInt()
        versionCode = 100 + build
        val releaseName = System.getenv("OW_VERSION_NAME")
        versionName = if (!releaseName.isNullOrBlank()) releaseName else "1.0.0-dev"
        buildConfigField("String", "PACK_INDEX_URL", "\"$packIndexUrl\"")
        buildConfigField("String", "PACKS_REPO_URL", "\"$packsRepoUrl\"")
        buildConfigField("String", "REPO_URL", "\"$repoUrl\"")
        buildConfigField("String", "LIGHTNING_ADDRESS", "\"$lightningAddress\"")
        buildConfigField("String", "FEEDBACK_EMAIL", "\"$feedbackEmail\"")
        buildConfigField("boolean", "SHOW_DONATIONS", "$showDonations")
        // The app has no INTERNET permission; keep network code paths switched off too.
        buildConfigField("boolean", "ALLOW_NETWORK", "true")
        // Photo inbox and online check are off in the free build. Keep the code; turn on only
        // with -PinboxEnabled=true or -PonlineCheck=true (debug also accepts -PinboxDebug=true).
        val inboxEnabled = (
            (findProperty("inboxEnabled") as String?)
                ?: (findProperty("inboxDebug") as String?)
                ?: "false"
        ).toBoolean()
        val onlineCheckEnabled = ((findProperty("onlineCheck") as String?) ?: "false").toBoolean()
        buildConfigField("boolean", "INBOX_ENABLED", "$inboxEnabled")
        buildConfigField("boolean", "ONLINE_CHECK_ENABLED", "$onlineCheckEnabled")
        // BioCLIP 2 model files still sit on the private source repo, so this build
        // does not fetch them. Turn on only with -PbioclipUpgrade=true when a public model host exists.
        val bioclipUpgradeEnabled = ((findProperty("bioclipUpgrade") as String?) ?: "false").toBoolean()
        buildConfigField("boolean", "BIOCLIP_UPGRADE_ENABLED", "$bioclipUpgradeEnabled")
        // Optional Pl@ntNet key for a private build. Empty in source and in CI.
        // A key typed in the app replaces this. Never commit a real key.
        val plantnetKey = (System.getenv("OW_PLANTNET_API_KEY") ?: (findProperty("plantnetApiKey") as String?) ?: "")
            .replace(Regex("[^A-Za-z0-9-]"), "")
        buildConfigField("String", "PLANTNET_API_KEY", "\"$plantnetKey\"")
    }

    if (hasReleaseSigning) {
        signingConfigs.create("release") {
            storeFile = file(releaseStorePath!!)
            storePassword = releaseStorePassword!!
            keyAlias = releaseKeyAlias!!
            keyPassword = releaseKeyPassword!!
        }
    }

    buildTypes {
        debug {
            // INBOX_ENABLED and ONLINE_CHECK_ENABLED come from defaultConfig (off unless -P flags).
        }
        release {
            // Not debuggable, shrunk and obfuscated. Signed only with the private release key.
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        noCompress += "tflite"     // memory-map the model straight from the APK
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons)
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.exifinterface)
    implementation(libs.litert)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.ui.tooling)
    testImplementation(libs.junit)
}

gradle.taskGraph.whenReady {
    val needsSignedRelease = allTasks.any { task ->
        val n = task.name
        n == "assembleRelease" ||
            n == "bundleRelease" ||
            n.startsWith("signRelease") ||
            n == "packageReleaseBundle"
    }
    if (needsSignedRelease && !hasReleaseSigning && !allowUnsignedRelease) {
        throw GradleException(
            "Release signing requires OW_KEYSTORE, OW_STORE_PASSWORD, OW_KEY_ALIAS, and OW_KEY_PASSWORD. " +
                "These come from CI secrets and are never committed. " +
                "Debug builds use the default Android debug key. " +
                "For an unsigned release APK (CI checks), pass -PunsignedRelease=true."
        )
    }
}
