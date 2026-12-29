import groovy.json.JsonSlurper

plugins {
    id("com.android.library") version "9.5.3"
    `maven-publish`
}

group = "io.github.doradsoft"
val publishedVariant = "release"
version = providers.gradleProperty("releaseVersion").getOrElse(
    (JsonSlurper().parse(file("../package.json")) as Map<*, *>)["version"].toString() + "-SNAPSHOT"
)

android {
    namespace = "io.github.doradsoft.flipbook"
    compileSdk = 37
    compileSdkMinor = 1
    defaultConfig { minSdk = 24 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    publishing {
        singleVariant(publishedVariant) {
            withSourcesJar()
            withJavadocJar()
        }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

publishing {
    publications {
        register<MavenPublication>(publishedVariant) {
            afterEvaluate { from(components[publishedVariant]) }
            pom {
                name.set("Flip Book for Android")
                description.set("A Kotlin pager for Android Views with RTL and LTR navigation.")
                url.set("https://github.com/doradsoft/flip-book")
                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://github.com/doradsoft/flip-book/blob/master/kotlin/license")
                    }
                }
                developers {
                    developer {
                        id.set("doradsoft")
                        name.set("DoradSoft")
                    }
                }
                scm {
                    connection.set("scm:git:https://github.com/doradsoft/flip-book.git")
                    developerConnection.set("scm:git:ssh://git@github.com/doradsoft/flip-book.git")
                    url.set("https://github.com/doradsoft/flip-book")
                }
            }
        }
    }
    repositories {
        maven {
            name = "staging"
            url = layout.buildDirectory.dir("repository").get().asFile.toURI()
        }
    }
}
