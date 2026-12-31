import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
/* Otisk nativní části: dokud se nezmění, nová verze se v appce aktualizuje bez instalace APK. */
val nativeId: String = MessageDigest.getInstance("SHA-256").let { md ->
    val files = fileTree("src/main") { exclude("assets/**") }.files.sortedBy { it.relativeTo(projectDir).invariantSeparatorsPath }
    (files + buildFile).forEach { md.update(it.readBytes()) }
    md.digest().joinToString("") { "%02x".format(it) }.take(16)
}
file("build").mkdirs()
file("build/native.txt").writeText(nativeId)
android {
    namespace = "cz.darkwest.napadar"
    compileSdk = 35
    defaultConfig {
        applicationId = "cz.darkwest.napadar"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1"
        buildConfigField("String", "NATIVE", "\"$nativeId\"")
    }
    signingConfigs {
        val ks = System.getenv("KEYSTORE_FILE")
        if (ks != null) create("rel") {
            storeFile = file(ks)
            storePassword = System.getenv("KEYSTORE_PASS")
            keyAlias = "napadar"
            keyPassword = System.getenv("KEYSTORE_PASS")
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("rel")
        }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.webkit:webkit:1.12.1")
}
