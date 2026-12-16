package com.example.data.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory

/** Runs against AndroidKeyStore on a real device or emulator; Robolectric is not a substitute. */
@RunWith(AndroidJUnit4::class)
class AndroidKeystoreCredentialStoreTest {
    private val alias = "lifefresh_byok_instrumentation_v1"
    private lateinit var context: Context
    private lateinit var securePrefs: SharedPreferences
    private lateinit var legacyPrefs: SharedPreferences
    private lateinit var store: ByokCredentialStore
    private var owner = "synthetic-owner-a"

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        securePrefs = context.getSharedPreferences("lifefresh_byok_instrumentation_secure", Context.MODE_PRIVATE)
        legacyPrefs = context.getSharedPreferences("lifefresh_byok_instrumentation_legacy", Context.MODE_PRIVATE)
        securePrefs.edit().clear().commit()
        legacyPrefs.edit().clear().commit()
        keyStore().deleteEntry(alias)
        store = ByokCredentialStore(
            SharedPreferencesCredentialPreferences(securePrefs),
            SharedPreferencesCredentialPreferences(legacyPrefs),
            AndroidKeystoreCredentialCipher(alias),
            { owner }
        )
    }

    @After
    fun tearDown() {
        securePrefs.edit().clear().commit()
        legacyPrefs.edit().clear().commit()
        keyStore().deleteEntry(alias)
    }

    @Test
    fun fourProvidersUseNonexportableAesGcmWithFreshIvAndAccountIsolation() {
        CredentialProvider.entries.forEach { provider ->
            val value = "synthetic-${provider.id}"
            assertTrue(store.save(provider, value).success)
            val first = securePrefs.getString(ByokCredentialStore.accountKey(owner, provider), null)!!
            assertTrue(first.startsWith(CredentialEnvelope.PREFIX))
            assertFalse(first.contains(value))
            assertEquals(value, store.read(provider).key)
            assertTrue(store.save(provider, value).success)
            val second = securePrefs.getString(ByokCredentialStore.accountKey(owner, provider), null)!!
            assertNotEquals(first, second)
            assertFalse(CredentialEnvelope.decode(first).iv.contentEquals(CredentialEnvelope.decode(second).iv))
        }
        val key = keyStore().getKey(alias, null) as SecretKey
        assertNull(key.encoded)
        val info = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
            .getKeySpec(key, KeyInfo::class.java) as KeyInfo
        assertEquals(256, info.keySize)
        assertTrue(info.blockModes.contains(KeyProperties.BLOCK_MODE_GCM))
        assertTrue(info.encryptionPaddings.contains(KeyProperties.ENCRYPTION_PADDING_NONE))
        assertFalse(info.isUserAuthenticationRequired)

        owner = "synthetic-owner-b"
        CredentialProvider.entries.forEach { assertNull(store.read(it).key) }
        owner = "synthetic-owner-a"
        CredentialProvider.entries.forEach { assertEquals("synthetic-${it.id}", store.read(it).key) }
    }

    @Test
    fun legacyMigrationIsUnownedUntilExplicitClaim() {
        CredentialProvider.entries.forEach {
            legacyPrefs.edit().putString(it.legacyKey, "synthetic-old-${it.id}").commit()
        }
        assertNull(store.migrateLegacy())
        CredentialProvider.entries.forEach {
            assertFalse(legacyPrefs.contains(it.legacyKey))
            assertNull(store.read(it).key)
        }
        assertEquals(CredentialProvider.entries.toSet(), store.legacyStatus().providers)
        assertTrue(store.claimLegacy(owner).success)
        CredentialProvider.entries.forEach { assertEquals("synthetic-old-${it.id}", store.read(it).key) }
        owner = "synthetic-owner-b"
        CredentialProvider.entries.forEach { assertNull(store.read(it).key) }
    }

    @Test
    fun keyDeletionAndCorruptionRequireReentryWithoutPlaintextFallback() {
        assertTrue(store.save(CredentialProvider.GEMINI, "synthetic-secret").success)
        val key = ByokCredentialStore.accountKey(owner, CredentialProvider.GEMINI)
        val original = securePrefs.getString(key, null)!!
        securePrefs.edit().putString(key, "LFK1:corrupt").commit()
        assertEquals(CredentialIssue.REENTER_REQUIRED, store.read(CredentialProvider.GEMINI).issue)
        assertNull(store.read(CredentialProvider.GEMINI).key)
        securePrefs.edit().putString(key, original).commit()
        assertEquals("synthetic-secret", store.read(CredentialProvider.GEMINI).key)

        keyStore().deleteEntry(alias)
        assertEquals(CredentialIssue.REENTER_REQUIRED, store.read(CredentialProvider.GEMINI).issue)
        assertNull(store.read(CredentialProvider.GEMINI).key)
        assertTrue(store.save(CredentialProvider.GEMINI, "synthetic-reentered").success)
        assertEquals("synthetic-reentered", store.read(CredentialProvider.GEMINI).key)
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
}
