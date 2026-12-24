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

package eu.europa.ec.corelogic.worker

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import eu.europa.ec.authenticationlogic.controller.authentication.DeviceAuthenticationResult
import eu.europa.ec.authenticationlogic.model.BiometricCrypto
import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.corelogic.controller.IssueDocumentsPartialState
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.util.CoreActions
import eu.europa.ec.corelogic.util.mockedDeferredDocumentData
import eu.europa.ec.eudi.wallet.document.CreateDocumentSettings.CredentialPolicy
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.storagelogic.dao.DeferredDocumentScheduleDao
import eu.europa.ec.storagelogic.dao.FailedReIssuedDocumentDao
import eu.europa.ec.storagelogic.model.FailedReIssuedDocument
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeast
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.multipaz.credential.SecureAreaBoundCredential
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.toJavaInstant

@RunWith(RobolectricTestRunner::class)
class TestReIssuanceWorkManager {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var failedReIssuedDocumentDao: FailedReIssuedDocumentDao

    @Mock
    private lateinit var deferredScheduleDao: DeferredDocumentScheduleDao

    @Mock
    private lateinit var walletCoreDocumentsController: WalletCoreDocumentsController

    @Mock
    private lateinit var logController: LogController

    private lateinit var closeable: AutoCloseable

    private val document: IssuedDocument = mock {
        on { id } doReturn "revoked-document"
    }

    private val dueDocument: IssuedDocument = mock {
        on { id } doReturn "due-document"
        on { credentialPolicy } doReturn CredentialPolicy.OnceOnly()
        on { getCredentials() } doReturn emptyList()
    }

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        runBlocking {
            whenever(deferredScheduleDao.hasPendingReplacement(dueDocument.id)).thenReturn(false)
        }
    }

    @After
    fun after() {
        closeable.close()
    }

    @Test
    fun `Given a revoked document, When the worker runs, Then it is not re-issued`() {
        coroutineRule.runTest {
            // Given
            whenever(walletCoreDocumentsController.getAllIssuedDocuments()).thenReturn(
                listOf(
                    document
                )
            )
            whenever(walletCoreDocumentsController.isDocumentRevoked(document.id)).thenReturn(true)

            // When
            runWorker()

            // Then
            verify(walletCoreDocumentsController).getAllIssuedDocuments()
            verify(walletCoreDocumentsController).isDocumentRevoked(document.id)
            verifyNoMoreInteractions(walletCoreDocumentsController)
        }
    }

    @Test
    fun `Given a re-issuance in progress, When the worker is cancelled, Then it holds its lock until the outcome arrives`() {
        coroutineRule.runTest {
            // Given
            val outcome = CompletableDeferred<IssueDocumentsPartialState>()
            whenever(walletCoreDocumentsController.getAllIssuedDocuments()).thenReturn(
                listOf(
                    dueDocument
                )
            )
            whenever(walletCoreDocumentsController.isDocumentRevoked(dueDocument.id)).thenReturn(
                false
            )
            whenever(walletCoreDocumentsController.reIssueDocument(any(), any(), any(), any()))
                .thenReturn(flow { emit(outcome.await()) })

            // When
            val work = coroutineRule.testScope.launch { runWorker() }
            coroutineRule.testScope.runCurrent()
            work.cancel()
            coroutineRule.testScope.runCurrent()

            // Then
            assertTrue(ReIssuanceWorkManager.runLock.isLocked)

            // When
            outcome.complete(IssueDocumentsPartialState.Failure(errorMessage = "error"))
            work.join()

            // Then
            assertFalse(ReIssuanceWorkManager.runLock.isLocked)
        }
    }

    /**
     * 1. Automatic Reissuance requires the user to unlock the document key.
     * 2. Core delivers its terminal failure after acknowledging cancellation.
     *
     * Expected result:
     * The worker cancels authentication once, waits for the outcome and records the original ID.
     */
    @Test
    fun `Given automatic Reissuance needs authentication, When the worker runs, Then it cancels and waits for the failure`() {
        coroutineRule.runTest {
            // Given
            val cancelAuthentication: () -> Unit = mock()
            val outcome = CompletableDeferred<IssueDocumentsPartialState>()
            whenever(walletCoreDocumentsController.getAllIssuedDocuments())
                .thenReturn(listOf(dueDocument))
            whenever(walletCoreDocumentsController.isDocumentRevoked(dueDocument.id)).thenReturn(
                false
            )
            whenever(
                walletCoreDocumentsController.reIssueDocument(
                    documentId = dueDocument.id,
                    issuerId = "",
                    allowAuthorizationFallback = false,
                )
            ).thenReturn(
                flow {
                    emit(
                        IssueDocumentsPartialState.UserAuthRequired(
                            crypto = BiometricCrypto(cryptoObject = null),
                            resultHandler = DeviceAuthenticationResult(
                                onAuthenticationError = cancelAuthentication,
                            ),
                        )
                    )
                    emit(outcome.await())
                }
            )

            // When
            val work = coroutineRule.testScope.async { runWorker() }
            coroutineRule.testScope.runCurrent()
            val waitingForOutcome = ReIssuanceWorkManager.runLock.isLocked
            outcome.complete(IssueDocumentsPartialState.Failure(errorMessage = "Cancelled"))
            val result = work.await()

            // Then
            verify(cancelAuthentication).invoke()
            assertTrue(waitingForOutcome)
            assertFalse(ReIssuanceWorkManager.runLock.isLocked)
            assertEquals(ListenableWorker.Result.success(), result)
            verify(failedReIssuedDocumentDao).storeAll(
                listOf(FailedReIssuedDocument(dueDocument.id))
            )
        }
    }

    /**
     * A persisted replacement is still active after an ordinary failure or a process restart.
     */
    @Test
    fun `Given a due original with an active replacement, When automatic Reissuance runs, Then it skips without recording failure`() =
        coroutineRule.runTest {
            // Given
            whenever(walletCoreDocumentsController.getAllIssuedDocuments()).thenReturn(
                listOf(
                    dueDocument
                )
            )
            whenever(walletCoreDocumentsController.isDocumentRevoked(dueDocument.id)).thenReturn(
                false
            )
            whenever(deferredScheduleDao.hasPendingReplacement(dueDocument.id)).thenReturn(true)

            // When
            val result = runWorker()

            // Then
            assertEquals(ListenableWorker.Result.success(), result)
            verify(walletCoreDocumentsController, never()).reIssueDocument(
                any(),
                any(),
                any(),
                any()
            )
            verify(failedReIssuedDocumentDao, never()).storeAll(any())
        }

    /**
     * 1. Two originals are due for automatic Reissuance. Only the first has an active replacement.
     * 2. On the next run the first replacement has stopped polling and the second original has an
     *    active one.
     *
     * Expected result:
     * Each run submits only the original that is eligible at that time. Skips leave no failure
     * record.
     */
    @Test
    fun `Given two due originals, When their active replacements change between runs, Then the worker checks each original again`() =
        coroutineRule.runTest {
            // Given
            val otherOriginal = mock<IssuedDocument> {
                on { id } doReturn "other-original"
                on { credentialPolicy } doReturn CredentialPolicy.OnceOnly()
                on { getCredentials() } doReturn emptyList()
            }
            val originals = listOf(dueDocument, otherOriginal)
            whenever(walletCoreDocumentsController.getAllIssuedDocuments()).thenReturn(originals)
            whenever(deferredScheduleDao.hasPendingReplacement(dueDocument.id)).thenReturn(
                true,
                false
            )
            whenever(deferredScheduleDao.hasPendingReplacement(otherOriginal.id)).thenReturn(
                false,
                true
            )
            originals.forEach { original ->
                whenever(walletCoreDocumentsController.isDocumentRevoked(original.id)).thenReturn(
                    false
                )
                whenever(walletCoreDocumentsController.getDocumentById(original.id)).thenReturn(
                    original
                )
                val replacement =
                    mapOf("replacement-${original.id}" to mockedDeferredDocumentData.formatType)
                whenever(
                    walletCoreDocumentsController.reIssueDocument(
                        original.id,
                        "",
                        allowAuthorizationFallback = false
                    )
                )
                    .thenReturn(flowOf(IssueDocumentsPartialState.DeferredSuccess(replacement)))
            }

            // When
            val firstRun = runWorker()

            // Then
            assertEquals(ListenableWorker.Result.success(), firstRun)
            verify(walletCoreDocumentsController).reIssueDocument(
                otherOriginal.id,
                "",
                allowAuthorizationFallback = false
            )
            verify(walletCoreDocumentsController, never()).reIssueDocument(
                dueDocument.id,
                "",
                allowAuthorizationFallback = false
            )

            // When
            val nextRun = runWorker()

            // Then
            assertEquals(ListenableWorker.Result.success(), nextRun)
            verify(walletCoreDocumentsController).reIssueDocument(
                dueDocument.id,
                "",
                allowAuthorizationFallback = false
            )
            verify(walletCoreDocumentsController).reIssueDocument(
                otherOriginal.id,
                "",
                allowAuthorizationFallback = false
            )
            verify(failedReIssuedDocumentDao, never()).storeAll(any())
        }

    /**
     * 1. The first due document cannot be re-issued and the second is replaced.
     * 2. Reading the third one fails, which ends the run.
     *
     * Expected result:
     * The run fails and is logged. The failed document is recorded without touching the records of
     * documents this run did not reach, and the screens are told about the replaced one.
     */
    @Test
    fun `Given a run that stops with an error, When the worker ends, Then the outcomes gathered are stored and announced`() =
        coroutineRule.runTest {
            // Given
            val error = IllegalStateException("unreadable")
            givenFailedAndReplacedDocumentsBefore { throw error }

            // When
            val result = runWorker()

            // Then
            assertEquals(ListenableWorker.Result.failure(), result)
            verify(logController).e("ReIssuanceWorkManager", error)
            verifyGatheredOutcomes()
        }

    @Test
    fun `Given a cancelled run, When the worker ends, Then the cancellation is passed on and the outcomes are kept`() =
        coroutineRule.runTest {
            // Given
            givenFailedAndReplacedDocumentsBefore { throw CancellationException("stopped") }

            // When
            val thrown = runCatching { runWorker() }.exceptionOrNull()

            // Then
            assertTrue(thrown is CancellationException)
            verifyNoInteractions(logController)
            verifyGatheredOutcomes()
        }

    @Test
    fun `Given a failed document that cannot be recorded, When the worker ends, Then the replaced one is still announced`() =
        coroutineRule.runTest {
            // Given
            val error = IllegalStateException("not writable")
            givenFailedAndReplacedDocumentsBefore { true }
            whenever(failedReIssuedDocumentDao.storeAll(any())).thenThrow(error)

            // When
            val result = runWorker()

            // Then
            assertEquals(ListenableWorker.Result.failure(), result)
            verify(logController).e(eq("ReIssuanceWorkManager"), any<IllegalStateException>())
            verifyReplacedDocumentIsAnnounced()
        }

    /**
     * 1. Two documents are at the limit their policy sets and one is just above it.
     * 2. Two others have no limit: one is still valid and the other one has expired.
     *
     * Expected result:
     * Those at their limit and the expired one are re-issued.
     */
    @Test
    fun `Given policies with a lifetime limit, When the worker runs, Then the documents at the limit are re-issued`() =
        coroutineRule.runTest {
            // Given
            val limit = 2.days
            val documents = listOf(
                mockedDocument("limited-due", CredentialPolicy.LimitedTime(limit), limit - 1.hours),
                mockedDocument("limited", CredentialPolicy.LimitedTime(limit), limit + 1.hours),
                mockedDocument(
                    documentId = "rotating-due",
                    policy = CredentialPolicy.RotatingBatch(
                        numberOfCredentials = 3,
                        reissueTriggerLifetimeLeft = limit,
                    ),
                    lifetimeLeft = limit - 1.hours,
                ),
                mockedDocument("no-limit", CredentialPolicy.LimitedTime(), 1.hours),
                mockedDocument("expired", CredentialPolicy.RotatingBatch(), lifetimeLeft = null),
            )

            // When
            val reIssued = runWorkerWith(documents)

            // Then
            assertEquals(listOf("limited-due", "rotating-due", "expired"), reIssued)
        }

    /**
     * 1. The policy asks for new copies once two unused ones are left.
     * 2. One document has three valid copies, one has two, and one has two among expired copies and
     *    copies that are not valid yet.
     * 3. Two others have no limit: one has a valid copy left and the other one an expired copy.
     *
     * Expected result:
     * Only valid copies count, so the second, the third and the last document are re-issued.
     */
    @Test
    fun `Given copies that are used once, When the worker runs, Then the documents with few valid ones are re-issued`() =
        coroutineRule.runTest {
            // Given
            val valid = mockedCredential(validFrom = -1.days, validUntil = 1.days)
            val expired = mockedCredential(validFrom = -2.days, validUntil = -1.days)
            val notYetValid = mockedCredential(validFrom = 1.days, validUntil = 2.days)
            val policy =
                CredentialPolicy.OnceOnly(numberOfCredentials = 5, reissueTriggerUnused = 2)
            val documents = listOf(
                mockedDocument("three-left", policy, listOf(valid, valid, valid)),
                mockedDocument("two-left", policy, listOf(valid, valid)),
                mockedDocument("few-valid", policy, listOf(valid, expired, valid, notYetValid)),
                mockedDocument("no-limit", CredentialPolicy.OnceOnly(), listOf(valid)),
                mockedDocument("none-valid", CredentialPolicy.OnceOnly(), listOf(expired)),
            )

            // When
            val reIssued = runWorkerWith(documents)

            // Then
            assertEquals(listOf("two-left", "few-valid", "none-valid"), reIssued)
        }

    @Test
    fun `Given a deferred replacement, When the worker ends, Then only the documents list is told`() =
        coroutineRule.runTest {
            // Given
            whenever(walletCoreDocumentsController.getDocumentById(dueDocument.id))
                .thenReturn(dueDocument)

            // When
            runWorkerWith(
                documents = listOf(dueDocument),
                outcome = IssueDocumentsPartialState.DeferredSuccess(
                    deferredDocuments = mapOf(
                        "replacement" to mockedDeferredDocumentData.formatType,
                    ),
                ),
            )

            // Then
            assertEquals(
                listOf(CoreActions.RE_ISSUANCE_WORK_REFRESH_ACTION),
                shadowOf(RuntimeEnvironment.getApplication()).broadcastIntents.map { it.action },
            )
        }

    @Test
    fun `Given no document is due, When the worker ends, Then no screen is told and the old failures go`() =
        coroutineRule.runTest {
            // Given
            val document = mockedDocument("valid", CredentialPolicy.LimitedTime(1.days), 30.days)

            // When
            runWorkerWith(listOf(document))

            // Then
            assertTrue(shadowOf(RuntimeEnvironment.getApplication()).broadcastIntents.isEmpty())
            verify(failedReIssuedDocumentDao).deleteAll()
            verify(failedReIssuedDocumentDao, never()).storeAll(any())
        }

    /** Runs the worker once on [documents] and returns the IDs of those it re-issues. */
    private suspend fun runWorkerWith(
        documents: List<IssuedDocument>,
        outcome: IssueDocumentsPartialState = IssueDocumentsPartialState.Failure("error"),
    ): List<String> {
        whenever(walletCoreDocumentsController.getAllIssuedDocuments()).thenReturn(documents)
        whenever(walletCoreDocumentsController.isDocumentRevoked(any())).thenReturn(false)
        whenever(deferredScheduleDao.hasPendingReplacement(any())).thenReturn(false)
        whenever(walletCoreDocumentsController.reIssueDocument(any(), any(), any(), any()))
            .thenReturn(flowOf(outcome))

        assertEquals(ListenableWorker.Result.success(), runWorker())

        return argumentCaptor<String>().apply {
            verify(walletCoreDocumentsController, atLeast(0))
                .reIssueDocument(capture(), any(), any(), any())
        }.allValues
    }

    /** A document that fails, one that is replaced, and a last one whose lookup runs [onLast]. */
    private suspend fun givenFailedAndReplacedDocumentsBefore(onLast: () -> Boolean) {
        val replaced = dueDocument("replaced")
        val last = dueDocument("last")
        val documents = listOf(dueDocument, replaced, last)
        whenever(walletCoreDocumentsController.getAllIssuedDocuments()).thenReturn(documents)
        documents.forEach { document ->
            whenever(walletCoreDocumentsController.isDocumentRevoked(document.id)).thenReturn(false)
        }
        whenever(deferredScheduleDao.hasPendingReplacement(replaced.id)).thenReturn(false)
        whenever(deferredScheduleDao.hasPendingReplacement(last.id)).thenAnswer { onLast() }
        whenever(
            walletCoreDocumentsController.reIssueDocument(
                dueDocument.id,
                "",
                allowAuthorizationFallback = false
            )
        ).thenReturn(flowOf(IssueDocumentsPartialState.Failure(errorMessage = "error")))
        whenever(
            walletCoreDocumentsController.reIssueDocument(
                replaced.id,
                "",
                allowAuthorizationFallback = false
            )
        ).thenReturn(flowOf(IssueDocumentsPartialState.Success(documentIds = listOf("new"))))
    }

    private suspend fun verifyGatheredOutcomes() {
        verify(failedReIssuedDocumentDao, never()).deleteAll()
        inOrder(failedReIssuedDocumentDao) {
            verify(failedReIssuedDocumentDao).delete(dueDocument.id)
            verify(failedReIssuedDocumentDao).storeAll(
                listOf(FailedReIssuedDocument(dueDocument.id))
            )
        }
        verifyReplacedDocumentIsAnnounced()
    }

    private fun verifyReplacedDocumentIsAnnounced() {
        val broadcasts = shadowOf(RuntimeEnvironment.getApplication()).broadcastIntents
        assertEquals(
            listOf(
                CoreActions.RE_ISSUANCE_WORK_REFRESH_ACTION,
                CoreActions.RE_ISSUANCE_WORK_REFRESH_DETAILS_ACTION,
            ),
            broadcasts.map { intent -> intent.action },
        )
        assertEquals(
            listOf("replaced"),
            broadcasts.last().getStringArrayListExtra(CoreActions.RE_ISSUANCE_IDS_DETAILS_EXTRA),
        )
    }

    private fun dueDocument(documentId: String): IssuedDocument = mock {
        on { id } doReturn documentId
        on { credentialPolicy } doReturn CredentialPolicy.OnceOnly()
        on { getCredentials() } doReturn emptyList()
    }

    /** A document whose copy is valid for [lifetimeLeft], or no longer valid if it is `null`. */
    private suspend fun mockedDocument(
        documentId: String,
        policy: CredentialPolicy,
        lifetimeLeft: Duration?,
    ): IssuedDocument {
        val validUntil = lifetimeLeft
            ?.let { Result.success((Clock.System.now() + it).toJavaInstant()) }
            ?: Result.failure(IllegalStateException("No valid credential found"))
        val document: IssuedDocument = mock {
            on { id } doReturn documentId
            on { credentialPolicy } doReturn policy
        }
        whenever(document.getValidUntil()).thenReturn(validUntil)
        return document
    }

    private fun mockedDocument(
        documentId: String,
        policy: CredentialPolicy.OnceOnly,
        credentials: List<SecureAreaBoundCredential>,
    ): IssuedDocument = mock {
        on { id } doReturn documentId
        on { credentialPolicy } doReturn policy
        on { getCredentials() } doReturn credentials
    }

    /** A copy with its validity counted from now. */
    private fun mockedCredential(
        validFrom: Duration,
        validUntil: Duration,
    ): SecureAreaBoundCredential {
        val now = Clock.System.now()
        val credential: SecureAreaBoundCredential = mock()
        whenever(credential.validFrom).thenReturn(now + validFrom)
        whenever(credential.validUntil).thenReturn(now + validUntil)
        return credential
    }

    private suspend fun runWorker(): ListenableWorker.Result {
        val worker =
            TestListenableWorkerBuilder<ReIssuanceWorkManager>(RuntimeEnvironment.getApplication())
                .setWorkerFactory(object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker = ReIssuanceWorkManager(
                        appContext = appContext,
                        workerParams = workerParameters,
                        failedReIssuedDocumentDao = failedReIssuedDocumentDao,
                        deferredScheduleDao = deferredScheduleDao,
                        walletCoreDocumentsController = walletCoreDocumentsController,
                        logController = logController,
                    )
                })
                .build()
        return worker.doWork()
    }

}