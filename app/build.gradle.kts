plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val rcCode = providers.gradleProperty("rcVersionCode").orNull
val rcName = providers.gradleProperty("rcVersionName").orNull
require((rcCode == null) == (rcName == null)) { "Provide both RC version properties or neither" }
if (rcCode != null) {
    require((rcCode.toIntOrNull() ?: 0) in 3..2100000000) { "RC versionCode must advance beyond 2" }
    require(Regex("[0-9]+\\.[0-9]+\\.[0-9]+-rc[1-9][0-9]*").matches(requireNotNull(rcName))) { "Invalid RC versionName" }
}

android {
    namespace = "com.conversor.clases"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.conversor.clases.parakeet"
        minSdk = 26
        targetSdk = 35
        versionCode = rcCode?.toInt() ?: 2
        versionName = rcName ?: "0.2"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".qa"
            versionNameSuffix = "-qa"
        }
    }

    androidResources {
        noCompress += listOf("onnx", "txt")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }


}

dependencies {
    implementation(files("libs/sherpa-onnx-1.13.6.aar"))
    testImplementation("junit:junit:4.13.2")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
