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
import eu.europa.ec.businesslogic.provider.UuidProvider
import eu.europa.ec.corelogic.model.CommunicationMethodDomain
import eu.europa.ec.corelogic.model.DpaContactDomain
import eu.europa.ec.corelogic.model.InteractingPartyDomain
import eu.europa.ec.corelogic.model.RecordedRegistrationCheckDomain
import eu.europa.ec.corelogic.model.TransactionLogDomain
import eu.europa.ec.corelogic.model.TransactionResultDomain
import eu.europa.ec.corelogic.util.mockedTransactionTime
import eu.europa.ec.eudi.rqes.core.RqesSigningRecord
import eu.europa.ec.eudi.wallet.transactionLogging.TransactionLogManager
import eu.europa.ec.eudi.wallet.transactionLogging.model.TransactionEntry
import eu.europa.ec.eudi.wallet.transactionLogging.model.TransactionResult
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDateTime

class TestWalletCoreTransactionRecordingController {

    @Mock
    private lateinit var uuidProvider: UuidProvider

    @Mock
    private lateinit var transactionLogManager: TransactionLogManager

    @Mock
    private lateinit var walletCoreTransactionLogController: WalletCoreTransactionLogController

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var logController: LogController

    private lateinit var controller: WalletCoreTransactionRecordingController

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(resourceProvider.genericErrorMessage()).thenReturn("generic")
        whenever(uuidProvider.provideUuid()).thenReturn("signing", "first", "second")
        controller = WalletCoreTransactionRecordingControllerImpl(
            uuidProvider = uuidProvider,
            transactionLogManager = transactionLogManager,
            walletCoreTransactionLogController = walletCoreTransactionLogController,
            resourceProvider = resourceProvider,
            logController = logController,
        )
    }

    @After
    fun after() {
        closeable.close()
    }

    @Test
    fun `Given two signed documents, When the signing completes, Then one entry is logged for each`() {
        // When
        controller.onSigningCompleted(mockedSigningRecord)

        // Then
        val entries = argumentCaptor<TransactionEntry>()
        verify(transactionLogManager, times(2)).log(entries.capture())
        assertEquals(
            listOf("first" to "contract.pdf", "second" to "annex.pdf"),
            entries.allValues.map { entry ->
                (entry as TransactionEntry.SigningSealing).transactionIdentifier to entry.fileName
            },
        )
        assertTrue(entries.allValues.all { it.transactionResult == TransactionResult.Completed })
    }

    @Test
    fun `Given the history cannot be written, When a signing completes, Then the signing is not affected`() {
        // Given
        val error = IllegalStateException("not logged")
        whenever(transactionLogManager.log(any())).thenThrow(error)

        // When
        controller.onSigningCompleted(mockedSigningRecord)

        // Then
        verify(logController).e("WalletCoreTransactionRecordingControllerImpl", error)
    }

    @Test
    fun `Given a cancelled signing, When its entry is logged, Then the cancellation goes on`() {
        // Given
        whenever(transactionLogManager.log(any())).thenThrow(CancellationException("cancelled"))

        // When
        assertThrows(CancellationException::class.java) {
            controller.onSigningCompleted(mockedSigningRecord)
        }

        // Then
        verify(logController, never()).e(any<String>(), any<Throwable>())
    }

    @Test
    fun `Given a data deletion request, When it is recorded, Then it is stored with its presentation`() =
        runBlocking {
            // Given
            mockRecording().thenReturn(true)

            // When
            val result = recordDataDeletionRequest()

            // Then
            assertEquals(RecordTransactionPartialState.Success, result)
            val entry = argumentCaptor<TransactionEntry>()
            verify(walletCoreTransactionLogController).recordPresentationAction(
                parentPresentationId = eq("presentation"),
                entry = entry.capture(),
                communicationMethod = eq(CommunicationMethodDomain.Website),
            )
            val request = entry.firstValue as TransactionEntry.DataDeletionRequest
            assertEquals("request", request.transactionIdentifier)
            assertEquals(mockedTransactionTime, request.time)
        }

    @Test
    fun `Given a report, When it is recorded, Then it is stored with its presentation`() =
        runBlocking {
            // Given
            mockRecording().thenReturn(true)

            // When
            val result = recordDpaReport()

            // Then
            assertEquals(RecordTransactionPartialState.Success, result)
            val entry = argumentCaptor<TransactionEntry>()
            verify(walletCoreTransactionLogController).recordPresentationAction(
                parentPresentationId = eq("presentation"),
                entry = entry.capture(),
                communicationMethod = eq(CommunicationMethodDomain.Phone),
            )
            val report = entry.firstValue as TransactionEntry.DPAReport
            assertEquals("report", report.transactionIdentifier)
            assertEquals(mockedTransactionTime, report.time)
        }

    @Test
    fun `Given the history refuses an action, When it is recorded, Then the generic error is returned`() =
        runBlocking {
            // Given
            mockRecording().thenReturn(false)

            // When
            val results = listOf(recordDataDeletionRequest(), recordDpaReport())

            // Then
            assertEquals(
                List(2) { RecordTransactionPartialState.Failure(errorMessage = "generic") },
                results,
            )
        }

    @Test
    fun `Given the history cannot be written, When an action is recorded, Then its error is returned`() =
        runBlocking {
            // Given
            mockRecording().thenThrow(IllegalStateException("not stored"))

            // When
            val results = listOf(recordDataDeletionRequest(), recordDpaReport())

            // Then
            assertEquals(
                List(2) { RecordTransactionPartialState.Failure(errorMessage = "not stored") },
                results,
            )
        }

    private suspend fun mockRecording() = whenever(
        walletCoreTransactionLogController.recordPresentationAction(any(), any(), any())
    )

    private suspend fun recordDataDeletionRequest() = controller.recordDataDeletionRequest(
        id = "request",
        time = mockedTransactionTime,
        presentation = mockedPresentation,
        communicationMethod = CommunicationMethodDomain.Website,
    )

    private suspend fun recordDpaReport() = controller.recordDpaReport(
        id = "report",
        time = mockedTransactionTime,
        parentPresentationId = mockedPresentation.id,
        authority = DpaContactDomain(name = null, country = null, contacts = emptyList()),
        communicationMethod = CommunicationMethodDomain.Phone,
    )

    private val mockedPresentation = TransactionLogDomain.Presentation(
        id = "presentation",
        time = LocalDateTime.of(2026, 9, 8, 12, 30),
        result = TransactionResultDomain.Completed,
        party = InteractingPartyDomain(
            name = null,
            identifier = null,
            contacts = emptyList(),
        ),
        partyType = null,
        intermediary = null,
        registration = null,
        claimsRequested = emptyList(),
        claimsPresented = emptyList(),
        transactionData = emptyList(),
        registrationCheck = RecordedRegistrationCheckDomain.Verified,
    )

    private val mockedSigningRecord = RqesSigningRecord(
        outcome = RqesSigningRecord.Outcome.Completed,
        certificateSerialNumber = null,
        documents = listOf("contract.pdf", "annex.pdf").map { fileName ->
            RqesSigningRecord.SignedDocument(label = fileName, dtbsr = null, sizeBytes = null)
        },
    )
}
