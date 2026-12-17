package com.example.sync

import java.security.MessageDigest
import java.util.Date

/** Stable, owner-scoped identities for repeated sync conflicts. No payloads are logged. */
object SyncConflictKeys {
    fun id(
        ownerUid: String,
        entityType: String,
        entityId: String,
        reason: String,
        revision: Long?,
        content: String,
        discriminator: String = ""
    ): String = hash(listOf(ownerUid, entityType, entityId, reason, revision?.toString() ?: "", content, discriminator))

    fun missingEntityId(content: String): String = "missing_${hash(content).take(32)}"

    fun fingerprint(value: Any?): String = hash(canonical(value))

    private fun hash(parts: List<String>): String = hash(parts.joinToString("") { "${it.toByteArray(Charsets.UTF_8).size}:$it" })

    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun canonical(value: Any?): String = when (value) {
        null -> "n"
        is String -> "s${value.toByteArray(Charsets.UTF_8).size}:$value"
        is Boolean -> if (value) "b1" else "b0"
        is Byte, is Short, is Int, is Long -> "i${(value as Number).toLong()}"
        is Float, is Double -> {
            val number = (value as Number).toDouble()
            if (number.isFinite() && number == number.toLong().toDouble()) "i${number.toLong()}" else "d$number"
        }
        is Date -> "t${value.time}"
        is Map<*, *> -> {
            val entries = value.entries.filter { it.key is String }.sortedBy { it.key as String }
            "m${entries.joinToString("") { canonical(it.key) + canonical(it.value) }}"
        }
        is List<*> -> "l${value.joinToString("") { canonical(it) }}"
        is Array<*> -> "l${value.joinToString("") { canonical(it) }}"
        else -> canonical(value.toString())
    }
}
