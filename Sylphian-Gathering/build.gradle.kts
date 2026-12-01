// Sylphian-Gathering
dependencies {
    compileOnly(libs.paper.api)
    compileOnly(libs.command.api)
    compileOnly(project(":Sylphian-Items"))
    compileOnly(project(":Sylphian-Dimensions"))
    compileOnly(project(":Sylphian-Skills"))
    compileOnly(project(":Sylphian-Quests"))
}

tasks {
    jar {
        archiveVersion.set("")
    }

    processResources {
        val props = mapOf("version" to version )
        filesMatching("paper-plugin.yml") {
            expand(props)
        }
    }
}
