plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.maki.handscroll"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.maki.handscroll"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"
    }

    // One fixed key for every build, so a newer APK installs over the old one
    // (Android refuses updates signed with a different key).
    signingConfigs {
        create("handscroll") {
            storeFile = file("handscroll-debug.jks")
            storePassword = "handscroll"
            keyAlias = "handscroll"
            keyPassword = "handscroll"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("handscroll")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("handscroll")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    // MediaPipe needs the model file stored uncompressed.
    androidResources {
        noCompress.add("task")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.lifecycle:lifecycle-service:2.8.4")

    val camerax = "1.3.4"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")

    implementation("com.google.mediapipe:tasks-vision:0.10.14")
}

// Downloads Google's MediaPipe hand-tracking model (~7.5 MB) on the first build.
val handModel = file("src/main/assets/hand_landmarker.task")
val downloadHandModel by tasks.registering {
    outputs.file(handModel)
    doLast {
        if (!handModel.exists() || handModel.length() < 1_000_000L) {
            handModel.parentFile.mkdirs()
            val url = "https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/latest/hand_landmarker.task"
            println("Downloading hand model from $url")
            uri(url).toURL().openStream().use { input ->
                handModel.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(downloadHandModel) }
