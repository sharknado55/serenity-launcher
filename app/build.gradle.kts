plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.sharknado55.serenitylauncher"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.sharknado55.serenitylauncher"
        minSdk = 29
        targetSdk = 35
        versionCode = 9
        versionName = "1.1.2"
        manifestPlaceholders["home"] = "android.intent.category.HOME"
    }
    buildFeatures { compose = true }
    // F-Droid refuses the encrypted dependency list Google Play asks for.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    // This check misses values that are set inside withContext and reports every one of them.
    lint { disable += "ProduceStateDoesNotAssignValue" }
    // -Pbeside makes a copy to test with. It installs beside the real one and is not a home app,
    // because a second home app makes Android forget which one was chosen.
    val beside = providers.gradleProperty("beside").isPresent
    buildTypes {
        debug {
            applicationIdSuffix = ".test"
            manifestPlaceholders["home"] = "android.intent.category.DEFAULT"
        }
        // Compose is only smooth in an optimised build. This one comes out unsigned and has to be signed before installing.
        release {
            if (beside) {
                applicationIdSuffix = ".test"
                manifestPlaceholders["home"] = "android.intent.category.DEFAULT"
                signingConfig = signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":kit"))
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.10.1")
}
