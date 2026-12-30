import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

val isWebOnly: Boolean = providers.gradleProperty("passerelle.webOnly")
    .map { it.equals("true", ignoreCase = true) }
    .getOrElse(false)

if (!isWebOnly) {
    apply(plugin = libs.plugins.android.kotlin.multiplatform.library.get().pluginId)
}

kotlin {
    if (!isWebOnly) {
        (this as ExtensionAware).extensions.configure<KotlinMultiplatformAndroidLibraryTarget>("android") {
            namespace = "fr.passerelle.client.core.designsystem"
            androidResources {
                enable = true
            }
        }
    }

    sourceSets {
        if (!isWebOnly) {
            named("androidMain").dependencies {
                implementation(libs.androidx.activity.compose)
            }
        }
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            api(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(compose.components.resources)
        }
        wasmJsMain.dependencies {
            implementation(libs.kotlinx.browser)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "fr.passerelle.client.core.designsystem.resources"
    generateResClass = always
}
