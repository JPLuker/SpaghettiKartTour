import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Torch runs on the device to turn the user's ROM into mk64.o2r, and it reads
// its extraction recipes off the filesystem. Ship them as APK assets; the
// launcher unpacks them into the app's external files directory on first run.
val repositoryRoot: File = rootProject.projectDir.parentFile

// Release signing: android/key.properties locally, the environment on CI.
// The file holds passwords, so it is gitignored and never read into the build
// output.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("key.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

val stageTorchAssets = tasks.register<Sync>("stageTorchAssets") {
    description = "Stages Torch's extraction inputs into the APK assets."
    into(layout.buildDirectory.dir("generated/torchAssets"))
    from(File(repositoryRoot, "config.yml"))
    from(File(repositoryRoot, "yamls")) { into("yamls") }
    from(File(repositoryRoot, "meta")) { into("meta") }
}

// Derived from the task rather than named as a plain path, so every consumer
// picks up the dependency. Naming the directory directly only looks fine until
// something other than the asset merge reads it — release builds run lint-vital
// over the source sets, and that failed on the missing dependency.
val stagedTorchAssets: Provider<File> = stageTorchAssets.map { it.destinationDir }

// AGP resolves legacy asset source paths without scheduling the producing Sync
// task. Ensure the recipes exist on a clean install, including debug builds.
tasks.named("preBuild") { dependsOn(stageTorchAssets) }

/** A build setting from -P<property> or the environment; empty when neither is given. */
fun tourSetting(property: String, env: String): String =
    (providers.gradleProperty(property).orNull ?: System.getenv(env) ?: "").trim()

// The asset is provided only to the private build job, outside the checkout.
val privateTitleDirectory = System.getenv("TOUR_PRIVATE_TITLE_DIR")?.takeIf { it.isNotBlank() }?.let { file(it) }
privateTitleDirectory?.let { dir ->
    require(tourSetting("testerFeed", "TOUR_TESTER_FEED") == "true" && tourSetting("publicAlpha", "TOUR_PUBLIC_ALPHA") != "true")
    require(System.getenv("GITHUB_ACTIONS") != "true" || System.getenv("GITHUB_REPOSITORY") == "JPLuker/SpaghettiKartTour-TesterFeed")
    val cover = dir.resolve("tester-title/cover.jpg")
    require(dir.walkTopDown().filter { it.isFile }.toList() == listOf(cover))
    val digest = MessageDigest.getInstance("SHA-256").digest(cover.readBytes()).joinToString("") { "%02x".format(it) }
    require(digest == "4065ef3268c938777a7c14ae17fbb36c5685fb5f6bb826b2ad9a42ea2f73c6fc") { "Unexpected private cover" }
}

android {
    namespace = "com.izzy.kart"
    compileSdk = 36
    ndkVersion = "30.0.15729638"

    buildFeatures {
        buildConfig = true
    }

    defaultConfig {
        applicationId = "com.izzy.kart"
        minSdk = 24
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Tester builds count up (CI: 1000 + the run number) so a newer one can
        // update an older one in place; a local build stays at 7.
        versionCode = tourSetting("tourVersionCode", "TOUR_VERSION_CODE").toIntOrNull()?.takeIf { it > 0 } ?: 7
        versionName = "2.0.0"
        // Names the exact build in a shared race log (RaceLog.kt). CI sets TOUR_GIT_SHA
        // to the commit it builds (a PR's own head, not GitHub's merge commit).
        buildConfigField("String", "GIT_SHA",
            "\"${tourSetting("tourGitSha", "TOUR_GIT_SHA").ifEmpty { System.getenv("GITHUB_SHA") ?: "local" }
                .filter { it.isLetterOrDigit() }.take(10)}\"")
        // Tester updates (TesterUpdates.kt): the private feed's address and the
        // public key its manifests are signed with, from tester-feed.properties,
        // only in a tester build (-PtesterFeed=true). Every other build leaves
        // them empty, and Settings > Check for updates says updates aren't set up.
        val publicAlpha = tourSetting("publicAlpha", "TOUR_PUBLIC_ALPHA") == "true"
        buildConfigField("boolean", "PRIVATE_TITLE", (privateTitleDirectory != null).toString())
        val privateTester = tourSetting("testerFeed", "TOUR_TESTER_FEED") == "true"
        require(!(publicAlpha && privateTester)) { "Choose a public alpha or a private tester build." }
        buildConfigField("boolean", "PUBLIC_ALPHA", publicAlpha.toString())
        val testerFeed = Properties().apply {
            if (privateTester) {
                rootProject.file("tester-feed.properties").inputStream().use { load(it) }
            }
        }
        buildConfigField("String", "TESTER_FEED_URL",
            "\"${testerFeed.getProperty("feedUrl", "").filter { it.isLetterOrDigit() || it in ":/._-" }}\"")
        buildConfigField("String", "TESTER_FEED_KEY",
            "\"${testerFeed.getProperty("feedKey", "").filter { it in "0123456789abcdefABCDEF" }}\"")
        buildConfigField("String", "TESTER_CHANNEL", "\"tester\"")
        buildConfigField("String", "TESTER_REPOSITORY", "\"SpaghettiKartTour-TesterFeed\"")

        ndk {
            abiFilters += "arm64-v8a"
            if (!providers.gradleProperty("arm64Only").isPresent) {
                abiFilters += "armeabi-v7a"
            }
        }

        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=c++_shared",
                    "-DUSE_OPENGLES=ON",
                    "-DTOUR_ENABLE_TESTER_TOOLS=${if (privateTester) "ON" else "OFF"}",
                    "-DSDL_SHARED=ON",
                    "-DSDL_STATIC=OFF",
                    "-DHAVE_LD_VERSION_SCRIPT=OFF"
                )
                targets += "Spaghettify"
            }
        }
    }

    signingConfigs {
        // Debug builds are what CI hands out for sideloading. The default
        // debug key is generated fresh on every runner, so each new APK would
        // carry a different signature and Android would refuse to update over
        // the last one — the only way forward would be uninstalling, which
        // wipes the imported ROM, saves and mods. This keystore is public on
        // purpose and signs debug builds only; never use it for a release.
        getByName("debug") {
            storeFile = file("tour-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            val configuredStore = keystoreProperties.getProperty("storeFile")
            if (configuredStore != null) {
                // A relative path in key.properties reads against the file's own
                // directory, which is what someone editing it would expect.
                storeFile = rootProject.file(configuredStore)
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            } else {
                storeFile = file(System.getenv("KEYSTORE_FILE") ?: "release.keystore")
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isJniDebuggable = true
            applicationIdSuffix = ".tour.debug"
        }
        release {
            // Never embed the private allowlist in the signed public distribution.
            if (tourSetting("publicAlpha", "TOUR_PUBLIC_ALPHA") == "true") {
                buildConfigField("String", "TESTER_REPOSITORY", "\"\"")
            }
            // The APK is almost entirely native code and assets, so shrinking
            // the tiny Kotlin layer buys nothing and only risks stripping the
            // classes the JNI bridge looks up by name.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            ndk {
                debugSymbolLevel = "SYMBOL_TABLE"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = File(repositoryRoot, "CMakeLists.txt")
            version = "3.30.3"
        }
    }

    sourceSets.named("main") {
        assets.srcDir(stagedTorchAssets)
        privateTitleDirectory?.let { assets.srcDir(it) }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("junit:junit:4.13.2")
    // The real org.json for JVM tests (android.jar's is a stub there).
    testImplementation("org.json:json:20240303")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
}
