package com.example.data.security

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ByokCredentialStoreTest {
    private lateinit var secure: MemoryCredentialPreferences
    private lateinit var legacy: MemoryCredentialPreferences
    private lateinit var cipher: TestCredentialCipher
    private lateinit var store: ByokCredentialStore
    private var owner = "owner-a"

    @Before
    fun setUp() {
        secure = MemoryCredentialPreferences()
        legacy = MemoryCredentialPreferences()
        cipher = TestCredentialCipher()
        store = ByokCredentialStore(secure, legacy, cipher, { owner })
    }

    @Test
    fun `all four providers round trip as authenticated ciphertext with fresh IVs`() {
        CredentialProvider.entries.forEach { provider ->
            val value = "synthetic-${provider.id}"
            assertTrue(store.save(provider, "  $value  ").success)
            assertEquals(value, store.read(provider).key)
            val stored = secure.getString(ByokCredentialStore.accountKey(owner, provider))!!
            assertTrue(stored.startsWith(CredentialEnvelope.PREFIX))
            assertFalse(stored.contains(value))
            assertFalse(legacy.contains(provider.legacyKey))

            assertTrue(store.save(provider, value).success)
            val second = secure.getString(ByokCredentialStore.accountKey(owner, provider))!!
            assertNotEquals(stored, second)
            assertFalse(CredentialEnvelope.decode(stored).iv.contentEquals(CredentialEnvelope.decode(second).iv))
        }
        assertEquals(8, cipher.encryptCalls)
    }

    @Test
    fun `legacy keys migrate durably to unowned encrypted storage and never autoassign`() {
        CredentialProvider.entries.forEach { legacy.put(it.legacyKey, "synthetic-old-${it.id}") }
        assertTrue(store.migrateLegacy() == null)
        assertTrue(CredentialProvider.entries.all { !legacy.contains(it.legacyKey) })
        assertEquals(CredentialProvider.entries.toSet(), store.legacyStatus().providers)
        CredentialProvider.entries.forEach {
            assertNull(store.read(it).key)
            assertFalse(secure.contains(ByokCredentialStore.accountKey(owner, it)))
            val pending = secure.getString(ByokCredentialStore.legacyKey(it))!!
            assertEquals("synthetic-old-${it.id}", cipher.decrypt(pending, ByokCredentialStore.aad("legacy", it)))
        }
        owner = "owner-b"
        assertTrue(store.migrateLegacy() == null)
        assertTrue(CredentialProvider.entries.all { store.read(it).key == null })
        assertEquals(CredentialProvider.entries.toSet(), store.legacyStatus().providers)
    }

    @Test
    fun `explicit claim binds keys to only the current account and preserves existing keys`() {
        CredentialProvider.entries.forEach { legacy.put(it.legacyKey, "synthetic-old-${it.id}") }
        assertTrue(store.save(CredentialProvider.GEMINI, "synthetic-existing").success)
        assertTrue(store.claimLegacy("owner-b").issue == CredentialIssue.ACCOUNT_CHANGED)
        assertTrue(store.claimLegacy(owner).success)
        assertEquals("synthetic-existing", store.read(CredentialProvider.GEMINI).key)
        assertEquals("synthetic-old-groq", store.read(CredentialProvider.GROQ).key)
        assertEquals("synthetic-old-openrouter", store.read(CredentialProvider.OPENROUTER).key)
        assertEquals("synthetic-old-tavily", store.read(CredentialProvider.TAVILY).key)
        assertEquals(setOf(CredentialProvider.GEMINI), store.legacyStatus().providers)
        owner = "owner-b"
        assertTrue(CredentialProvider.entries.all { store.read(it).key == null })
        assertTrue(store.claimLegacy(owner).success)
        assertEquals("synthetic-old-gemini", store.read(CredentialProvider.GEMINI).key)
        assertTrue(store.legacyStatus().providers.isEmpty())
    }

    @Test
    fun `interrupted legacy cleanup is retried without reencrypting or losing plaintext`() {
        legacy.put(CredentialProvider.GEMINI.legacyKey, "synthetic-interrupted")
        legacy.failNextCommit = true
        assertEquals(CredentialIssue.STORAGE_UNAVAILABLE, store.migrateLegacy())
        assertEquals("synthetic-interrupted", legacy.getString(CredentialProvider.GEMINI.legacyKey))
        assertTrue(secure.contains(ByokCredentialStore.legacyKey(CredentialProvider.GEMINI)))
        assertEquals(1, cipher.encryptCalls)
        assertTrue(store.migrateLegacy() == null)
        assertFalse(legacy.contains(CredentialProvider.GEMINI.legacyKey))
        assertEquals(1, cipher.encryptCalls)
        assertTrue(store.claimLegacy(owner).success)
        assertEquals("synthetic-interrupted", store.read(CredentialProvider.GEMINI).key)
    }

    @Test
    fun `secure commit failure never removes legacy plaintext and is retryable`() {
        legacy.put(CredentialProvider.GROQ.legacyKey, "synthetic-durable")
        secure.failNextCommit = true
        assertEquals(CredentialIssue.STORAGE_UNAVAILABLE, store.migrateLegacy())
        assertEquals("synthetic-durable", legacy.getString(CredentialProvider.GROQ.legacyKey))
        assertFalse(secure.contains(ByokCredentialStore.legacyKey(CredentialProvider.GROQ)))
        assertTrue(store.migrateLegacy() == null)
        assertFalse(legacy.contains(CredentialProvider.GROQ.legacyKey))
    }

    @Test
    fun `simulated crash after secure commit leaves recoverable unowned data`() {
        legacy.put(CredentialProvider.TAVILY.legacyKey, "synthetic-crash")
        secure.afterCommit = { throw SimulatedInterruption() }
        try {
            store.migrateLegacy()
            throw AssertionError("interruption expected")
        } catch (_: SimulatedInterruption) {
            // The encrypted write is durable; legacy plaintext is still present.
        }
        secure.afterCommit = null
        assertTrue(secure.contains(ByokCredentialStore.legacyKey(CredentialProvider.TAVILY)))
        assertTrue(legacy.contains(CredentialProvider.TAVILY.legacyKey))
        assertTrue(store.migrateLegacy() == null)
        assertEquals(1, cipher.encryptCalls)
        assertFalse(legacy.contains(CredentialProvider.TAVILY.legacyKey))
    }

    @Test
    fun `corrupt ciphertext wrong owner and key deletion fail closed without plaintext fallback`() {
        assertTrue(store.save(CredentialProvider.GEMINI, "synthetic-secret").success)
        val key = ByokCredentialStore.accountKey(owner, CredentialProvider.GEMINI)
        val ciphertext = secure.getString(key)!!
        secure.put(key, "not-a-versioned-envelope")
        assertEquals(CredentialIssue.REENTER_REQUIRED, store.read(CredentialProvider.GEMINI).issue)
        assertNull(store.read(CredentialProvider.GEMINI).key)
        secure.put(key, ciphertext)
        assertEquals("synthetic-secret", store.read(CredentialProvider.GEMINI).key)

        owner = "owner-b"
        val otherKey = ByokCredentialStore.accountKey(owner, CredentialProvider.GEMINI)
        secure.put(otherKey, ciphertext)
        assertEquals(CredentialIssue.REENTER_REQUIRED, store.read(CredentialProvider.GEMINI).issue)
        assertNull(store.read(CredentialProvider.GEMINI).key)
        assertTrue(store.save(CredentialProvider.GEMINI, "synthetic-b").success)
        assertEquals("synthetic-b", store.read(CredentialProvider.GEMINI).key)

        cipher.deleteKey()
        assertEquals(CredentialIssue.REENTER_REQUIRED, store.read(CredentialProvider.GEMINI).issue)
        assertNull(store.read(CredentialProvider.GEMINI).key)
        assertTrue(store.save(CredentialProvider.GEMINI, "synthetic-reentered").success)
        assertEquals("synthetic-reentered", store.read(CredentialProvider.GEMINI).key)
    }

    @Test
    fun `invalidated key requires explicit reentry before replacement`() {
        assertTrue(store.save(CredentialProvider.TAVILY, "synthetic-before").success)
        cipher.invalidateKey()
        assertEquals(CredentialIssue.REENTER_REQUIRED, store.read(CredentialProvider.TAVILY).issue)
        assertNull(store.read(CredentialProvider.TAVILY).key)
        assertTrue(store.save(CredentialProvider.TAVILY, "synthetic-after").success)
        assertEquals("synthetic-after", store.read(CredentialProvider.TAVILY).key)
    }

    @Test
    fun `account switch and stale UI writes cannot leak keys`() {
        assertTrue(store.save(CredentialProvider.GROQ, "synthetic-a").success)
        assertEquals("synthetic-a", store.read(CredentialProvider.GROQ).key)
        owner = "owner-b"
        assertNull(store.read(CredentialProvider.GROQ).key)
        assertEquals(CredentialIssue.ACCOUNT_CHANGED, store.save(CredentialProvider.GROQ, "synthetic-stale", "owner-a").issue)
        assertEquals(CredentialIssue.ACCOUNT_CHANGED, store.read(CredentialProvider.GROQ, "owner-a").issue)
        assertTrue(store.save(CredentialProvider.GROQ, "synthetic-b").success)
        assertEquals("synthetic-b", store.read(CredentialProvider.GROQ).key)
        owner = ""
        assertEquals(CredentialIssue.NO_ACCOUNT, store.read(CredentialProvider.GROQ).issue)
        assertEquals(CredentialIssue.NO_ACCOUNT, store.save(CredentialProvider.GROQ, "synthetic-no-owner").issue)
        owner = "owner-a"
        assertEquals("synthetic-a", store.read(CredentialProvider.GROQ).key)
        assertTrue(store.save(CredentialProvider.GROQ, null).success)
        assertNull(store.read(CredentialProvider.GROQ).key)
        owner = "owner-b"
        assertEquals("synthetic-b", store.read(CredentialProvider.GROQ).key)
    }

    @Test
    fun `explicit account deletion clears only current owner credentials and preserves unowned data`() {
        CredentialProvider.entries.forEach { assertTrue(store.save(it, "synthetic-a-${it.id}").success) }
        legacy.put(CredentialProvider.GEMINI.legacyKey, "synthetic-unowned")
        owner = "owner-b"
        assertTrue(store.save(CredentialProvider.GROQ, "synthetic-b").success)
        assertEquals(CredentialIssue.ACCOUNT_CHANGED, store.clearAccount("owner-a").issue)
        assertTrue(store.clearAccount("owner-b").success)
        assertNull(store.read(CredentialProvider.GROQ).key)
        owner = "owner-a"
        CredentialProvider.entries.forEach { assertEquals("synthetic-a-${it.id}", store.read(it).key) }
        assertTrue(legacy.contains(CredentialProvider.GEMINI.legacyKey))
        secure.failNextCommit = true
        assertEquals(CredentialIssue.STORAGE_UNAVAILABLE, store.clearAccount(owner).issue)
        CredentialProvider.entries.forEach { assertTrue(secure.contains(ByokCredentialStore.accountKey(owner, it))) }
        assertTrue(store.clearAccount(owner).success)
        CredentialProvider.entries.forEach { assertFalse(secure.contains(ByokCredentialStore.accountKey(owner, it))) }
        assertTrue(legacy.contains(CredentialProvider.GEMINI.legacyKey))
    }

    @Test
    fun `failed account save is not exposed and can be retried`() {
        secure.failNextCommit = true
        assertEquals(CredentialIssue.STORAGE_UNAVAILABLE, store.save(CredentialProvider.OPENROUTER, "synthetic-failed").issue)
        assertNull(store.read(CredentialProvider.OPENROUTER).key)
        assertTrue(store.save(CredentialProvider.OPENROUTER, "synthetic-retry").success)
        assertEquals("synthetic-retry", store.read(CredentialProvider.OPENROUTER).key)
    }

    @Test
    fun `ciphertext cannot be moved between providers`() {
        assertTrue(store.save(CredentialProvider.GEMINI, "synthetic-gemini").success)
        val gemini = secure.getString(ByokCredentialStore.accountKey(owner, CredentialProvider.GEMINI))!!
        secure.put(ByokCredentialStore.accountKey(owner, CredentialProvider.GROQ), gemini)
        assertEquals(CredentialIssue.REENTER_REQUIRED, store.read(CredentialProvider.GROQ).issue)
        assertNull(store.read(CredentialProvider.GROQ).key)
    }

    @Test
    fun `failed SharedPreferences commit rolls back its in memory mutation`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val real = context.getSharedPreferences("synthetic_commit_rollback", Context.MODE_PRIVATE)
        real.edit().clear().commit()
        real.edit().putString("key", "old").commit()
        var failNext = true
        val failing = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java)
        ) { _, method, args ->
            if (method.name == "edit") {
                val editor = real.edit()
                Proxy.newProxyInstance(
                    SharedPreferences.Editor::class.java.classLoader,
                    arrayOf(SharedPreferences.Editor::class.java)
                ) { _, editorMethod, editorArgs ->
                    if (editorMethod.name == "commit" && failNext) {
                        failNext = false
                        editor.commit() // Android can update memory before reporting disk failure.
                        false
                    } else {
                        editorMethod.invoke(editor, *(editorArgs ?: emptyArray()))
                    }
                } as SharedPreferences.Editor
            } else {
                method.invoke(real, *(args ?: emptyArray()))
            }
        } as SharedPreferences
        val adapter = SharedPreferencesCredentialPreferences(failing)
        assertFalse(adapter.commit(mapOf("key" to "new")))
        assertEquals("old", real.getString("key", null))
    }

    @Test
    fun `concurrent migration and access are synchronized`() {
        legacy.put(CredentialProvider.GEMINI.legacyKey, "synthetic-concurrent")
        val executor = Executors.newFixedThreadPool(4)
        try {
            val tasks = (1..12).map {
                executor.submit {
                    assertNull(store.read(CredentialProvider.GEMINI).key)
                    assertNull(store.migrateLegacy())
                }
            }
            tasks.forEach { it.get(5, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }
        assertEquals(1, cipher.encryptCalls)
        assertFalse(legacy.contains(CredentialProvider.GEMINI.legacyKey))
        assertTrue(store.legacyStatus().providers.contains(CredentialProvider.GEMINI))
    }

    @Test
    fun `discard is explicit and also removes malformed legacy data`() {
        legacy.put(CredentialProvider.GEMINI.legacyKey, "LFK1:invalid")
        assertEquals(CredentialIssue.REENTER_REQUIRED, store.legacyStatus().issue)
        assertNull(store.read(CredentialProvider.GEMINI).key)
        assertTrue(store.discardLegacy(owner).success)
        assertFalse(legacy.contains(CredentialProvider.GEMINI.legacyKey))
        assertTrue(store.legacyStatus().providers.isEmpty())
    }

    private class SimulatedInterruption : Error()
}

internal class MemoryCredentialPreferences : CredentialPreferences {
    private val values = mutableMapOf<String, String>()
    var failNextCommit = false
    var afterCommit: ((Map<String, String?>) -> Unit)? = null

    override fun getString(key: String): String? = values[key]
    override fun contains(key: String): Boolean = values.containsKey(key)
    override fun commit(changes: Map<String, String?>): Boolean {
        if (failNextCommit) {
            failNextCommit = false
            return false
        }
        changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
        afterCommit?.invoke(changes)
        return true
    }

    fun put(key: String, value: String) { values[key] = value }
}

/** AES-GCM test double only; production uses AndroidKeyStore and instrumentation verifies it. */
internal class TestCredentialCipher : CredentialCipher {
    private var key: SecretKeySpec? = newKey()
    private var invalidated = false
    var encryptCalls = 0
        private set

    override fun encrypt(plaintext: String, aad: String, replaceInvalidated: Boolean): String {
        encryptCalls++
        if (invalidated && !replaceInvalidated) throw CredentialCipherException(CredentialIssue.REENTER_REQUIRED)
        if (invalidated) {
            key = newKey()
            invalidated = false
        }
        val secret = key ?: newKey().also { key = it }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return CredentialEnvelope.encode(iv, cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8)))
    }

    override fun decrypt(ciphertext: String, aad: String): String {
        if (invalidated) throw CredentialCipherException(CredentialIssue.REENTER_REQUIRED)
        val secret = key ?: throw CredentialCipherException(CredentialIssue.REENTER_REQUIRED)
        val envelope = CredentialEnvelope.decode(ciphertext)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, envelope.iv))
            cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(envelope.ciphertext), Charsets.UTF_8)
        } catch (_: AEADBadTagException) {
            throw CredentialCipherException(CredentialIssue.REENTER_REQUIRED)
        }
    }

    fun deleteKey() { key = null }
    fun invalidateKey() { invalidated = true }

    private fun newKey(): SecretKeySpec = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES")
}
