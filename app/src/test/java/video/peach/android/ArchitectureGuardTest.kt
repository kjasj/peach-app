package video.peach.android

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** 自动化架构防回归守卫：验证包分层 DAG、单一权威来源、文件内聚长度、ProGuard 规则与协议资产一致性。 */
class ArchitectureGuardTest {
    private fun repoRoot(): File {
        val direct = File("app/src/main/java")
        if (direct.exists()) return File(".").canonicalFile
        val parent = File("../app/src/main/java")
        if (parent.exists()) return File("..").canonicalFile
        error("Unable to locate repository root from ${File(".").absolutePath}")
    }

    private fun mainKotlinFiles(root: File): List<File> {
        val base = File(root, "app/src/main/java/video/peach/android")
        assertTrue("Missing source root ${base.absolutePath}", base.exists())
        return base.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private fun importsOf(file: File): List<String> =
        file.readLines()
            .map { it.trim() }
            .filter { it.startsWith("import video.peach.android") }
            .map { it.removePrefix("import ").substringBefore(" as ").trim() }

    @Test fun packageLayeringIsStrictlyAcyclic() {
        val root = repoRoot()
        val files = mainKotlinFiles(root)
        val forbiddenRootSymbols = setOf("AppViewModel", "PeachApplication", "MainActivity")

        for (file in files) {
            val rel = file.relativeTo(File(root, "app/src/main/java/video/peach/android")).path.replace('\\', '/')
            val imports = importsOf(file)

            when {
                rel.startsWith("data/") -> {
                    val violations = imports.filter {
                        it.startsWith("video.peach.android.ui") ||
                            it.startsWith("video.peach.android.player") ||
                            !it.startsWith("video.peach.android.data.")
                    }
                    assertTrue("data/ file $rel has forbidden upper-layer imports: $violations", violations.isEmpty())
                }
                rel.startsWith("ui/common/") -> {
                    val violations = imports.filter { imp ->
                        imp.startsWith("video.peach.android.player") ||
                            (imp.startsWith("video.peach.android.ui.") && !imp.startsWith("video.peach.android.ui.common.")) ||
                            (!imp.startsWith("video.peach.android.data") && !imp.startsWith("video.peach.android.ui.common"))
                    }
                    assertTrue("ui/common/ file $rel has forbidden imports: $violations", violations.isEmpty())
                }
                rel.startsWith("player/") -> {
                    val violations = imports.filter { imp ->
                        val simple = imp.removePrefix("video.peach.android.")
                        simple in forbiddenRootSymbols ||
                            (imp.startsWith("video.peach.android.ui.") && !imp.startsWith("video.peach.android.ui.common."))
                    }
                    assertTrue("player/ file $rel has forbidden root/feature-ui imports: $violations", violations.isEmpty())
                }
                rel.startsWith("ui/") -> {
                    val violations = imports.filter { imp ->
                        val simple = imp.removePrefix("video.peach.android.")
                        imp.startsWith("video.peach.android.player") || simple in forbiddenRootSymbols
                    }
                    assertTrue("ui/ feature file $rel has forbidden player/root imports: $violations", violations.isEmpty())
                }
            }
        }
    }

    @Test fun presentationDoesNotDependOnProtocol() {
        val root = repoRoot()
        val presentation = File(root, "app/src/main/java/video/peach/android/data/Presentation.kt").readText()
        for (symbol in listOf("ProtocolRegistry", "Endpoint", "ProtocolField")) {
            assertFalse("Presentation.kt must not reference $symbol", presentation.contains(symbol))
        }
    }

    @Test fun singleSourceOfTruthConstraintsHold() {
        val root = repoRoot()
        val files = mainKotlinFiles(root)
        val byRel = files.associateBy { it.relativeTo(File(root, "app/src/main/java/video/peach/android")).path.replace('\\', '/') }

        val urlEncoders = byRel.filterValues { it.readText().contains("URLEncoder.encode") }.keys
        assertEquals(setOf("data/JsonRecords.kt"), urlEncoders)

        val hiddenSets = byRel.filterValues { it.readText().contains("val hidden = setOf(") }.keys
        assertEquals(setOf("data/Presentation.kt"), hiddenSets)

        val allowedRouteFiles = setOf("data/ApiRoutes.kt", "data/Protocol.kt", "data/Presentation.kt", "data/AppNavigation.kt")
        val rawRouteFiles = byRel.filterValues { it.readText().contains("\"/api/") }.keys - allowedRouteFiles
        assertTrue("Unexpected raw /api/ route literals in: $rawRouteFiles", rawRouteFiles.isEmpty())

        val prefKeyOwners = byRel.filterValues { file ->
            val text = file.readText()
            listOf("\"fixedSpeed\"", "\"fastSeek\"", "\"resizeMode\"", "\"subtitleSize\"", "\"subtitleColor\"", "\"subtitleBackground\"", "\"subtitleEdge\"", "\"subtitleFont\"")
                .any { key -> text.contains(key) }
        }.keys
        assertEquals(setOf("data/Storage.kt"), prefKeyOwners)

        val gradleText = File(root, "app/build.gradle.kts").readText()
        val proguardText = File(root, "app/proguard-rules.pro").readText()
        for (forbidden in listOf("Retrofit", "retrofit2", "PeachTransport", "converter-scalars")) {
            assertFalse("build.gradle.kts must not reference $forbidden", gradleText.contains(forbidden))
            assertFalse("proguard-rules.pro must not reference $forbidden", proguardText.contains(forbidden))
            assertTrue("Main sources must not reference $forbidden", files.none { it.readText().contains(forbidden) })
        }
    }

    @Test fun productionFilesStayWithinCohesionLineBudget() {
        val root = repoRoot()
        val oversized = mainKotlinFiles(root)
            .map { it.name to it.readLines().size }
            .filter { (_, lines) -> lines > 420 }
        assertTrue("Production Kotlin files exceeding 420 lines: $oversized", oversized.isEmpty())
    }

    @Test fun proguardKeepRulesMatchExistingTypes() {
        val root = repoRoot()
        val allText = mainKotlinFiles(root).joinToString("\n") { it.readText() }
        val keepRegex = Regex("""-keep\s+(?:class|interface)\s+(video\.peach\.android\.[A-Za-z0-9_.]+)""")
        val rules = keepRegex.findAll(File(root, "app/proguard-rules.pro").readText()).map { it.groupValues[1] }.toList()
        assertTrue("Expected at least one ProGuard keep rule", rules.isNotEmpty())
        for (fqn in rules) {
            val simple = fqn.substringAfterLast('.')
            assertTrue("ProGuard keep rule target $fqn not found in sources", allText.contains("class $simple") || allText.contains("interface $simple"))
        }
    }

    @Test fun protocolAssetMatchesInventory() {
        val root = repoRoot()
        val asset = JSONObject(File(root, "app/src/main/assets/protocol.json").readText())
        val inventory = JSONObject(File(root, "docs/protocol-inventory.json").readText())
        assertEquals(inventory.getString("source_commit"), asset.getString("source_commit"))
        assertEquals(inventory.getJSONArray("routes").length(), asset.getJSONArray("routes").length())
    }
}
