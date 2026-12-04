plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.paradoxplaza.prisonarchitect.patools"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.paradoxplaza.prisonarchitect.patools"
        minSdk = 28
    }

    buildTypes {
        create("preview") {
            initWith(getByName("debug"))
            matchingFallbacks += "debug"
            applicationIdSuffix = ".preview"
        }
    }

    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    androidResources {
        additionalParameters += listOf("--package-id", "0x80")
    }
}

androidComponents {
    // Compose preview discovery packages resources through each variant's unit tests.
    beforeVariants {
        (it as com.android.build.api.variant.HasUnitTestBuilder).enableUnitTest = true
    }
}

kotlin {
    compilerOptions { moduleName.set("GameModManager") }
}

dependencies {
    implementation(libs.jsoup)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    add("previewImplementation", libs.androidx.compose.ui.tooling)
    implementation(libs.libarchive)
    implementation(libs.okhttp.dnsoverhttps)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
