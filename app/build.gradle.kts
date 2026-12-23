import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Absent d'un clone : l'APK release est alors construit sans signature.
val signing = rootProject.file("keystore.properties").takeIf { it.exists() }
    ?.let { file -> Properties().apply { file.inputStream().use(::load) } }

android {
    namespace = "fr.vincent.monpoele"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "fr.vincent.monpoele"
        minSdk = 31
        targetSdk = 37
        versionCode = 3
        versionName = "2.1"
        // ./gradlew installDebug -PstoveUrl=http://127.0.0.1:8098 après « adb reverse tcp:8098 tcp:8098 », avec le faux serveur (:core:fakeCloud).
        buildConfigField("String", "STOVE_URL", "\"${providers.gradleProperty("stoveUrl").getOrElse("https://remote.mcz.it")}\"")
    }

    signingConfigs {
        // Même clé que la première version de l'appli : la garder, sinon une mise à jour ne s'installera plus.
        if (signing != null) create("personal") {
            storeFile = rootProject.file("poele.keystore")
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            signingConfig = signingConfigs.findByName("personal")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources { localeFilters += "fr" }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.work)
}
