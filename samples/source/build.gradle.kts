plugins { id("com.android.application") version "8.13.2" }

android {
    namespace = "dev.purevideo.sample"
    compileSdk = 35
    defaultConfig {
        minSdk = 35
        targetSdk = 35
    }
    androidResources.noCompress += "mp4"
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("sample"))
}

val clip = layout.buildDirectory.file("sample/chart.mp4")
val generateClip by tasks.registering(Exec::class) {
    outputs.file(clip)
    doFirst { clip.get().asFile.parentFile.mkdirs() }
    commandLine("ffmpeg", "-loglevel", "error", "-y", "-f", "lavfi", "-i",
        "testsrc2=duration=10:size=640x360:rate=24", "-c:v", "libx264", "-movflags", "+faststart",
        clip.get().asFile)
}
tasks.named("preBuild") { dependsOn(generateClip) }
