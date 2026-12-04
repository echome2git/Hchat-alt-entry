plugins {
    id("com.android.application")
}

val ocrDir = rootProject.projectDir.resolve("engine")
val modelsApk = ocrDir.resolve("models.apk")
val modelOutDir = layout.buildDirectory.dir("generated/ocrAssets").get().asFile
val jniRootDir = layout.buildDirectory.dir("generated/jniLibs").get().asFile

val extractOcrModels = tasks.register<Copy>("extractOcrModels") {
    from(zipTree(modelsApk)) {
        include("assets/*")
    }
    into(modelOutDir)
    eachFile {
        path = name
    }
    includeEmptyDirs = false
}

val copyOcrJni = tasks.register<Copy>("copyOcrJni") {
    from(ocrDir.resolve("arm64-v8a")) {
        include("*.so")
    }
    into(File(jniRootDir, "arm64-v8a"))
}

tasks.named("preBuild").configure {
    dependsOn(extractOcrModels, copyOcrJni)
}

android {
    namespace = "h.fcocr"
    compileSdk = 37

    defaultConfig {
        applicationId = "h.fcocr"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    sourceSets.getByName("main").assets.srcDir(modelOutDir)
    sourceSets.getByName("main").jniLibs.srcDir(jniRootDir)
}

tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach {
    dependsOn(extractOcrModels)
}
tasks.matching { it.name.contains("JniLib") || it.name.contains("jniLib") }.configureEach {
    dependsOn(copyOcrJni)
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.activity:activity:1.10.1")
    testImplementation("junit:junit:4.13.2")
}
