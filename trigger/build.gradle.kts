import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
}

android {
    namespace = "dev.finall.signaldigest.trigger"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "dev.finall.signaldigest.trigger"
        minSdk = 33
        targetSdk = 37
        versionCode = 2
        versionName = "0.1.1"
    }

    val keystoreProps = Properties().apply {
        rootProject.file("keystore.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
    }
    val env = { k: String -> providers.environmentVariable(k).orNull?.takeIf { it.isNotBlank() } }
    val keychainPassword: String? = keystoreProps.getProperty("keychainService")?.let { service ->
        providers.exec {
            commandLine("/usr/bin/security", "find-generic-password", "-s", service, "-a", keystoreProps.getProperty("keychainAccount"), "-w")
            isIgnoreExitValue = true
        }.standardOutput.asText.get().trim().ifEmpty { null }
    }
    val releaseStoreFile = env("RELEASE_STORE_FILE") ?: keystoreProps.getProperty("storeFile")
    val releaseStorePassword = env("RELEASE_STORE_PASSWORD") ?: keychainPassword
    val releaseKeyAlias = env("RELEASE_KEY_ALIAS") ?: keystoreProps.getProperty("keyAlias")
    val releaseKeyPassword = env("RELEASE_KEY_PASSWORD") ?: keychainPassword
    signingConfigs {
        if (releaseStoreFile != null && releaseStorePassword != null && releaseKeyAlias != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword ?: releaseStorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
            )
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    jvmToolchain(21)
}
