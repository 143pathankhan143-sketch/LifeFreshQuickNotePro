package com.example.data.database

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class DatabaseSingletonTest {
    @Test fun concurrentGetDatabaseBuildsOnceWithApplicationContext() {
        val application = ApplicationProvider.getApplicationContext<Context>()
        val field = singletonField()
        val receiver = if (Modifier.isStatic(field.modifiers)) null else AppDatabase.Companion
        val previous = field.get(receiver) as AppDatabase?
        field.set(receiver, null)
        val calls = AtomicInteger()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val context = object : ContextWrapper(application) {
            override fun getApplicationContext(): Context {
                if (calls.incrementAndGet() == 1) {
                    entered.countDown()
                    check(release.await(10, TimeUnit.SECONDS)) { "Builder was not released" }
                }
                return application
            }
        }
        val futures = mutableListOf<FutureTask<AppDatabase>>()
        val threads = mutableListOf<Thread>()
        fun start(name: String): Thread {
            val future = FutureTask { AppDatabase.getDatabase(context) }
            futures += future
            return Thread(future, name).also { threads += it; it.start() }
        }
        try {
            start("room-singleton-first")
            assertTrue("first caller never entered the builder", entered.await(10, TimeUnit.SECONDS))
            val waiting = (1..12).map { start("room-singleton-$it") }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (waiting.any { it.state != Thread.State.BLOCKED } && System.nanoTime() < deadline) Thread.sleep(5)
            val blocked = waiting.all { it.state == Thread.State.BLOCKED }
            release.countDown()
            val results = futures.map { it.get(10, TimeUnit.SECONDS) }
            assertTrue("all callers must observe the empty singleton before the first build completes", blocked)
            assertEquals("applicationContext should be requested once", 1, calls.get())
            assertTrue(results.all { it === results.first() })
            assertSame(results.first(), field.get(receiver))
            assertSame(results.first(), AppDatabase.getDatabase(context))
            assertEquals(1, calls.get())
        } finally {
            release.countDown()
            threads.forEach { it.join(10_000) }
            futures.filter { it.isDone }.mapNotNull { runCatching { it.get() }.getOrNull() }.distinct().forEach {
                if (it !== previous && it.isOpen) it.close()
            }
            val current = field.get(receiver) as AppDatabase?
            if (current != null && current !== previous && current.isOpen) current.close()
            field.set(receiver, previous)
        }
    }

    private fun singletonField(): Field = try {
        AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }
    } catch (_: NoSuchFieldException) {
        AppDatabase.Companion.javaClass.getDeclaredField("INSTANCE").apply { isAccessible = true }
    }
}
