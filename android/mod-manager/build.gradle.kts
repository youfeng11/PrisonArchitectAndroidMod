plugins {
    id("com.android.application") version "9.5.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.2.10"
}

val libarchive = "me.zhanghai.android.libarchive:library:1.1.6"

android {
    namespace = "com.paradoxplaza.prisonarchitect.patools"
    compileSdk { version = release(37) }

    defaultConfig {
        applicationId = "com.paradoxplaza.prisonarchitect.patools"
        minSdk = 28
    }

    buildTypes {
        create("preview") {
            initWith(getByName("debug"))
            matchingFallbacks += "debug"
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
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.navigation3:navigation3-ui:1.0.1")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    add("previewImplementation", "androidx.compose.ui:ui-tooling")
    implementation(libarchive)
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:5.5.1")
}
