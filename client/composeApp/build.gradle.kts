import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpackConfig

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

val isWebOnly: Boolean = providers.gradleProperty("passerelle.webOnly")
    .map { it.equals("true", ignoreCase = true) }
    .getOrElse(false)

if (!isWebOnly) {
    apply(plugin = libs.plugins.android.kotlin.multiplatform.library.get().pluginId)
}

val isDemoMode: Boolean =
    providers.gradleProperty("passerelle.demo")
        .map { it.equals("true", ignoreCase = true) }
        .getOrElse(false) ||
        providers.environmentVariable("PASSERELLE_DEMO_MODE")
            .map { it.equals("true", ignoreCase = true) }
            .getOrElse(false)

val demoBuildConfigDir = layout.buildDirectory.dir("generated/demoBuildConfig/commonMain/kotlin")

val generateDemoBuildConfig by tasks.registering {
    inputs.property("isDemoMode", isDemoMode)
    outputs.dir(demoBuildConfigDir)
    doLast {
        val outputFile = demoBuildConfigDir.get()
            .file("fr/passerelle/client/config/DemoBuildConfig.kt")
            .asFile
        outputFile.parentFile.mkdirs()
        outputFile.writeText(
            """
            package fr.passerelle.client.config

            internal object DemoBuildConfig {
                const val IS_DEMO_MODE: Boolean = $isDemoMode
            }
            """.trimIndent() + "\n",
        )
    }
}

kotlin {
    if (!isWebOnly) {
        (this as ExtensionAware).extensions.configure<KotlinMultiplatformAndroidLibraryTarget>("android") {
            namespace = "fr.passerelle.client.shared"
            androidResources {
                enable = true
            }
        }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("composeApp")
        browser {
            val rootDirPath = project.rootDir.path
            val projectDirPath = project.projectDir.path
            commonWebpackConfig {
                outputFileName = "composeApp.js"
                devServer = (devServer ?: KotlinWebpackConfig.DevServer()).apply {
                    static(rootDirPath)
                    static(projectDirPath)
                }
            }
        }
        binaries.executable()
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateDemoBuildConfig)
            dependencies {
                implementation(projects.core.domain)
                implementation(projects.core.platform)
                implementation(projects.core.data)
                implementation(projects.core.designsystem)
                implementation(projects.feature.auth)
                implementation(projects.feature.files)
                implementation(projects.feature.shares)
                implementation(projects.feature.settings)
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(compose.components.resources)
                implementation(libs.androidx.lifecycle.viewmodel.compose)
                implementation(libs.androidx.lifecycle.runtime.compose)
                implementation(libs.androidx.navigation.compose)
                implementation(libs.compose.material3.adaptive)
                implementation(libs.compose.material3.adaptive.navigation.suite)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.koin.core)
                implementation(libs.koin.compose)
                implementation(libs.koin.compose.viewmodel)
            }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

tasks.named<Copy>("wasmJsProcessResources") {
    inputs.property("isDemoMode", isDemoMode)
    if (isDemoMode) {
        filesMatching("config.json") {
            filter { line ->
                if (line.contains("apiBaseUrl")) {
                    """  "apiBaseUrl": "https://demo.passerelle.app""""
                } else {
                    line
                }
            }
        }
        filesMatching("index.html") {
            filter { line ->
                line.replace("<title>Passerelle</title>", "<title>Passerelle — Interactive Demo</title>")
            }
        }
        filesMatching("manifest.webmanifest") {
            filter { line ->
                line
                    .replace(""""name": "Passerelle"""", """"name": "Passerelle Demo"""")
                    .replace(""""short_name": "Passerelle"""", """"short_name": "Passerelle Demo"""")
            }
        }
        filesMatching("sw.js") {
            filter { line ->
                if (line.startsWith("const CACHE_NAME = ")) {
                    "const CACHE_NAME = 'passerelle-demo-pwa-v1';"
                } else {
                    line
                }
            }
        }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.targets.wasm.binaryen.BinaryenExec>().configureEach {
    binaryenArguments.set(
        listOf(
            "--enable-gc",
            "--enable-reference-types",
            "--enable-exception-handling",
            "--enable-bulk-memory",
            "--enable-nontrapping-float-to-int",
            "-O1",
        ),
    )
}
