plugins { java }
group = "fr.citizen.bedrock"
version = project.property("version") as String
repositories { maven("https://repo.opencollab.dev/main/"); mavenCentral() }
dependencies { compileOnly("org.geysermc.geyser:api:2.11.0-SNAPSHOT") }
java { toolchain { languageVersion.set(JavaLanguageVersion.of(21)) } }
tasks.processResources {
    filesMatching("extension.yml") {
        expand("id" to project.property("id"), "name" to project.property("name"),
               "version" to project.property("version"), "author" to project.property("author"), "api" to "2.11.0")
    }
}