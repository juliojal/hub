import java.util.Properties
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "hub.navegador"
    compileSdk = 36
    defaultConfig {
        applicationId = "hub.navegador"
        minSdk = 24
        targetSdk = 36
        // CI (GitHub Actions) define VERSAO_CODIGO/VERSAO_NOME por build; local usa o fixo.
        versionCode = System.getenv("VERSAO_CODIGO")?.toIntOrNull() ?: 4
        versionName = System.getenv("VERSAO_NOME") ?: "0.4"
    }
    // Chave de assinatura fora do código: keystore.properties (não compartilhe nem perca este arquivo e a chave).
    val chave = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use(::load) } }
    signingConfigs { if (chave != null) create("release") {
        storeFile = rootProject.file(chave.getProperty("arquivo")); storePassword = chave.getProperty("senha")
        keyAlias = chave.getProperty("alias"); keyPassword = chave.getProperty("senha")
    } }
    buildTypes { release { signingConfig = signingConfigs.findByName("release"); isMinifyEnabled = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")) } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// Fonte única do detector: prototipo/detector.js é copiado para os assets a cada build.
val copiarDetector by tasks.registering(Copy::class) {
    from(rootProject.file("prototipo/detector.js")); into(layout.projectDirectory.dir("src/main/assets"))
}
tasks.named("preBuild") { dependsOn(copiarDetector) }
