plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    systemProperty("ftuber.root", rootDir.absolutePath)
}
