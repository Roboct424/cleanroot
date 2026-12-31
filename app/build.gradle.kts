import java.util.Properties
import java.util.zip.ZipFile
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// Release signing is configured through an untracked keystore.properties
// (see keystore.properties.example).  Debug builds do not need it.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}
if (gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) } &&
    keystoreProps.isEmpty()
) {
    throw GradleException(
        "Release signing is not configured. Copy keystore.properties.example to " +
            "keystore.properties and fill storeFile/storePassword/keyAlias/keyPassword " +
            "(or run ./gradlew assembleDebug for an unsigned/debug build)."
    )
}

android {
    namespace = "dev.roboct.cleanroot"
    compileSdk = 34

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "dev.roboct.cleanroot"
        minSdk = 29
        targetSdk = 34
        versionCode = 24
        versionName = "0.9.0-cleanroot2-alpha"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildTypes {
        release {


            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1")



        jniLibs.useLegacyPackaging = true
    }
}

tasks.named("preBuild") {
    dependsOn("verifyPublicAssets")
}

// Public-release hygiene: never ship the user's OCMS snapshot, leftover
// rootbeer run files, or the unlicensed rootbeer pack (hybrid/UI release).
// The check runs before every build and on the final APK.
val forbiddenAssets = listOf("entitlement.db", "rootbeer_payload_result")

tasks.register("verifyPublicAssets") {
    group = "verification"
    description = "Fails if private runtime snapshots are present in the source assets"
    doLast {
        val assetsDir = project.file("src/main/assets")
        if (project.file("src/main/assets/rootbeer").exists()) {
            throw GradleException(
                "Bundled rootbeer assets are forbidden in the hybrid/UI public build. " +
                    "Remove app/src/main/assets/rootbeer; the user supplies the pack in /data/local/tmp."
            )
        }
        val found = forbiddenAssets.filter { name ->
            assetsDir.walkTopDown().any { it.isFile && it.name == name }
        }
        if (found.isNotEmpty()) {
            throw GradleException("Forbidden private assets in source tree: $found")
        }
    }
}

tasks.register("verifyReleaseApk") {
    group = "verification"
    description = "Fails if the release APK contains entitlement* or rootbeer_payload_result"
    val apk = layout.buildDirectory.file("outputs/apk/release/app-release.apk")
    doLast {
        val f = apk.get().asFile
        if (!f.exists()) throw GradleException("Release APK not found: ${f.absolutePath}")
        ZipFile(f).use { zip ->
            val bad = zip.entries().asSequence().map { it.name }.filter { name ->
                name.contains("entitlement", ignoreCase = true) ||
                    name.startsWith("assets/rootbeer/") ||
                    name.contains("rootbeer_payload_result", ignoreCase = true)
            }.toList()
            if (bad.isNotEmpty()) throw GradleException("Forbidden entries in release APK: $bad")
        }
        println("verifyReleaseApk: OK (${f.length()} bytes, no entitlement*/rootbeer_payload_result)")
    }
}

// v0.8.4: the rootd asset carries the allowlist policy / CLI.  Fail the build
// if the binary in assets is not the reviewed cleanroom/cleanroot.c build.
val expectedCleanrootSha256 =
    "3634343c0972b811db481aa588adf6f156aa808c24e1e3bf3c9e2444069d8ec0"
tasks.register("verifyCleanrootAsset") {
    group = "verification"
    description = "Fails if assets/cleanroom/cleanroot is not the expected rootd build"
    val asset = layout.projectDirectory.file("src/main/assets/cleanroom/cleanroot")
    doLast {
        val f = asset.asFile
        if (!f.exists()) throw GradleException("cleanroot asset missing: ${f.absolutePath}")
        val h = MessageDigest.getInstance("SHA-256")
            .digest(f.readBytes()).joinToString("") { "%02x".format(it) }
        if (h != expectedCleanrootSha256) {
            throw GradleException(
                "cleanroot asset SHA-256 mismatch: got $h, expected $expectedCleanrootSha256. " +
                    "Rebuild from cleanroom/cleanroot.c (tools/build-cleanroot.ps1) and update this guard."
            )
        }
        println("verifyCleanrootAsset: OK ($h, ${f.length()} bytes)")
    }
}
tasks.named("preBuild") { dependsOn("verifyCleanrootAsset") }

tasks.matching { it.name == "assembleRelease" }.configureEach {
    finalizedBy("verifyReleaseApk")
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-svg:2.7.0")
    testImplementation("junit:junit:4.13.2")
}
