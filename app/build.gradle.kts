plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Čísla verzí v GitHub Actions přebíjejí hodnoty z defaultConfig:
//  - versionCode = pořadové číslo běhu workflow (každé sestavení je vyšší => telefon nabídne aktualizaci)
//  - versionName = název tagu (např. v1.2) nebo 1.N (N = počet commitů v main, viz workflow)
val ciVersionCode: Int? = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
val ciVersionName: String? = System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() }
// Repozitář s vydáními: v GitHub Actions se odvodí z názvu repozitáře (vlastník/název).
val updateRepo: String = System.getenv("GITHUB_REPOSITORY")?.takeIf { it.isNotBlank() }
    ?: "Ladirp/MusicSquare"
// Průběžně aktualizované vydání s posledním APK (viz .github/workflows/build-apk.yml).
// V adrese se "&" musí zakódovat jako %26.
val updateTag = "Latest&Greatest"
// Bezpečné escapování hodnot před vložením do generovaného BuildConfig.java.
fun String.escapeBuildConfig(): String =
    replace("\\", "\\\\").replace("\"", "\\\"")

// Odkaz pro pozvánky ve verzi z GitHubu; lze přepsat proměnnou prostředí INVITE_URL.
val inviteUrl: String = System.getenv("INVITE_URL")?.trim()
    ?.takeIf { it.startsWith("https://") }
    ?: "https://github.com/$updateRepo/releases/tag/Latest%26Greatest"
// Odkaz pro pozvánky ve verzi z Google Play
val playUrl = "https://play.google.com/store/apps/details?id=cz.musicsquare"
// Odkaz na zásady ochrany soukromí (vyžadováno v Google Play Console).
val privacyUrl: String = System.getenv("PRIVACY_URL")?.trim()
    ?.takeIf { it.startsWith("https://") }
    ?: "https://github.com/$updateRepo/blob/main/PRIVACY.md"

/** Podpisový klíč: soubor a hesla z proměnných prostředí. */
class SigningKey(val file: File, val storePassword: String?, val alias: String, val keyPassword: String?)

fun env(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

// Klíč pro Google Play. Pořadí: SIGNING_* (GitHub Secrets), pak proměnné, které nastavuje Google AI Studio.
val playKey: SigningKey? =
    env("SIGNING_KEYSTORE_PATH")?.let { file(it) }?.takeIf { it.exists() }
        ?.let { SigningKey(it, env("SIGNING_STORE_PASSWORD"), env("SIGNING_KEY_ALIAS") ?: "squareplayer", env("SIGNING_KEY_PASSWORD")) }
        ?: file(env("KEYSTORE_PATH") ?: "$rootDir/my-upload-key.jks").takeIf { it.exists() }
            ?.let { SigningKey(it, env("STORE_PASSWORD"), env("KEY_ALIAS") ?: "upload", env("KEY_PASSWORD")) }
// V GitHub Actions se bez klíče balíček jen zkušebně podepíše klíčem z repozitáře (do obchodu ho nahrát nejde).
val onGitHubActions = System.getenv("GITHUB_ACTIONS") == "true"

android {
    namespace = "cz.musicsquare"
    compileSdk = 36

    defaultConfig {
        applicationId = "cz.musicsquare"
        minSdk = 29
        targetSdk = 36
        // Při nahrávání na Google Play mimo GitHub Actions číslo před každým dalším nahráním zvyšte
        versionCode = 1
        versionName = "1.30"
        ciVersionCode?.let { versionCode = it }
        ciVersionName?.let { versionName = it }
        buildConfigField("String", "INVITE_URL", "\"${playUrl.escapeBuildConfig()}\"")
        buildConfigField("String", "PRIVACY_URL", "\"${privacyUrl.escapeBuildConfig()}\"")
        buildConfigField("String", "UPDATE_REPO", "\"${updateRepo.escapeBuildConfig()}\"")
        buildConfigField("String", "UPDATE_TAG", "\"${updateTag.escapeBuildConfig()}\"")
        // Výchozí je verze pro Google Play (bundleRelease => app-release.aab); verzi pro přátele viz buildTypes.github
        buildConfigField("boolean", "SELF_UPDATE", "false")

        ndk {
            // FFmpeg dekodér obsahuje nativní knihovny – telefony používají ARM.
            // Jen 64bit ARM (všechny telefony zhruba od roku 2017) – LibVLC je velká knihovna.
            abiFilters += listOf("arm64-v8a")
        }
    }

    bundle {
        language {
            // Ponechat všechny jazyky v balíčku kvůli přepínání jazyka aplikace offline (Android 13+)
            enableSplit = false
        }
    }

    signingConfigs {
        // Stabilní klíč z repozitáře pro APK z GitHubu. Neměnit: Android dovolí nainstalovat novou verzi
        // přes starou jen tehdy, když jsou obě podepsané stejným klíčem.
        create("ci") {
            storeFile = file("ci-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        playKey?.let { key ->
            create("play") {
                storeFile = key.file
                storePassword = key.storePassword
                keyAlias = key.alias
                keyPassword = key.keyPassword
            }
        }
    }

    // Bez productFlavors: Google AI Studio čeká výsledek bundleRelease v bundle/release/app-release.aab.
    //  - release: Google Play (AAB), bez aktualizátoru a bez oprávnění instalovat aplikace
    //  - github:  APK z GitHub Releases s vlastním aktualizátorem; rozdíly jsou v app/src/github
    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("ci")
        }
        release {
            // Zmenšení kódu a nepoužitých prostředků (menší APK), pravidla v proguard-rules.pro
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("play")
                ?: if (onGitHubActions) signingConfigs.getByName("ci") else null
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("github") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            signingConfig = signingConfigs.getByName("ci")
            buildConfigField("boolean", "SELF_UPDATE", "true")
            buildConfigField("String", "INVITE_URL", "\"${inviteUrl.escapeBuildConfig()}\"")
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

// Nepodepsaný balíček Google Play odmítne až po nahrání, proto sestavení raději skončí hned se srozumitelnou chybou.
if (playKey == null && !onGitHubActions) {
    gradle.taskGraph.whenReady {
        if (allTasks.any { it.project == project && it.name in setOf("bundleRelease", "assembleRelease") }) {
            throw GradleException(
                "Chybí podpisový klíč pro Google Play. Nastavte SIGNING_KEYSTORE_PATH, SIGNING_STORE_PASSWORD, " +
                    "SIGNING_KEY_ALIAS a SIGNING_KEY_PASSWORD (v Google AI Studiu KEYSTORE_PATH, STORE_PASSWORD, KEY_PASSWORD).",
            )
        }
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
    // Dobrovolné příspěvky výhradně přes Google Play Billing
    implementation(libs.play.billing.ktx)
    // TensorFlow Lite – odhad žánru modelem YAMNet
    implementation(libs.litert)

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
