import groovy.json.JsonSlurper

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
}

val releasePackage = "cl.actividad.recordatorios.a4"
val firebaseFile = layout.projectDirectory.file("src/release/google-services.json")
val firebaseJson = providers.fileContents(firebaseFile).asText.orNull
val firebaseProject = firebaseJson?.let { JsonSlurper().parseText(it) as Map<*, *> }
val projectInfo = firebaseProject?.get("project_info") as? Map<*, *>
val releaseClient = (firebaseProject?.get("client") as? List<*>)
    ?.filterIsInstance<Map<*, *>>()
    ?.singleOrNull { client ->
        val info = client["client_info"] as? Map<*, *>
        val androidInfo = info?.get("android_client_info") as? Map<*, *>
        androidInfo?.get("package_name") == releasePackage
    }
val clientInfo = releaseClient?.get("client_info") as? Map<*, *>
val apiKey = (releaseClient?.get("api_key") as? List<*>)
    ?.filterIsInstance<Map<*, *>>()
    ?.firstOrNull()?.get("current_key") as? String
val releaseFirebaseResources = mapOf(
    "google_app_id" to (clientInfo?.get("mobilesdk_app_id") as? String),
    "google_api_key" to apiKey,
    "project_id" to (projectInfo?.get("project_id") as? String),
    "gcm_defaultSenderId" to (projectInfo?.get("project_number") as? String)
)
val releaseFirebaseReady = releaseFirebaseResources.values.all { !it.isNullOrBlank() } &&
    releaseFirebaseResources["project_id"]?.startsWith("demo-") == false

val releaseKeystore = providers.environmentVariable("RECORDATORIOS_RELEASE_KEYSTORE").orNull
val releasePassword = providers.environmentVariable("RECORDATORIOS_RELEASE_PASSWORD").orNull
val releaseAlias = "recordatorios-a4"
val releaseSigningReady = !releaseKeystore.isNullOrBlank() && !releasePassword.isNullOrBlank()

android {
    namespace = "cl.actividad.recordatorios"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = releasePackage
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "4.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField(
            "String",
            "FIREBASE_EMULATOR_HOST",
            "\"\""
        )
    }


    signingConfigs {
        if (releaseSigningReady) {
            create("release") {
                storeFile = file(checkNotNull(releaseKeystore))
                storeType = "PKCS12"
                storePassword = releasePassword
                keyAlias = releaseAlias
                keyPassword = releasePassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField(
                "String",
                "FIREBASE_EMULATOR_HOST",
                "\"10.0.2.2\""
            )
        }

        release {
            if (releaseFirebaseReady) {
                releaseFirebaseResources.forEach { (name, value) -> resValue("string", name, checkNotNull(value)) }
            }
            signingConfig = signingConfigs.findByName("release")

            optimization {
                enable = true
                packageScope = setOf(
                    "androidx.**",
                    "kotlin.**",
                    "kotlinx.**"
                )
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }

}
val verificarRelease = tasks.register("verificarRelease") {
    doLast {
        check(releaseFirebaseReady) {
            "Agrega app/src/release/google-services.json del proyecto Firebase de $releasePackage."
        }
        check(releaseSigningReady && !releaseKeystore.isNullOrBlank() && File(releaseKeystore).isFile) {
            "Configura RECORDATORIOS_RELEASE_KEYSTORE y RECORDATORIOS_RELEASE_PASSWORD con la llave de release."
        }
    }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    dependsOn(verificarRelease)
}

room {
    schemaDirectory("$projectDir/schemas")
}
dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.room.testing)
    implementation(libs.retrofit)
    implementation(libs.retrofit.gson)
    implementation(libs.okhttp)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.kotlinx.coroutines.play.services)

    androidTestImplementation(libs.okhttp.mockwebserver)
}