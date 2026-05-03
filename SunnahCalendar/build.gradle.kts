plugins {
    alias(libs.plugins.com.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.plugin.parcelize)
    alias(libs.plugins.kotlin.plugin.serialization)
    alias(libs.plugins.google.gms)
    alias(libs.plugins.firebase.crashlytics)
    alias(libs.plugins.ksp)
//    id("io.github.persiancalendar.appbuildplugin")
}

android {
    sourceSets {
        operator fun File.div(child: String): File = File(this, child)
        val generatedAppSrcDir =
            layout.buildDirectory.get().asFile / "generated" / "source" / "appsrc" / "main"
        getByName("main").kotlin.directories += generatedAppSrcDir.path
    }

    compileSdk = 37

    buildFeatures {
        buildConfig = true
        compose = true
    }

    namespace = "com.byagowi.persiancalendar"

    defaultConfig {
        applicationId = "ir.namoo.religiousprayers"
        minSdk = 23
        targetSdk = 37
        versionCode = 12510
        versionName = "12.5.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // It lowers the APK size and prevents crash in AboutScreen in API 21-23
        vectorDrawables.useSupportLibrary = true
        androidResources.localeFilters += listOf(
            "en", "fa", "ckb", "ar", "ur", "ps", "glk", "azb", "ja", "fr", "es", "tr", "kmr", "tg",
            "ne", "zh-rCN", "ru", "pt", "it", "ta", "de", "ota",
        )
        base.archivesName.set("SunnahCalendar-$versionName")
    }

    testOptions.unitTests.all { it.useJUnitPlatform() }

    buildTypes {

        getByName("debug") {
            buildConfigField("boolean", "DEVELOPMENT", "true")
        }

        getByName("release") {
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro",
            )
            isMinifyEnabled = true
            isShrinkResources = true
            buildConfigField("boolean", "DEVELOPMENT", "false")
        }
    }
    flavorDimensions += listOf("markets")
    productFlavors {
        create("namooIR") {
            dimension = "markets"
        }
        create("cafebazar") {
            dimension = "markets"
        }
        create("myket") {
            dimension = "markets"
            val marketApplicationId = "ir.mservices.market"
            val marketBindAddress = "ir.mservices.market.InAppBillingService.BIND"
            manifestPlaceholders["marketApplicationId"] = marketApplicationId
            manifestPlaceholders["marketBindAddress"] = marketBindAddress
            manifestPlaceholders["marketPermission"] = "${marketApplicationId}.BILLING"
            buildConfigField(
                "String",
                "IAB_PUBLIC_KEY",
                "your-key",
            )

        }
    }

    packaging {
        resources.excludes += "DebugProbesKt.bin"
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // Maybe we can drop the only native dependency? At least it works and doesn't lead to crash
        // jniLibs.excludes.add("lib/*/libandroidx.graphics.path.so")
    }

    bundle {
        // We have in app locale change and don't want Google Play's dependency so better to disable
        language.enableSplit = false
    }

    compileOptions {
        val javaVersion = JavaVersion.VERSION_21
        sourceCompatibility = javaVersion
        targetCompatibility = javaVersion
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        checkAllWarnings = true
        checkReleaseBuilds = true
        checkDependencies = true
        checkTestSources = true
        checkGeneratedSources = true
        baseline = file("lint-baseline.xml") // To update: ./gradlew updateLintBaseline
        disable += listOf(
            "MissingTranslation",
            "SelectableText",
            "IconLocation",
            "DuplicateStrings",
        )
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}
val cafebazarImplementation by configurations
val myketImplementation by configurations

dependencies {
    // Project owned libraries
    implementation(libs.persiancalendar.calendar)
    implementation(libs.persiancalendar.praytimes)
    implementation(libs.persiancalendar.calculator)
    implementation(libs.persiancalendar.qr)

    // https://github.com/cosinekitty/astronomy/releases/tag/v2.1.0
    implementation(libs.astronomy)

    // Google/JetBrains
    implementation(libs.androidx.core.ktx)
    implementation(libs.bundles.lifecycle)
    implementation(libs.browser)
    implementation(libs.work.manager.ktx)
    implementation(libs.kotlinx.coroutines.android)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    implementation(libs.kotlinx.html.jvm)
    implementation(libs.openlocationcode)
    implementation(libs.activity.ktx)

    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation(libs.compose.activity)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.compose.animation)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.runtime)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.kotlinx.collections.immutable)

    lintChecks(libs.slack.compose.lint.checks)
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)

    testImplementation(kotlin("test"))

    testImplementation(libs.junit.platform.runner)
    testImplementation(libs.junit.jupiter.api)
    testImplementation(libs.junit.jupiter.params)
    testRuntimeOnly(libs.junit.jupiter.engine)

    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.rules)
    androidTestImplementation(libs.test.core.ktx)
    androidTestImplementation(libs.androidx.test.ext.junit)

    lintChecks(project(":lintChecks"))
    // Koin main features for Android
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    // Koin Jetpack WorkManager
    implementation(libs.koin.workmanager)
    // Koin Navigation Graph
    implementation(libs.koin.navigation)
    // Koin Jetpack Compose
    implementation(libs.koin.compose)
    // Koin for Ktor
    implementation(libs.koin.ktor)
    // Koin SLF4J Logger
    implementation(libs.koin.logger)

    //Ktor
    implementation(libs.bundles.ktor)
    implementation(libs.ch.gos.logback)

    //Json Serialization
    implementation(libs.kotlinx.serialization.json)

    //room
    implementation(libs.bundles.room)
    ksp(libs.room.compiler)
    annotationProcessor(libs.room.compiler)

    //FireBase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.inappmessaging)

    //Reflection
    implementation(libs.kotlin.reflect)

    //Zip jar file
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))

    //Compose
    implementation(libs.compose.animation.graphics)
    implementation(libs.compose.extended.icons)
    implementation(libs.skydoves.bom)
    implementation(libs.skydoves.glide)
    implementation(libs.skydoves.placeholder)
    implementation(libs.compose.coil)

    //ExoPlayer
    implementation(libs.bundles.media3)

    implementation(libs.gms.location)
    implementation(libs.appcomanist.permissions)

    cafebazarImplementation(libs.cafebazar.poolakey)
    myketImplementation(libs.myket.billing.client)
}

//tasks.named("preBuild").configure { dependsOn(getTasksByName("codegenerators", false)) }
