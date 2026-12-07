import java.io.DataOutputStream
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.GZIPInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Signier-Daten für Release stehen in keystore.properties (nicht im Repo, Vorlage: keystore.properties.example).
val signingProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

android {
    namespace = "app.lumen.keyboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.lumen.keyboard"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        if (!signingProps.getProperty("storeFile").isNullOrBlank()) {
            create("release") {
                storeFile = file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug").also {
                logger.warn("keystore.properties fehlt – Release wird mit dem lokalen Debug-Key signiert.")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

// ---------- Bauschritt: Wortlisten -> Wortbaum (tools/lexicon/data/README.md) ----------

/** Eine Datenquelle. Anderer Datensatz = anderer Leser hier, die App bleibt unverändert. */
fun interface WordSource {
    fun words(): Sequence<Pair<String, Int>>
}

/** Von AOSP als heikel markiert, aber gewöhnliche Wörter: Sie bleiben vorschlagbar. */
val ordinary = setOf(
    "kommen", "gekommen", "extrem", "weißer", "dreier", "böse", "eindringen", "ausgezogen", "reif", "schritt", "verdammt",
    "jüdisch", "homosexuelle", "bisexuell", "schwuler", "sinnlich", "schmutzig", "after", "geschlechtlich", "lecken",
    "rasiert", "dreckig", "blasen", "geblasen", "angekettet", "besoffen", "stöhnen", "proxy", "sandwich", "latte",
    "lutschen", "mist", "puff", "genagelt", "entblößt",
)

/**
 * AOSP-Format " word=…,f=…"; die Prüfsumme muss zur dokumentierten passen. Als anstößig oder „kein Wort“
 * Markiertes bekommt Häufigkeit 0: Getipptes bleibt stehen, vorgeschlagen wird es nie.
 */
fun combinedSource(file: File, sha256: String) = WordSource {
    val actual = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
    check(actual == sha256) { "Prüfsumme von ${file.name} passt nicht: $actual" }
    val line = Regex("^ word=([^,]+),f=([0-9]+)")
    GZIPInputStream(file.inputStream()).bufferedReader().readLines().asSequence()
        .mapNotNull { text -> line.find(text)?.let { it.groupValues[1] to (text to it.groupValues[2].toInt()) } }
        .map { (word, entry) ->
            val (text, frequency) = entry
            val hidden = "not_a_word=true" in text || ("possibly_offensive=true" in text && word.lowercase() !in ordinary)
            word to if (hidden) 0 else frequency
        }
}

/** Eigene Liste "Wort Häufigkeit". */
fun listSource(file: File) = WordSource {
    file.readLines().asSequence().filter { it.isNotBlank() && !it.startsWith("#") }
        .map { it.trim().split(" ").let { (word, f) -> word to f.toInt() } }
}

/** Format wie in core/Lexicon.kt: sortiert nach Kleinschreibung, dann Wort. */
fun writeLexicon(target: File, sources: List<WordSource>) {
    val words = HashMap<String, Int>()
    sources.forEach { source -> source.words().forEach { (word, f) -> if (word.length <= 48) words.merge(word, f.coerceIn(0, 255), ::maxOf) } }
    fun fold(word: String) = String(CharArray(word.length) { word[it].lowercaseChar() })
    val sorted = words.keys.map { fold(it) to it }.sortedWith(compareBy<Pair<String, String>> { it.first }.thenBy { it.second }).map { it.second }
    target.parentFile.mkdirs()
    DataOutputStream(target.outputStream().buffered()).use { out ->
        out.writeInt(0x4C4C5831) // "LLX1"
        out.writeInt(sorted.size)
        out.writeInt(sorted.sumOf { it.length })
        var offset = 0
        out.writeInt(0)
        sorted.forEach { offset += it.length; out.writeInt(offset) }
        sorted.forEach { out.writeByte(words.getValue(it)) }
        sorted.forEach { out.writeChars(it) }
    }
}

abstract class BuildLexicon : DefaultTask() {
    @get:InputDirectory
    abstract val data: DirectoryProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @get:Internal
    lateinit var build: (File, File) -> Unit

    @TaskAction
    fun run() = build(data.get().asFile, output.get().asFile)
}

val buildLexicon = tasks.register<BuildLexicon>("buildLexicon") {
    data.set(rootProject.layout.projectDirectory.dir("tools/lexicon/data"))
    output.set(layout.buildDirectory.dir("generated/lexicon"))
    build = { from, to ->
        writeLexicon(
            to.resolve("lexicon/de.bin"),
            listOf(
                combinedSource(from.resolve("de_wordlist.combined.gz"), "07ae553cd55f9901412065bad7617379908ed5f2a701d226ffde85a9b8ffd5c0"),
                listSource(from.resolve("lumen_de.txt")),
            ),
        )
        writeLexicon(
            to.resolve("lexicon/en.bin"),
            listOf(combinedSource(from.resolve("en_US_wordlist.combined.gz"), "0f78dd455b532be169a23f233227b811fabced4b5bd7fc9c40cc05839793bcbd")),
        )
    }
}

androidComponents {
    onVariants { variant -> variant.sources.assets?.addGeneratedSourceDirectory(buildLexicon, BuildLexicon::output) }
}

// Tests laufen gegen die echten Wortlisten.
tasks.withType<Test>().configureEach {
    dependsOn(buildLexicon)
    val words = buildLexicon.flatMap { it.output }
    doFirst { systemProperty("lexicon.dir", words.get().dir("lexicon").asFile.path) }
}

dependencies {
    // Versionen wie im Lumen Launcher.
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended") // nur Vektor-Icons (Rounded), R8 entfernt Ungenutztes

    testImplementation("junit:junit:4.13.2")
}
