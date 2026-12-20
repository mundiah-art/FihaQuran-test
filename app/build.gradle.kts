import java.awt.Image
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Otomatis generate mipmap icons dari drawable-nodpi/ic_launcher_raw.png menggunakan Java AWT
// Mendeklarasikan inputs/outputs agar Gradle incremental build & cache bekerja optimal.
val generateLauncherIcons by tasks.registering {
    val rawFile = file("src/main/res/drawable-nodpi/ic_launcher_raw.png")
    val mipmaps = mapOf(
        "mipmap-mdpi" to 48,
        "mipmap-hdpi" to 72,
        "mipmap-xhdpi" to 96,
        "mipmap-xxhdpi" to 144,
        "mipmap-xxxhdpi" to 192
    )
    inputs.file(rawFile).optional()
    outputs.files(
        mipmaps.keys.flatMap { dirName ->
            listOf(
                file("src/main/res/$dirName/ic_launcher.png"),
                file("src/main/res/$dirName/ic_launcher_round.png")
            )
        }
    )

    doLast {
        if (rawFile.exists()) {
            val srcImg = ImageIO.read(rawFile)
            fun resizeAndWrite(targetFile: File, size: Int) {
                targetFile.parentFile.mkdirs()
                val scaled = srcImg.getScaledInstance(size, size, Image.SCALE_SMOOTH)
                val out = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
                val g = out.createGraphics()
                g.drawImage(scaled, 0, 0, null)
                g.dispose()
                ImageIO.write(out, "PNG", targetFile)
            }
            for ((dirName, px) in mipmaps) {
                resizeAndWrite(file("src/main/res/$dirName/ic_launcher.png"), px)
                resizeAndWrite(file("src/main/res/$dirName/ic_launcher_round.png"), px)
            }
        }
    }
}

tasks.named("preBuild") {
    dependsOn(generateLauncherIcons)
}

// URL zip assets halaman mushaf di GitHub Release:
val assetsUrl: String = (findProperty("assetsUrl") as String?)
    ?: "https://github.com/mundiah-art/FihaQuran/releases/download/quran-assets/quran-pages.zip"

val ciVersionCode: Int = (findProperty("versionCode") as String?)?.toIntOrNull() ?: 4
val keystoreFile: String? = System.getenv("KEYSTORE_FILE")
val persistentRepoKeystore = file("signing/fiha-release.jks")

android {
    namespace = "com.fiha.quran.test"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.fiha.quran.test"
        minSdk = 24
        targetSdk = 34
        versionCode = ciVersionCode
        versionName = "1.9.0-test"
        buildConfigField("String", "ASSETS_URL", "\"$assetsUrl\"")
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    signingConfigs {
        create("release") {
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
            enableV4Signing = false
            when {
                keystoreFile != null -> {
                    storeFile = file(keystoreFile)
                    storePassword = System.getenv("KEYSTORE_PASSWORD")
                    keyAlias = System.getenv("KEY_ALIAS")
                    keyPassword = System.getenv("KEY_PASSWORD")
                }
                persistentRepoKeystore.exists() -> {
                    storeFile = persistentRepoKeystore
                    storePassword = "fihaquran_pass_123"
                    keyAlias = "fihaquran"
                    keyPassword = "fihaquran_pass_123"
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (keystoreFile != null || persistentRepoKeystore.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
                "/META-INF/*.kotlin_module"
            )
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    testOptions {
        unitTests.all {
            it.useJUnitPlatform()
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.11.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
