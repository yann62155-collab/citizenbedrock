plugins { java }
group = "fr.citizen.bedrock"
version = project.property("version").toString()
repositories { maven("https://repo.opencollab.dev/main/"); mavenCentral() }
dependencies { compileOnly("org.geysermc.geyser:api:2.11.0-SNAPSHOT") }
java { toolchain { languageVersion.set(JavaLanguageVersion.of(21)) } }
tasks.processResources {
    filesMatching("extension.yml") {
        expand(
            mapOf(
                "id" to project.property("id").toString(),
                "name" to project.property("name").toString(),
                "version" to project.property("version").toString(),
                "author" to project.property("author").toString(),
                "api" to "2.11.0"
            )
        )
    }
}
