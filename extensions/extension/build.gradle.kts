extension {
    name = "extensions/extension.mpe"
}

android {
    namespace = "app.voidhack.extension"
}

dependencies {
    compileOnly(libs.androidx.recyclerview)
    implementation(libs.kuromoji.ipadic)
}
