plugins {
    `java-library`
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    implementation(libs.coroutines.core)

    testImplementation(libs.junit)
}

tasks.test {
    systemProperty("ftuber.root", rootDir.absolutePath)
}
