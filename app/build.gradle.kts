plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Čísla verzí se v GitHub Actions odvozují automaticky:
//  - versionCode = pořadové číslo běhu workflow (každé sestavení je vyšší => telefon nabídne aktualizaci)
//  - versionName = název tagu (např. v1.2) nebo 1.N (N = počet commitů v main, viz workflow)
val ciRunNumber: Int = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
// Repozitář s vydáními: v GitHub Actions se odvodí z názvu repozitáře (vlastník/název).
val updateRepo: String = System.getenv("GITHUB_REPOSITORY")?.takeIf { it.isNotBlank() }
    ?: "Ladirp/MusicSquare"
// Průběžně aktualizované vydání s posledním APK (viz .github/workflows/build-apk.yml).
// V adrese se "&" musí zakódovat jako %26.
val updateTag = "Latest&Greatest"
// Bezpečné escapování hodnot před vložením do generovaného BuildConfig.java.
fun String.escapeBuildConfig(): String =
    replace("\\", "\\\\").replace("\"", "\\\"")

// Odkaz pro pozvánky (varianta github = APK z GitHub Releases); lze přepsat proměnnou prostředí INVITE_URL.
// Varianta play má vlastní odkaz na Google Play (viz productFlavors).
val inviteUrl: String = System.getenv("INVITE_URL")?.trim()
    ?.takeIf { it.startsWith("https://") }
    ?: "https://github.com/$updateRepo/releases/tag/Latest%26Greatest"
val playUrl = "https://play.google.com/store/apps/details?id=cz.musicsquare"
// Odkaz na dobrovolný příspěvek vývojáři (např. Ko-fi, Buy Me a Coffee, GitHub Sponsors, PayPal.me).
// Nastavte před vydáním přes proměnnou prostředí DONATE_URL (jen https://).
val donateUrl: String = System.getenv("DONATE_URL")?.trim()
    ?.takeIf { it.startsWith("https://") }
    ?: ""
// Odkaz na zásady ochrany soukromí (vyžadováno v Google Play Console).
val privacyUrl: String = System.getenv("PRIVACY_URL")?.trim()
    ?.takeIf { it.startsWith("https://") }
    ?: "https://github.com/$updateRepo/blob/main/PRIVACY.md"
val ciVersionName: String = System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() }
    ?: "1.0"

android {
    namespace = "cz.musicsquare"
    compileSdk = 35

    defaultConfig {
        applicationId = "cz.musicsquare"
        minSdk = 29
        targetSdk = 35
        versionCode = ciRunNumber
        versionName = ciVersionName
        buildConfigField("String", "INVITE_URL", "\"${inviteUrl.escapeBuildConfig()}\"")
        buildConfigField("String", "DONATE_URL", "\"${donateUrl.escapeBuildConfig()}\"")
        buildConfigField("String", "PRIVACY_URL", "\"${privacyUrl.escapeBuildConfig()}\"")
        buildConfigField("String", "UPDATE_REPO", "\"${updateRepo.escapeBuildConfig()}\"")
        buildConfigField("String", "UPDATE_TAG", "\"${updateTag.escapeBuildConfig()}\"")

        ndk {
            // FFmpeg dekodér obsahuje nativní knihovny – telefony používají ARM.
            // Jen 64bit ARM (všechny telefony zhruba od roku 2017) – LibVLC je velká knihovna.
            abiFilters += listOf("arm64-v8a")
        }
    }

    // Dvě varianty aplikace:
    //  - github: APK z GitHub Releases s vlastním aktualizátorem (pozvánky přátelům)
    //  - play:   balíček AAB pro Google Play, bez aktualizátoru a bez oprávnění instalovat aplikace
    //            (oprávnění odebírá app/src/play/AndroidManifest.xml)
    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "true")
        }
        create("play") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "false")
            buildConfigField("String", "INVITE_URL", "\"${playUrl.escapeBuildConfig()}\"")
        }
    }

    bundle {
        language {
            // Ponechat všechny jazyky v balíčku kvůli přepínání jazyka aplikace offline (Android 13+)
            enableSplit = false
        }
    }

    signingConfigs {
        // Vlastní klíč z GitHub Secrets (SIGNING_*, zavést před veřejným vydáním), jinak stabilní
        // "CI debug" klíč z repozitáře.
        // Stabilní klíč je důležitý: Android dovolí nainstalovat novou verzi přes starou
        // jen tehdy, když jsou obě podepsané stejným klíčem.
        create("ci") {
            val ksPath = System.getenv("SIGNING_KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD")
            } else {
                storeFile = file("ci-debug.keystore")
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("ci")
        }
        release {
            // Zmenšení kódu a nepoužitých prostředků (menší APK), pravidla v proguard-rules.pro
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("ci")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        // Model musí zůstat nekomprimovaný, aby šel namapovat do paměti
        noCompress += "tflite"
    }

    packaging {
        jniLibs {
            // Komprimované nativní knihovny = výrazně menší APK (LibVLC, FFmpeg)
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // Bouncy Castle (pro SMB) nese vlastní manifesty pro novější Javu
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Přehrávání: Media3 ExoPlayer + MediaSession + FFmpeg dekodér (FLAC, ALAC, OPUS, ...)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.common)
    implementation(libs.jellyfin.media3.ffmpeg.decoder)
    // LibVLC – převod WMA na WAV
    implementation(libs.libvlc.all)
    // NAS: sdílené složky v síti (SMB 2/3)
    implementation(libs.smbj)
    // Posílání hudby přímo mezi SquarePlayery (Nearby Connections: Bluetooth + Wi‑Fi Direct)
    implementation(libs.play.services.nearby)
    // TensorFlow Lite – odhad žánru modelem YAMNet
    implementation(libs.tensorflow.lite)

    // Databáze
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.coil.compose)
}
