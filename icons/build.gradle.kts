import com.vanniktech.maven.publish.AndroidSingleVariantLibrary
import com.vanniktech.maven.publish.SonatypeHost

// com.lotiqlab:icons — LotiqLab animated icons for Jetpack Compose. https://lotiqlab.com/animated-icons
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.vanniktech.maven.publish")
    signing
}

android {
    namespace = "com.lotiqlab.icons"
    compileSdk = 35
    defaultConfig { minSdk = 24 }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    testImplementation("junit:junit:4.13.2")
    // The real org.json for JVM tests (Android's is a stub there).
    testImplementation("org.json:json:20240303")
}

// Upload: ./gradlew :icons:publishToMavenCentral
// Needs, in ~/.gradle/gradle.properties (never in this repo):
//   mavenCentralUsername=<Sonatype user token name>
//   mavenCentralPassword=<Sonatype user token password>
//   signing.gnupg.keyName=8029A7DFD9C76476
// Signing goes through the local gpg, which asks for the key's passphrase itself.
mavenPublishing {
    coordinates("com.lotiqlab", "icons", "1.0.0")
    configure(AndroidSingleVariantLibrary(variant = "release", sourcesJar = true, publishJavadocJar = true))
    publishToMavenCentral(SonatypeHost.CENTRAL_PORTAL, automaticRelease = true)
    signAllPublications()
    pom {
        name.set("LotiqLab Icons")
        description.set("LotiqLab animated icons for Jetpack Compose: plays .lqi icon files with no Lottie runtime.")
        inceptionYear.set("2026")
        url.set("https://lotiqlab.com/animated-icons")
        licenses { license { name.set("MIT"); url.set("https://opensource.org/licenses/MIT"); distribution.set("repo") } }
        developers { developer { id.set("lotiqlab"); name.set("LotiqLab"); url.set("https://lotiqlab.com") } }
        scm {
            url.set("https://github.com/its-harsshhh/LotiqLab-icons-android")
            connection.set("scm:git:https://github.com/its-harsshhh/LotiqLab-icons-android.git")
            developerConnection.set("scm:git:ssh://git@github.com/its-harsshhh/LotiqLab-icons-android.git")
        }
    }
}

signing { useGpgCmd() }
