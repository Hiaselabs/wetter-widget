plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.hiaselabs.wetter"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.hiaselabs.wetter"
        minSdk = 26
        targetSdk = 35
        // Laufnummer von GitHub: Jeder Build installiert sich über den vorigen.
        versionCode = System.getenv("BUILD_NUMBER")?.toIntOrNull() ?: 1
        versionName = "1.0." + (System.getenv("BUILD_NUMBER") ?: "0")
    }

    signingConfigs {
        // Der Schlüssel liegt nie offen im Repo, siehe .github/workflows/build.yml
        create("release") {
            val ks = System.getenv("ANDROID_KEYSTORE_FILE")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = "wetterwidget"
                keyPassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (System.getenv("ANDROID_KEYSTORE_FILE") != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.testLogging { events("passed", "failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("org.json:json:20240303")
}
