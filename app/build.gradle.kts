plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.jayveerraj.phone"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.jayveerraj.phone"
        // Android 10: RoleManager's dialer role and the call screen APIs this app uses.
        minSdk = 29
        targetSdk = 37
        // Each CI build gets a higher number, so a new APK installs as an update over the old one.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = providers.gradleProperty("phoneVersion").get()
    }

    signingConfigs {
        // The release key only exists as a GitHub Actions secret, never in the repository.
        System.getenv("PHONE_KEYSTORE_FILE")?.let { keystore ->
            create("release") {
                storeFile = file(keystore)
                storeType = "pkcs12"
                storePassword = System.getenv("PHONE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PHONE_KEY_ALIAS")
                keyPassword = System.getenv("PHONE_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // Keeps builds reproducible (F-Droid rejects the Google dependency-metadata blob).
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
    }
}

dependencies {
    // Blocking and spam labels through SpamWall, when it is installed and the user connects Phone.
    implementation(libs.spamwall.client)

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
