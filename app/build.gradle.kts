plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "br.com.itzreal.folego"
    compileSdk = 34

    defaultConfig {
        applicationId = "br.com.itzreal.folego"
        minSdk = 26
        targetSdk = 34
        versionCode = 6
        versionName = "2.2.0"
    }

    val releaseStorePath = providers.environmentVariable("FOLEGO_KEYSTORE_PATH")
    val releaseStorePassword = providers.environmentVariable("FOLEGO_KEYSTORE_PASSWORD")
    val releaseKeyPassword = providers.environmentVariable("FOLEGO_KEY_PASSWORD")
    val releaseKeyAlias = providers.environmentVariable("FOLEGO_KEY_ALIAS")
    signingConfigs {
        create("distribution") {
            if (releaseStorePath.isPresent && releaseStorePassword.isPresent &&
                releaseKeyPassword.isPresent && releaseKeyAlias.isPresent) {
                storeFile = file(releaseStorePath.get())
                storePassword = releaseStorePassword.get()
                keyPassword = releaseKeyPassword.get()
                keyAlias = releaseKeyAlias.get()
            }
        }
    }

    buildFeatures {
        aidl = true
        buildConfig = true
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("distribution")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
