// Oracle app: runs the ORIGINAL vendor SDK (dex + arm64 native libraries from the decompiled APK)
// to produce goldens for the InkTag port. The vendor files are extracted from the user-supplied APK
// into the git-ignored tools/.work/apk by tools/extract-apk.sh; nothing vendor-owned is committed.
plugins { id("com.android.application") }

val apkDir = rootProject.file("../.work/apk")

android {
    namespace = "app.inktag.oracle"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "app.inktag.oracle"
        minSdk = 26
        targetSdk = 33
        versionCode = 1
        versionName = "1"
        ndk { abiFilters += "arm64-v8a" }
    }
    sourceSets["main"].java.srcDir(rootProject.file("../../app/src/sharedTest/java"))
    sourceSets["main"].jniLibs.srcDir(layout.buildDirectory.dir("vendorJni"))
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("vendorAssets"))
    packaging { jniLibs.useLegacyPackaging = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

// Original native libraries (only the two the SDK needs) and dex files, copied from tools/.work/apk (see tools/extract-apk.sh).
val vendorJni by tasks.registering(Copy::class) {
    from(File(apkDir, "lib/arm64-v8a")) { include("libnative-imlib.so", "libNativeImageProcessor.so") }
    into(layout.buildDirectory.dir("vendorJni/arm64-v8a"))
}
val vendorAssets by tasks.registering(Copy::class) {
    from(apkDir) { include("classes.dex", "classes2.dex"); rename("classes(.*)\\.dex", "vendor_classes$1.dex") }
    from(File(apkDir, "assets")) { include("CodeAll.txt") }
    into(layout.buildDirectory.dir("vendorAssets"))
}
tasks.named("preBuild") { dependsOn(vendorJni, vendorAssets) }
