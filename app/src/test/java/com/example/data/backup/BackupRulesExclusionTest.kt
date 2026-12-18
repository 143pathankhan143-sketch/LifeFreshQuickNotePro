package com.example.data.backup

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Regression test for the private-Downloads exclusion:
 * JSON backups and PDF reports saved to the app-private Downloads directory
 * (files/downloads) must not ride Android Auto Backup or device transfer.
 * Manual export/import/share paths are intentionally not touched.
 */
class BackupRulesExclusionTest {

    @Test
    fun `legacy Auto Backup rules exclude the private downloads directory`() {
        val xml = readSource("app/src/main/res/xml/backup_rules.xml")
        assertTrue("backup_rules.xml must exclude files/downloads (cloud backup)",
            Regex("<exclude\\s+domain=\"file\"\\s+path=\"downloads/?\"").containsMatchIn(xml))
        // Existing protections must remain intact.
        assertTrue(xml.contains("domain=\"database\" path=\".\""))
        assertTrue(xml.contains("lifefresh_ai_credentials.xml"))
        assertTrue(xml.contains("lifefresh_prefs.xml"))
    }

    @Test
    fun `data extraction rules exclude private downloads from cloud backup and device transfer`() {
        val xml = readSource("app/src/main/res/xml/data_extraction_rules.xml")
        val cloud = section(xml, "cloud-backup")
        val transfer = section(xml, "device-transfer")
        assertTrue("cloud-backup must exclude files/downloads",
            Regex("<exclude\\s+domain=\"file\"\\s+path=\"downloads/?\"").containsMatchIn(cloud))
        assertTrue("device-transfer must exclude files/downloads",
            Regex("<exclude\\s+domain=\"file\"\\s+path=\"downloads/?\"").containsMatchIn(transfer))
        // Existing protections must remain intact in BOTH sections.
        listOf(cloud, transfer).forEach { block ->
            assertTrue(block.contains("domain=\"database\" path=\".\""))
            assertTrue(block.contains("lifefresh_ai_credentials.xml"))
            assertTrue(block.contains("lifefresh_prefs.xml"))
        }
    }

    @Test
    fun `backup rules are well formed XML and match the code's private downloads constant`() {
        listOf("backup_rules.xml", "data_extraction_rules.xml").forEach { name ->
            val file = locate("app/src/main/res/xml/$name")
            try {
                val factory = DocumentBuilderFactory.newInstance().apply {
                    isFeatureSecureProcessing = true
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                    isExpandEntityReferences = false
                }
                factory.newDocumentBuilder().parse(file) // throws on malformed XML
            } catch (e: Exception) {
                throw AssertionError("malformed XML in $name: ${e.message}", e)
            }
        }
        // The exclusion path must match the directory the app actually writes sensitive exports to.
        val source = readSource("app/src/main/java/com/example/data/backup/SecureExportFiles.kt")
        assertTrue(source.contains("DOWNLOAD_DIR = \"downloads\""))
    }

    private fun section(xml: String, tag: String): String {
        val start = xml.indexOf("<$tag>")
        val end = xml.indexOf("</$tag>")
        check(start >= 0 && end > start) { "missing <$tag> section" }
        return xml.substring(start, end)
    }

    private fun readSource(relative: String): String = locate(relative).readText()

    private fun locate(relative: String): File {
        System.getProperty("lifefresh.repo.dir")?.let { root ->
            val direct = File(root, relative)
            if (direct.isFile) return direct
        }
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            val candidate = File(dir, relative)
            if (candidate.isFile) return candidate
            dir = dir.parentFile
        }
        error("missing $relative")
    }
}
