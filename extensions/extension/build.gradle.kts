extension {
    name = "extensions/extension.mpe"
}

val kuromojiNotices = configurations.create("kuromojiNotices") {
    isCanBeConsumed = false
    isTransitive = false
}

val testResourcesDir = layout.buildDirectory.dir("generated/test-resources")
val prepareTestResources = tasks.register<Sync>("prepareTestResources") {
    from(rootProject.files("LICENSE", "NOTICE", "THIRD_PARTY_LICENSES.md")) {
        into("licenses")
    }
    from(kuromojiNotices.elements.map { zipTree(it.single().asFile) }) {
        include("META-INF/CONTRIBUTORS.md", "META-INF/LICENSE.md", "META-INF/NOTICE.md")
        into("applemusic/lyrics/kuromoji")
    }
    into(testResourcesDir)
}

android {
    namespace = "app.voidhack.extension"
    buildFeatures { aidl = true }
    sourceSets.getByName("test").resources.directories.add(rootProject.file("patches/src/main/resources").absolutePath)
    sourceSets.getByName("test").resources.directories.add(testResourcesDir.get().asFile.absolutePath)
}

tasks.matching { it.name.startsWith("process") && it.name.endsWith("UnitTestJavaRes") }.configureEach {
    dependsOn(prepareTestResources)
}

dependencies {
    compileOnly(libs.androidx.recyclerview)
    compileOnly(libs.androidx.constraintlayout)
    implementation(libs.kuromoji.ipadic)
    add(kuromojiNotices.name, libs.kuromoji.ipadic)
    testImplementation(libs.junit)
    testImplementation(libs.json)
}
