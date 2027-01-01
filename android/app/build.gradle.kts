import java.util.Properties
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.serialization)
}

val bloodVersion = "0.0.30"
val remoteNdk = "30.0.16248370"

val releaseSigningProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
    fun fromEnv(key: String, env: String) {
        val value = System.getenv(env)
        if (!value.isNullOrBlank()) {
            setProperty(key, value)
        }
    }
    fromEnv("storeFile", "OMARCHY_REMOTE_STORE_FILE")
    fromEnv("storePassword", "OMARCHY_REMOTE_STORE_PASSWORD")
    fromEnv("keyAlias", "OMARCHY_REMOTE_KEY_ALIAS")
    fromEnv("keyPassword", "OMARCHY_REMOTE_KEY_PASSWORD")
    if (getProperty("keyAlias").isNullOrBlank()) {
        setProperty("keyAlias", "omarchy-remote")
    }
    if (getProperty("keyPassword").isNullOrBlank() && !getProperty("storePassword").isNullOrBlank()) {
        setProperty("keyPassword", getProperty("storePassword"))
    }
}

val releaseStoreFile: File? = releaseSigningProps.getProperty("storeFile")?.let { path ->
    val file = File(path)
    if (file.isAbsolute) file else rootProject.file(path)
}

val canSignRelease: Boolean =
    releaseStoreFile?.isFile == true &&
        !releaseSigningProps.getProperty("storePassword").isNullOrBlank() &&
        !releaseSigningProps.getProperty("keyPassword").isNullOrBlank()

/** Builds the Blood phone package into an arm64 shared library for the APK. */
abstract class BloodLibrary @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal
    abstract val packageDir: DirectoryProperty

    @get:Input
    abstract val entry: Property<String>

    @get:Input
    abstract val libraryName: Property<String>

    @get:Input
    abstract val version: Property<String>

    @get:Internal
    abstract val compiler: Property<String>

    @get:Input
    abstract val ndkVersion: Property<String>

    @get:Internal
    abstract val ndk: Property<String>

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun build() {
        check(File(compiler.get()).canExecute()) {
            "Blood ${version.get()} is not at ${compiler.get()}. Unpack its release there, or set BLOOD_BIN."
        }
        check(File(ndk.get()).isDirectory) {
            "Android NDK ${ndkVersion.get()} is not at ${ndk.get()}. Install it with: sdkmanager \"ndk;${ndkVersion.get()}\""
        }
        val library = output.file("arm64-v8a/${libraryName.get()}").get().asFile
        library.parentFile.mkdirs()
        blood("build", entry.get(), "--emit", "cdylib", "--target", "android-arm64", "-o", library.path)
    }

    private fun blood(vararg args: String) {
        exec.exec {
            workingDir(packageDir)
            environment("BLOOD_TOOLCHAIN", "local")
            environment("ANDROID_NDK_HOME", ndk.get())
            environment.remove("BLOOD_CC")
            commandLine(compiler.get(), *args)
        }
    }
}

android {
    namespace = "dev.mattstyles333.omarchyremote"
    compileSdk = 37
    ndkVersion = remoteNdk

    defaultConfig {
        applicationId = "dev.mattstyles333.omarchyremote"
        minSdk = 31
        targetSdk = 35
        versionCode = 9
        versionName = "0.4.1"
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        if (canSignRelease) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseSigningProps.getProperty("storePassword")
                keyAlias = releaseSigningProps.getProperty("keyAlias")
                keyPassword = releaseSigningProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            if (canSignRelease) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        buildConfig = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        lintConfig = file("lint.xml")
    }
}

androidComponents {
    val sdk = sdkComponents.sdkDirectory
    val bloodRoot = rootProject.layout.projectDirectory.dir("../blood")
    val phoneDir = bloodRoot.dir("phone")
    val hasBloodPhone = phoneDir.file("package.blood").asFile.isFile

    val bloodRemote = tasks.register<BloodLibrary>("bloodRemote") {
        packageDir.set(phoneDir)
        sources.from(phoneDir.asFileTree.matching { exclude("**/*.md", "build/**", "tools/**") })
        sources.from(bloodRoot.file("workspace.blood"))
        for (beside in listOf("proto", "kit")) {
            sources.from(bloodRoot.dir(beside).asFileTree.matching { include("**/*.blood") })
        }
        entry.set("remote_ui.load")
        libraryName.set("libremote.so")
        version.set(bloodVersion)
        compiler.set(
            providers.environmentVariable("BLOOD_BIN")
                .orElse(providers.systemProperty("user.home").map { "$it/.blood/toolchains/v$bloodVersion/blood" }),
        )
        ndkVersion.set(remoteNdk)
        ndk.set(sdk.map { it.dir("ndk/$remoteNdk").asFile.path })
    }

    if (hasBloodPhone) {
        onVariants {
            it.sources.jniLibs?.addGeneratedSourceDirectory(bloodRemote, BloodLibrary::output)
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.zxing.core)
    implementation(libs.play.services.code.scanner)
}

val releaseSignTasks = setOf(
    "${project.path}:assembleRelease",
    "${project.path}:packageRelease",
    "${project.path}:bundleRelease",
)
gradle.taskGraph.whenReady {
    if (releaseSignTasks.any { hasTask(it) }) {
        check(canSignRelease) {
            "Release builds must be signed. Provide android/keystore.properties or set OMARCHY_REMOTE_STORE_FILE, OMARCHY_REMOTE_STORE_PASSWORD, and OMARCHY_REMOTE_KEY_PASSWORD."
        }
    }
}
