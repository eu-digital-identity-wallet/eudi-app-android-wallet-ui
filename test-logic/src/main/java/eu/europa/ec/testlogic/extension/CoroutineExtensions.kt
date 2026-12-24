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

package eu.europa.ec.testlogic.extension

import app.cash.turbine.Event
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertTrue
import kotlin.time.Duration.Companion.milliseconds

private val MAX_WAIT_FOR_END = 100.milliseconds

fun CoroutineTestRule.runTest(block: suspend CoroutineScope.() -> Unit): Unit =
    testScope.runTest { block() }

/**
 * Collects the flow and runs [block] on what it emits. Afterwards the flow gets a moment to end, so
 * that what it still emits on another thread arrives too, and the collection is cancelled. An item
 * or an error that [block] did not read then fails the test. A completion may stay unread, and so
 * may a flow that stays open.
 *
 * @param timeOut How long to wait for each event, in milliseconds; Turbine's own limit when `null`.
 */
suspend fun <T> Flow<T>.runFlowTest(
    timeOut: Long? = null,
    block: suspend ReceiveTurbine<T>.() -> Unit
) {
    val end = CompletableDeferred<Unit>()
    onCompletion { end.complete(Unit) }.test(timeOut?.milliseconds) {
        block()
        withContext(Dispatchers.Default) {
            withTimeoutOrNull(MAX_WAIT_FOR_END) { end.await() }
        }
        val unread = cancelAndConsumeRemainingEvents().filterNot { it is Event.Complete }
        assertTrue("The test did not read these events of the flow: $unread", unread.isEmpty())
    }
}

suspend fun <T> Flow<T>.expectNoEvents() {
    runFlowTest {
        expectNoEvents()
    }
}