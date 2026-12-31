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

package eu.europa.ec.commonfeature.util

import eu.europa.ec.authenticationlogic.provider.PinLockoutState
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TestLockoutCountdown {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    private lateinit var closeable: AutoCloseable

    private val shown = mutableListOf<String>()
    private val states = ArrayDeque<PinLockoutState>()

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(
            resourceProvider.getQuantityString(
                eq(R.plurals.quick_pin_locked_out),
                eq(MAX_ATTEMPTS),
                eq(MAX_ATTEMPTS),
                any()
            )
        ).thenAnswer { invocation -> invocation.arguments.last() }
    }

    @After
    fun after() {
        closeable.close()
    }

    @Test
    fun `Given a lockout, When it runs to its end, Then every second is shown and then its end`() =
        coroutineRule.runTest {
            // Given
            val countdown = createCountdown(scope = this)

            // When
            countdown.start(3.seconds)
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            assertEquals(
                listOf("start 00:03", "tick 00:02", "tick 00:01", "end"),
                shown,
            )
        }

    @Test
    fun `Given a part of a second or more than a minute, When it is shown, Then the seconds are rounded up`() =
        coroutineRule.runTest {
            // Given
            val countdown = createCountdown(scope = this)

            // When
            countdown.start(1.milliseconds)
            countdown.start(1_001.milliseconds)
            countdown.start(90.seconds)
            countdown.stop()

            // Then
            assertEquals(listOf("start 00:01", "start 00:02", "start 01:30", "end"), shown)
        }

    @Test
    fun `Given a countdown at zero, When the lockout still runs, Then it goes on with what is left`() =
        coroutineRule.runTest {
            // Given
            val countdown = createCountdown(scope = this)
            states += active(2.seconds)

            // When
            countdown.start(1.seconds)
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            assertEquals(listOf("start 00:01", "start 00:02", "tick 00:01", "end"), shown)
        }

    @Test
    fun `Given a running countdown, When a new one starts, Then the first one says nothing more`() =
        coroutineRule.runTest {
            // Given
            val countdown = createCountdown(scope = this)
            countdown.start(30.seconds)
            coroutineRule.testScope.advanceTimeBy(500.milliseconds)

            // When
            countdown.start(2.seconds)
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            assertEquals(listOf("start 00:30", "start 00:02", "tick 00:01", "end"), shown)
        }

    @Test
    fun `Given a running countdown, When it is stopped, Then its end is reported once`() =
        coroutineRule.runTest {
            // Given
            val countdown = createCountdown(scope = this)
            countdown.start(30.seconds)
            coroutineRule.testScope.advanceTimeBy(1.seconds)
            coroutineRule.testScope.runCurrent()

            // When
            countdown.stop()
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            assertEquals(listOf("start 00:30", "tick 00:29", "end"), shown)
        }

    @Test
    fun `Given a running countdown, When its screen is gone, Then it says nothing more`() =
        coroutineRule.runTest {
            // Given
            val screen = CoroutineScope(coroutineContext + Job())
            createCountdown(scope = screen).start(30.seconds)

            // When
            screen.cancel()
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            assertEquals(listOf("start 00:30"), shown)
        }

    @Test
    fun `Given the recorded state, When a screen opens, Then only a lockout starts a countdown`() =
        coroutineRule.runTest {
            // Given
            val countdown = createCountdown(scope = this)
            states += PinLockoutState.Idle
            states += active(1.seconds)

            // When
            countdown.startIfLockedOut()
            val shownWhenIdle = shown.toList()
            countdown.startIfLockedOut()
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            assertEquals(emptyList<String>(), shownWhenIdle)
            assertEquals(listOf("start 00:01", "end"), shown)
        }

    @Test
    fun `Given a recorded lockout that is over, When a screen opens, Then its end is reported`() =
        coroutineRule.runTest {
            // Given
            val countdown = createCountdown(scope = this)
            states += active(Duration.ZERO)

            // When
            countdown.startIfLockedOut()
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            assertEquals(listOf("end"), shown)
        }

    private fun createCountdown(scope: CoroutineScope): LockoutCountdown = LockoutCountdown(
        scope = scope,
        resourceProvider = resourceProvider,
        maxFailedPinAttempts = MAX_ATTEMPTS,
        getPinLockoutState = { states.removeFirstOrNull() ?: PinLockoutState.Idle },
        onStart = { message -> shown += "start $message" },
        onTick = { message -> shown += "tick $message" },
        onEnd = { shown += "end" },
    )

    private fun active(remaining: Duration) =
        PinLockoutState.Active(remaining = remaining, total = 30.seconds)

    private companion object {
        const val MAX_ATTEMPTS = 5
    }
}
