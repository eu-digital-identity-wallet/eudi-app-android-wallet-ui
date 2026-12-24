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

package eu.europa.ec.corelogic.controller

import eu.europa.ec.authenticationlogic.controller.session.SessionController
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class TestWalletDocumentOperationController {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var sessionController: SessionController

    private lateinit var controller: WalletDocumentOperationController

    private lateinit var closeable: AutoCloseable

    private var reachedCompletingState = false

    private val resetStatus = WalletResetStatus()

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        reachedCompletingState = false
        controller = WalletDocumentOperationControllerImpl(
            sessionController = sessionController,
            resetStatus = resetStatus,
            coroutineScope = CoroutineScope(coroutineRule.testDispatcher + SupervisorJob()),
        )
    }

    @After
    fun after() {
        closeable.close()
    }

    /**
     * 1. An abandonable operation emits an intermediate state and then waits for its result.
     * 2. Its collector stops after the intermediate state.
     *
     * Expected result:
     * No operation stays pending, and the operation still runs to its completing state.
     */
    @Test
    fun `Given an abandonable operation, When its collector leaves early, Then it is no longer waited for`() =
        coroutineRule.runTest {
            // Given
            val tracked = controller.trackedOperationFlow(
                completeWhen = { state -> state == COMPLETED },
                isResetOperation = false,
                isAbandonable = { true },
                flowToCollect = { operationFlow() },
            )

            // When
            val firstState = tracked.first()
            runCurrent()
            val pendingAfterLeaving = controller.state.value.pendingOperations
            advanceTimeBy(OPERATION_DURATION)
            runCurrent()

            // Then
            assertEquals(STARTED, firstState)
            assertEquals(0, pendingAfterLeaving)
            assertTrue(reachedCompletingState)
            assertEquals(0, controller.state.value.pendingOperations)
        }

    /**
     * 1. An operation that is not abandonable emits an intermediate state and then waits.
     * 2. Its collector stops after the intermediate state.
     *
     * Expected result:
     * The operation keeps running and stays pending until its flow reaches the completing state.
     */
    @Test
    fun `Given a kept operation, When its collector leaves early, Then it runs to completion`() =
        coroutineRule.runTest {
            // Given
            val tracked = controller.trackedOperationFlow(
                completeWhen = { state -> state == COMPLETED },
                isResetOperation = false,
                isAbandonable = { false },
                flowToCollect = { operationFlow() },
            )

            // When
            val firstState = tracked.first()
            runCurrent()
            val pendingWhileRunning = controller.state.value.pendingOperations
            advanceTimeBy(OPERATION_DURATION)
            runCurrent()

            // Then
            assertEquals(STARTED, firstState)
            assertEquals(1, pendingWhileRunning)
            assertTrue(reachedCompletingState)
            assertEquals(0, controller.state.value.pendingOperations)
        }

    @Test
    fun `Given an issuance in progress, When all documents are removed, Then the removal waits for it`() =
        coroutineRule.runTest {
            // Given
            val issuance = CompletableDeferred<Unit>()
            controller.startOperation(isResetOperation = false) { issuance.await() }
            var isRemoving = false

            // When
            val removal = controller.tryStartRemovingAllDocuments { isRemoving = true }
            runCurrent()
            val isRemovingBeforeTheIssuanceEnds = isRemoving
            issuance.complete(Unit)
            runCurrent()

            // Then
            assertFalse(isRemovingBeforeTheIssuanceEnds)
            assertTrue(isRemoving)
            assertTrue(removal!!.isCompleted)
        }

    @Test
    fun `Given all documents are being removed, When other work asks to start, Then it is refused until the end`() =
        coroutineRule.runTest {
            // Given
            mockUnlockedSession()
            controller.setForeground(isForeground = true)
            val deletion = CompletableDeferred<Unit>()
            controller.tryStartRemovingAllDocuments { deletion.await() }
            runCurrent()

            // When
            val refused = listOf(
                controller.startOperation(isResetOperation = false) { },
                controller.tryStartRemovingAllDocuments { },
            )
            val canPollMeanwhile = controller.canPoll(DOCUMENT_ID)
            deletion.complete(Unit)
            runCurrent()

            // Then
            assertEquals(listOf(null, null), refused)
            assertFalse(canPollMeanwhile)
            assertFalse(controller.state.value.isRemovingAllDocuments)
            assertTrue(controller.canPoll(DOCUMENT_ID))
            assertNotNull(controller.startOperation(isResetOperation = false) { })
        }

    @Test
    fun `Given a removal of all documents that fails, When it ends, Then other work can start again`() =
        coroutineRule.runTest {
            // Given
            val removal = controller.tryStartRemovingAllDocuments { error("not deleted") }

            // When
            val result = runCatching { removal!!.await() }

            // Then
            assertEquals("not deleted", result.exceptionOrNull()?.message)
            assertFalse(controller.state.value.isRemovingAllDocuments)
            assertEquals(0, controller.state.value.pendingOperations)
        }

    /**
     * 1. Two callers remove the same document; the second one waits for the first.
     * 2. The first one ends.
     *
     * Expected result:
     * The document is polled again only after the second removal has ended too.
     */
    @Test
    fun `Given two removals of one document, When the first ends, Then it is still not polled`() =
        coroutineRule.runTest {
            // Given
            mockUnlockedSession()
            controller.setForeground(isForeground = true)
            val first = CompletableDeferred<Unit>()
            val second = CompletableDeferred<Unit>()
            launch { controller.withRemoval(DOCUMENT_ID) { first.await() } }
            launch { controller.withRemoval(DOCUMENT_ID) { second.await() } }
            runCurrent()

            // When
            first.complete(Unit)
            runCurrent()
            val canPollAfterTheFirst = controller.canPoll(DOCUMENT_ID)
            second.complete(Unit)
            runCurrent()

            // Then
            assertFalse(canPollAfterTheFirst)
            assertTrue(controller.canPoll(DOCUMENT_ID))
        }

    @Test
    fun `Given a removal in progress, When another document is polled, Then only the removed one is refused`() =
        coroutineRule.runTest {
            // Given
            mockUnlockedSession()
            controller.setForeground(isForeground = true)
            launch { controller.withRemoval(DOCUMENT_ID) { delay(OPERATION_DURATION) } }
            runCurrent()

            // When
            val started = listOf(DOCUMENT_ID, "other").map { documentId ->
                controller.tryStartPolling(documentId = documentId, limit = null) { }
            }

            // Then
            assertEquals(listOf(false, true), started)
        }

    @Test
    fun `Given a removal that fails, When it ends, Then the document can be polled again`() =
        coroutineRule.runTest {
            // Given
            mockUnlockedSession()
            controller.setForeground(isForeground = true)

            // When
            val removal = runCatching {
                controller.withRemoval(DOCUMENT_ID) { error("not deleted") }
            }

            // Then
            assertTrue(removal.isFailure)
            assertTrue(controller.canPoll(DOCUMENT_ID))
        }

    @Test
    fun `Given a removed document, When it is polled, Then it is refused`() =
        coroutineRule.runTest {
            // Given
            mockUnlockedSession()
            controller.setForeground(isForeground = true)

            // When
            controller.recordRemoval(DOCUMENT_ID)

            // Then
            assertFalse(controller.canPoll(DOCUMENT_ID))
            assertTrue(controller.canPoll("other"))
        }

    @Test
    fun `Given a limit of one, When documents are polled, Then the next one starts once the first ends`() =
        coroutineRule.runTest {
            // Given
            mockUnlockedSession()
            controller.setForeground(isForeground = true)
            val first = CompletableDeferred<Unit>()
            controller.tryStartPolling(documentId = DOCUMENT_ID, limit = 1) { first.await() }
            runCurrent()

            // When
            val startedMeanwhile = controller.tryStartPolling(documentId = "other", limit = 1) { }
            first.complete(Unit)
            runCurrent()
            val startedAfterwards = controller.tryStartPolling(documentId = "other", limit = 1) { }

            // Then
            assertFalse(startedMeanwhile)
            assertTrue(startedAfterwards)
        }

    @Test
    fun `Given a document that is being polled, When it is polled again, Then it is refused`() =
        coroutineRule.runTest {
            // Given
            mockUnlockedSession()
            controller.setForeground(isForeground = true)
            controller.tryStartPolling(documentId = DOCUMENT_ID, limit = null) {
                delay(OPERATION_DURATION)
            }
            runCurrent()

            // When
            val started = controller.tryStartPolling(documentId = DOCUMENT_ID, limit = null) { }

            // Then
            assertFalse(started)
        }

    @Test
    fun `Given a wallet in the background, When a request to the issuer is due, Then it is not sent`() {
        // Given
        mockUnlockedSession()
        whenever(sessionController.runIfUnlocked(any())).thenReturn(true)
        val inBackground = controller.startCorePolling(DOCUMENT_ID) { }

        // When
        controller.setForeground(isForeground = true)
        val inForeground = controller.startCorePolling(DOCUMENT_ID) { }

        // Then
        assertFalse(inBackground)
        assertTrue(inForeground)
        verify(sessionController).runIfUnlocked(any())
    }

    @Test
    fun `Given stopped operations, When work asks to start, Then it is refused until they resume`() =
        coroutineRule.runTest {
            // Given
            mockUnlockedSession()
            controller.setForeground(isForeground = true)
            controller.stop()

            // When
            val refused = listOf(
                controller.startOperation(isResetOperation = false) { },
                controller.tryStartRemovingAllDocuments { },
            )
            val canPollWhileStopped = controller.canPoll(DOCUMENT_ID)
            controller.resume()

            // Then
            assertEquals(listOf(null, null), refused)
            assertFalse(canPollWhileStopped)
            assertTrue(controller.canPoll(DOCUMENT_ID))
            assertNotNull(controller.startOperation(isResetOperation = false) { })
        }

    @Test
    fun `Given only a reset or only a stop, When reset work asks to start, Then it is refused`() =
        coroutineRule.runTest {
            // Given
            resetStatus.setResetting(true)

            // When
            val beforeTheStop = controller.startOperation(isResetOperation = true) { }
            resetStatus.setResetting(false)
            controller.stop()
            val outsideAReset = controller.startOperation(isResetOperation = true) { }

            // Then
            assertNull(beforeTheStop)
            assertNull(outsideAReset)
        }

    @Test
    fun `Given a stopped wallet in a reset, When its work asks to start, Then it waits for earlier work`() =
        coroutineRule.runTest {
            // Given
            val earlier = CompletableDeferred<Unit>()
            controller.startOperation(isResetOperation = false) { earlier.await() }
            resetStatus.setResetting(true)
            controller.stop()

            // When
            val beforeIdle = controller.startOperation(isResetOperation = true) { }
            earlier.complete(Unit)
            controller.awaitIdle()
            val ordinary = controller.startOperation(isResetOperation = false) { }
            val whenIdle = controller.startOperation(isResetOperation = true) { }

            // Then
            assertNull(beforeIdle)
            assertNull(ordinary)
            assertNotNull(whenIdle)
        }

    @Test
    fun `Given a reset that is not stopped yet, When ordinary work asks to start, Then it is refused`() =
        coroutineRule.runTest {
            // Given
            mockUnlockedSession()
            controller.setForeground(isForeground = true)
            resetStatus.setResetting(true)

            // When
            val refused = listOf(
                controller.startOperation(isResetOperation = false) { },
                controller.tryStartRemovingAllDocuments { },
            )

            // Then
            assertEquals(listOf(null, null), refused)
            assertFalse(controller.canPoll(DOCUMENT_ID))
        }

    @Test
    fun `Given removed documents and stopped operations, When the wallet is reset, Then the state starts over`() =
        coroutineRule.runTest {
            // Given
            controller.recordDeferredIssuance("unseen")
            controller.setRetryableDeferredFailure(documentId = "failed", failed = true)
            controller.recordRemoval(DOCUMENT_ID)
            controller.stop()

            // When
            controller.onWalletReset()

            // Then
            val state = controller.state.value
            assertFalse(state.isStopped)
            assertTrue(state.removedDocumentIds.isEmpty())
            assertTrue(state.failedDeferredDocumentIds.isEmpty())
            assertTrue(controller.unseenDeferredIssuanceIds.value.isEmpty())
            assertEquals(1L, state.walletGeneration)
        }

    private fun mockUnlockedSession() {
        whenever(sessionController.isUnlocked).thenReturn(true)
    }

    /** Emits [STARTED], then [COMPLETED] after [OPERATION_DURATION] of virtual time. */
    private fun operationFlow(): Flow<String> = flow {
        emit(STARTED)
        delay(OPERATION_DURATION)
        reachedCompletingState = true
        emit(COMPLETED)
    }

    private fun runCurrent() = coroutineRule.testScope.testScheduler.runCurrent()

    private fun advanceTimeBy(duration: Duration) =
        coroutineRule.testScope.testScheduler.advanceTimeBy(duration)

    private companion object {
        const val DOCUMENT_ID = "document"
        const val STARTED = "started"
        const val COMPLETED = "completed"
        val OPERATION_DURATION = 10.seconds
    }
}
