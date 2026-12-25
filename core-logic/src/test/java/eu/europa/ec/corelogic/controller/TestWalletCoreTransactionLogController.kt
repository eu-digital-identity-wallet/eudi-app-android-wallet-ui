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

import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.corelogic.model.CommunicationMethodDomain
import eu.europa.ec.corelogic.model.RecordedRegistrationCheckDomain
import eu.europa.ec.corelogic.model.RegistrationFailureReasonDomain
import eu.europa.ec.corelogic.model.TransactionLogDomain
import eu.europa.ec.corelogic.util.mockedTransactionTime
import eu.europa.ec.eudi.iso18013.transfer.TransferEvent
import eu.europa.ec.eudi.iso18013.transfer.response.RequestProcessor
import eu.europa.ec.eudi.wallet.dcapi.SelectedDocumentMismatchException
import eu.europa.ec.eudi.wallet.presentation.PresentationManager
import eu.europa.ec.eudi.wallet.registration.RegistrationCertificateResult
import eu.europa.ec.eudi.wallet.registration.RegistrationFailureReason
import eu.europa.ec.eudi.wallet.transactionLogging.DefaultTransactionLogManager
import eu.europa.ec.eudi.wallet.transactionLogging.model.MultiLangString
import eu.europa.ec.eudi.wallet.transactionLogging.model.TransactionEntry
import eu.europa.ec.eudi.wallet.transactionLogging.model.TransactionResult
import eu.europa.ec.eudi.wallet.transactionLogging.producers.presentation.PresentationLogBuilder
import eu.europa.ec.eudi.wallet.transactionLogging.producers.presentation.PresentationLogger
import eu.europa.ec.eudi.wallet.transactionLogging.toJson
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.storagelogic.dao.TransactionLogDao
import eu.europa.ec.storagelogic.model.TransactionLog
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argThat
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.multipaz.presentment.PresentmentSelection
import org.multipaz.securearea.KeyUnlockData
import java.util.Locale

class TestWalletCoreTransactionLogController {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val transactionLogDao: TransactionLogDao = mock()

    private val resourceProvider: ResourceProvider = mock()

    private val logController: LogController = mock()

    private val controllerScope = CoroutineScope(coroutineRule.testDispatcher + SupervisorJob())

    private lateinit var controller: WalletCoreTransactionLogControllerImpl

    @Before
    fun before() {
        whenever(resourceProvider.getLocale()).thenReturn(Locale.ENGLISH)
        controller = WalletCoreTransactionLogControllerImpl(
            transactionLogDao = transactionLogDao,
            resourceProvider = resourceProvider,
            transactionDataTypes = emptyList(),
            logController = logController,
            dispatcher = coroutineRule.testDispatcher,
            coroutineScope = controllerScope,
        )
    }

    @After
    fun after() {
        controllerScope.cancel()
    }

    @Test
    fun `Given Wallet Core logged a new presentation, When its request arrives, Then the registration check is recorded for that entry`() =
        coroutineRule.runTest {
            // Given
            val request = processedRequest(registration = notBound)
            val entry = loggedEntryFor(request)

            // When
            controller.log(entry)
            controller.onTransferEvent(TransferEvent.RequestReceived(request, mock()))
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(transactionLogDao).recordRegistrationCheck(
                identifier = entry.transactionIdentifier,
                check = "NOT_VERIFIED",
                failureReason = "NOT_BOUND_TO_REQUESTER",
            )
        }

    @Test
    fun `Given a request without a registration evaluation, When it arrives, Then it is recorded as not evaluated`() =
        coroutineRule.runTest {
            // Given
            val request = processedRequest(registration = null)
            val entry = loggedEntryFor(request)

            // When
            controller.log(entry)
            controller.onTransferEvent(TransferEvent.RequestReceived(request, mock()))
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(transactionLogDao).recordRegistrationCheck(
                identifier = entry.transactionIdentifier,
                check = "NOT_EVALUATED",
                failureReason = null,
            )
        }

    @Test
    fun `Given the logged entry names another relying party, When the request arrives, Then nothing is recorded`() =
        coroutineRule.runTest {
            // Given
            val request = processedRequest(registration = notBound)
            val entry = loggedEntryFor(request).copy(
                interactingPartyName = MultiLangString(lang = "en", content = "Another party"),
            )

            // When
            controller.log(entry)
            controller.onTransferEvent(TransferEvent.RequestReceived(request, mock()))
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(transactionLogDao, never()).recordRegistrationCheck(any(), any(), anyOrNull())
        }

    @Test
    fun `Given only a later write of an entry already seen, When a request arrives, Then nothing is recorded for it`() =
        coroutineRule.runTest {
            // Given
            val first = processedRequest(registration = notBound)
            val entry = loggedEntryFor(first)
            controller.log(entry)
            controller.onTransferEvent(TransferEvent.RequestReceived(first, mock()))

            // When
            controller.log(entry.copy(listOfClaimsPresented = emptyList()))
            controller.onTransferEvent(TransferEvent.RequestReceived(first, mock()))
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(transactionLogDao).recordRegistrationCheck(any(), any(), anyOrNull())
        }

    @Test
    fun `Given a request that could not be processed, When it arrives, Then the pending entry is dropped`() =
        coroutineRule.runTest {
            // Given
            val entry = loggedEntryFor(processedRequest(registration = notBound))
            controller.log(entry)

            // When
            controller.onTransferEvent(
                TransferEvent.RequestReceived(
                    RequestProcessor.ProcessedRequest.Failure(IllegalStateException("unreadable")),
                    mock(),
                )
            )
            controller.onTransferEvent(
                TransferEvent.RequestReceived(processedRequest(registration = notBound), mock())
            )
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(transactionLogDao, never()).recordRegistrationCheck(any(), any(), anyOrNull())
        }

    /**
     * The document picked in Android does not fit the request, but another one does. Wallet Core
     * writes an entry for it, which gets the registration check of that request.
     */
    @Test
    fun `Given a picked document that does not fit the request, When the request arrives, Then the registration check is recorded`() =
        coroutineRule.runTest {
            // Given
            val alternatives = processedRequest(registration = notBound)
            val entry = loggedEntryFor(alternatives)
            val mismatch = SelectedDocumentMismatchException(alternatives = alternatives)

            // When
            controller.log(entry)
            controller.onTransferEvent(
                TransferEvent.RequestReceived(
                    RequestProcessor.ProcessedRequest.Failure(mismatch),
                    mock(),
                )
            )
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(transactionLogDao).recordRegistrationCheck(
                identifier = entry.transactionIdentifier,
                check = "NOT_VERIFIED",
                failureReason = "NOT_BOUND_TO_REQUESTER",
            )
        }

    @Test
    fun `Given Wallet Core's own presentation logger registered first, When a request arrives, Then the check lands on the entry it wrote`() =
        coroutineRule.runTest {
            // Given
            val listeners = mutableListOf<TransferEvent.Listener>()
            val presentationManager: PresentationManager = mock {
                on { addTransferEventListener(any()) } doAnswer { invocation ->
                    listeners.add(invocation.getArgument(0))
                    invocation.mock as PresentationManager
                }
            }
            PresentationLogger(
                delegate = presentationManager,
                transactionLogManager = DefaultTransactionLogManager(controller),
            )
            listeners.add(controller)
            val event =
                TransferEvent.RequestReceived(processedRequest(registration = notBound), mock())

            // When
            listeners.forEach { listener -> listener.onTransferEvent(event) }
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            val stored = argumentCaptor<TransactionLog>()
            verify(transactionLogDao, atLeastOnce()).store(stored.capture())
            assertEquals(2, listeners.size)
            verify(transactionLogDao).recordRegistrationCheck(
                identifier = eq(stored.firstValue.identifier),
                check = eq("NOT_VERIFIED"),
                failureReason = eq("NOT_BOUND_TO_REQUESTER"),
            )
        }

    @Test
    fun `Given two new entries written before either request is seen, When the requests arrive, Then neither check is recorded`() =
        coroutineRule.runTest {
            // Given
            val first = processedRequest(registration = null)
            val second = processedRequest(registration = notBound)
            controller.log(loggedEntryFor(first))
            controller.log(loggedEntryFor(second))

            // When
            controller.onTransferEvent(TransferEvent.RequestReceived(first, mock()))
            controller.onTransferEvent(TransferEvent.RequestReceived(second, mock()))

            val third = processedRequest(registration = notBound)
            val entry = loggedEntryFor(third)
            controller.log(entry)
            controller.onTransferEvent(TransferEvent.RequestReceived(third, mock()))
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(transactionLogDao, times(1)).recordRegistrationCheck(any(), any(), anyOrNull())
            verify(transactionLogDao).recordRegistrationCheck(
                identifier = entry.transactionIdentifier,
                check = "NOT_VERIFIED",
                failureReason = "NOT_BOUND_TO_REQUESTER",
            )
        }

    @Test
    fun `Given a stored presentation with a recorded check, When the history is read, Then the entry carries that check`() =
        coroutineRule.runTest {
            // Given
            controller.log(loggedEntryFor(processedRequest(registration = notBound)))
            coroutineRule.testScope.advanceUntilIdle()
            val stored = argumentCaptor<TransactionLog>()
            verify(transactionLogDao).store(stored.capture())
            whenever(transactionLogDao.retrieveAll()).thenReturn(
                listOf(
                    stored.firstValue.copy(
                        registrationCheck = "NOT_VERIFIED",
                        registrationFailureReason = "EXPIRED",
                    )
                )
            )

            // When
            val presentation =
                controller.getTransactionLogs().single() as TransactionLogDomain.Presentation

            // Then
            assertEquals(
                RecordedRegistrationCheckDomain.NotVerified(reason = RegistrationFailureReasonDomain.EXPIRED),
                presentation.registrationCheck,
            )
        }

    /**
     * 1. The history cannot be written: neither the entry nor its registration check.
     *
     * Expected result:
     * Both failures are logged and the presentation goes on.
     */
    @Test
    fun `Given the history cannot be written, When a presentation is logged, Then each failure is logged`() =
        coroutineRule.runTest {
            // Given
            val request = processedRequest(registration = notBound)
            val storeError = IllegalStateException("store")
            val checkError = IllegalStateException("check")
            whenever(transactionLogDao.store(any())).thenThrow(storeError)
            whenever(transactionLogDao.recordRegistrationCheck(any(), any(), anyOrNull()))
                .thenThrow(checkError)

            // When
            controller.log(loggedEntryFor(request))
            controller.onTransferEvent(TransferEvent.RequestReceived(request, mock()))
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(logController).e("WalletCoreTransactionLogControllerImpl", storeError)
            verify(logController).e("WalletCoreTransactionLogControllerImpl", checkError)
        }

    @Test
    fun `Given a stored presentation, When an action is recorded for it, Then the action is stored with it`() =
        coroutineRule.runTest {
            // Given
            storePresentation()

            // When
            val isRecorded = controller.recordPresentationAction(
                parentPresentationId = PRESENTATION_ID,
                entry = mockedReport,
                communicationMethod = CommunicationMethodDomain.Email,
            )

            // Then
            assertTrue(isRecorded)
            verify(transactionLogDao).store(mockedStoredReport)
        }

    @Test
    fun `Given no stored presentation, When an action is recorded for it, Then nothing is stored`() =
        coroutineRule.runTest {
            // When
            val isRecorded = controller.recordPresentationAction(
                parentPresentationId = PRESENTATION_ID,
                entry = mockedReport,
                communicationMethod = CommunicationMethodDomain.Email,
            )

            // Then
            assertFalse(isRecorded)
            verify(transactionLogDao, never()).store(any())
        }

    @Test
    fun `Given an entry that is not a presentation, When an action is recorded for it, Then nothing is stored`() =
        coroutineRule.runTest {
            // Given
            whenever(transactionLogDao.retrieve(PRESENTATION_ID)).thenReturn(
                mockedStoredReport.copy(identifier = PRESENTATION_ID)
            )

            // When
            val isRecorded = controller.recordPresentationAction(
                parentPresentationId = PRESENTATION_ID,
                entry = mockedReport,
                communicationMethod = CommunicationMethodDomain.Email,
            )

            // Then
            assertFalse(isRecorded)
            verify(transactionLogDao, never()).store(any())
        }

    @Test
    fun `Given an action without its presentation, When Wallet Core logs it, Then nothing is stored`() =
        coroutineRule.runTest {
            // When
            controller.log(mockedReport)
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(transactionLogDao, never()).store(any())
        }

    /**
     * 1. An action is stored and the same action is recorded again.
     *
     * Expected result:
     * It counts as recorded and the stored one is not written again.
     */
    @Test
    fun `Given a stored action, When the same one is recorded again, Then it is not rewritten`() =
        coroutineRule.runTest {
            // Given
            storePresentation()
            whenever(transactionLogDao.retrieve(mockedStoredReport.identifier))
                .thenReturn(mockedStoredReport)

            // When
            val isRecorded = controller.recordPresentationAction(
                parentPresentationId = PRESENTATION_ID,
                entry = mockedReport,
                communicationMethod = CommunicationMethodDomain.Email,
            )

            // Then
            assertTrue(isRecorded)
            verify(transactionLogDao, never()).store(any())
        }

    /**
     * 1. An action is stored.
     * 2. It is recorded again with other content, with another presentation and with another
     * method.
     *
     * Expected result:
     * Each attempt is refused and the stored one is not written again.
     */
    @Test
    fun `Given a stored action, When a different one is recorded under its ID, Then it is refused`() =
        coroutineRule.runTest {
            // Given
            storePresentation()
            whenever(transactionLogDao.retrieve(mockedStoredReport.identifier))
                .thenReturn(mockedStoredReport)

            // When
            val results = listOf(
                controller.recordPresentationAction(
                    parentPresentationId = PRESENTATION_ID,
                    entry = mockedReport.copy(
                        dpaName = MultiLangString(lang = "en", content = "Another authority"),
                    ),
                    communicationMethod = CommunicationMethodDomain.Email,
                ),
                controller.recordPresentationAction(
                    parentPresentationId = "another-presentation",
                    entry = mockedReport,
                    communicationMethod = CommunicationMethodDomain.Email,
                ),
                controller.recordPresentationAction(
                    parentPresentationId = PRESENTATION_ID,
                    entry = mockedReport,
                    communicationMethod = CommunicationMethodDomain.Phone,
                ),
            )

            // Then
            assertEquals(listOf(false, false, false), results)
            verify(transactionLogDao, never()).store(any())
        }

    @Test
    fun `Given the history cannot be written, When an action is recorded, Then the caller gets the error`() =
        coroutineRule.runTest {
            // Given
            storePresentation()
            whenever(transactionLogDao.store(any())).thenThrow(IllegalStateException("store"))

            // When
            val result = runCatching {
                controller.recordPresentationAction(
                    parentPresentationId = PRESENTATION_ID,
                    entry = mockedReport,
                    communicationMethod = CommunicationMethodDomain.Email,
                )
            }

            // Then
            assertEquals("store", result.exceptionOrNull()?.message)
        }

    @Test
    fun `Given a write that failed, When another entry is logged, Then it is stored`() =
        coroutineRule.runTest {
            // Given
            val failing = loggedEntryFor(processedRequest(registration = null))
            val next = loggedEntryFor(processedRequest(registration = null))
            whenever(
                transactionLogDao.store(argThat { identifier == failing.transactionIdentifier })
            )
                .thenThrow(IllegalStateException("store"))

            // When
            controller.log(failing)
            controller.log(next)
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(transactionLogDao).store(
                argThat { identifier == next.transactionIdentifier }
            )
        }

    /**
     * 1. A write is queued and takes a while.
     * 2. The same entry is deleted, and then the whole history.
     *
     * Expected result:
     * Each deletion runs after the write, so the write cannot bring the entry back.
     */
    @Test
    fun `Given a slow write, When its entry and the history are deleted, Then they wait for the write`() =
        coroutineRule.runTest {
            // Given
            val entry = loggedEntryFor(processedRequest(registration = null))
            val writeGate = CompletableDeferred<Unit>()
            whenever(transactionLogDao.store(any())).doSuspendableAnswer { writeGate.await() }
            controller.log(entry)
            val deletion = launch { controller.deleteTransactionLog(entry.transactionIdentifier) }
            coroutineRule.testScope.runCurrent()
            val deletionOfAll = launch { controller.deleteAllTransactionLogs() }
            coroutineRule.testScope.runCurrent()
            verify(transactionLogDao, never()).delete(any())
            verify(transactionLogDao, never()).deleteAll()

            // When
            writeGate.complete(Unit)
            joinAll(deletion, deletionOfAll)

            // Then
            inOrder(transactionLogDao) {
                verify(transactionLogDao).store(any())
                verify(transactionLogDao).delete(entry.transactionIdentifier)
                verify(transactionLogDao).deleteAll()
            }
        }

    @Test
    fun `Given a history nobody changed, When its revision is read again, Then it is the same`() =
        coroutineRule.runTest {
            // Given
            whenever(transactionLogDao.retrieveAll()).thenReturn(emptyList())
            val revision = controller.getTransactionLogRevision()

            // When
            controller.getTransactionLogs()
            controller.getTransactionLog(PRESENTATION_ID)

            // Then
            assertEquals(revision, controller.getTransactionLogRevision())
        }

    /** The caller of a deletion or an action reads the history again as soon as it has returned. */
    @Test
    fun `Given each change of the history, When it has ended, Then the revision is a new one`() =
        coroutineRule.runTest {
            // Given
            storePresentation()
            val request = processedRequest(registration = notBound)
            val changes: List<suspend () -> Unit> = listOf(
                { controller.log(loggedEntryFor(request)) },
                { controller.onTransferEvent(TransferEvent.RequestReceived(request, mock())) },
                {
                    controller.recordPresentationAction(
                        parentPresentationId = PRESENTATION_ID,
                        entry = mockedReport,
                        communicationMethod = CommunicationMethodDomain.Email,
                    )
                },
                { controller.deleteTransactionLog(PRESENTATION_ID) },
                { controller.deleteAllTransactionLogs() },
            )

            // When
            val revisions = listOf(controller.getTransactionLogRevision()) + changes.map { change ->
                change()
                coroutineRule.testScope.advanceUntilIdle()
                controller.getTransactionLogRevision()
            }

            // Then
            assertEquals(revisions.size, revisions.toSet().size)
        }

    /** Otherwise the caller could take the old list for a current one. */
    @Test
    fun `Given a deletion, When its caller goes on, Then the revision is already a new one`() =
        coroutineRule.runTest {
            // Given
            val revision = controller.getTransactionLogRevision()

            // When
            controller.deleteTransactionLog(PRESENTATION_ID)

            // Then
            assertNotEquals(revision, controller.getTransactionLogRevision())
        }

    /** It may have reached the database before it failed. */
    @Test
    fun `Given a write that fails, When it has ended, Then the revision is a new one`() =
        coroutineRule.runTest {
            // Given
            whenever(transactionLogDao.store(any())).thenThrow(IllegalStateException("Database"))
            val revision = controller.getTransactionLogRevision()

            // When
            controller.log(loggedEntryFor(processedRequest(registration = null)))
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            assertNotEquals(revision, controller.getTransactionLogRevision())
        }

    @Test
    fun `Given a slow write, When the revision is read, Then it changes only once the entry is stored`() =
        coroutineRule.runTest {
            // Given
            val writeGate = CompletableDeferred<Unit>()
            whenever(transactionLogDao.store(any())).doSuspendableAnswer { writeGate.await() }
            val revision = controller.getTransactionLogRevision()

            // When
            controller.log(loggedEntryFor(processedRequest(registration = null)))
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            assertEquals(revision, controller.getTransactionLogRevision())

            // When
            writeGate.complete(Unit)
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            assertNotEquals(revision, controller.getTransactionLogRevision())
        }

    @Test
    fun `Given a stored presentation, When Wallet Core logs its outcome, Then the entry is written again`() =
        coroutineRule.runTest {
            // Given
            val entry = storePresentation()
            val completed = entry.copy(transactionResult = TransactionResult.Completed)

            // When
            controller.log(completed)
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(transactionLogDao).store(
                TransactionLog(
                    identifier = PRESENTATION_ID,
                    value = completed.toJson(),
                    parentPresentationId = null,
                    communicationMethod = null,
                )
            )
        }

    private val notBound = RegistrationCertificateResult.Failed(
        reason = RegistrationFailureReason.NOT_BOUND_TO_REQUESTER,
    )

    /** A processed request whose registration evaluation is [registration]. */
    private fun processedRequest(
        registration: RegistrationCertificateResult?,
    ): RequestProcessor.ProcessedRequest.Success =
        object : RequestProcessor.ProcessedRequest.Success(
            presentmentData = mock(),
            requester = mock(),
            trustMetadata = null,
            wrpRegistration = registration,
        ) {
            override suspend fun generateResponse(
                selection: PresentmentSelection,
                keyUnlockData: Map<String, KeyUnlockData>,
            ) = error("not used")
        }

    /** Lets the history hold a presentation under [PRESENTATION_ID] and returns its entry. */
    private suspend fun storePresentation(): TransactionEntry.Presentation {
        val entry = loggedEntryFor(processedRequest(registration = null))
            .copy(transactionIdentifier = PRESENTATION_ID)
        whenever(transactionLogDao.retrieve(PRESENTATION_ID)).thenReturn(
            TransactionLog(
                identifier = PRESENTATION_ID,
                value = entry.toJson(),
                parentPresentationId = null,
                communicationMethod = null,
            )
        )
        return entry
    }

    private val mockedReport = TransactionEntry.DPAReport(
        transactionIdentifier = "report",
        time = mockedTransactionTime,
        transactionResult = TransactionResult.Completed,
        dpaName = MultiLangString(lang = "en", content = "Authority"),
    )

    private val mockedStoredReport = TransactionLog(
        identifier = "report",
        value = mockedReport.toJson(),
        parentPresentationId = PRESENTATION_ID,
        communicationMethod = "email",
    )

    /** The entry Wallet Core writes when [request] arrives. */
    private fun loggedEntryFor(request: RequestProcessor.ProcessedRequest): TransactionEntry.Presentation {
        val builder = PresentationLogBuilder()
        return builder.withRelyingParty(builder.createEmptyPresentationLog(), request)
    }

    private companion object {
        const val PRESENTATION_ID = "presentation"
    }
}
