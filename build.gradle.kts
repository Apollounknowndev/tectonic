plugins {
    kotlin("jvm") version "2.1.21"
    id("earth.terrarium.cloche") version "0.18.10"
}

repositories {
    cloche {
        mavenNeoforgedMeta()
        mavenNeoforged()
        mavenForge()
        mavenFabric()
        mavenParchment()
        librariesMinecraft()
        main()
    }
    mavenLocal()
    mavenCentral()
    maven("https://api.modrinth.com/maven")
    maven("https://maven.terraformersmc.com/")
}

group = "dev.worldgen.tectonic"
version = "3.0.25"
val lithostitchedVersion = "1.6.3"
val apollibVersion = "1.1.2"
val apollib264Version = "1.2.6"
val lithostitched264Version = "2.0.9"

cloche {
    metadata {
        modId = "tectonic"
        name = "Tectonic"
        description = "Terrain shaping brought to new heights, grander and more varied than ever before!"
        license = "MIT"
        icon = "pack.png"

        url = "https://modrinth.com/project/tectonic"
        issues = "https://github.com/Apollounknowndev/tectonic/issues"
        sources = "https://github.com/Apollounknowndev/tectonic"

        author("Apollo")
        contributor("HB Stratos")
        contributor("DawnKiro")
        contributor("Uni")
    }

    common {
        mixins.from(file("src/common/main/tectonic.mixins.json"))

        dependencies {
            compileOnly("org.spongepowered:mixin:0.8.3")
            compileOnly("maven.modrinth:apollib:$apollibVersion-fabric-26.1")
            implementation("de.marhali:json5-java:3.0.0")
        }
    }

    val legacyPlacement = common("shared:legacy") {
        metadata {
            dependencies {
                dependency {
                    modId = "lithostitched"
                    version("1.6.0")
                }
            }
        }
    }

    /*val sharedOld = common("shared:21.1") {
        dependsOn(legacyPlacement)
        mixins.from(file("src/shared/21.1/main/tectonic.21.1.mixins.json"))

        dependencies {
            compileOnly("maven.modrinth:apollib:$apollibVersion-fabric-21.1")
        }
    }*/
    val sharedNew = common("shared:26.1") {
        dependsOn(legacyPlacement)
        mixins.from(file("src/shared/26.1/main/tectonic.26.1.mixins.json"))

        dependencies {
            compileOnly("maven.modrinth:apollib:$apollibVersion-fabric-26.1")
        }
    }
    val sharedBleedingEdge = common("shared:26.2") {
        dependsOn(legacyPlacement)
        mixins.from(file("src/shared/26.2/main/tectonic.26.2.mixins.json"))

        dependencies {
            compileOnly("maven.modrinth:apollib:$apollibVersion-fabric-26.2")
        }
    }
    val shared2641 = common("shared:26.4.1") {
        mixins.from(file("src/shared/26.4.1/main/tectonic.26.4.1.mixins.json"))

        dependencies {
            compileOnly("maven.modrinth:apollib:$apollib264Version-fabric-26.4")
        }
    }

    /*fabric("fabric:21.1") {
        dependsOn(sharedOld)

        loaderVersion = "0.19.2"
        minecraftVersion = "1.21.1"

        mappings {
            official()
            custom(minecraftVersion.map {
                project.dependencies.create(files("mappings/21.1.tiny"))
            })
        }

        dependencies {
            fabricApi("0.116.1")
            include("maven.modrinth:apollib:$apollibVersion-fabric-21.1")
            modImplementation("maven.modrinth:apollib:$apollibVersion-fabric-21.1")
            modImplementation("maven.modrinth:lithostitched:$lithostitchedVersion-fabric-21.1")

            modImplementation("com.terraformersmc:modmenu:11.0.3")
        }

        includedClient()
        runs {
            client()
            server()
        }

        metadata {
            entrypoint("main") {
                value = "dev.worldgen.tectonic.TectonicFabric"
            }
            entrypoint("modmenu") {
                value = "dev.worldgen.tectonic.compat.TectonicModMenuCompat"
            }
        }
    }*/

    fabric("fabric:26.1") {
        dependsOn(sharedNew)

        loaderVersion = "0.19.2"
        minecraftVersion = "26.1"

        dependencies {
            fabricApi("0.144.3")
            include("maven.modrinth:apollib:$apollibVersion-fabric-26.1")
            modImplementation("maven.modrinth:apollib:$apollibVersion-fabric-26.1")
            modImplementation("maven.modrinth:lithostitched:1.6.4-fabric-26.1")

            modImplementation("com.terraformersmc:modmenu:18.0.0-alpha.8")
        }

        includedClient()
        runs {
            client()
            server()
        }

        metadata {
            entrypoint("main") {
                value = "dev.worldgen.tectonic.TectonicFabric"
            }
            entrypoint("modmenu") {
                value = "dev.worldgen.tectonic.compat.TectonicModMenuCompat"
            }
        }
    }

    fabric("fabric:26.2") {
        dependsOn(sharedBleedingEdge)

        loaderVersion = "0.19.2"
        minecraftVersion = "26.2"

        dependencies {
            fabricApi("0.152.1")
            include("maven.modrinth:apollib:$apollibVersion-fabric-26.2")
            modImplementation("maven.modrinth:apollib:$apollibVersion-fabric-26.2")
            modImplementation("maven.modrinth:lithostitched:1.7.10-fabric-26.2")

            modImplementation("com.terraformersmc:modmenu:20.0.0-beta.2")
        }

        includedClient()
        runs {
            client()
            server()
        }

        metadata {
            entrypoint("main") {
                value = "dev.worldgen.tectonic.TectonicFabric"
            }
            entrypoint("modmenu") {
                value = "dev.worldgen.tectonic.compat.TectonicModMenuCompat"
            }
        }
    }

    fabric("fabric:26.4.1") {
        dependsOn(shared2641)

        loaderVersion = "0.20.1"
        minecraftVersion = "26.4.1"

        dependencies {
            fabricApi("0.170.1")
            val apollib264 = "maven.modrinth:apollib:$apollib264Version-fabric-26.4"
            include(apollib264)
            modImplementation(apollib264)
            modImplementation("maven.modrinth:lithostitched:$lithostitched264Version-fabric-26.4")

            modImplementation("com.terraformersmc:modmenu:22.0.0-rc.3")
        }

        includedClient()
        runs {
            client()
            server()
        }

        metadata {
            dependencies {
                dependency {
                    modId = "minecraft"
                    version {
                        start = "26.4.1"
                        end = "26.4.1"
                        endExclusive = false
                    }
                }
                require("fabric-api", "0.170.1")
                require("lithostitched", lithostitched264Version)
            }
            entrypoint("main") {
                value = "dev.worldgen.tectonic.TectonicFabric"
            }
            entrypoint("modmenu") {
                value = "dev.worldgen.tectonic.compat.TectonicModMenuCompat"
            }
        }
    }

    /*neoforge("neoforge:21.1") {
        dependsOn(sharedOld)

        loaderVersion = "21.1.222"
        minecraftVersion = "1.21.1"

        mappings {
            official()
            custom(minecraftVersion.map {
                project.dependencies.create(files("mappings/21.1.tiny"))
            })
        }

        dependencies {
            legacyClasspath("maven.modrinth:apollib:$apollibVersion-neoforge-21.1")
            include("maven.modrinth:apollib:$apollibVersion-neoforge-21.1")
            modImplementation("maven.modrinth:apollib:$apollibVersion-neoforge-21.1")
            modImplementation("maven.modrinth:lithostitched:1.6.5-neoforge-21.1")
        }

        runs {
            client()
            server()
        }
    }*/

    neoforge("neoforge:26.1") {
        dependsOn(sharedNew)

        loaderVersion = "26.1.0.7-beta"
        minecraftVersion = "26.1"

        dependencies {
            legacyClasspath("maven.modrinth:apollib:$apollibVersion-neoforge-26.1")
            include("maven.modrinth:apollib:$apollibVersion-neoforge-26.1")
            modImplementation("maven.modrinth:apollib:$apollibVersion-neoforge-26.1")
            modImplementation("maven.modrinth:lithostitched:$lithostitchedVersion-neoforge-26.1")
        }

        runs {
            client()
            server()
        }
    }

    neoforge("neoforge:26.2") {
        dependsOn(sharedBleedingEdge)

        loaderVersion = "26.2.0.0-beta"
        minecraftVersion = "26.2"

        dependencies {
            legacyClasspath("maven.modrinth:apollib:$apollibVersion-neoforge-26.2")
            include("maven.modrinth:apollib:$apollibVersion-neoforge-26.2")
            modImplementation("maven.modrinth:apollib:$apollibVersion-neoforge-26.2")
            modImplementation("maven.modrinth:lithostitched:1.7.10-neoforge-26.2")
        }

        runs {
            client()
            server()
        }
    }

    neoforge("neoforge:26.4.1") {
        dependsOn(shared2641)

        loaderVersion = "26.4.1.7-beta"
        minecraftVersion = "26.4.1"

        dependencies {
            val apollib264 = "maven.modrinth:apollib:$apollib264Version-neoforge-26.4"
            legacyClasspath(apollib264)
            include(apollib264)
            modImplementation(apollib264)
            modImplementation("maven.modrinth:lithostitched:$lithostitched264Version-neoforge-26.4")
        }

        metadata {
            dependencies {
                require("lithostitched", lithostitched264Version)
                require("neoforge", "26.4.1.7-beta")
                dependency {
                    modId = "minecraft"
                    version {
                        start = "26.4.1"
                        end = "26.4.1"
                        endExclusive = false
                    }
                }
            }
        }

        runs {
            client()
            server()
        }
    }
}

// Cloche 0.18 expects Mojang and NeoForm mappings, neither of which exists for this target.
tasks.withType<net.msrandom.minecraftcodev.remapper.task.LoadMappings>().matching {
    it.name in setOf("loadFabric2641Mappings", "loadNeoforge2641Mappings")
}.configureEach {
    mappings.setFrom(file("mappings/26.4.1.tiny"))
}
