import com.android.build.api.variant.HasHostTestsBuilder
import com.android.build.api.variant.HostTestBuilder
import java.security.KeyStore
import java.security.MessageDigest
import java.util.HexFormat

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
}

fun env(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

val nativeVersions = groovy.json.JsonSlurper().parse(rootProject.file("scripts/native-versions.json")) as Map<*, *>

android {
    namespace = "app.farvater.vpn"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "farvater.app"
        minSdk = 26
        targetSdk = 35
        val tagVersion = (findProperty("farvaterVersion") as String?)?.removePrefix("v")
        versionName = tagVersion ?: "1.0.0"
        versionCode = tagVersion?.split('.', '-')?.let { p -> p[0].toInt() * 10000 + p[1].toInt() * 100 + p[2].toInt() - if (p.size > 3) 1 else 0 } ?: 1
        buildConfigField("String", "XRAY_CORE_VERSION", "\"" + nativeVersions["xrayCore"] + "\"")
        buildConfigField("String", "UPDATE_REPO", "\"${findProperty("farvaterUpdateRepo") ?: "farvater-app/farvater"}\"")
    }

    signingConfigs {
        create("release") {
            val path = env("FARVATER_APP_KEYSTORE")
            val password = env("FARVATER_APP_KEYSTORE_PASSWORD")
            if (path != null || password != null) {
                require(path != null && password != null) { "Incomplete farvater.app signing configuration" }
                val keyFile = file(path)
                val pin = rootProject.file("signing/farvater.app.sha256").readText().trim()
                val keys = KeyStore.getInstance("PKCS12")
                keyFile.inputStream().use { keys.load(it, password.toCharArray()) }
                val alias = "farvater.app"
                require(keys.isKeyEntry(alias)) { "Missing farvater.app private key" }
                val digest = MessageDigest.getInstance("SHA-256").digest(keys.getCertificate(alias).encoded)
                require(HexFormat.of().formatHex(digest) == pin) { "Unexpected farvater.app certificate" }
                storeFile = keyFile
                storeType = "PKCS12"
                storePassword = password
                keyAlias = alias
                keyPassword = password
            }
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.getByName("release").takeIf { it.storeFile != null }?.let { signingConfig = it }
        }
    }

    bundle {
        language { enableSplit = false }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets {
        getByName("main") { assets.directories += "../legal" }
    }
    buildFeatures {
        aidl = true
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources.excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.extended)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.zxing.core)
    implementation(libs.zxing.scanner)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.profileinstaller)
    debugImplementation(libs.compose.ui.tooling)

    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}

abstract class CopyChangelog : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val source: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        source.get().asFile.copyTo(outputDir.get().file("CHANGELOG.md").asFile, overwrite = true)
    }
}

val copyChangelog = tasks.register<CopyChangelog>("copyChangelog") {
    source.set(rootProject.layout.projectDirectory.file("CHANGELOG.md"))
}

androidComponents {
    beforeVariants(selector().withBuildType("release")) { variant ->
        (variant as HasHostTestsBuilder).hostTests.getValue(HostTestBuilder.UNIT_TEST_TYPE).enable = true
    }
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyChangelog, CopyChangelog::outputDir)
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("farvater.screenshotDir", layout.buildDirectory.dir("outputs/roborazzi").get().asFile.absolutePath)
}
