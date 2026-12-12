import java.security.MessageDigest

plugins {
    id("dev.kikugie.stonecutter")
}
stonecutter active "26.1.2-fabric"

//stonecutter registerChiseled tasks.register("chiseledBuild", stonecutter.chiseled) {
//    group = "project"
//    ofTask("build")
//}

allprojects {
    repositories {
        mavenCentral()
        mavenLocal()
        maven("https://maven.neoforged.net/releases")
        maven("https://maven.fabricmc.net/")
    }
}

// Both loaders consume the same vanilla assets. Register one producer per game release.
subprojects.map { it.name.substringBeforeLast('-') }.distinct().forEach { version ->
    val tools = file("tools/pigments")
    val generator = tools.resolve("generate_faces.py")
    val reference = tools.resolve("mcpalettepicker-colors.json")
    val resources = file("src/resources_per_version/$version/resources/assets/wands/pigments")
    val generated = listOf(resources.resolve("faces.json"), resources.resolve("full_cube_models.json"),
        resources.resolve("picker.json"), tools.resolve("coverage/$version.json"))
    val receipt = tools.resolve("stamps/$version.sha256")
    val files = listOf(generator, reference) + generated
    fun fingerprint() = (listOf(version) + files.map { file ->
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
    }).joinToString("\n", postfix = "\n")

    val python = providers.gradleProperty("pigmentPython").orElse("python")
    val caches = gradle.gradleUserHomeDir.resolve("caches")
    val offline = gradle.startParameter.isOffline
    tasks.register<Exec>("pigmentAtlas-$version") {
        inputs.files(generator, reference)
        inputs.property("minecraft", version)
        outputs.files(generated + receipt)
        onlyIf("saved pigment atlas is missing or stale") {
            !(receipt.isFile && generated.all { it.isFile } && receipt.readText() == fingerprint())
        }
        commandLine(python.get(), generator, "--gradle-cache", caches, "--version", version)
        if (offline) args("--offline")
        doLast {
            receipt.parentFile.mkdirs()
            receipt.writeText(fingerprint())
        }
    }
}
