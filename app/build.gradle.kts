plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
}

android {
    namespace = "com.vldrzh.musicore"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.vldrzh.musicore"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["appLabel"] = "@string/app_name"
    }

    buildTypes {
        debug {
            // -PappIdSuffix=.ui installs a branch's build next to the real app, with its own database.
            providers.gradleProperty("appIdSuffix").orNull?.let {
                applicationIdSuffix = it
                manifestPlaceholders["appLabel"] = "Musicore $it"
            }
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

// -Peval.model=<OpenRouter model> lets the assistant's evaluation call that model, which costs money.
// The key comes from the environment variable OPENROUTER_API_KEY.
tasks.withType<Test>().configureEach {
    val model = providers.gradleProperty("eval.model").orNull ?: return@configureEach
    systemProperty("eval.model", model)
    for (name in listOf("eval.cap", "eval.only", "eval.repeat")) providers.gradleProperty(name).orNull?.let { systemProperty(name, it) }
    systemProperty("eval.report", layout.buildDirectory.file("reports/assistant-eval.md").get().asFile.path)
    outputs.upToDateWhen { false }
    testLogging.showStandardStreams = true
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.sqlite.bundled)
    implementation(libs.androidx.work.runtime)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.kotlinx.serialization.json)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
