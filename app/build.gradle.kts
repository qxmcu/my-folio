import java.io.ByteArrayOutputStream
import java.time.OffsetDateTime
import javax.inject.Inject
import org.gradle.process.ExecOperations

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("androidx.baselineprofile")
}

val releaseSigningVariables = listOf(
    "FOLIO_RELEASE_STORE_FILE",
    "FOLIO_RELEASE_STORE_PASSWORD",
    "FOLIO_RELEASE_KEY_ALIAS",
    "FOLIO_RELEASE_KEY_PASSWORD",
)
val releaseSigningValues = releaseSigningVariables.associateWith { name ->
    System.getenv(name)?.takeIf { it.isNotBlank() }
}
val suppliedReleaseSigningVariables = releaseSigningValues.filterValues { it != null }.keys
check(suppliedReleaseSigningVariables.isEmpty() || suppliedReleaseSigningVariables.size == releaseSigningVariables.size) {
    val missing = releaseSigningVariables.filterNot(suppliedReleaseSigningVariables::contains)
    "Release signing is only configured when all four FOLIO_RELEASE_* variables are set. Missing: ${missing.joinToString()}"
}

val releaseStoreFile = releaseSigningValues["FOLIO_RELEASE_STORE_FILE"]?.let { configuredPath ->
    rootProject.file(configuredPath).canonicalFile.also { storeFile ->
        val repositoryRoot = rootProject.projectDir.canonicalFile.toPath()
        check(!storeFile.toPath().startsWith(repositoryRoot)) {
            "FOLIO_RELEASE_STORE_FILE must point outside the repository."
        }
        check(storeFile.isFile && storeFile.canRead()) {
            "FOLIO_RELEASE_STORE_FILE does not point to a readable file."
        }
    }
}

val folioVersion = "0.7.0-beta.6"

// Bundle the changelog so Folio can show What's New after an update.
val bundleChangelog = tasks.register<Copy>("bundleChangelog") {
    from(rootProject.file("CHANGELOG.md"))
    into(layout.buildDirectory.dir("generated/changelog"))
}
tasks.named("preBuild") { dependsOn(bundleChangelog) }

// Bundle Folio's own source (docs/sdk/source) so the built-in themes and tweaks are real packages, read from the same
// files the SDK documents and the tests check. One copy, not two.
// Sync, not Copy: a file removed from the source (or newly excluded) has to leave the APK as well.
val bundleFolioSource = tasks.register<Sync>("bundleFolioSource") {
    from(rootProject.file("docs/sdk/source")) {
        // The drawings and the script that rasterises them are build sources, not something the phone reads.
        exclude("README.md", "**/*.svg", "**/generate.py")
    }
    into(layout.buildDirectory.dir("generated/market/market/source"))
}
// Write the list of files beside them: an APK's assets can't be listed reliably (and Robolectric can't at all), so the
// source says what it contains instead of Folio guessing from folder names.
val indexFolioSource = tasks.register("indexFolioSource") {
    dependsOn(bundleFolioSource)
    val sourceDir = layout.buildDirectory.dir("generated/market/market/source")
    // Without this the task is "up to date" after a file is added to the source, and files.json quietly stops
    // listing everything that's actually there.
    inputs.dir(rootProject.file("docs/sdk/source")).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(sourceDir)
    doLast {
        val root = sourceDir.get().asFile
        val paths = root.walkTopDown().filter { it.isFile && it.name != "files.json" }
            .map { it.relativeTo(root).invariantSeparatorsPath }.sorted().toList()
        File(root, "files.json").writeText(paths.joinToString(",", "[", "]") { "\"" + it + "\"" })
    }
}
tasks.named("preBuild") { dependsOn(indexFolioSource) }

/**
 * Folio Dev's "welcome back" page (docs/release-0.6.9-plan.md, G4). Writes dev-build.json for the debug and fast builds only:
 * the branch, commit, time, the last commits and, if the branch has one, the steps in docs/dev-notes.md. A release build
 * never gets the file, so the page has nothing to show there. Always runs, so the commit and time are never stale.
 */
@UntrackedTask(because = "It records the commit and time of this build, so it has to run every time")
abstract class DevBuildInfoTask @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:Internal abstract val repoDir: DirectoryProperty
    @get:Internal abstract val notesFile: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    private fun git(vararg args: String): String = runCatching {
        val out = ByteArrayOutputStream()
        exec.exec { commandLine(listOf("git") + args); workingDir = repoDir.get().asFile; standardOutput = out; errorOutput = ByteArrayOutputStream(); isIgnoreExitValue = true }
        out.toString(Charsets.UTF_8).trim()
    }.getOrDefault("")

    private fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ").replace("\t", " ") + "\""

    @TaskAction fun write() {
        val commits = git("log", "-15", "--abbrev=8", "--format=%h%x09%s").lines().filter { it.contains('\t') }.map { it.substringBefore('\t') to it.substringAfter('\t') }
        val notes = notesFile.get().asFile.takeIf { it.isFile }?.readLines().orEmpty().map { it.trim() }.filter { it.startsWith("- ") }.map { it.removePrefix("- ").trim() }
        val json = buildString {
            append("{")
            append("\"branch\":").append(q(git("rev-parse", "--abbrev-ref", "HEAD").ifEmpty { "unknown" })).append(",")
            append("\"sha\":").append(q(git("rev-parse", "--short=8", "HEAD").ifEmpty { "unknown" })).append(",")
            append("\"build\":").append(git("rev-list", "--count", "HEAD").toIntOrNull() ?: 0).append(",")
            append("\"dirty\":").append(git("status", "--porcelain", "--untracked-files=no").isNotEmpty()).append(",")
            append("\"builtAt\":").append(q(OffsetDateTime.now().toString())).append(",")
            append("\"commits\":[").append(commits.joinToString(",") { "{\"sha\":${q(it.first)},\"subject\":${q(it.second)}}" }).append("],")
            append("\"notes\":[").append(notes.joinToString(",") { q(it) }).append("]")
            append("}")
        }
        outputDir.get().asFile.also { it.mkdirs() }.resolve("dev-build.json").writeText(json)
    }
}
val generateDevBuildInfo = tasks.register<DevBuildInfoTask>("generateDevBuildInfo") {
    repoDir.set(rootProject.layout.projectDirectory)
    notesFile.set(rootProject.layout.projectDirectory.file("docs/dev-notes.md"))
    outputDir.set(layout.buildDirectory.dir("generated/devbuild"))
}
/**
 * The profile is recorded from the "fast" build ("Folio Dev", debug-signed) because the release APK can't be
 * installed over the signed Folio on a test phone, and merged into main so the release build ships it.
 */
baselineProfile {
    mergeIntoMain = true
}

/**
 * The two build types the baseline profile plugin adds get their own application id so they install beside the
 * real Folio instead of trying to replace it: the phone used for recording runs a release-signed Folio, which a
 * locally signed build of the same id can't update. A profile is a list of classes and methods, so recording it
 * under another id changes nothing about what ends up in the release APK.
 */
androidComponents {
    onVariants { variant ->
        // Only the two Folio Dev build types get dev-build.json; a release build never sees the folder. Registered through the
        // variant API so everything that reads assets (merge, lint) depends on the task that writes it.
        if (variant.buildType == "debug" || variant.buildType == "fast") {
            variant.sources.assets?.addGeneratedSourceDirectory(generateDevBuildInfo, DevBuildInfoTask::outputDir)
        }
        if (variant.buildType == "nonMinifiedRelease" || variant.buildType == "benchmarkRelease") {
            variant.applicationId.set("com.mccal.folio.profile")
        }
    }
}

android {
    namespace = "com.mccal.folio"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.mccal.folio"
        minSdk = 31
        targetSdk = 36
        // Semantic version; see CHANGELOG.md and docs/adr/0007-release-trains.md.
        //   versionCode = (MAJOR * 10000 + MINOR * 100 + PATCH) * 10 + HOTFIX
        // The last digit is why a fix on top of a release can exist at all: 0.6.7 is 6070 and 0.6.7.1 is 6071, so a
        // fix never has to take the number the next feature release wanted, which is what went wrong on 23 Sep 2026.
        // A pre-release (0.7.0-beta.1) shares its release's code, and the release installs over it because
        // SoftwareUpdate.isNewer orders by the version name. Codes only ever rise, so the older formula's 607 is
        // still below this one's 6070.
        versionName = folioVersion
        manifestPlaceholders["modAppName"] = "Folio" // mod: the app's full name; Tellerium Launcher in release
        versionCode = folioVersion.substringBefore('-').split('.').map(String::toInt).let { parts ->
            require(parts.size in 3..4) { "folioVersion needs MAJOR.MINOR.PATCH, and may add .HOTFIX: was $folioVersion" }
            val hotfix = parts.getOrElse(3) { 0 }
            // 9 is reserved for a rollback build (REL-34), so a hotfix runs 1 to 8.
            require(hotfix in 1..8 || parts.size == 3) { "the hotfix digit runs 1 to 8: was $folioVersion" }
            (parts[0] * 10000 + parts[1] * 100 + parts[2]) * 10 + hotfix
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseSigningValues.getValue("FOLIO_RELEASE_STORE_PASSWORD")
                keyAlias = releaseSigningValues.getValue("FOLIO_RELEASE_KEY_ALIAS")
                keyPassword = releaseSigningValues.getValue("FOLIO_RELEASE_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseStoreFile != null) signingConfig = signingConfigs.getByName("release")
            manifestPlaceholders["appLabel"] = "Folio"
        }
        // Optimized like release (R8, no debuggable JIT slowdown) but signed with the local debug key, so it
        // installs over a debug build and keeps Folio's data. Use this to judge real smoothness on the phone.
        create("fast") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            // Its own app ("Folio Dev") so test builds install next to the signed release instead of over it.
            applicationIdSuffix = ".dev"
            manifestPlaceholders["appLabel"] = "Folio Dev"
        }
        // Same app id as "fast", so one build installs over the other and Folio Dev keeps its layout and settings.
        // Only the name differs, because that is the one place you can tell them apart on the phone, and it matters:
        // a debug build is far slower, so frame numbers taken on one mean nothing next to numbers from the other.
        getByName("debug") {
            applicationIdSuffix = ".dev"
            manifestPlaceholders["appLabel"] = "Folio Debug"
        }
    }
    // "fast" uses release's no-op tracing/diagnostic sources.
    sourceSets {
        getByName("fast") { kotlin.directories.add("src/release/java"); res.directories.add("src/dev/res") }
        // Folio Dev (debug and fast builds) gets an amber icon so it's easy to tell apart from the release.
        getByName("debug") { res.directories.add("src/dev/res") }
        getByName("main") {
            assets.srcDir(layout.buildDirectory.dir("generated/changelog").get().asFile)
            assets.srcDir(layout.buildDirectory.dir("generated/market").get().asFile)
        }
    }
    buildFeatures { compose = true }
    // Robolectric needs the app's resources and manifest in unit tests.
    testOptions.unitTests.isIncludeAndroidResources = true
    // The Mockup Lab parity tests find the lab's own clone through this (MockupLab in the unit tests says more).
    providers.gradleProperty("folio.labDir").orNull?.let { lab ->
        testOptions.unitTests.all { it.systemProperty("folio.labDir", lab) }
    }
    // Android 13's per-app language picker: AGP builds locales_config.xml from the values-* folders a translation adds.
    androidResources { generateLocaleConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation(project(":market"))
    baselineProfile(project(":baselineprofile"))
    implementation("androidx.window:window:1.5.1")
    // Installs the baseline profiles that Compose and AndroidX ship, so hot paths are compiled ahead of time.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // Named trace sections (PRF-13). Other AndroidX libraries already bring it; declared because Folio calls it.
    implementation("androidx.tracing:tracing:1.2.0")
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    // Images from sources the user added (Apache-2.0). Only coil3 core and the Compose binding: the bytes come from
    // Folio's own HTTPS client, so there is no second network stack in the APK and no second set of rules.
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    // Tellerium: Shizuku client (Apache-2.0), for Control Center toggles when the Shizuku app is running.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // Tellerium's own toggle engine: pairs with Wireless debugging on the phone (libadb-android, Apache-2.0 option),
    // TLS 1.3 for pairing (Conscrypt, Apache-2.0) and its key certificate (BouncyCastle, MIT).
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.conscrypt:conscrypt-android:2.10.0")
    implementation("org.bouncycastle:bcprov-jdk15to18:1.87")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.87")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814") // real org.json for StatusStyle round-trip tests
    // Renders Compose on the JVM, so a screen can be checked without a phone attached.
    testImplementation("org.robolectric:robolectric:4.18.1")
    // runTest, so the Market's network calls can be tested without a real dispatcher.
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation(platform("androidx.compose:compose-bom:2025.06.01"))
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.06.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.4.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

composeCompiler {
    // What Folio promises never changes after it's made; see the file for each type and why.
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose-stability.conf"))
}

// Compose compiler reports, off unless asked for: `./gradlew :app:compileDebugKotlin -PcomposeReports --rerun-tasks`
// writes app/build/compose-reports/, which says which composables can skip and which classes Compose treats as
// unstable (so anything reading them redraws whenever its parent does). Nothing changes in a normal build.
if (providers.gradleProperty("composeReports").isPresent) {
    composeCompiler {
        reportsDestination = layout.buildDirectory.dir("compose-reports")
        metricsDestination = layout.buildDirectory.dir("compose-reports")
    }
}

// my-folio mod (kept in one block at the end so upstream merges stay clean). The release build is "Folio Liquid": its own
// app id, so it installs beside the official Folio instead of clashing with its signature, and a mod revision on the version
// name, so the in-app updater sees each mod build as newer than the upstream version it is built on (and an upstream
// release as newer again). Bump modRevision for each mod release on the same upstream version (only reset it when the upstream version code changes).
// Never lower modRevision while folioVersion keeps the same version code (betas share one): the version code below must
// only ever rise, or a phone with the mod installed cannot update in place.
val modRevision = 17
android {
    defaultConfig { versionName = "$folioVersion.$modRevision" }
    buildTypes.getByName("release") {
        applicationIdSuffix = ".liquid"
        // Tellerium: the icon's label is short enough never to be cut off; the full name is the app's name.
        manifestPlaceholders["appLabel"] = "Tellerium"
        manifestPlaceholders["modAppName"] = "Tellerium Launcher"
    }
}
// The released APK's version code: upstream's code times 100 plus the revision, so each mod build installs over the last
// one (and over the official code it is based on) and stays below the next upstream version. Release only, so the debug
// build keeps upstream's formula that its tests check.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val base = android.defaultConfig.versionCode ?: 0
        variant.outputs.forEach { out -> out.versionCode.set(base * 100 + modRevision) }
    }
}

// Tellerium strings: every English, Korean and Chinese string and plural that says "Folio" gets a copy saying "Tellerium",
// generated into the release build's own resources (which win over main's). Upstream's strings.xml is never edited, so
// official updates still merge cleanly. Static mod resources (the Tellerium icon) live in src/mod/res.
abstract class TelleriumStringsTask : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val resDir: DirectoryProperty
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val modResDir: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @TaskAction fun write() {
        val out = outputDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        val element = Regex("""(?s)<(string|plurals)\s+name="([^"]+)"([^>]*)>(.*?)</\1>""")
        val word = Regex("""\bFolio\b""")
        resDir.get().asFile.listFiles { f -> f.isDirectory && f.name.startsWith("values") }.orEmpty().forEach { dir ->
            val source = File(dir, "strings.xml").takeIf { it.isFile } ?: return@forEach
            val text = source.readText()
            val root = Regex("""<resources[^>]*>""").find(text)?.value ?: "<resources>"
            // Strings the mod writes itself (src/mod/res) are left to it, or the two copies would clash.
            val own = File(modResDir.get().asFile, dir.name).listFiles().orEmpty().filter { it.extension == "xml" }
                .flatMap { f -> Regex("""name="([^"]+)"""").findAll(f.readText()).map { it.groupValues[1] }.toList() }.toSet()
            val changed = element.findAll(text).filter { word.containsMatchIn(it.groupValues[4]) && it.groupValues[2] !in own && !it.groupValues[2].startsWith("mod_") }
                .map { word.replace(it.value, "Tellerium") }.toList()
            if (changed.isEmpty()) return@forEach
            File(out, dir.name).apply { mkdirs() }.resolve("tellerium_strings.xml").writeText(
                "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" + root + "\n" + changed.joinToString("\n") { "    " + it } + "\n</resources>\n")
        }
    }
}
val telleriumStrings = tasks.register<TelleriumStringsTask>("telleriumStrings") {
    resDir.set(layout.projectDirectory.dir("src/main/res"))
    modResDir.set(layout.projectDirectory.dir("src/mod/res"))
    outputDir.set(layout.buildDirectory.dir("generated/tellerium/res"))
}
android { sourceSets.getByName("release") { res.directories.add("src/mod/res"); assets.directories.add("src/mod/assets") } }
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(telleriumStrings, TelleriumStringsTask::outputDir)
    }
}
// Tellerium: Conscrypt (for Quick Toggles pairing) is on the classpath; Robolectric must not try to load it in JVM tests.
android { testOptions.unitTests.all { it.systemProperty("robolectric.conscryptMode", "OFF") } }
// Tellerium: phones are ARM; the x86 copies of the native libraries (Conscrypt's are the big ones) only serve emulators.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.packaging.jniLibs.excludes.addAll(listOf("lib/x86/**", "lib/x86_64/**"))
    }
}
