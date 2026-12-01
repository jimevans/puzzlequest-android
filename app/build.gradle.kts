import java.net.URI

// What scripts/start-test-server.sh writes to .test-server/env.
val testServerSettings =
    listOf(
        "PQ_TEST_SERVER_URL",
        "PQ_TEST_USER_NAME",
        "PQ_TEST_PASSWORD",
        "PQ_TEST_DISPLAY_NAME",
        "PQ_TEST_ADMIN_USER_NAME",
        "PQ_TEST_ADMIN_PASSWORD",
    )

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    // Screens' routes are serializable classes (Navigation Compose's type-safe routes).
    alias(libs.plugins.kotlin.serialization)
    // Firebase's settings for the app, from app/google-services.json.
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.questoffscreen.questoffscreen"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.questoffscreen.questoffscreen"
        minSdk = 29
        targetSdk = 37
        // versionName is what people see; versionCode must rise with every
        // upload to Google Play.
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The UI tests use the test server (scripts/start-test-server.sh),
        // named by the variables in .test-server/env when they're in the
        // environment.
        for (name in testServerSettings) {
            providers.environmentVariable(name).orNull?.let { testInstrumentationRunnerArguments[name] = it }
        }
    }

    // The upload key, which signs what's uploaded to Google Play (Play App
    // Signing then signs it for phones with Google's own key). Where it is
    // and its passwords are Gradle properties kept out of the repository, in
    // ~/.gradle/gradle.properties; without them, release builds are unsigned.
    val uploadKey =
        listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
            .associateWith { providers.gradleProperty("pq.upload.$it").orNull }
    if (uploadKey.values.all { it != null }) {
        signingConfigs {
            create("upload") {
                storeFile = file(uploadKey.getValue("storeFile")!!)
                storePassword = uploadKey.getValue("storePassword")
                keyAlias = uploadKey.getValue("keyAlias")
                keyPassword = uploadKey.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("upload")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        // Any warning fails the build; app/lint.xml lists what's set aside, and why.
        warningsAsErrors = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.play.services.code.scanner)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.espresso)
    debugImplementation(libs.compose.ui.test.manifest)
}

// Before the UI tests, the test server's port on the phone is forwarded to
// the Mac (`adb reverse`), so the app reaches it at localhost, as the
// variables name it. With more than one phone or emulator connected, set
// ANDROID_SERIAL to the one to use.
val testServerUrl = providers.environmentVariable("PQ_TEST_SERVER_URL")
val forwardTestServer =
    tasks.register<Exec>("forwardTestServer") {
        description = "Forwards the test server's port on the phone to this computer."
        val adb = androidComponents.sdkComponents.adb
        onlyIf { testServerUrl.isPresent }
        doFirst {
            val port = URI(testServerUrl.get()).port
            commandLine(adb.get().asFile.path, "reverse", "tcp:$port", "tcp:$port")
        }
    }
tasks.matching { it.name == "connectedDebugAndroidTest" }.configureEach { dependsOn(forwardTestServer) }
