// Sylphian-Fishing
dependencies {
    compileOnly(libs.paper.api)
    compileOnly(project(":Sylphian-Database"))
    compileOnly(project(":Sylphian-Items"))
    compileOnly(project(":Sylphian-Scoreboard"))
    compileOnly(project(":Sylphian-Crates"))
    compileOnly(project(":Sylphian-Skills"))
    compileOnly(project(":Sylphian-Quests"))
    compileOnly(libs.jdbi.core)
    compileOnly(libs.jdbi.sqlobject)
    compileOnly(libs.command.api)

    testImplementation(project(":Sylphian-Quests"))
    testImplementation(libs.paper.api)
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
    testImplementation(libs.assertj.core)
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
