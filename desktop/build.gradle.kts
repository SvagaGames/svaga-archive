import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.2.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21"
    id("org.jetbrains.compose") version "1.9.0"
}

group = "com.svaga.archive"
// the same version as the Android app (versionName)
val appVersion = "1.0.3"
version = appVersion

kotlin { jvmToolchain(17) }

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("org.json:json:20250517")
    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.10.2")
}

tasks.test { useJUnitPlatform() }

// Texts are shared with the Android app: its strings.xml (all languages we show) are copied in at build time,
// and so are the achievement looks (emoji + colours) from AchievementArt.kt.
val androidRes = rootDir.resolve("../app/src/main/res")
val sharedRes = layout.buildDirectory.dir("shared-res")
val copyShared by tasks.registering {
    inputs.dir(androidRes)
    inputs.file(rootDir.resolve("../app/src/main/java/com/svaga/archive/AchievementArt.kt"))
    outputs.dir(sharedRes)
    doLast {
        val out = sharedRes.get().asFile
        out.resolve("strings").mkdirs()
        androidRes.resolve("values/strings.xml").copyTo(out.resolve("strings/en.xml"), overwrite = true)
        androidRes.resolve("values-ru/strings.xml").copyTo(out.resolve("strings/ru.xml"), overwrite = true)
        androidRes.resolve("font/press_start_2p.ttf").copyTo(out.resolve("fonts/press_start_2p.ttf"), overwrite = true)
        val art = rootDir.resolve("../app/src/main/java/com/svaga/archive/AchievementArt.kt").readText()
        val re = Regex("""^\s*"([a-z0-9_]+)" to AchLook\("([^"]+)",\s*(0x[0-9A-Fa-f]+),\s*(0x[0-9A-Fa-f]+)\)""", RegexOption.MULTILINE)
        out.resolve("achlooks.txt").writeText(re.findAll(art).joinToString("\n") { m -> m.groupValues.drop(1).joinToString("\t") })
    }
}
sourceSets.main { resources.srcDir(sharedRes) }
tasks.named("processResources") { dependsOn(copyShared) }

compose.desktop {
    application {
        mainClass = "com.svaga.archive.desktop.MainKt"
        jvmArgs += listOf("-Dfile.encoding=UTF-8", "-Dsun.stdout.encoding=UTF-8")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Svaga Archive"
            packageVersion = appVersion
            description = "Svaga Archive — библиотека игр"
            vendor = "Svaga Games"
            copyright = "© Svaga Games"
            // java.net.http for the API, jdk.crypto.ec for HTTPS with EC certificates, java.prefs/xml for settings and texts
            modules("java.net.http", "jdk.crypto.ec", "java.prefs", "java.xml", "java.naming", "jdk.accessibility")
            windows {
                iconFile.set(project.file("icons/svaga.ico"))
                menu = true
                menuGroup = "Svaga Games"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                // never change: lets a new installer replace the old version
                upgradeUuid = "6f3c1c3e-6c5b-4b0e-9b3a-2a7c5d1e9f41"
            }
        }
    }
}
