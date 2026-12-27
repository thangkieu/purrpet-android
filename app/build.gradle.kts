import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// A v1.4.0 tag builds version 1.4.0. Every other build is a test build called "build <run number>", the name it
// has on the Releases page, so it never looks older than a release.
val releaseTag = System.getenv("GITHUB_REF_NAME")
    ?.takeIf { System.getenv("GITHUB_REF_TYPE") == "tag" && it.startsWith("v") }

android {
    namespace = "com.thangkieu.purrpet"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.thangkieu.purrpet"
        minSdk = 28
        targetSdk = 35
        // The run number of the Build workflow, so it goes up with every build, tagged or not.
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = releaseTag?.removePrefix("v") ?: "build $versionCode"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Both builds get this computer's debug key. GitHub Actions signs the ones it publishes with the
    // Purr Pet key afterwards (scripts/sign-apk.sh), so the key never reaches the build.
    buildTypes {
        release {
            // Leaves out what no one uses, mostly the covers library's many icons. Names stay readable in crash reports.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

/**
 * Lists the pet pictures, pet_<species>_<age>_<picture>.webp, as Kotlin code for PetArt. An age counts as drawn once
 * its files are there. The build stops if one lacks a picture that another age has. Only the painted somersault,
 * flip_1 to flip_12, may be missing, but then all of it.
 */
@CacheableTask
abstract class PetPicturesTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val pictures: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val out: DirectoryProperty

    @TaskAction
    fun write() {
        val name = Regex("pet_([a-z]+_(?:baby|young|adult))_([a-z0-9_]+)\\.webp")
        val ages = pictures.files.mapNotNull { name.matchEntire(it.name)?.destructured }
            .groupBy({ (age) -> age }, { (_, picture) -> picture }).toSortedMap()
        val whole = ages.values.flatten().toSortedSet()
        val flip = (1..12).map { "flip_$it" }.toSet()
        val missing = ages.flatMap { (age, has) -> (if (has.any(flip::contains)) whole + flip - has.toSet() else whole - flip - has.toSet()).map { "pet_${age}_$it.webp" } }
        if (missing.isNotEmpty()) throw GradleException("Pet pictures missing from drawable-nodpi: ${missing.joinToString()}")
        val code = buildString {
            appendLine("package com.thangkieu.purrpet.widgets\n\nimport com.thangkieu.purrpet.R\n")
            appendLine("/** Every pet picture, by species and age, then by name. Made by the build from the files. */")
            appendLine("internal object PetPictures {\n    val all: Map<String, Map<String, Int>> = mapOf(")
            ages.keys.forEach { appendLine("        \"$it\" to $it(),") }
            appendLine("    )")
            // A function for each age, since Java limits how long one can be.
            ages.forEach { (age, has) ->
                appendLine("\n    private fun $age() = mapOf(")
                has.sorted().forEach { appendLine("        \"$it\" to R.drawable.pet_${age}_$it,") }
                appendLine("    )")
            }
            appendLine("}")
        }
        out.file("com/thangkieu/purrpet/widgets/PetPictures.kt").get().asFile.apply { parentFile.mkdirs() }.writeText(code)
    }
}

val petPictures = tasks.register<PetPicturesTask>("petPictures") {
    pictures.from(fileTree("src/main/res/drawable-nodpi") { include("pet_*.webp") })
}

androidComponents {
    onVariants { it.sources.java?.addGeneratedSourceDirectory(petPictures, PetPicturesTask::out) }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // The cover photos and videos, shared with the other Purr apps.
    implementation(project(":covers"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.glance.appwidget)
    implementation(libs.datastore)
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // Backup and sync through your own Google Drive, shared with the other Purr apps.
    implementation(libs.purr.drive)

    testImplementation(libs.junit)
    testImplementation(libs.purr.drive.testing)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    // Compose UI tests on the emulator. The test screen comes with debug builds only.
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
