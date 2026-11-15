import org.gradle.api.GradleException
import java.security.KeyStore

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
android {
    namespace = "video.peach.android"
    compileSdk = 36
    defaultConfig {
        applicationId = "video.peach.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "0.1.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    testOptions { unitTests.isReturnDefaultValues = true }
    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH")?.trim() ?: (project.findProperty("KEYSTORE_PATH") as? String)?.trim()
            val storePass = System.getenv("KEYSTORE_PASSWORD")?.trim() ?: (project.findProperty("KEYSTORE_PASSWORD") as? String)?.trim()
            var keyAliasStr = System.getenv("KEY_ALIAS")?.trim() ?: (project.findProperty("KEY_ALIAS") as? String)?.trim()
            val keyPass = System.getenv("KEY_PASSWORD")?.trim() ?: (project.findProperty("KEY_PASSWORD") as? String)?.trim()
            val requireReleaseSigning = System.getenv("REQUIRE_RELEASE_SIGNING")?.trim().equals("true", ignoreCase = true)

            if (!keystorePath.isNullOrEmpty()) {
                val candidate = file(keystorePath)
                val ksFile = if (candidate.exists()) candidate else rootProject.file(keystorePath)
                if (!ksFile.exists()) {
                    throw GradleException("指定的 Release Keystore 文件不存在: $keystorePath")
                }
                if (storePass.isNullOrEmpty()) {
                    throw GradleException("已指定 KEYSTORE_PATH 但未提供 KEYSTORE_PASSWORD")
                }
                try {
                    val ks = KeyStore.getInstance(KeyStore.getDefaultType())
                    ksFile.inputStream().use { ks.load(it, storePass.toCharArray()) }
                    val aliasList = mutableListOf<String>()
                    val enumAliases = ks.aliases()
                    while (enumAliases.hasMoreElements()) {
                        aliasList.add(enumAliases.nextElement())
                    }
                    if (keyAliasStr == null || !ks.containsAlias(keyAliasStr)) {
                        val matched = aliasList.find { it.equals(keyAliasStr, ignoreCase = true) }
                            ?: if (aliasList.size == 1) aliasList.first() else null
                        if (matched != null) {
                            keyAliasStr = matched
                        }
                    }
                } catch (e: Exception) {
                    throw GradleException("加载 Release Keystore 失败，请检查文件格式或密码: ${e.message}", e)
                }

                storeFile = ksFile
                storePassword = storePass
                keyAlias = keyAliasStr
                keyPassword = if (!keyPass.isNullOrEmpty()) keyPass else storePass
            } else if (requireReleaseSigning) {
                throw GradleException("当前处于严格发布模式 (REQUIRE_RELEASE_SIGNING=true)，必须配置有效的 Release 签名密钥")
            } else {
                initWith(getByName("debug"))
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
    }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-scalars:2.11.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("androidx.datastore:datastore-preferences:1.1.4")
    val media = "1.6.1"
    implementation("androidx.media3:media3-exoplayer:$media")
    implementation("androidx.media3:media3-exoplayer-hls:$media")
    implementation("androidx.media3:media3-datasource-okhttp:$media")
    implementation("androidx.media3:media3-ui:$media")
    implementation("androidx.media3:media3-session:$media")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.04.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
