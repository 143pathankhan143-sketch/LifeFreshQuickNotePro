package com.example.data.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class CredentialBackupPolicyTest {
    @Test
    fun `full backup cloud backup and device transfer exclude all credential and account prefs`() {
        val exclusions = setOf(
            "lifefresh_ai_credentials.xml",
            "daily_ai_usage_prefs.xml",
            "lifefresh_active_account_prefs.xml",
            "lifefresh_sync_preferences.xml",
            "lifefresh_prefs.xml",
            "lifefresh_guest_transition_prefs.xml",
            "lifefresh_account_deletion_prefs.xml"
        )
        val manifest = read("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""))
        assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
        val full = readXml("app/src/main/res/xml/backup_rules.xml")
        val extraction = readXml("app/src/main/res/xml/data_extraction_rules.xml")
        val sections = listOf(
            full.getElementsByTagName("full-backup-content").item(0),
            extraction.getElementsByTagName("cloud-backup").item(0),
            extraction.getElementsByTagName("device-transfer").item(0)
        )
        sections.forEach { section ->
            val nodes = section.childNodes
            val paths = (0 until nodes.length).mapNotNull { index ->
                val node = nodes.item(index)
                if (node.nodeName == "exclude") node.attributes else null
            }.map { it.getNamedItem("domain").nodeValue to it.getNamedItem("path").nodeValue }.toSet()
            exclusions.forEach { assertTrue("missing $it", ("sharedpref" to it) in paths) }
            assertTrue(("database" to ".") in paths)
            assertTrue(("file" to "custom_alarm.audio") in paths)
            assertFalse(("sharedpref" to "lifefresh_language_prefs.xml") in paths)
        }
    }

    @Test
    fun `credential UI handles storage issues and requires explicit legacy ownership`() {
        val dedicated = read("app/src/main/java/com/example/ui/screens/settings/SettingsApiKeysScreen.kt")
        val profile = read("app/src/main/java/com/example/ui/screens/settings/SettingsComponents.kt")
        val shared = read("app/src/main/java/com/example/ui/screens/settings/CredentialSettingsUi.kt")
        listOf(dedicated, profile).forEach { source ->
            assertTrue(source.contains("remember(accountUid)"))
            assertTrue(source.contains("credentialIssueMessage"))
            assertTrue(source.contains("result.success"))
            assertTrue(source.contains("LegacyCredentialNotice"))
            assertTrue(source.contains("claimLegacyCredentials"))
            assertTrue(source.contains("discardLegacyCredentials"))
        }
        assertTrue(shared.contains("AlertDialog"))
        assertTrue(shared.contains("settings_key_legacy_confirm"))
        for (locale in listOf("values", "values-hi", "values-ta", "values-ur")) {
            val strings = read("app/src/main/res/$locale/strings.xml")
            listOf("settings_key_reenter", "settings_key_storage_unavailable", "settings_key_no_account", "settings_key_legacy_confirm").forEach {
                assertTrue("$locale missing $it", strings.contains("name=\"$it\""))
            }
        }
    }

    private fun read(path: String): String = File(path).takeIf { it.exists() }?.readText()
        ?: File("../$path").readText()

    private fun readXml(path: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(read(path).byteInputStream())
}
