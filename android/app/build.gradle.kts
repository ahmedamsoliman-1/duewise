import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// Custom release signing lives OUTSIDE git. Local builds read keystore.properties;
// CI supplies the decoded keystore and passwords through environment variables.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val envKeystoreFile = System.getenv("DUEWISE_KEYSTORE_FILE")
val envStorePassword = System.getenv("DUEWISE_STORE_PASSWORD")
val envKeyAlias = System.getenv("DUEWISE_KEY_ALIAS")
val envKeyPassword = System.getenv("DUEWISE_KEY_PASSWORD")
val signingConfigured = (envKeystoreFile != null && envStorePassword != null && envKeyAlias != null && envKeyPassword != null) ||
    keystoreProps.getProperty("storeFile")?.let { rootProject.file(it).exists() } == true

val releaseVersionName = System.getenv("VERSION_NAME")?.trim()?.takeIf { it.isNotEmpty() } ?: "1.1.0"
val releaseVersionCode = System.getenv("VERSION_CODE")?.trim()?.toIntOrNull() ?: 3

android {
    namespace = "com.duewise.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.duewise.app"
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = releaseVersionCode
        versionName = releaseVersionName

        buildConfigField("boolean", "AUTH_ENABLED", "true")
        buildConfigField(
            "String",
            "RAQIB_AUTH_URL",
            "\"${localProps.getProperty("duewise.raqib.auth.url", "https://auth.aamsdn.space")}\"",
        )
        buildConfigField(
            "String",
            "RAQIB_CLIENT_ID",
            "\"${localProps.getProperty("duewise.raqib.client.id", "duewise-android")}\"",
        )
        buildConfigField(
            "String",
            "RAQIB_REDIRECT_URI",
            "\"${localProps.getProperty("duewise.raqib.redirect.uri", "https://duewise.aamsdn.space/mobile/callback")}\"",
        )
        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"${localProps.getProperty("duewise.api.base.url", "https://duewise.aamsdn.space")}\"",
        )
    }

    signingConfigs {
        if (signingConfigured) {
            create("duewise") {
                if (envKeystoreFile != null) {
                    storeFile = file(envKeystoreFile)
                    storePassword = envStorePassword
                    keyAlias = envKeyAlias
                    keyPassword = envKeyPassword
                } else {
                    storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                    storePassword = keystoreProps.getProperty("storePassword")
                    keyAlias = keystoreProps.getProperty("keyAlias")
                    keyPassword = keystoreProps.getProperty("keyPassword")
                }
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField(
                "String",
                "API_BASE_URL",
                "\"${localProps.getProperty("duewise.api.debug.base.url", "http://10.0.2.2:3000")}\"",
            )
            manifestPlaceholders["usesCleartextTraffic"] = "true"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            manifestPlaceholders["usesCleartextTraffic"] = "false"
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (signingConfigured) {
                signingConfig = signingConfigs.getByName("duewise")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    // Predictable artifact name for the publish runner: duewise-<version>.apk
    applicationVariants.all {
        val variant = this
        variant.outputs.all {
            val output = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            output.outputFileName = "duewise-${variant.versionName}-${variant.buildType.name}.apk"
        }
    }
}

dependencies {
    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)

    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.animation)
    implementation(libs.compose.foundation)
    implementation(libs.activity.compose)

    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.navigation.compose)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    implementation(libs.datastore)

    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.browser)
    implementation(libs.security.crypto)

    implementation(libs.coil.compose)

    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.coroutines.test)
}
