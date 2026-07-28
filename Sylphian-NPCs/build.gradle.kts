// Sylphian-NPCs
dependencies {
    compileOnly(libs.paper.api)
    compileOnly(libs.command.api)
    compileOnly(libs.packetevents)
    compileOnly(libs.placeholderapi)
    compileOnly(project(":Sylphian-Items"))
}

tasks {
    jar {
        archiveVersion.set("")
    }

    processResources {
        val props = mapOf("version" to version)
        filesMatching("paper-plugin.yml") {
            expand(props)
        }
    }
}
