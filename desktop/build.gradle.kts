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
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("org.apache.pdfbox:pdfbox:3.0.3")                 // branded PDF reports
    implementation("com.google.zxing:core:3.5.3")                    // the QR on every PDF           // the streaming reader the shared Store uses
    implementation("net.java.dev.jna:jna-platform:5.15.0")       // Windows key protection (DPAPI)
    // 20 Dec 2026: voice notes. The phones record AAC (.m4a), which Java can't decode by itself; JavaFX Media plays it.
    // The "win" builds carry the Windows media libraries (the installer is for Windows only).
    implementation("org.openjfx:javafx-base:21.0.5:win")
    implementation("org.openjfx:javafx-graphics:21.0.5:win")
    implementation("org.openjfx:javafx-media:21.0.5:win")
}

// The engine is the Android app's own code (one source for both): these files are copied in at build time.
val sharedFiles = listOf("Sky.kt", "SchoolSetup.kt", "Rooms.kt", "SalaryCore.kt", "Pairing.kt", "Scenes.kt", "Wonders.kt", "Festive.kt", "FestiveScene.kt", "WonderSpecs.kt", "WonderPacks.kt", "LawCourts.kt", "Store.kt", "Crypto.kt", "CloudKit.kt", "Relay.kt", "Sync.kt", "AttFin.kt", "Phase3b.kt", "Phase4.kt",
    "Records.kt", "Extras2.kt", "BuildSpec.kt", "BizSpec.kt", "Currency.kt", "StockCore.kt", "AiCore.kt", "FightRoster.kt", "AutopilotCore.kt", "ScanCore.kt", "TrailCore.kt", "ApprovalsCore.kt", "BadgesCore.kt", "TodayCore.kt", "LoomCore.kt", "DesignCore.kt")
val copyShared by tasks.registering(Sync::class) {
    from("../android/app/src/main/java/com/jondhale/iteam") { include(sharedFiles) }
    into(layout.buildDirectory.dir("shared/com/jondhale/iteam"))
}
kotlin {
    jvmToolchain(17)
    sourceSets.main { kotlin.srcDir(layout.buildDirectory.dir("shared")) }
}
tasks.named("compileKotlin") { dependsOn(copyShared) }
// 20 Dec 2026: the same user guide PDF as the phones, opened from Settings → How to use iTeam.
tasks.named<ProcessResources>("processResources") {
    from("../iTeam/Resources/Guide") { include("iTeamGuide.pdf"); into("guide") }
    from("../android/app/src/main/res/drawable-nodpi") { include("fx_*.webp"); into("fight") }   // Fluffy Fight fighters
}

// Pictures of the screens with sample data (checked before an installer goes out).
tasks.register<JavaExec>("shots") {
    dependsOn("classes")
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.jondhale.iteam.desktop.ShotKt")
    args(layout.buildDirectory.dir("shots").get().asFile.absolutePath)
    systemProperty("skiko.renderApi", "SOFTWARE")
}

compose.desktop {
    application {
        mainClass = "com.jondhale.iteam.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "iTeam"
            packageVersion = "1.0.$buildNo"
            description = "iTeam Chat for Windows"
            vendor = "Devendra Jondhale"
            modules("java.net.http", "java.sql", "java.naming", "jdk.httpserver", "jdk.crypto.ec", "jdk.unsupported", "java.xml", "java.logging")  // last two: JavaFX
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

tasks.register<JavaExec>("mirrorCheck") {
    dependsOn("classes")
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.jondhale.iteam.desktop.MirrorCheckKt")
}
