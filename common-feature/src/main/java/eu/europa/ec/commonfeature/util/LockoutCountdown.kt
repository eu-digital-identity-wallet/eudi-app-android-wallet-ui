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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Counts a PIN lockout down on a screen that asks for the PIN. When the count reaches zero the
 * state is read again with [getPinLockoutState]: that clears a lockout that has run its course, so
 * a later restart does not begin it again, and a lockout that is still running, for example after a
 * restart, goes on.
 *
 * @param scope the scope of the screen's view model, which ends the countdown with the screen.
 * @param onStart receives the first text of a countdown.
 * @param onTick receives the text of every second after the first.
 * @param onEnd is called when no lockout is running any more.
 */
internal class LockoutCountdown(
    private val scope: CoroutineScope,
    private val resourceProvider: ResourceProvider,
    private val maxFailedPinAttempts: Int,
    private val getPinLockoutState: suspend () -> PinLockoutState,
    private val onStart: (message: String) -> Unit,
    private val onTick: (message: String) -> Unit,
    private val onEnd: () -> Unit,
) {

    private var job: Job? = null

    /** Starts the countdown of a lockout that [getPinLockoutState] reports, if there is one. */
    suspend fun startIfLockedOut() {
        when (val lockoutState = getPinLockoutState()) {
            is PinLockoutState.Active -> start(lockoutState.remaining)
            is PinLockoutState.Idle -> Unit
        }
    }

    /** Starts a countdown of [duration], in place of one that is running. */
    fun start(duration: Duration) {
        job?.cancel()
        if (duration.inWholeMilliseconds <= 0L) {
            stop()
            return
        }
        onStart(buildMessage(duration))
        job = scope.launch {
            var remaining = duration
            while (remaining > Duration.ZERO) {
                delay(1.seconds)
                remaining -= 1.seconds
                if (remaining <= Duration.ZERO) break
                onTick(buildMessage(remaining))
            }
            when (val lockoutState = getPinLockoutState()) {
                is PinLockoutState.Active -> start(lockoutState.remaining)
                is PinLockoutState.Idle -> stop()
            }
        }
    }

    /** Ends the countdown, for example after the right PIN. */
    fun stop() {
        job?.cancel()
        job = null
        onEnd()
    }

    private fun buildMessage(remaining: Duration): String {
        val totalSeconds = (remaining.inWholeMilliseconds + 999L) / 1000L
        val mmss = "%02d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
        return resourceProvider.getQuantityString(
            R.plurals.quick_pin_locked_out,
            maxFailedPinAttempts,
            maxFailedPinAttempts,
            mmss
        )
    }
}
