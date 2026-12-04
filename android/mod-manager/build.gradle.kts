import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.FramesComputationMode
import com.android.build.api.instrumentation.InstrumentationParameters
import com.android.build.api.instrumentation.InstrumentationScope
import org.objectweb.asm.ClassVisitor
import pa.android.Material3SemanticsGuard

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
    onVariants {
        it.instrumentation.transformClassesWith(Material3SemanticsGuardFactory::class.java, InstrumentationScope.ALL) {}
        it.instrumentation.setAsmFramesComputationMode(FramesComputationMode.COMPUTE_FRAMES_FOR_INSTRUMENTED_METHODS)
    }
}

abstract class Material3SemanticsGuardFactory : AsmClassVisitorFactory<InstrumentationParameters.None> {
    override fun isInstrumentable(classData: ClassData) = classData.className == Material3SemanticsGuard.CLASS_NAME
    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor) =
        Material3SemanticsGuard.visitor(nextClassVisitor)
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
