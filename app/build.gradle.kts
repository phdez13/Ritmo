plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ritmo.app"
    compileSdk = 36

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    defaultConfig {
        applicationId = "com.ritmo.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
    }
}

val uploadStoreFile = providers.gradleProperty("ritmoUploadStoreFile").orNull
val uploadStorePassword = providers.gradleProperty("ritmoUploadStorePassword").orNull
val uploadKeyAlias = providers.gradleProperty("ritmoUploadKeyAlias").orNull
val uploadKeyPassword = providers.gradleProperty("ritmoUploadKeyPassword").orNull
val hasPlayUploadKey = listOf(uploadStoreFile, uploadStorePassword, uploadKeyAlias, uploadKeyPassword).all { !it.isNullOrBlank() }

android {
    if (hasPlayUploadKey) {
        signingConfigs.create("playUpload") {
            storeFile = file(uploadStoreFile!!)
            storePassword = uploadStorePassword
            keyAlias = uploadKeyAlias
            keyPassword = uploadKeyPassword
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            if (hasPlayUploadKey) signingConfig = signingConfigs.getByName("playUpload")
        }
    }
}

val checkPlayUploadSigning = tasks.register("checkPlayUploadSigning") {
    doLast {
        if (!hasPlayUploadKey) throw GradleException(
            "Play AAB signing is not configured. Add ritmoUploadStoreFile, ritmoUploadStorePassword, ritmoUploadKeyAlias and ritmoUploadKeyPassword to ~/.gradle/gradle.properties. Never commit signing keys or passwords."
        )
    }
}
tasks.matching { it.name == "bundleRelease" }.configureEach { dependsOn(checkPlayUploadSigning) }

dependencies {
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
}
