plugins {
    java
}

version = "1.2.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://api.modrinth.com/maven")
}

// Everything the plugin compiles against except Paper itself. All of it is optional at runtime.
val hooks = listOf(
    "io.github.toxicity188:bettermodel-api:3.8.0",
    "io.github.toxicity188:bettermodel-bukkit-api:3.8.0",
    "maven.modrinth:worldguard:7.0.17",
    "maven.modrinth:worldedit:YFnqiUlL",       // 7.4.6 (Bukkit)
    "maven.modrinth:griefprevention:16.18.7",
    "maven.modrinth:craftengine:wVzgQfLL",     // 26.12 (Paper)
)

/** Classpath for the "does it still compile on 26.3?" check. */
val paperLatest: Configuration by configurations.creating {
    isCanBeConsumed = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_API))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

// BetterModel's API is Java 25 bytecode. We only compile against it, so allow it.
listOf(configurations.compileClasspath.get(), paperLatest).forEach {
    it.attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25)
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-20261212.192922-92")
    paperLatest("io.papermc.paper:paper-api:26.3.build.277-stable")
    hooks.forEach {
        compileOnly(it) { isTransitive = false }
        paperLatest(it) { isTransitive = false }
    }
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 21 // the jar loads on Java 21 and newer
    options.compilerArgs.add("-Xlint:deprecation,removal")
}

val compileAgainst263 by tasks.registering(JavaCompile::class) {
    description = "Compiles the same sources against the Paper 26.3 API. The output is thrown away."
    source(sourceSets.main.get().java)
    classpath = paperLatest
    javaCompiler = javaToolchains.compilerFor(java.toolchain)
    options.release = 25 // the 26.3 API itself is Java 25 bytecode
    destinationDirectory = layout.buildDirectory.dir("classes/against263")
}

tasks.check {
    dependsOn(compileAgainst263)
}

tasks.jar {
    archiveBaseName = "DynamicBosses"
    // API only, so there is nothing for Paper to remap
    manifest.attributes("paperweight-mappings-namespace" to "mojang")
    // The CC BY 4.0 models travel with their credit.
    from("models") { into("models") }
}

tasks.processResources {
    val v = project.version
    inputs.property("version", v)
    filesMatching("plugin.yml") { expand("version" to v) }
}
