import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

val releaseKeystoreFile = System.getenv("DOLPHY_KEYSTORE_FILE")

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.chaquopy)
}



android {
    namespace = "com.droid.dolphy"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.droid.dolphy"
        minSdk = 26
        targetSdk = 36
        versionCode = 37
        versionName = "2.16.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        multiDexEnabled = true


        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        }

    }

    signingConfigs {
        create("release") {
            if (!releaseKeystoreFile.isNullOrBlank()) {
                storeFile = file(releaseKeystoreFile)
                storePassword = System.getenv("DOLPHY_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("DOLPHY_KEY_ALIAS")
                keyPassword = System.getenv("DOLPHY_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
            isDebuggable = true
        }
        release {
            isCrunchPngs = false
            isMinifyEnabled = true
            isShrinkResources = true
            isProfileable = false
            // CI uses the persistent release key from encrypted GitHub Actions secrets.
            // Local builds without those variables retain the upstream debug signing behavior.
            signingConfig = if (releaseKeystoreFile.isNullOrBlank()) {
                signingConfigs.getByName("debug")
            } else {
                signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )


            ndk {
                debugSymbolLevel = "none"
            }
        }
    }

    androidResources {
        noCompress += "png"
        // AAPT's default "_*" rule silently drops Flipper's _Converted_ directory.
        // Replace (not append to) the defaults while retaining normal metadata exclusions.
        ignoreAssetsPatterns.clear()
        ignoreAssetsPatterns.add("!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~")
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }



    packaging {
        resources {
            // Neither Reactor nor BlockHound is on the classpath (nothing in this app references
            // them and they are JVM-only); the dangling service descriptor is dropped in the
            // merge below and excluded here for the assembled APK.
            excludes += "META-INF/services/reactor.blockhound.integration.BlockHoundIntegration"
            excludes += "**/reactor/blockhound/**"
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/INDEX.LIST"
            excludes += "/META-INF/io.netty.versions.properties"
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }

        jniLibs {
            useLegacyPackaging = true
        }
    }
}

// Ktor drags a Reactor BlockHound service registration into merged_java_res. That artifact is
// finalised before AGP's packaging filters run (and its `excludes` set is read-only by then), so
// R8 reports a reference to a class that is not on the runtime classpath. Neither Reactor nor
// BlockHound is a dependency here, so the dangling descriptor is stripped from the merged jar
// right after the merge task writes it.
val blockHoundDescriptor = "META-INF/services/reactor.blockhound.integration.BlockHoundIntegration"

val stripBlockHoundFromJar: (File) -> Unit = { jar: File ->
    if (jar.isFile) {
        val tmp = File(jar.parentFile, jar.name + ".stripped")
        var removed = false
        ZipInputStream(jar.inputStream().buffered()).use { input: ZipInputStream ->
            ZipOutputStream(tmp.outputStream().buffered()).use { output: ZipOutputStream ->
                while (true) {
                    val entry = input.nextEntry
                    if (entry == null) {
                        break
                    } else if (entry.name == blockHoundDescriptor) {
                        removed = true
                    } else {
                        output.putNextEntry(ZipEntry(entry.name))
                        input.copyTo(output)
                        output.closeEntry()
                    }
                }
            }
        }
        if (removed) {
            jar.delete()
            tmp.renameTo(jar)
        } else {
            tmp.delete()
        }
    }
}

tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JavaResource") }.configureEach {
    doLast {
        fileTree(layout.buildDirectory.dir("intermediates/merged_java_res")) { include("**/*.jar") }
            .files
            .forEach { stripBlockHoundFromJar(it) }
    }
}

chaquopy {
    defaultConfig {
        version = "3.11"
        pyc {
            src = false
        }
    }
}





dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.backdrop)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation("androidx.compose.material3:material3:1.5.0-alpha15")
    implementation("com.google.android.material:material:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("androidx.compose.material:material-icons-extended:1.6.8")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.biometric:biometric:1.1.0")

    implementation("no.nordicsemi.android:ble:2.7.2")
    implementation("no.nordicsemi.android:ble-ktx:2.7.2")
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.server.content.negotiation)
    implementation("io.ktor:ktor-server-cors:${libs.versions.ktor.get()}")
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.zxing.core)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    implementation("org.mozilla:rhino:1.7.15")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    // Cast 23.0.0 requires MediaRouter 1.9 beta, compileSdk 37, and AGP 9.1.
    // 22.3.1 is the newest compatible line for this compileSdk 36 / AGP 8.9 project.
    implementation("com.google.android.gms:play-services-cast-framework:22.3.1")
    implementation("com.hp.jipp:jipp-core:0.7.18")
    implementation("com.hp.jipp:jipp-pdl:0.7.18")
    implementation("androidx.media3:media3-exoplayer:1.3.1")
    implementation("androidx.media3:media3-exoplayer-rtsp:1.3.1")
    implementation("androidx.media3:media3-ui:1.3.1")
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.kotlinx.datetime)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    // org.json ships inside android.jar, whose methods throw in local JVM tests; use the real impl.
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.register("testClasses") {
    dependsOn("compileDebugUnitTestJavaWithJavac")
}

val flipperIrAssetsSrc = rootProject.file(
    "flipperzero-firmware-dev/applications/main/infrared/resources/infrared/assets"
)
val flipperIrAssetsDst = project.file(
    "src/main/assets/flipperzero-firmware-dev/applications/main/infrared/resources/infrared/assets"
)

val nmapMacPrefixesDst = project.file("src/main/assets/ble/nmap-mac-prefixes.txt")
val syncNmapMacPrefixes = tasks.register("syncNmapMacPrefixes") {
    doLast {
        if (!nmapMacPrefixesDst.exists()) {
            nmapMacPrefixesDst.parentFile.mkdirs()
            val url = URI("https://raw.githubusercontent.com/nmap/nmap/master/nmap-mac-prefixes").toURL()
            url.openStream().use { input: InputStream ->
                nmapMacPrefixesDst.outputStream().use { output: OutputStream ->
                    input.copyTo(output)
                }
            }
        }
    }
}

val syncFlipperIrAssets = tasks.register<Copy>("syncFlipperIrAssets") {
    from(flipperIrAssetsSrc)
    into(flipperIrAssetsDst)
    include("*.ir")
}

tasks.named("preBuild") {
    dependsOn(syncFlipperIrAssets)

}
