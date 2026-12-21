/*
 * Copyright (c) 2026 European Commission
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by the European
 * Commission - subsequent versions of the EUPL (the "Licence"); You may not use this work
 * except in compliance with the Licence.
 *
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software distributed under
 * the Licence is distributed on an "AS IS" basis, WITHOUT WARRANTIES OR CONDITIONS OF
 * ANY KIND, either express or implied. See the Licence for the specific language
 * governing permissions and limitations under the Licence.
 */

package eu.europa.ec.authenticationlogic.storage

import eu.europa.ec.authenticationlogic.config.AuthenticationConfig
import eu.europa.ec.authenticationlogic.provider.PinLockoutState
import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.businesslogic.controller.storage.PrefsController
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class TestPrefsPinThrottleProvider {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private var now: Long = 1_000_000L
    private var boot: Int = 7
    private val prefs = FakePrefsController()
    private val logController: LogController = mock()

    private val config = object : AuthenticationConfig {
        override val maxFailedPinAttempts: Int = 3
        override val pinLockoutDurations: List<Duration> = listOf(30.seconds, 90.seconds, 5.minutes)
        override val backgroundLockTimeout: Duration = 60.seconds
        override val idleLockTimeout: Duration = 5.minutes
        override val protectedFlowLockTimeout: Duration = 10.minutes
        override val commonPins: Set<String> = emptySet()
        override val requireDeviceSecure: Boolean = false
    }

    private val provider = PrefsPinThrottleProvider(
        prefsController = prefs,
        authenticationConfig = config,
        logController = logController,
        bootCount = { boot },
        elapsedRealtime = { now },
    )

    @Test
    fun `Given three failed attempts, When the state is read, Then the first lockout runs`() =
        coroutineRule.runTest {
            // Given
            repeat(2) { assertEquals(PinLockoutState.Idle, provider.recordFailure()) }

            // When
            val third = provider.recordFailure()
            now += 10.seconds.inWholeMilliseconds
            val state = provider.getState()

            // Then
            assertEquals(active(30.seconds, 30.seconds), third)
            assertEquals(active(20.seconds, 30.seconds), state)
        }

    @Test
    fun `Given a lockout, When its time has passed, Then the state is idle`() =
        coroutineRule.runTest {
            // Given
            lockOut()
            now += 30.seconds.inWholeMilliseconds

            // When
            val state = provider.getState()

            // Then
            assertEquals(PinLockoutState.Idle, state)
        }

    /** A lockout of a build before the elapsed-time one is not read, as on iOS. */
    @Test
    fun `Given only the wall-clock values of an earlier build, When the state is read, Then it is idle`() =
        coroutineRule.runTest {
            // Given
            prefs.values["PinLockoutStartedAt"] = 1L
            prefs.values["PinLockoutEndsAt"] = Long.MAX_VALUE

            // When
            val state = provider.getState()

            // Then
            assertEquals(PinLockoutState.Idle, state)
        }

    /**
     * The elapsed time is kept past the lockout's start, so that only the change of boot can
     * restart it.
     */
    @Test
    fun `Given a lockout, When the device restarts, Then the lockout begins again in full`() =
        coroutineRule.runTest {
            // Given
            lockOut()
            now += 25.seconds.inWholeMilliseconds

            // When
            boot += 1
            val restarted = provider.getState()
            now += 10.seconds.inWholeMilliseconds
            val later = provider.getState()

            // Then
            assertEquals(active(30.seconds, 30.seconds), restarted)
            assertEquals(active(20.seconds, 30.seconds), later)
        }

    @Test
    fun `Given a lockout that has run its course, When the device restarts, Then no lockout begins`() =
        coroutineRule.runTest {
            // Given
            lockOut()
            now += 30.seconds.inWholeMilliseconds
            assertEquals(PinLockoutState.Idle, provider.getState())

            // When
            boot += 1
            now = 2_000L
            val state = provider.getState()

            // Then
            assertEquals(PinLockoutState.Idle, state)
            assertEquals(1, prefs.values["PinLockoutLevel"])
        }

    /**
     * A failure recorded while a lockout runs, such as one from another screen that read the state
     * before the lockout began, keeps the lockout running.
     */
    @Test
    fun `Given a lockout that runs, When a wrong PIN is recorded, Then the lockout keeps running`() =
        coroutineRule.runTest {
            // Given
            lockOut()
            now += 10.seconds.inWholeMilliseconds

            // When
            provider.recordFailure()

            // Then
            assertEquals(active(20.seconds, 30.seconds), provider.getState())
        }

    /** The screen did not read the state after the countdown; the next wrong PIN clears it. */
    @Test
    fun `Given a lockout that ended unseen, When a wrong PIN is recorded and the device restarts, Then no lockout begins`() =
        coroutineRule.runTest {
            // Given
            lockOut()
            now += 30.seconds.inWholeMilliseconds

            // When
            val recorded = provider.recordFailure()
            boot += 1
            now = 2_000L
            val state = provider.getState()

            // Then
            assertEquals(PinLockoutState.Idle, recorded)
            assertEquals(PinLockoutState.Idle, state)
        }

    @Test
    fun `Given an elapsed time earlier than the lockout's start, When the state is read, Then the lockout begins again in full`() =
        coroutineRule.runTest {
            // Given
            lockOut()

            // When
            now -= 1L
            val state = provider.getState()

            // Then
            assertEquals(active(30.seconds, 30.seconds), state)
        }

    @Test
    fun `Given preferences that cannot be read, When the state is read, Then the longest lockout applies`() =
        coroutineRule.runTest {
            // Given
            prefs.failReads = true

            // When
            val state = provider.getState()

            // Then
            assertEquals(active(5.minutes, 5.minutes), state)
        }

    @Test
    fun `Given preferences that cannot be read, When a failure is recorded, Then the longest lockout applies and no attempt is counted`() =
        coroutineRule.runTest {
            // Given
            prefs.failReads = true

            // When
            val recorded = provider.recordFailure()
            prefs.failReads = false

            // Then
            assertEquals(active(5.minutes, 5.minutes), recorded)
            assertNull(prefs.values["PinFailedAttempts"])
        }

    @Test
    fun `Given a lockout whose new start cannot be written, When the device restarts, Then the lockout begins again in full and the failure is logged`() =
        coroutineRule.runTest {
            // Given
            lockOut()
            prefs.failingWriteKeys += "PinLockoutStartedAtElapsed"

            // When
            boot += 1
            val state = provider.getState()

            // Then
            assertEquals(active(30.seconds, 30.seconds), state)
            verify(logController).e(eq("PrefsPinThrottleProvider"), any<IOException>())
        }

    @Test
    fun `Given a lockout that has run its course and cannot be cleared, When the state is read, Then it is idle and the failure is logged`() =
        coroutineRule.runTest {
            // Given
            lockOut()
            now += 30.seconds.inWholeMilliseconds
            prefs.failingWriteKeys += "PinLockoutStartedAtElapsed"

            // When
            val state = provider.getState()

            // Then
            assertEquals(PinLockoutState.Idle, state)
            verify(logController).e(eq("PrefsPinThrottleProvider"), any<IOException>())
        }

    @Test
    fun `Given a lockout that ended unseen and cannot be cleared, When a wrong PIN is recorded, Then it counts and the failure is logged`() =
        coroutineRule.runTest {
            // Given
            lockOut()
            now += 30.seconds.inWholeMilliseconds
            prefs.failingWriteKeys += "PinLockoutStartedAtElapsed"

            // When
            val recorded = provider.recordFailure()

            // Then
            assertEquals(PinLockoutState.Idle, recorded)
            assertEquals(1, prefs.values["PinFailedAttempts"])
            verify(logController).e(eq("PrefsPinThrottleProvider"), any<IOException>())
        }

    @Test
    fun `Given a lockout whose new start fails with a cancellation the wallet did not ask for, When the device restarts, Then the lockout begins again in full and the failure is logged`() =
        coroutineRule.runTest {
            // Given
            lockOut()
            prefs.failingWriteKeys += "PinLockoutStartedAtElapsed"
            prefs.failWrite = { throw CancellationException("The write was cancelled") }

            // When
            boot += 1
            val state = provider.getState()

            // Then
            assertEquals(active(30.seconds, 30.seconds), state)
            verify(logController).e(eq("PrefsPinThrottleProvider"), any<CancellationException>())
        }

    @Test
    fun `Given a lockout whose new start is written while the read is cancelled, When the device restarts, Then the cancellation is passed on and nothing is logged`() =
        coroutineRule.runTest {
            // Given
            lockOut()
            prefs.failingWriteKeys += "PinLockoutStartedAtElapsed"
            prefs.failWrite = {
                currentCoroutineContext().cancel()
                throw CancellationException("The write was cancelled")
            }

            // When
            boot += 1
            val error = runCatching { provider.getState() }.exceptionOrNull()

            // Then
            assertTrue(error is CancellationException)
            verifyNoInteractions(logController)
        }

    @Test
    fun `Given a lockout, When a success is recorded, Then the state is idle and the old wall-clock values are gone`() =
        coroutineRule.runTest {
            // Given
            prefs.values["PinLockoutStartedAt"] = 1L
            prefs.values["PinLockoutEndsAt"] = 2L

            lockOut()

            // When
            provider.recordSuccess()

            // Then
            assertEquals(PinLockoutState.Idle, provider.getState())

            assertNull(prefs.values["PinLockoutStartedAt"])
            assertNull(prefs.values["PinLockoutEndsAt"])
            assertNull(prefs.values["PinLockoutBootCount"])
        }

    private suspend fun lockOut() {
        repeat(config.maxFailedPinAttempts) { provider.recordFailure() }
    }

    private fun active(remaining: Duration, total: Duration) =
        PinLockoutState.Active(remaining = remaining, total = total)

    /**
     * Preferences in memory, whose reads throw while [failReads] is set, as a failed decryption
     * does, and whose writes of the keys in [failingWriteKeys] fail as [failWrite] does.
     */
    private class FakePrefsController : PrefsController {

        val values = mutableMapOf<String, Any>()
        var failReads = false
        val failingWriteKeys = mutableSetOf<String>()
        var failWrite: suspend () -> Nothing = {
            throw IOException("The preferences cannot be written")
        }

        override suspend fun contains(key: String): Boolean = read { key in values }

        override suspend fun clear(key: String) {
            write(key) { values.remove(key) }
        }

        override suspend fun clear() {
            values.clear()
        }

        override suspend fun clearExcept(keys: Set<String>) {
            values.keys.retainAll(keys)
        }

        override suspend fun setString(key: String, value: String) {
            write(key) { values[key] = value }
        }

        override suspend fun setLong(key: String, value: Long) {
            write(key) { values[key] = value }
        }

        override suspend fun setBool(key: String, value: Boolean) {
            write(key) { values[key] = value }
        }

        override suspend fun setInt(key: String, value: Int) {
            write(key) { values[key] = value }
        }

        override suspend fun getString(key: String, defaultValue: String): String =
            read { values[key] as? String ?: defaultValue }

        override suspend fun getLong(key: String, defaultValue: Long): Long =
            read { values[key] as? Long ?: defaultValue }

        override suspend fun getBool(key: String, defaultValue: Boolean): Boolean =
            read { values[key] as? Boolean ?: defaultValue }

        override suspend fun getInt(key: String, defaultValue: Int): Int =
            read { values[key] as? Int ?: defaultValue }

        private fun <T> read(value: () -> T): T {
            if (failReads) throw IOException("The preferences cannot be read")
            return value()
        }

        private suspend fun write(key: String, change: () -> Unit) {
            if (key in failingWriteKeys) failWrite()
            change()
        }
    }
}