plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.samodern.android"
    compileSdk = 34
    ndkVersion = "26.3.11579264"

    defaultConfig {
        applicationId = "com.samodern.android"
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0-phase1"
        resourceConfigurations += listOf("en", "in")

        ndk {
            abiFilters += "arm64-v8a"
            debugSymbolLevel = "NONE"
        }

        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=c++_shared",
                    "-DGTASA_PORT_RENDERER=gles2",
                    "-DGTASA_PORT_VULKAN=off",
                    "-DGTASA_PORT_MOVIES=null",
                    "-DGTASA_PORT_USERTRACKS=null",
                    "-DGTASA_PORT_AUDIO=openal",
                    "-DGTASA_PORT_WINDOW=sdl2"
                )
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            isJniDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            isJniDebuggable = true
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // .so dikompres di dalam APK: unduhan lebih kecil, diekstrak saat instal
    packaging {
        jniLibs {
            useLegacyPackaging = true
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
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
}
