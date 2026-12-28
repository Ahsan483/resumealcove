// The phone version: the files from /www in a WebView. Build: gradle assembleRelease -PappName=PagesDesk
// A release needs the signing key of the app (CP_KEYSTORE and its passwords). Without it the build is only for tests.
plugins { id("com.android.application") }

val repo = rootDir.parentFile
val appName = providers.gradleProperty("appName").get()
val version = repo.resolve("version.txt").readText().trim()
val numbers = version.split(".").map { it.toInt() }

val files = layout.buildDirectory.dir("desk").get().asFile
delete(files)
copy { from(repo.resolve("www")); into(files.resolve("assets/www")) }
copy { from(repo.resolve("icon.png")); into(files.resolve("res/mipmap-xxxhdpi")) }

android {
    namespace = "com.codeprojects.desk"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.codeprojectsofficial.${appName.lowercase()}"
        minSdk = 29
        targetSdk = 35
        versionName = version
        versionCode = numbers[0] * 10000 + numbers[1] * 100 + numbers[2]
        resValue("string", "app_name", appName)
    }
    val keystore = System.getenv("CP_KEYSTORE")
    if (keystore != null) signingConfigs.create("release") {
        storeFile = file(keystore)
        storePassword = System.getenv("CP_KEYSTORE_PASSWORD")
        keyAlias = System.getenv("CP_KEY_ALIAS")
        keyPassword = System.getenv("CP_KEYSTORE_PASSWORD")
    }
    buildTypes.getByName("release") {
        signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
    }
    sourceSets["main"].assets.srcDir(files.resolve("assets"))
    sourceSets["main"].res.srcDir(files.resolve("res"))
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
