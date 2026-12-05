plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
val playDistribution = providers.gradleProperty("pixubiPlay").orNull == "true"
val upgradeTest = providers.gradleProperty("pixubiUpgradeTest").orNull == "true"
android {
    if (upgradeTest) testBuildType = "release"
    sourceSets.getByName("main").apply {
        kotlin.srcDir(if (playDistribution) "src/play/java" else "src/direct/java")
        if (playDistribution) manifest.srcFile("src/play/AndroidManifest.xml")
    }
    namespace = "com.pixubi.game"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.pixubi.game.stable"
        minSdk = 26
        targetSdk = 36
        buildConfigField("boolean", "PLAY_DISTRIBUTION", playDistribution.toString())
        versionCode = 170
        versionName = "0.99.45-kage-detail-test.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // Release uses a permanent package ID. Debug is installed alongside it.
    signingConfigs {
        create("production") {
            storeFile = file(System.getenv("PIXUBI_KEYSTORE_PATH") ?: "pixubi-release.jks")
            storePassword = System.getenv("PIXUBI_STORE_PASSWORD") ?: ""
            keyAlias = System.getenv("PIXUBI_KEY_ALIAS") ?: "pixubi"
            keyPassword = System.getenv("PIXUBI_KEY_PASSWORD") ?: ""
        }
    }
    buildTypes {
        getByName("debug") { applicationIdSuffix = ".mystery" }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("production")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.12.00"))
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.core:core:1.16.0")
    implementation("androidx.work:work-runtime:2.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.animation:animation")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}

// Developer sandbox release build.
