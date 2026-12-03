plugins { `kotlin-dsl` }
repositories { google(); mavenCentral(); gradlePluginPortal() }
dependencies {
    implementation(localGroovy())
    testImplementation(libs.junit)
}
gradlePlugin {
    plugins {
        create("gameBuild") {
            id = "pa.game-build"
            implementationClass = "pa.game.GameBuildPlugin"
        }
    }
}
