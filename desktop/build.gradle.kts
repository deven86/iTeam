import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
}

// One number for the whole app: 1.0.<build>. The workflow passes -PbuildNo=<run number>.
val buildNo = (findProperty("buildNo") as String?)?.toIntOrNull() ?: 1
version = "1.0.$buildNo"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
    implementation("org.bouncycastle:bcprov-jdk18on:1.79")
}

kotlin { jvmToolchain(17) }

compose.desktop {
    application {
        mainClass = "com.jondhale.iteam.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "iTeam"
            packageVersion = "1.0.$buildNo"
            description = "iTeam Chat for Windows"
            vendor = "Devendra Jondhale"
            modules("java.net.http", "java.sql", "jdk.crypto.ec", "jdk.unsupported")
            windows {
                menuGroup = "iTeam"
                shortcut = true
                menu = true
                dirChooser = true                // the installer lets you pick the drive and folder (C: may be full)
                iconFile.set(project.file("icon.ico"))
                perUserInstall = true            // installs without an administrator password
                upgradeUuid = "6f0c1c0e-6a55-4d5c-9a53-1d3a6b0f7e21"
            }
        }
    }
}
