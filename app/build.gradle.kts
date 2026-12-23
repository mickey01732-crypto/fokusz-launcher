plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ksPass = System.getenv("KS_PASS")?.takeIf { it.isNotBlank() } ?: "j1W_Bi51OFx9gPFU6Ig-TsJi"
val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "hu.miki.fokusz"
    compileSdk = 35

    defaultConfig {
        applicationId = "hu.miki.fokusz"
        minSdk = 31
        targetSdk = 34
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = runNumber
        versionName = "1.1.$runNumber"
    }

    testBuildType = "release"

    signingConfigs {
        create("fokusz") {
            storeFile = file("fokusz.keystore")
            storePassword = ksPass
            keyAlias = "fokusz"
            keyPassword = ksPass
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fokusz")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("junit:junit:4.13.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
