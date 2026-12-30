import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// ---- Offline speech models (Vosk, Apache 2.0), downloaded once and packed into the app ----
val speechAssets = layout.buildDirectory.dir("speech-assets")
val speechModels = mapOf("model-en-in" to "vosk-model-small-en-in-0.4", "model-en-us" to "vosk-model-small-en-us-0.15")

val fetchSpeechModels by tasks.registering {
    val out = speechAssets; val models = speechModels; val cache = rootProject.layout.projectDirectory.dir(".models")
    outputs.dir(out)
    doLast {
        cache.asFile.mkdirs()
        for ((folder, name) in models) {
            val zip = cache.file("$name.zip").asFile
            if (!zip.exists()) {
                logger.lifecycle("Downloading $name")
                val part = File(zip.path + ".part")
                URI("https://alphacephei.com/vosk/models/$name.zip").toURL().openStream().use { i -> part.outputStream().use { i.copyTo(it) } }
                check(part.renameTo(zip)) { "Could not save $zip" }
            }
            val target = out.get().dir(folder).asFile
            target.deleteRecursively()
            copy { from(zipTree(zip)); into(target); eachFile { path = path.substringAfter('/') }; includeEmptyDirs = false }
            // Vosk unpacks a model again only when this id changes.
            val id = MessageDigest.getInstance("SHA-256").digest(zip.readBytes()).joinToString("") { "%02x".format(it) }
            File(target, "uuid").writeText(id)
        }
    }
}

android {
    namespace = "com.periovoice.ai"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.periovoice.ai"
        minSdk = 26
        targetSdk = 34
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0.$versionCode"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    signingConfigs {
        create("app") {
            // Uses your own key when the four SIGNING_ values are set (see README), else the public test key.
            val own = System.getenv("SIGNING_STORE").orEmpty()
            storeFile = if (own != "") file(own) else rootProject.file("signing/test.p12")
            storePassword = if (own != "") System.getenv("SIGNING_STORE_PASSWORD") else "periovoice-test"
            keyAlias = if (own != "") System.getenv("SIGNING_KEY_ALIAS") else "test"
            keyPassword = if (own != "") System.getenv("SIGNING_KEY_PASSWORD") else "periovoice-test"
        }
    }

    buildTypes {
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("app") }
        debug { signingConfig = signingConfigs.getByName("app") }
    }

    sourceSets["main"].assets.srcDir(speechAssets)
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false; checkReleaseBuilds = false }
    packaging { resources.excludes += "META-INF/*" }
}

tasks.named("preBuild") { dependsOn(fetchSpeechModels) }

dependencies {
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("net.zetetic:sqlcipher-android:4.6.1@aar")
    implementation("androidx.sqlite:sqlite:2.4.0")
    testImplementation("junit:junit:4.13.2")
}
