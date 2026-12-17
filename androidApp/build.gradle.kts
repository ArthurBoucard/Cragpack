import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

// The upload key's four settings from local.properties, or null when they're not all there.
val upload: Map<String, String>? = Properties()
    .apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use(::load) }
    .let { p -> listOf("upload.storeFile", "upload.storePassword", "upload.keyAlias", "upload.keyPassword").associateWith { p.getProperty(it)?.trim().orEmpty() } }
    .takeIf { m -> m.values.all { it.isNotEmpty() } }

android {
    namespace = "app.cragpack"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        // ponytail: placeholder id until the name is secured (D13). It can't change after the first Play upload.
        applicationId = "app.cragpack"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
    }

    // Committed so every machine and CI signs debug builds the same way: a new APK installs over the old one.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // The upload key signs what goes to Play (README → Release build). It and its passwords live outside git:
        // the file wherever you keep it, the rest in local.properties.
        if (upload != null) create("upload") {
            storeFile = file(upload.getValue("upload.storeFile"))
            storePassword = upload.getValue("upload.storePassword")
            keyAlias = upload.getValue("upload.keyAlias")
            keyPassword = upload.getValue("upload.keyPassword")
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without the upload key, the debug one: the build still installs on a phone to try R8. Play refuses it.
            signingConfig = signingConfigs.getByName(if (upload != null) "upload" else "debug")
        }
    }
}

dependencies {
    implementation(projects.shared)
    implementation(libs.androidx.activity.compose)
}
