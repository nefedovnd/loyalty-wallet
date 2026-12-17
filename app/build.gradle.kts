plugins {
    id("com.android.application") version "9.5.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

android {
    namespace = "io.github.nefedovnd.loyaltywallet"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.nefedovnd.loyaltywallet"
        minSdk = 28
        targetSdk = 36
        versionCode = providers.gradleProperty("walletVersionCode").get().toInt()
        versionName = providers.gradleProperty("walletVersionName").get()
        buildConfigField("String", "RELEASE_REPO", "\"nefedovnd/loyalty-wallet\"")
    }

    val signingPath = providers.environmentVariable("WALLET_KEYSTORE").orNull
    if (signingPath != null) {
        signingConfigs.create("wallet") {
            storeFile = file(signingPath)
            storePassword = providers.environmentVariable("WALLET_SIGNING_PASSWORD").get()
            keyAlias = "loyalty-wallet"
            keyPassword = storePassword
            storeType = "PKCS12"
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("wallet")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.compose.material3:material3")
    implementation("com.google.zxing:core:3.5.4")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.83")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20251224")
}
