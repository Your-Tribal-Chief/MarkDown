import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.markforge.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.markforge.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "0.6.2"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Each instrumented test gets a fresh app (no leftover projects or crash reports).
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
        // Screenshots written through TestStorage are pulled into build/outputs/.
        testInstrumentationRunnerArguments["useTestStorageService"] = "true"
    }

    signingConfigs {
        create("ci") {
            // A private key from CI secrets when configured, else the public test key (app/signing/README.md).
            val b64 = System.getenv("MARKFORGE_KEYSTORE_B64")
            if (!b64.isNullOrBlank()) {
                val file = layout.buildDirectory.file("signing/release.jks").get().asFile
                file.parentFile.mkdirs()
                file.writeBytes(Base64.getMimeDecoder().decode(b64))
                storeFile = file
                storePassword = System.getenv("MARKFORGE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MARKFORGE_KEY_ALIAS")
                keyPassword = System.getenv("MARKFORGE_KEY_PASSWORD")
            } else {
                storeFile = file("signing/markforge-test.jks")
                storePassword = "markforge-test"
                keyAlias = "markforge"
                keyPassword = "markforge-test"
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the release build instead of replacing it.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            // R8 removes unused code from the app and its libraries (about 12 MB -> 3 MB of code).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("ci")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
    }
    lint {
        abortOnError = true
        checkDependencies = true
        warningsAsErrors = false
        htmlReport = true
        xmlReport = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/LICENSE*")
    }
    // The TeX bundle is already Brotli-compressed; deflating it again would only cost time.
    androidResources {
        noCompress += "br"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":feature:markdown"))
    implementation(project(":feature:latex"))
    implementation(project(":feature:pdf"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation("androidx.test.services:storage:1.5.0")
    androidTestUtil("androidx.test:orchestrator:1.5.1")
    androidTestUtil("androidx.test.services:test-services:1.5.0")
}
