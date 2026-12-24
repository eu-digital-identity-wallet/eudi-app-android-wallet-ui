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
import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.businesslogic.controller.storage.PrefKeys
import eu.europa.ec.eudi.wallet.dcapi.registration.DCAPIRegistration
import eu.europa.ec.eudi.wallet.document.Document
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestWalletCoreResetController {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var walletCoreDocumentsController: WalletCoreDocumentsController

    @Mock
    private lateinit var prefKeys: PrefKeys

    @Mock
    private lateinit var sessionController: SessionController

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var logController: LogController

    private lateinit var closeable: AutoCloseable

    private val steps = mutableListOf<String>()

    private val storedDocuments = mutableListOf<Document>()

    private val resetStatus = WalletResetStatus()

    private val registration = object : WalletCoreDCAPIRegistrationController {
        override val excludedDocumentIds: Set<String> = emptySet()
        override fun attach(createRegistration: () -> DCAPIRegistration) {}
        override suspend fun registerCredentials() {}
        override suspend fun unregisterCredentials() {}
        override suspend fun <T> clearAround(block: suspend () -> T): T {
            steps.add("hold registry")
            val result = block()
            steps.add("clear registry")
            return result
        }
    }

    private val pid: IssuedDocument = mock { on { id } doReturn "pid" }
    private val mdl: IssuedDocument = mock { on { id } doReturn "mdl" }

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(resourceProvider.genericErrorMessage()).thenReturn("error")
        whenever(walletCoreDocumentsController.getAllStoredDocuments()).then { storedDocuments.toList() }
        whenever(sessionController.lock()).then { steps.add("lock"); Unit }
        runBlocking {
            whenever(prefKeys.clearAllExceptSessionIdAndDbKey()).then { steps.add("clear prefs"); Unit }
        }
    }

    @After
    fun after() {
        closeable.close()
    }

    @Test
    fun `Given documents and a PID, When the wallet is reset, Then every step runs in order and no work is scheduled`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(listOf(pid, mdl), mainPid = pid)

            // When
            val result = buildController().resetWallet()

            // Then
            assertEquals(ResetWalletPartialState.Success, result)
            assertEquals(
                listOf(
                    "stop work",
                    "hold registry",
                    "delete mdl",
                    "delete pid",
                    "clear registry",
                    "end signing",
                    "clear history",
                    "clear database",
                    "clear prefs",
                    "delete logs",
                    "delete cache",
                    "lock",
                ),
                steps
            )
        }
    }

    @Test
    fun `Given a reset, When it runs, Then the status says so until it ends`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(emptyList(), mainPid = null)
            val statusDuringReset = mutableListOf<Boolean>()

            // When
            buildController(
                clearDatabase = { statusDuringReset.add(resetStatus.isResetting.value) },
            ).resetWallet()

            // Then
            assertEquals(listOf(true), statusDuringReset)
            assertFalse(resetStatus.isResetting.value)
        }
    }

    /**
     * An [Error] is not caught as a failed step, but the reset must still stop reporting itself
     * running, or every link and Digital Credential API request would be dropped until the process
     * ends.
     */
    @Test
    fun `Given a step that throws an Error, When the wallet is reset, Then the Error is passed on and the status no longer says it runs`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(emptyList(), mainPid = null)

            // When
            val error = runCatching {
                buildController(clearDatabase = { throw StackOverflowError() }).resetWallet()
            }.exceptionOrNull()

            // Then
            assertTrue(error is StackOverflowError)
            assertFalse(resetStatus.isResetting.value)
        }
    }

    @Test
    fun `Given a worker still working, When the wallet is reset, Then nothing is deleted and a failure returned`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(listOf(mdl), mainPid = null)

            // When
            val result = buildController(stopBackgroundWork = { steps.add("stop work"); false })
                .resetWallet()

            // Then
            assertEquals(ResetWalletPartialState.Failure(errorMessage = "error"), result)
            assertEquals(listOf("stop work", "schedule work"), steps)
            assertFalse(resetStatus.isResetting.value)
        }
    }

    /**
     * The background work is scheduled once the reset no longer reports itself running, so that
     * nothing it starts sees a reset in progress.
     */
    @Test
    fun `Given a failed reset, When work is scheduled again, Then the reset has already ended`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(listOf(mdl), mainPid = null)
            val statusWhenScheduled = mutableListOf<Boolean>()

            // When
            buildController(
                stopBackgroundWork = { false },
                scheduleBackgroundWork = { statusWhenScheduled.add(resetStatus.isResetting.value) },
            ).resetWallet()

            // Then
            assertEquals(listOf(false), statusWhenScheduled)
        }
    }

    @Test
    fun `Given no PID, When the wallet is reset, Then every document is still deleted`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(listOf(mdl), mainPid = null)

            // When
            val result = buildController().resetWallet()

            // Then
            assertEquals(ResetWalletPartialState.Success, result)
            assertEquals(true, "delete mdl" in steps)
        }
    }

    @Test
    fun `Given a document that cannot be deleted, When the wallet is reset, Then nothing else is cleared and a failure returned`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(listOf(mdl), mainPid = null)
            whenever(walletCoreDocumentsController.deleteDocumentForReset("mdl")).thenReturn(
                flow { emit(DeleteDocumentPartialState.Failure(errorMessage = "storage error")) }
            )

            // When
            val result = buildController().resetWallet()

            // Then
            assertEquals(ResetWalletPartialState.Failure(errorMessage = "error"), result)
            assertEquals(
                listOf("stop work", "hold registry", "clear registry", "schedule work"),
                steps
            )
        }
    }

    @Test
    fun `Given a document stored while the reset runs, When the wallet is reset, Then it is deleted on the next pass`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(listOf(mdl), mainPid = null)
            var lateDocumentStored = false
            whenever(walletCoreDocumentsController.deleteDocumentForReset("mdl")).thenReturn(
                flow {
                    steps.add("delete mdl")
                    storedDocuments.remove(mdl)
                    if (!lateDocumentStored) {
                        lateDocumentStored = true
                        storedDocuments.add(pid)
                    }
                    emit(DeleteDocumentPartialState.Success)
                }
            )

            // When
            val result = buildController().resetWallet()

            // Then
            assertEquals(ResetWalletPartialState.Success, result)
            assertEquals(true, "delete pid" in steps)
        }
    }

    @Test
    fun `Given a step that fails, When the wallet is reset, Then a failure is returned and work is scheduled again`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(emptyList(), mainPid = null)

            // When
            val result =
                buildController(clearDatabase = { throw IllegalStateException("database error") })
                    .resetWallet()

            // Then
            assertEquals(ResetWalletPartialState.Failure(errorMessage = "error"), result)
            assertEquals(
                listOf(
                    "stop work",
                    "hold registry",
                    "clear registry",
                    "end signing",
                    "clear history",
                    "schedule work"
                ), steps
            )
        }
    }

    @Test
    fun `Given a deletion, a step and the scheduling that fail, When the wallet is reset, Then each failure is logged`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(listOf(mdl), mainPid = null)
            val deletionError = IllegalStateException("deletion")
            val stepError = IllegalStateException("step")
            val schedulingError = IllegalStateException("scheduling")
            whenever(walletCoreDocumentsController.deleteDocumentForReset("mdl")).thenReturn(
                flow {
                    storedDocuments.remove(mdl)
                    throw deletionError
                }
            )

            // When
            val result = buildController(
                clearDatabase = { throw stepError },
                scheduleBackgroundWork = { throw schedulingError },
            ).resetWallet()

            // Then
            assertEquals(ResetWalletPartialState.Failure(errorMessage = "error"), result)
            listOf(deletionError, stepError, schedulingError).forEach { error ->
                verify(logController).e("WalletCoreResetControllerImpl", error)
            }
        }
    }

    @Test
    fun `Given a step that throws a cancellation, When the wallet is reset, Then a failure is returned`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(emptyList(), mainPid = null)

            // When
            val result =
                buildController(deleteCacheFiles = { throw CancellationException("cancelled") })
                    .resetWallet()

            // Then
            assertEquals(ResetWalletPartialState.Failure(errorMessage = "error"), result)
            assertEquals("schedule work", steps.last())
        }
    }

    @Test
    fun `Given a reset that failed after the preferences were cleared, When it is retried, Then it completes`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(emptyList(), mainPid = null)
            var firstRun = true
            val controller = buildController(
                deleteLogFiles = {
                    if (firstRun) {
                        firstRun = false
                        throw IllegalStateException("log error")
                    }
                    steps.add("delete logs")
                },
            )

            // When
            val first = controller.resetWallet()
            steps.clear()
            val second = controller.resetWallet()

            // Then
            assertEquals(ResetWalletPartialState.Failure(errorMessage = "error"), first)
            assertEquals(ResetWalletPartialState.Success, second)
            assertEquals("lock", steps.last())
        }
    }

    /** The history stays, because the signing could still write its entry. */
    @Test
    fun `Given a signing that cannot be ended, When the wallet is reset, Then the history is not cleared and a failure is returned`() {
        coroutineRule.runTest {
            // Given
            givenDocuments(emptyList(), mainPid = null)

            // When
            val result =
                buildController(endSigning = { throw IllegalStateException("signing error") })
                    .resetWallet()

            // Then
            assertEquals(ResetWalletPartialState.Failure(errorMessage = "error"), result)
            assertFalse("clear history" in steps)
            assertEquals("schedule work", steps.last())
        }
    }

    private fun givenDocuments(documents: List<Document>, mainPid: IssuedDocument?) {
        storedDocuments.clear()
        storedDocuments.addAll(documents)
        whenever(walletCoreDocumentsController.getMainPidDocument()).thenReturn(mainPid)
        listOf(pid, mdl).forEach { document ->
            whenever(walletCoreDocumentsController.deleteDocumentForReset(document.id)).thenReturn(
                flow {
                    steps.add("delete ${document.id}")
                    storedDocuments.remove(document)
                    emit(DeleteDocumentPartialState.Success)
                }
            )
        }
    }

    private fun buildController(
        stopBackgroundWork: suspend () -> Boolean = { steps.add("stop work"); true },
        endSigning: () -> Unit = { steps.add("end signing") },
        clearTransactionLogs: suspend () -> Unit = { steps.add("clear history") },
        clearDatabase: () -> Unit = { steps.add("clear database") },
        deleteLogFiles: () -> Unit = { steps.add("delete logs") },
        deleteCacheFiles: () -> Unit = { steps.add("delete cache") },
        scheduleBackgroundWork: () -> Unit = { steps.add("schedule work") },
    ) = WalletCoreResetControllerImpl(
        walletCoreDocumentsController = walletCoreDocumentsController,
        walletCoreDCAPIRegistrationController = registration,
        prefKeys = prefKeys,
        sessionController = sessionController,
        resourceProvider = resourceProvider,
        resetStatus = resetStatus,
        stopBackgroundWork = stopBackgroundWork,
        scheduleBackgroundWork = scheduleBackgroundWork,
        endSigning = endSigning,
        clearTransactionLogs = clearTransactionLogs,
        clearDatabase = clearDatabase,
        deleteLogFiles = deleteLogFiles,
        deleteCacheFiles = deleteCacheFiles,
        logController = logController,
        dispatcher = coroutineRule.testDispatcher,
    )
}