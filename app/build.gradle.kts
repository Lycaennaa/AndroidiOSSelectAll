plugins {
    id("com.android.application")
}

import java.util.Properties

// Signing follows the TwitchNotificationsAndroid pattern: credentials live in
// rootProject/signing.properties (mode 600, git-ignored) and an optional
// signing.local.properties may override only storeFile. Never commit either
// file or the keystore. Without signing.properties, release builds stay
// unsigned; with it, both debug and release builds are signed with the same
// release key (as in the reference repo).
val signingPropertiesFile = rootProject.file("signing.properties")
val signingProperties = Properties()
if (signingPropertiesFile.exists()) {
    signingPropertiesFile.inputStream().use { signingProperties.load(it) }
}
val localSigningPropertiesFile = rootProject.file("signing.local.properties")
val localSigningProperties = Properties()
if (localSigningPropertiesFile.exists()) {
    localSigningPropertiesFile.inputStream().use { localSigningProperties.load(it) }
}
val signingStoreFile = localSigningProperties.getProperty("storeFile")
    ?: signingProperties.getProperty("storeFile")
val hasReleaseSigning = signingPropertiesFile.exists()

android {
    namespace = "com.lycaennaa.iosselectall"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lycaennaa.iosselectall"
        // 33 = first version with the touch-interaction API the service
        // relies on (TouchInteractionController, isTextSelectable).
        minSdk = 33
        targetSdk = 36
        // Release workflow overrides these via -PversionName=… -PversionCode=…
        // (MAJOR.MINOR.PATCH); local builds keep the defaults below.
        versionCode = project.findProperty("versionCode")?.toString()?.toInt() ?: 10004
        versionName = project.findProperty("versionName")?.toString() ?: "1.0.4"
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                keyAlias = signingProperties.getProperty("keyAlias")
                keyPassword = signingProperties.getProperty("keyPassword")
                storeFile = rootProject.file(signingStoreFile)
                storePassword = signingProperties.getProperty("storePassword")
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        getByName("release") {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // No third-party dependencies: plain Android framework + Kotlin stdlib only.

    testImplementation("junit:junit:4.13.2")
}
