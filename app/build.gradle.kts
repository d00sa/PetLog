import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

// CI 환경변수를 우선 사용하고, 값이 없으면 각 개발자의 로컬 설정을 읽습니다.
fun authSetting(name: String): String = providers.environmentVariable(name).orNull
    ?.trim()?.takeIf { it.isNotEmpty() }
    ?: localProps.getProperty(name, "").trim()

fun javaString(value: String): String {
    require(value.none { it.isISOControl() }) { "Auth settings cannot contain control characters." }
    return "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
}

val supabaseUrl = authSetting("SUPABASE_URL")
val publishableKey = authSetting("SUPABASE_PUBLISHABLE_KEY")
val googleClientId = authSetting("GOOGLE_WEB_CLIENT_ID")

android {
    namespace = "com.example.petlog"
    compileSdk {
        version = release(37)
    }

    buildFeatures {
        buildConfig = true
    }

    sourceSets.getByName("main").assets.srcDir(rootProject.file("docs"))

    defaultConfig {
        applicationId = "com.example.petlog"
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "1.0.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["NAVER_MAP_CLIENT_ID"] = localProps.getProperty("NAVER_MAP_CLIENT_ID", "u3pus9allb")

        // BuildConfig 값은 APK에 포함되므로 Supabase의 공개 키 형식만 허용합니다.
        require(publishableKey.isEmpty() || publishableKey.matches(Regex("sb_publishable_[A-Za-z0-9_-]+"))) {
            "SUPABASE_PUBLISHABLE_KEY must be a Supabase publishable key."
        }
        require(googleClientId.isEmpty() || googleClientId.matches(Regex("[A-Za-z0-9_-]+\\.apps\\.googleusercontent\\.com"))) {
            "GOOGLE_WEB_CLIENT_ID must be a Google OAuth client ID."
        }

        buildConfigField("String", "SUPABASE_URL", javaString(supabaseUrl))
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", javaString(publishableKey))
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", javaString(googleClientId))
        buildConfigField("boolean", "LOCAL_PREVIEW", "false")
    }

    buildTypes {
        debug {
            // 설정이 일부만 빠졌다면 미리보기 대신 인증 화면에서 누락을 안내합니다.
            val offline = supabaseUrl.isEmpty() && publishableKey.isEmpty() && googleClientId.isEmpty()
            buildConfigField("boolean", "LOCAL_PREVIEW", offline.toString())
        }
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

}

dependencies {
    implementation(libs.work.runtime)
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    implementation(libs.credentials.core)
    implementation(libs.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.lifecycle.livedata)
    implementation(libs.lifecycle.viewmodel)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
    implementation("androidx.navigation:navigation-fragment:2.9.6")
    implementation("androidx.navigation:navigation-ui:2.9.6")
    implementation("com.google.android.material:material:1.13.0")
    implementation("com.naver.maps:map-sdk:3.24.0")
    implementation("com.google.android.gms:play-services-location:21.0.1")
    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    implementation("com.squareup.retrofit2:converter-gson:3.0.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.github.bumptech.glide:glide:4.16.0")

}
