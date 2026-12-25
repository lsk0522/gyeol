package io.github.lsk0522.gyeol.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ModelsTest {
    /** Whoever asked may be gone when the answer comes, and then nobody else would ever get one. */
    @Test
    fun othersAreServedAfterOneThatNeverComesBack() {
        val models = Models(ApplicationProvider.getApplicationContext<Context>().assets)
        // Sometimes the answer is there before anyone has to wait for it, so not every time shows it.
        repeat(20) {
            val answered = CountDownLatch(1)
            CoroutineScope(Gone(answered::countDown)).launch { models.use(MISSING) { } }.invokeOnCompletion { answered.countDown() }
            assertTrue(answered.await(30, TimeUnit.SECONDS))

            // The answer is null, because there is no such model.
            val next = runBlocking { withTimeoutOrNull(10_000) { listOf(models.use(MISSING) { }) } }
            assertNotNull("The models are still taken", next)
        }
    }

    /** Starts what it is given and then does nothing more, like a screen that was closed. */
    private class Gone(private val onIgnored: () -> Unit) : CoroutineDispatcher() {
        private var hasStarted = false

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (hasStarted) return onIgnored()
            hasStarted = true
            block.run()
        }
    }

    private companion object {
        const val MISSING = "ai/missing.tflite"
    }
}
