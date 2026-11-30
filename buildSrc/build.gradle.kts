plugins { `java-library` }
repositories {
  google {
    content {
      includeGroupByRegex("androidx.*")
      includeGroupByRegex("com\\.android.*")
      includeGroupByRegex("com\\.google.*")
    }
  }
  mavenCentral()
}
dependencies {
  implementation("org.ow2.asm:asm:9.9")
  testImplementation("junit:junit:4.13.2")
}
val pinnedMediaPipe = configurations.create("pinnedMediaPipe")
 dependencies { pinnedMediaPipe("com.google.mediapipe:tasks-core:1.2.2@aar") }
tasks.test {
  inputs.files(pinnedMediaPipe)
  doFirst { systemProperty("mediapipe.aar", pinnedMediaPipe.singleFile.absolutePath) }
}
