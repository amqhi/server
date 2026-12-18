import groovy.json.JsonOutput
import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    application
    kotlin("jvm") version "2.3.0"
    id("com.gradleup.shadow") version "9.2.0"
}

group = "com.amqhi"
version = "0.1.0-alpha.20261031"

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(kotlin("test"))
    testImplementation("io.mockk:mockk:1.14.11")

    implementation("io.vertx:vertx-core:5.2.3")
    implementation("io.vertx:vertx-web:5.2.3")
    implementation("io.vertx:vertx-web-client:5.2.3")
    implementation("io.vertx:vertx-pg-client:5.2.3")
    implementation("io.vertx:vertx-redis-client:5.2.3")
    implementation("io.vertx:vertx-auth-oauth2:5.2.3")
    implementation("io.vertx:vertx-auth-jwt:5.2.3")
    implementation("io.netty:netty-resolver-dns-native-macos:4.2.20.Final:osx-aarch_64")
    implementation("net.mamoe.yamlkt:yamlkt:0.13.0")
    implementation("org.slf4j:slf4j-api:2.0.20")
    implementation("ch.qos.logback:logback-classic:1.6.6")
    implementation("software.amazon.awssdk:s3:2.57.1")
    implementation("software.amazon.awssdk:aws-crt-client:2.57.1")
    implementation("com.password4j:password4j:1.8.4")
    implementation("com.google.api-client:google-api-client:2.9.2")
}

application {
    mainClass.set("com.amqhi.MainKt")
}

kotlin {
    jvmToolchain(25)
}
tasks.test {
    useJUnitPlatform()
}

tasks.register("exportBuildDependencies") {
    group = "build"
    description = "Exports resolved build dependencies as JSON."

    doLast {
        val configurationNames = listOf(
            "runtimeClasspath",
            "testRuntimeClasspath"
        )

        val dependencies = configurationNames.flatMap { configurationName ->
            val configuration =
                project.configurations.getByName(configurationName)

            configuration.incoming.artifacts.artifacts
                .mapNotNull { artifact ->
                    val component = artifact.id.componentIdentifier

                    if (component !is ModuleComponentIdentifier) {
                        return@mapNotNull null
                    }

                    mapOf(
                        "group" to component.group,
                        "name" to component.module,
                        "version" to component.version,
                        "configuration" to configurationName,
                        "file" to artifact.file.absolutePath
                    )
                }
        }

        val groupedDependencies = dependencies
            .groupBy {
                "${it["group"]}:${it["name"]}:${it["version"]}:${it["configuration"]}"
            }
            .values
            .map { entries ->
                val first = entries.first()

                mapOf(
                    "group" to first["group"],
                    "name" to first["name"],
                    "version" to first["version"],
                    "configuration" to first["configuration"],
                    "artifacts" to entries.map { entry ->
                        mapOf(
                            "file" to entry["file"]
                        )
                    }
                )
            }

        val outputFile = layout.buildDirectory
            .file("reports/build-dependencies.json")
            .get()
            .asFile

        outputFile.parentFile.mkdirs()

        val report = mapOf(
            "project" to mapOf(
                "name" to project.name,
                "group" to project.group.toString(),
                "version" to project.version.toString()
            ),
            "dependencies" to groupedDependencies
        )

        outputFile.writeText(
            JsonOutput.prettyPrint(
                JsonOutput.toJson(report)
            )
        )

        println("Dependency report generated: ${outputFile.absolutePath}")
    }
}