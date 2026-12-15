import de.undercouch.gradle.tasks.download.Download
import org.gradle.kotlin.dsl.register

plugins {
    id("dev.kikugie.stonecutter")
    alias(libs.plugins.undercouch.download)
    alias(libs.plugins.mod.publish.plugin)
	alias(libs.plugins.spotless)
}

stonecutter active file("versions/current")

version = providers.gradleProperty("mod.version").get()

repositories {
	mavenCentral()
}

// download the most up to date controller database for SDL2
val downloadHidDb = tasks.register<Download>("downloadHidDb") {
    finalizedBy("convertHidDBToSDL3")

    group = "controlify"

    src("https://raw.githubusercontent.com/mdqinc/SDL_GameControllerDB/master/gamecontrollerdb.txt")
    dest("src/main/resources/assets/controlify/controller/gamecontrollerdb-sdl2.txt")
}

// SDL3 renamed `Mac OS X` -> `macOS` and this change carried over to mappings
val convertHidDBToSDL3 = tasks.register<Copy>("convertHidDBToSDL3") {
    mustRunAfter(downloadHidDb)
    dependsOn(downloadHidDb)

    group = "controlify/internal"

    val file = downloadHidDb.get().outputs.files.singleFile
    from(file)
    into(file.parent)

    rename { "gamecontrollerdb-sdl3.txt" }
    filter { it.replace("Mac OS X", "macOS") }
}

val printVersion = tasks.register("printVersion") {
	group = "controlify/internal"

	inputs.property("version", version)

	doLast {
		logger.quiet("CONTROLIFY_VERSION=${inputs.properties["version"]}")
	}
}

val modVersion = providers.gradleProperty("mod.version")
val publishTargets = stonecutter.versions.joinToString(separator = "\n") { "- ${it.project}" }
val changelogContents = providers.fileContents(layout.projectDirectory.file("CHANGELOG.md"))
	.asText
	.zip(modVersion) { changelog, version ->
		changelog.replace("{version}", version)
	}
	.zip(provider { publishTargets }) { changelog, targets ->
		changelog.replace(
			"{targets}",
			targets
		)
	}

publishMods {
    dryRun = false

    version = modVersion

    changelog = changelogContents

    type = modVersion.map { version ->
        when {
            "alpha" in version -> ALPHA
            "beta" in version -> BETA
            else -> STABLE
        }
    }
}

spotless {
	java {
		target("src/**/*.java")
		licenseHeaderFile(rootProject.layout.projectDirectory.file("HEADER"))

		trimTrailingWhitespace()
		endWithNewline()
		formatAnnotations()
		leadingSpacesToTabs(4)
	}
}
