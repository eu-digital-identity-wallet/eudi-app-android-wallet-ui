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
import eu.europa.ec.businesslogic.controller.storage.PrefKeys
import eu.europa.ec.corelogic.config.DocumentIssuanceConfig
import eu.europa.ec.corelogic.config.ReIssuanceRule
import eu.europa.ec.corelogic.config.VciConfig
import eu.europa.ec.corelogic.config.WalletCoreConfig
import eu.europa.ec.corelogic.di.WalletCoreScope
import eu.europa.ec.corelogic.extension.toIssuerRegistrationDomain
import eu.europa.ec.corelogic.model.DeferredDocumentDataDomain
import eu.europa.ec.corelogic.model.DocumentIdentifier
import eu.europa.ec.corelogic.model.IssuerRegistrationDomain
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.corelogic.model.RevokedDocumentDomain
import eu.europa.ec.corelogic.model.ScopedDocumentDomain
import eu.europa.ec.corelogic.model.UntrustedIssuerReasonDomain
import eu.europa.ec.corelogic.util.mockedDeferredConfig
import eu.europa.ec.corelogic.util.mockedDocumentOperationState
import eu.europa.ec.corelogic.worker.WalletWorkScheduler
import eu.europa.ec.eudi.etsi1196x2.consultation.CertificationChainValidation
import eu.europa.ec.eudi.openid4vci.CredentialConfigurationIdentifier
import eu.europa.ec.eudi.openid4vci.CredentialIssuerMetadata
import eu.europa.ec.eudi.openid4vci.CredentialOffer
import eu.europa.ec.eudi.openid4vci.MsoMdocCredential
import eu.europa.ec.eudi.openid4vci.SdJwtVcCredential
import eu.europa.ec.eudi.wallet.EudiWallet
import eu.europa.ec.eudi.wallet.EudiWalletConfig
import eu.europa.ec.eudi.wallet.document.CreateDocumentSettings
import eu.europa.ec.eudi.wallet.document.CreateDocumentSettings.CredentialPolicy
import eu.europa.ec.eudi.wallet.document.DeferredDocument
import eu.europa.ec.eudi.wallet.document.DocumentId
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.eudi.wallet.document.KeyProtectionState
import eu.europa.ec.eudi.wallet.document.Outcome
import eu.europa.ec.eudi.wallet.document.UnsignedDocument
import eu.europa.ec.eudi.wallet.document.format.DocumentFormat
import eu.europa.ec.eudi.wallet.document.format.MsoMdocFormat
import eu.europa.ec.eudi.wallet.document.format.SdJwtVcFormat
import eu.europa.ec.eudi.wallet.document.metadata.IssuerMetadata
import eu.europa.ec.eudi.wallet.issue.openid4vci.DeferredIssueResult
import eu.europa.ec.eudi.wallet.issue.openid4vci.IssueEvent
import eu.europa.ec.eudi.wallet.issue.openid4vci.Offer
import eu.europa.ec.eudi.wallet.issue.openid4vci.OfferResult
import eu.europa.ec.eudi.wallet.issue.openid4vci.OpenId4VciManager
import eu.europa.ec.eudi.wallet.issue.openid4vci.reissue.ReissuanceFormatMismatchException
import eu.europa.ec.eudi.wallet.registration.OverProvidedAttestation
import eu.europa.ec.eudi.wallet.registration.RegistrationCertificate
import eu.europa.ec.eudi.wallet.registration.RegistrationCertificateResult
import eu.europa.ec.eudi.wallet.trust.IssuerNotTrustedException
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.storagelogic.dao.BookmarkDao
import eu.europa.ec.storagelogic.dao.DeferredDocumentScheduleDao
import eu.europa.ec.storagelogic.dao.FailedReIssuedDocumentDao
import eu.europa.ec.storagelogic.dao.IssuerTrustDao
import eu.europa.ec.storagelogic.dao.RevokedDocumentDao
import eu.europa.ec.storagelogic.dao.StatusRefreshFailureDao
import eu.europa.ec.storagelogic.model.Bookmark
import eu.europa.ec.storagelogic.model.DeferredDocumentSchedule
import eu.europa.ec.storagelogic.model.DeferredDocumentScheduleStatus
import eu.europa.ec.storagelogic.model.FailedReIssuedDocument
import eu.europa.ec.storagelogic.model.IssuerTrust
import eu.europa.ec.storagelogic.model.IssuerTrustVerdict
import eu.europa.ec.storagelogic.model.RevocationStatus
import eu.europa.ec.storagelogic.model.RevokedDocument
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.timeout
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.multipaz.crypto.Algorithm
import org.multipaz.securearea.AndroidKeystoreSecureArea
import java.io.IOException
import java.net.URLEncoder
import java.security.cert.CertificateExpiredException
import java.security.cert.TrustAnchor
import java.time.Instant
import java.util.Locale
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

class TestWalletCoreDocumentsController {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var walletCoreConfig: WalletCoreConfig

    @Mock
    private lateinit var bookmarkDao: BookmarkDao

    @Mock
    private lateinit var revokedDocumentDao: RevokedDocumentDao

    @Mock
    private lateinit var failedReIssuedDocumentDao: FailedReIssuedDocumentDao

    @Mock
    private lateinit var issuerTrustDao: IssuerTrustDao

    @Mock
    private lateinit var statusRefreshFailureDao: StatusRefreshFailureDao

    @Mock
    private lateinit var prefKeys: PrefKeys

    @Mock
    private lateinit var walletWorkScheduler: WalletWorkScheduler

    @Mock
    private lateinit var eudiWallet: EudiWallet

    @Mock
    private lateinit var deferredScheduleDao: DeferredDocumentScheduleDao

    @Mock
    private lateinit var walletDocumentOperationController: WalletDocumentOperationController

    @Mock
    private lateinit var logController: LogController

    private lateinit var controller: WalletCoreDocumentsController

    private val firstIssuerManager: OpenId4VciManager = mock()

    private val configuredIssuerManager: OpenId4VciManager = mock()

    private lateinit var closeable: AutoCloseable

    private val pidType = "eu.europa.ec.eudi.pid.1"
    private val pid: IssuedDocument = mock {
        on { id } doReturn "pid"
        on { format } doReturn MsoMdocFormat(pidType)
    }
    private val otherPid: IssuedDocument = mock {
        on { id } doReturn "otherPid"
        on { format } doReturn MsoMdocFormat(pidType)
    }
    private val failedMdl = mockUnsignedDocument("failed-mdl", "mDL", MsoMdocFormat(MDL_TYPE))
    private val failedCard =
        mockUnsignedDocument("failed-card", "Card", SdJwtVcFormat("urn:example:card"))

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(walletCoreConfig.deferredIssuanceConfig).thenReturn(mockedDeferredConfig)
        whenever(walletDocumentOperationController.state).thenReturn(
            MutableStateFlow(
                mockedDocumentOperationState
            )
        )
        whenever(
            walletDocumentOperationController.trackedOperationFlow<IssueDocumentsPartialState>(
                any(),
                any(),
                any(),
                any()
            )
        )
            .thenAnswer { invocation ->
                invocation.getArgument<() -> Flow<IssueDocumentsPartialState>>(
                    3
                ).invoke()
            }
        runBlocking {
            whenever(
                walletDocumentOperationController.withRemoval<DeleteDocumentPartialState>(
                    any(),
                    any()
                )
            )
                .doSuspendableAnswer { invocation ->
                    invocation.getArgument<suspend () -> DeleteDocumentPartialState>(
                        1
                    ).invoke()
                }
            whenever(walletDocumentOperationController.withDocumentLock<Unit>(any(), any()))
                .doSuspendableAnswer { invocation ->
                    invocation.getArgument<suspend () -> Unit>(1).invoke()
                }
        }
        whenever(eudiWallet.getDocumentById("pid")).thenReturn(pid)
        controller = createController(walletCore = eudiWallet)
    }

    @After
    fun after() {
        closeable.close()
    }

    private fun createController(walletCore: EudiWallet?): WalletCoreDocumentsController =
        WalletCoreDocumentsControllerImpl(
            resourceProvider = resourceProvider,
            walletCoreConfig = walletCoreConfig,
            bookmarkDao = bookmarkDao,
            revokedDocumentDao = revokedDocumentDao,
            failedReIssuedDocumentDao = failedReIssuedDocumentDao,
            issuerTrustDao = issuerTrustDao,
            statusRefreshFailureDao = statusRefreshFailureDao,
            prefKeys = prefKeys,
            walletWorkScheduler = walletWorkScheduler,
            deferredScheduleDao = deferredScheduleDao,
            walletDocumentOperationController = walletDocumentOperationController,
            logController = logController,
            dispatcher = coroutineRule.testDispatcher,
            walletCore = walletCore,
        )

    private fun implementation() = controller as WalletCoreDocumentsControllerImpl

    @Test
    fun `Given blocked documents, When asked whether each is suspended, Then only the suspended one is`() =
        coroutineRule.runTest {
            // Given
            whenever(revokedDocumentDao.retrieve("suspended"))
                .thenReturn(
                    RevokedDocument(
                        identifier = "suspended",
                        status = RevocationStatus.SUSPENDED
                    )
                )
            whenever(revokedDocumentDao.retrieve("revoked"))
                .thenReturn(
                    RevokedDocument(
                        identifier = "revoked",
                        status = RevocationStatus.INVALID
                    )
                )

            // Then
            assertTrue(controller.isDocumentSuspended("suspended"))
            assertFalse(controller.isDocumentSuspended("revoked"))
            assertFalse(controller.isDocumentSuspended("valid"))
        }

    @Test
    fun `Given blocked documents, When they are read at once, Then each one says whether it is suspended`() =
        coroutineRule.runTest {
            // Given
            whenever(revokedDocumentDao.retrieveAll()).thenReturn(
                RevocationStatus.entries.map { status ->
                    RevokedDocument(identifier = status.name, status = status)
                }
            )

            // When
            val revokedDocuments = controller.getRevokedDocuments()

            // Then
            assertEquals(
                listOf(
                    RevokedDocumentDomain(documentId = "INVALID", isSuspended = false),
                    RevokedDocumentDomain(documentId = "SUSPENDED", isSuspended = true),
                    RevokedDocumentDomain(documentId = "UNRECOGNISED", isSuspended = false),
                ),
                revokedDocuments
            )
        }

    @Test
    fun `Given the copies a document has left, When asked whether they run low, Then only the last copy of a once-only document does`() {
        // Given
        val onceOnly: IssuedDocument = mock {
            on { credentialPolicy } doReturn CredentialPolicy.OnceOnly()
        }
        val rotatingBatch: IssuedDocument = mock {
            on { credentialPolicy } doReturn CredentialPolicy.RotatingBatch()
        }

        // Then
        assertTrue(controller.isDocumentLowOnCredentials(onceOnly, availableCredentials = 0))
        assertTrue(controller.isDocumentLowOnCredentials(onceOnly, availableCredentials = 1))
        assertFalse(controller.isDocumentLowOnCredentials(onceOnly, availableCredentials = 2))
        assertFalse(controller.isDocumentLowOnCredentials(rotatingBatch, availableCredentials = 1))
    }

    /**
     * 1. The app has no session yet, so the wallet cannot be opened.
     * 2. The session exists. Documents are read twice more.
     *
     * Expected result:
     * The first read fails. The second one reads the session and opens the wallet, which is then
     * kept.
     */
    @Test
    fun `Given a wallet that is not open, When it opens and is read again, Then the session is not read again`() =
        coroutineRule.runTest {
            // Given
            whenever(prefKeys.getSessionId()).thenReturn("", "session")
            whenever(eudiWallet.getDocuments()).thenReturn(listOf(pid))
            startKoin {
                modules(module { scope<WalletCoreScope> { scoped { eudiWallet } } })
            }

            try {
                val controller = createController(walletCore = null)

                // When
                val failure = runCatching { controller.getAllStoredDocuments() }.exceptionOrNull()
                val documents = List(2) { controller.getAllStoredDocuments() }

                // Then
                assertEquals("Missing SessionId", failure?.message)
                assertEquals(listOf(listOf(pid), listOf(pid)), documents)
                verify(prefKeys, times(2)).getSessionId()
            } finally {
                stopKoin()
            }
        }

    @Test
    fun `Given a stored document, When it is deleted, Then its own records go`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiWallet.deleteDocumentById("pid")).thenReturn(Outcome.success(null))

            // When
            val result = controller.deleteDocument("pid").first()

            // Then
            assertEquals(DeleteDocumentPartialState.Success, result)
            verify(revokedDocumentDao).delete("pid")
            verify(issuerTrustDao).delete("pid")
            verify(statusRefreshFailureDao).delete("pid")
            verify(bookmarkDao).delete("pid")
            verify(failedReIssuedDocumentDao).delete("pid")
        }

    @Test
    fun `Given a storage error after Wallet Core deleted the document, When it is deleted, Then the deletion is still reported`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiWallet.deleteDocumentById("pid")).thenReturn(Outcome.success(null))
            whenever(bookmarkDao.delete("pid")).doThrow(IllegalStateException("database closed"))

            // When
            val result = controller.deleteDocument("pid").first()

            // Then
            assertEquals(DeleteDocumentPartialState.Success, result)
        }

    @Test
    fun `Given a re-issuance replaced the document, When it is cleaned up, Then the bookmark moves and the original records go`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiWallet.getDocumentById("pid")).thenReturn(null)
            whenever(bookmarkDao.retrieve("pid")).thenReturn(Bookmark("pid"))

            // When
            implementation().cleanUpAfterReIssuance(
                originalId = "pid",
                state = IssueDocumentsPartialState.Success(documentIds = listOf("newPid")),
            )

            // Then
            verify(bookmarkDao).store(Bookmark("newPid"))
            verify(bookmarkDao).delete("pid")
            verify(revokedDocumentDao).delete("pid")
            verify(issuerTrustDao).delete("pid")
            verify(walletWorkScheduler, never()).scheduleRevocationCheck()
        }

    @Test
    fun `Given the original was revoked during its re-issuance, When it is cleaned up, Then a revocation check is scheduled`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiWallet.getDocumentById("pid")).thenReturn(null)
            whenever(revokedDocumentDao.retrieve("pid"))
                .thenReturn(RevokedDocument("pid", RevocationStatus.INVALID))

            // When
            implementation().cleanUpAfterReIssuance(
                originalId = "pid",
                state = IssueDocumentsPartialState.Success(documentIds = listOf("newPid")),
            )

            // Then
            verify(walletWorkScheduler).scheduleRevocationCheck()
        }

    @Test
    fun `Given a deferred re-issuance, When it is cleaned up, Then the bookmark is copied and the original is kept until replaced`() =
        coroutineRule.runTest {
            // Given
            whenever(bookmarkDao.retrieve("pid")).thenReturn(Bookmark("pid"))

            // When
            implementation().cleanUpAfterReIssuance(
                originalId = "pid",
                state = IssueDocumentsPartialState.DeferredSuccess(deferredDocuments = mapOf("newPid" to pidType)),
            )

            // Then
            verify(bookmarkDao).store(Bookmark("newPid"))
            verify(bookmarkDao, never()).delete(any())
            verify(revokedDocumentDao, never()).delete(any())
        }

    @Test
    fun `Given a failed re-issuance, When it is cleaned up, Then nothing changes`() =
        coroutineRule.runTest {
            // When
            implementation().cleanUpAfterReIssuance(
                originalId = "pid",
                state = IssueDocumentsPartialState.Failure(errorMessage = "error"),
            )

            // Then
            verifyNoInteractions(bookmarkDao, revokedDocumentDao, issuerTrustDao)
        }

    @Test
    fun `Given records of a document Wallet Core no longer holds, When missing documents are cleaned up, Then only those records go`() =
        coroutineRule.runTest {
            // Given
            whenever(revokedDocumentDao.retrieveAll()).thenReturn(emptyList())
            whenever(issuerTrustDao.retrieveAll()).thenReturn(
                listOf(
                    IssuerTrust(identifier = "oldPid", verdict = IssuerTrustVerdict.TRUSTED),
                    IssuerTrust(identifier = "otherPid", verdict = IssuerTrustVerdict.TRUSTED),
                )
            )
            whenever(statusRefreshFailureDao.retrieveAll()).thenReturn(emptyList())
            whenever(bookmarkDao.retrieveAll()).thenReturn(listOf(Bookmark("oldPid")))
            whenever(failedReIssuedDocumentDao.retrieveAll()).thenReturn(
                listOf(
                    FailedReIssuedDocument("otherPid")
                )
            )
            whenever(eudiWallet.getDocuments(anyOrNull())).thenReturn(listOf(otherPid))

            // When
            implementation().deleteLocalMetadataForMissingDocuments()

            // Then
            verify(issuerTrustDao).delete("oldPid")
            verify(bookmarkDao).delete("oldPid")
            verify(issuerTrustDao, never()).delete("otherPid")
            verify(failedReIssuedDocumentDao, never()).delete("otherPid")
            verify(walletWorkScheduler, never()).scheduleRevocationCheck()
        }

    @Test
    fun `Given a revoked document Wallet Core no longer holds, When missing documents are cleaned up, Then a revocation check is scheduled`() =
        coroutineRule.runTest {
            // Given
            whenever(revokedDocumentDao.retrieveAll())
                .thenReturn(listOf(RevokedDocument("oldPid", RevocationStatus.INVALID)))
            whenever(issuerTrustDao.retrieveAll()).thenReturn(emptyList())
            whenever(statusRefreshFailureDao.retrieveAll()).thenReturn(emptyList())
            whenever(bookmarkDao.retrieveAll()).thenReturn(emptyList())
            whenever(failedReIssuedDocumentDao.retrieveAll()).thenReturn(emptyList())
            whenever(eudiWallet.getDocuments(anyOrNull())).thenReturn(listOf(otherPid))

            // When
            implementation().deleteLocalMetadataForMissingDocuments()

            // Then
            verify(revokedDocumentDao).delete("oldPid")
            verify(walletWorkScheduler).scheduleRevocationCheck()
        }

    @Test
    fun `Given Wallet Core fails to delete the document, When it is deleted, Then nothing else is deleted`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiWallet.deleteDocumentById("pid"))
                .thenReturn(Outcome.failure(IllegalStateException("storage error")))
            whenever(resourceProvider.genericErrorMessage()).thenReturn("error")

            // When
            val result = controller.deleteDocument("pid").first()

            // Then
            assertTrue(result is DeleteDocumentPartialState.Failure)
            verifyNoInteractions(
                revokedDocumentDao,
                issuerTrustDao,
                statusRefreshFailureDao,
                bookmarkDao,
                failedReIssuedDocumentDao,
                deferredScheduleDao,
            )
        }

    @Test
    fun `Given an offer from an issuer that is not configured, When it is resolved, Then it fails before any issuer is contacted`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()

            // When
            val result =
                controller.resolveDocumentOffer(offerByValue("https://attacker.example")).first()

            // Then
            assertEquals(ResolveDocumentOfferPartialState.Failure(NOT_CONFIGURED), result)
            verifyNoInteractions(firstIssuerManager, configuredIssuerManager)
        }

    @Test
    fun `Given a link that is not a usable offer, When it is resolved, Then it fails before any issuer is contacted`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()

            // When
            val result =
                controller.resolveDocumentOffer("openid-credential-offer://?credential_offer=%7Bnot-json")
                    .first()

            // Then
            assertEquals(ResolveDocumentOfferPartialState.Failure(UNREADABLE), result)
            verifyNoInteractions(firstIssuerManager, configuredIssuerManager)
        }

    @Test
    fun `Given an offer from a configured issuer, When it is resolved, Then that issuer's manager reads it`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            val link = offerByValue(CONFIGURED_ISSUER)

            // When
            val job =
                coroutineRule.testScope.launch { controller.resolveDocumentOffer(link).collect {} }
            coroutineRule.testScope.runCurrent()

            // Then
            verify(configuredIssuerManager, timeout(5_000)).resolveDocumentOffer(
                eq(link),
                anyOrNull(),
                any()
            )
            verifyNoInteractions(firstIssuerManager)
            job.cancel()
        }

    @Test
    fun `Given an offer that resolves to an issuer that is not configured, When it is resolved, Then it is refused`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            val link = offerByValue(CONFIGURED_ISSUER)
            val resolvedOffer: CredentialOffer = mock()
            whenever(resolvedOffer.credentialIssuerIdentifier)
                .thenAnswer { "https://other.example" }
            val offer: Offer = mock {
                on { credentialOffer } doReturn resolvedOffer
            }
            whenever(configuredIssuerManager.resolveDocumentOffer(eq(link), anyOrNull(), any()))
                .thenAnswer { invocation ->
                    invocation.getArgument<OpenId4VciManager.OnResolvedOffer>(2)
                        .onResult(OfferResult.Success(offer))
                }

            // When
            val result = controller.resolveDocumentOffer(link).first()

            // Then
            assertEquals(ResolveDocumentOfferPartialState.Failure(NOT_CONFIGURED), result)
        }

    @Test
    fun `Given a deferred document, When it is issued, Then the manager of its own issuer is used`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            val documentId = "deferred"
            val metadata: IssuerMetadata =
                mock { on { credentialIssuerIdentifier } doReturn CONFIGURED_ISSUER }
            val deferred: DeferredDocument = mock {
                on { id } doReturn documentId
                on { issuerMetadata } doReturn metadata
            }
            whenever(eudiWallet.getDocumentById(documentId)).thenReturn(deferred)
            whenever(walletDocumentOperationController.startCorePolling(eq(documentId), any()))
                .thenAnswer { invocation ->
                    invocation.getArgument<() -> Unit>(1).invoke()
                    true
                }

            // When
            val job = coroutineRule.testScope.launch {
                controller.issueDeferredDocument(documentId).collect {}
            }
            coroutineRule.testScope.runCurrent()

            // Then
            verify(configuredIssuerManager, timeout(5_000)).issueDeferredDocument(
                eq(deferred),
                anyOrNull(),
                any()
            )
            verifyNoInteractions(firstIssuerManager)
            job.cancel()
        }

    @Test
    fun `Given a document from an issuer that is not configured, When it is re-issued, Then it fails without using another issuer`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()

            // When
            val result = controller.reIssueDocument(
                documentId = "pid",
                issuerId = "https://attacker.example",
                allowAuthorizationFallback = false,
            ).first()

            // Then
            assertEquals(IssueDocumentsPartialState.Failure(errorMessage = DOCUMENT_ERROR), result)
            verifyNoInteractions(firstIssuerManager, configuredIssuerManager)
        }

    @Test
    fun `Given a revoked document, When it is re-issued, Then it is refused before the issuer is used`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            whenever(revokedDocumentDao.retrieve("pid"))
                .thenReturn(RevokedDocument("pid", RevocationStatus.SUSPENDED))
            whenever(resourceProvider.getString(R.string.document_details_reissue_blocked_text))
                .thenReturn("blocked")

            // When
            val result = controller.reIssueDocument(
                documentId = "pid",
                issuerId = CONFIGURED_ISSUER,
                allowAuthorizationFallback = false,
            ).first()

            // Then
            assertEquals(IssueDocumentsPartialState.Failure(errorMessage = "blocked"), result)
            verifyNoInteractions(firstIssuerManager, configuredIssuerManager)
        }

    @Test
    fun `Given the issuer changed the type of the document, When it is re-issued, Then the failure says so and cannot be retried`() =
        coroutineRule.runTest {
            // Given
            val error = ReissuanceFormatMismatchException(
                documentFormat = MsoMdocFormat(pidType),
                configurationFormat = MsoMdocFormat(MDL_TYPE),
            )
            mockFailedReIssuance(error)
            whenever(resourceProvider.getString(R.string.document_details_reissue_type_changed_text))
                .thenReturn("type changed")

            // When
            val result = controller.reIssueDocument(
                documentId = "pid",
                issuerId = CONFIGURED_ISSUER,
                allowAuthorizationFallback = true,
            ).first()

            // Then
            assertEquals(
                IssueDocumentsPartialState.Failure(
                    errorMessage = "type changed",
                    isRetryable = false,
                ),
                result
            )
        }

    @Test
    fun `Given another error of the issuer, When a document is re-issued, Then the failure can be retried`() =
        coroutineRule.runTest {
            // Given
            mockFailedReIssuance(IOException("The issuer is not available"))

            // When
            val result = controller.reIssueDocument(
                documentId = "pid",
                issuerId = CONFIGURED_ISSUER,
                allowAuthorizationFallback = true,
            ).first()

            // Then
            assertEquals(IssueDocumentsPartialState.Failure(errorMessage = DOCUMENT_ERROR), result)
        }

    @Test
    fun `Given the revocation records cannot be read, When a document is re-issued, Then the cause is logged and it is not started`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            whenever(revokedDocumentDao.retrieve("pid"))
                .thenThrow(IllegalStateException("The database is not available"))

            // When
            val result = controller.reIssueDocument(
                documentId = "pid",
                issuerId = CONFIGURED_ISSUER,
                allowAuthorizationFallback = false,
            ).first()

            // Then
            assertEquals(IssueDocumentsPartialState.Failure(errorMessage = DOCUMENT_ERROR), result)
            verify(logController)
                .e(eq("WalletCoreDocumentsControllerImpl"), any<IllegalStateException>())
            verify(configuredIssuerManager, never())
                .reissueDocument(any(), any(), anyOrNull(), any())
        }

    @Test
    fun `Given the registration of the issuer cannot be checked, When a document is re-issued, Then the cause is logged and it is not started`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            val error = IllegalStateException("No issuance metadata stored")
            whenever(walletCoreConfig.isRegistrationCheckEnabled).thenReturn(true)
            whenever(configuredIssuerManager.resolveIssuerRegistration(documentId = "pid"))
                .thenReturn(Result.failure(error))

            // When
            val result = controller.reIssueDocument(
                documentId = "pid",
                issuerId = CONFIGURED_ISSUER,
                allowAuthorizationFallback = false,
            ).first()

            // Then
            assertEquals(
                IssueDocumentsPartialState.IssuerNotTrusted(
                    reason = UntrustedIssuerReasonDomain.REGISTRATION_CERTIFICATE
                ),
                result
            )
            verify(logController).e(any(), eq(error))
            verify(configuredIssuerManager, never())
                .reissueDocument(any(), any(), anyOrNull(), any())
        }

    //region issueDocuments

    // Case 1:
    // 1. The PID is issued and the mDL fails.
    //
    // Case 1 Expected Result:
    // PartialSuccess associates the mDL name with the failed document's ID.
    @Test
    fun `Given the issuer issues only part of a request, When issueDocuments is called, Then the documents not issued are passed on`() =
        coroutineRule.runTest {
            // Given
            mockPartialIssuance(IssueEvent.DocumentFailed(failedMdl, IllegalStateException()))

            // When
            val result = controller.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("pid", "mdl"),
                issuerId = CONFIGURED_ISSUER,
            ).first()

            // Then
            assertEquals(
                IssueDocumentsPartialState.PartialSuccess(
                    documentIds = listOf(pid.id),
                    nonIssuedDocuments = mapOf(failedMdl.id to LocalizedLabel(failedMdl.name)),
                ),
                result
            )
        }

    // Case 2:
    // 1. The PID is issued and two SD-JWTs with different VCTs fail.
    // 2. Core reports the same docType for both failures.
    //
    // Case 2 Expected Result:
    // PartialSuccess keeps both names under their respective document IDs.
    @Test
    fun `Given two failed SD-JWTs, When issueDocuments is called, Then both failures are kept by ID`() =
        coroutineRule.runTest {
            // Given
            val photoId =
                mockUnsignedDocument("photo", "Photo ID", SdJwtVcFormat("urn:example:photo"))
            mockPartialIssuance(
                IssueEvent.DocumentFailed(photoId, IllegalStateException()),
                IssueEvent.DocumentFailed(failedCard, IllegalStateException()),
            )

            // When
            val result = controller.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("pid", "photo-id", "card"),
                issuerId = CONFIGURED_ISSUER,
            ).first()

            // Then
            assertEquals(
                IssueDocumentsPartialState.PartialSuccess(
                    documentIds = listOf(pid.id),
                    nonIssuedDocuments = mapOf(
                        photoId.id to LocalizedLabel(photoId.name),
                        failedCard.id to LocalizedLabel(failedCard.name),
                    ),
                ),
                result
            )
        }

    // Case 3:
    // 1. The PID is issued and two mDLs with the same docType and name are blocked.
    // 2. Another document fails for a different reason.
    //
    // Case 3 Expected Result:
    // Both blocked IDs survive and the other failure stays in its own map.
    @Test
    fun `Given two blocked mdocs of the same type, When issueDocuments is called, Then both blocked IDs are kept`() =
        coroutineRule.runTest {
            // Given
            val otherMdl = mockUnsignedDocument("other-mdl", failedMdl.name, failedMdl.format)
            val untrusted = IssuerNotTrustedException(
                message = "untrusted",
                cause = RuntimeException("untrusted chain"),
            )
            mockPartialIssuance(
                IssueEvent.DocumentFailed(failedMdl, untrusted),
                IssueEvent.DocumentFailed(failedCard, IllegalStateException()),
                IssueEvent.DocumentFailed(otherMdl, untrusted),
            )

            // When
            val result = controller.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("pid", "first-mdl", "card", "second-mdl"),
                issuerId = CONFIGURED_ISSUER,
            ).first()

            // Then
            assertEquals(
                IssueDocumentsPartialState.PartialSuccessWithUntrustedIssuer(
                    issuedDocumentIds = listOf(pid.id),
                    untrustedDocuments = mapOf(
                        failedMdl.id to LocalizedLabel(failedMdl.name),
                        otherMdl.id to LocalizedLabel(otherMdl.name),
                    ),
                    nonIssuedDocuments = mapOf(failedCard.id to LocalizedLabel(failedCard.name)),
                ),
                result
            )
        }
    //endregion

    /**
     * 1. An issuance waits for its browser sign-in, then Core reports Started.
     *
     * Expected result:
     * The tracked operation can be abandoned while it waits, and no longer once Core has started.
     */
    @Test
    fun `Given an issuance, When Core reports Started, Then it can no longer be abandoned`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            var isAbandonable: (() -> Boolean)? = null
            var abandonableBeforeStart: Boolean? = null
            whenever(
                walletDocumentOperationController.trackedOperationFlow<IssueDocumentsPartialState>(
                    any(),
                    any(),
                    any(),
                    any()
                )
            ).thenAnswer { invocation ->
                isAbandonable = invocation.getArgument(2)
                invocation.getArgument<() -> Flow<IssueDocumentsPartialState>>(3).invoke()
            }
            doAnswer { invocation ->
                abandonableBeforeStart = isAbandonable?.invoke()
                val onIssueEvent = invocation.getArgument<OpenId4VciManager.OnIssueEvent>(4)
                onIssueEvent(IssueEvent.Started(total = 1))
                onIssueEvent(IssueEvent.Finished(issuedDocuments = listOf("pid")))
            }.whenever(configuredIssuerManager).issueDocumentByConfigurationIdentifiers(
                eq(CONFIGURED_ISSUER),
                any(),
                anyOrNull(),
                anyOrNull(),
                any(),
            )

            // When
            controller.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("pid"),
                issuerId = CONFIGURED_ISSUER,
            ).first()

            // Then
            assertEquals(true, abandonableBeforeStart)
            assertEquals(false, isAbandonable?.invoke())
        }

    @Test
    fun `Given a failed re-issuance record, When hasReIssuanceFailed is called, Then it is reported for that document only`() =
        coroutineRule.runTest {
            // Given
            whenever(failedReIssuedDocumentDao.retrieve("pid")).thenReturn(FailedReIssuedDocument("pid"))

            // Then
            assertTrue(controller.hasReIssuanceFailed("pid"))
            assertFalse(controller.hasReIssuanceFailed("otherPid"))
        }

    /**
     * 1. The first issuer does not answer yet and the second one cannot be reached.
     * 2. Then the first one cannot be reached either.
     *
     * Expected result:
     * The second issuer is asked while the first one is still awaited, and the reason shown is that
     * of the first issuer in the configured order.
     */
    @Test
    fun `Given an issuer that is slow, When the documents on offer are fetched, Then the other issuer is asked at the same time`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            val firstAnswer = CompletableDeferred<Result<CredentialIssuerMetadata>>()
            whenever(firstIssuerManager.getIssuerMetadata(any()))
                .doSuspendableAnswer { firstAnswer.await() }
            whenever(configuredIssuerManager.getIssuerMetadata(any()))
                .doSuspendableAnswer { Result.failure(IllegalStateException("second")) }

            // When
            val result = coroutineRule.testScope.async {
                controller.getScopedDocuments()
            }
            coroutineRule.testScope.runCurrent()

            // Then
            verify(configuredIssuerManager).getIssuerMetadata(CONFIGURED_ISSUER)

            // When
            firstAnswer.complete(Result.failure(IllegalStateException("first")))

            // Then
            assertEquals(
                FetchScopedDocumentsPartialState.Failure(errorMessage = "first"),
                result.await()
            )
        }

    /**
     * 1. The request to the first issuer is cancelled inside the library, as a time limit does.
     * 2. The second issuer is not trusted.
     *
     * Expected result:
     * Only the first issuer fails, so the answer of the second one is reported.
     */
    @Test
    fun `Given an issuer whose request is cut off, When the documents on offer are fetched, Then the other issuer keeps its result`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            whenever(firstIssuerManager.getIssuerMetadata(any()))
                .doSuspendableAnswer { throw CancellationException("cut off") }
            whenever(configuredIssuerManager.getIssuerMetadata(any())).doSuspendableAnswer {
                Result.failure(IssuerNotTrustedException(message = "untrusted"))
            }

            // When
            val result = controller.getScopedDocuments()

            // Then
            assertEquals(FetchScopedDocumentsPartialState.NoTrustedIssuers, result)
        }

    /**
     * 1. Core issues one document and defers another.
     * 2. Neither the issuer's trust nor the schedule can be stored.
     *
     * Expected result:
     * Both failures are logged and the issuance keeps its result.
     */
    @Test
    fun `Given the records of an issuance cannot be stored, When it finishes, Then the failures are logged and the result stays`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            val deferred = mockedDeferredDocument()
            val trustError = IllegalStateException("trust")
            val scheduleError = IllegalStateException("schedule")
            whenever(issuerTrustDao.store(any())).thenThrow(trustError)
            whenever(deferredScheduleDao.store(any())).thenThrow(scheduleError)
            doAnswer { invocation ->
                val onIssueEvent = invocation.getArgument<OpenId4VciManager.OnIssueEvent>(4)
                onIssueEvent(IssueEvent.Started(total = 2))
                onIssueEvent(IssueEvent.DocumentIssued(pid))
                onIssueEvent(IssueEvent.DocumentDeferred(deferred))
                onIssueEvent(IssueEvent.Finished(issuedDocuments = listOf("pid", DEFERRED_ID)))
            }.whenever(configuredIssuerManager).issueDocumentByConfigurationIdentifiers(
                eq(CONFIGURED_ISSUER),
                any(),
                anyOrNull(),
                anyOrNull(),
                any(),
            )

            // When
            val result = controller.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("pid", "mdl"),
                issuerId = CONFIGURED_ISSUER,
            ).first()

            // Then
            assertEquals(
                IssueDocumentsPartialState.Success(documentIds = listOf("pid", DEFERRED_ID)),
                result,
            )
            verify(logController).e("WalletCoreDocumentsControllerImpl", trustError)
            verify(logController).e("WalletCoreDocumentsControllerImpl", scheduleError)
        }

    /**
     * 1. Core reports one document as deferred during an issuance.
     *
     * Expected result:
     * An active schedule is stored for it, due after the configured initial polling delay.
     */
    @Test
    fun `Given Core defers a document, When it is issued, Then its schedule is stored`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            val deferred = mockedDeferredDocument()
            doAnswer { invocation ->
                val onIssueEvent = invocation.getArgument<OpenId4VciManager.OnIssueEvent>(4)
                onIssueEvent(IssueEvent.Started(total = 1))
                onIssueEvent(IssueEvent.DocumentDeferred(deferred))
                onIssueEvent(IssueEvent.Finished(issuedDocuments = listOf(DEFERRED_ID)))
            }.whenever(configuredIssuerManager).issueDocumentByConfigurationIdentifiers(
                eq(CONFIGURED_ISSUER),
                any(),
                anyOrNull(),
                anyOrNull(),
                any(),
            )
            val delay = mockedDeferredConfig.initialPollingDelay.inWholeMilliseconds
            val earliest = System.currentTimeMillis() + delay

            // When
            val result = controller.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("mdl"),
                issuerId = CONFIGURED_ISSUER,
            ).first()

            // Then
            val latest = System.currentTimeMillis() + delay
            assertEquals(
                IssueDocumentsPartialState.DeferredSuccess(
                    deferredDocuments = mapOf(DEFERRED_ID to MDL_TYPE)
                ),
                result,
            )
            val schedule = argumentCaptor<DeferredDocumentSchedule>().apply {
                verify(deferredScheduleDao).store(capture())
            }.firstValue
            assertEquals(DEFERRED_ID, schedule.identifier)
            assertEquals(DeferredDocumentScheduleStatus.ACTIVE, schedule.status)
            assertNull(schedule.lastIntervalMillis)
            assertNull(schedule.originalDocumentId)
            assertTrue(schedule.nextAttemptAt in earliest..latest)
            verify(deferredScheduleDao, never()).attachOriginalIfUnknown(any(), any())
        }

    @Test
    fun `Given a deferred document, When it is deleted, Then its schedule is deleted`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiWallet.deleteDocumentById(DEFERRED_ID)).thenReturn(Outcome.success(null))

            // When
            val result = controller.deleteDocument(DEFERRED_ID).first()

            // Then
            assertEquals(DeleteDocumentPartialState.Success, result)
            verify(walletDocumentOperationController).recordRemoval(DEFERRED_ID)
            verify(deferredScheduleDao).delete(DEFERRED_ID)
        }

    /** Wallet Core has already deleted the document, so the failure is reported, not undone. */
    @Test
    fun `Given the schedule cannot be deleted, When the document is deleted, Then it fails`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiWallet.deleteDocumentById(DEFERRED_ID)).thenReturn(Outcome.success(null))
            whenever(deferredScheduleDao.delete(DEFERRED_ID))
                .doThrow(IllegalStateException("database closed"))

            // When
            val result = controller.deleteDocument(DEFERRED_ID).first()

            // Then
            assertEquals(DeleteDocumentPartialState.Failure("database closed"), result)
        }

    @Test
    fun `Given an unknown transaction, When a deferred request fails, Then it is Expired`() =
        coroutineRule.runTest {
            // Given
            givenDeferredFailure(IllegalStateException("invalid_transaction_id"))

            // When
            val result = controller.issueDeferredDocument(DEFERRED_ID).first()

            // Then
            assertEquals(IssueDeferredDocumentPartialState.Expired(DEFERRED_ID), result)
        }

    /** A trust check that produced no result is asked again. */
    @Test
    fun `Given a refusal without a cause, When a deferred request fails, Then it is Failed`() =
        coroutineRule.runTest {
            // Given
            givenDeferredFailure(IssuerNotTrustedException(message = "no trust result"))

            // When
            val result = controller.issueDeferredDocument(DEFERRED_ID).first()

            // Then
            assertEquals(IssueDeferredDocumentPartialState.Failed, result)
        }

    @Test
    fun `Given an untrusted chain, When a deferred request fails, Then it is IssuerNotTrusted`() =
        coroutineRule.runTest {
            // Given
            givenDeferredFailure(
                IssuerNotTrustedException(
                    message = "untrusted",
                    cause = RuntimeException("untrusted chain"),
                )
            )

            // When
            val result = controller.issueDeferredDocument(DEFERRED_ID).first()

            // Then
            assertEquals(IssueDeferredDocumentPartialState.IssuerNotTrusted(DEFERRED_ID), result)
        }

    /** A chain refused for its validity period may be a wrong device clock; it is asked again. */
    @Test
    fun `Given an expired certificate, When a deferred request fails, Then it is Failed`() =
        coroutineRule.runTest {
            // Given
            givenDeferredFailure(
                IssuerNotTrustedException(
                    message = "untrusted",
                    cause = RuntimeException("chain", CertificateExpiredException("expired")),
                )
            )

            // When
            val result = controller.issueDeferredDocument(DEFERRED_ID).first()

            // Then
            assertEquals(IssueDeferredDocumentPartialState.Failed, result)
        }

    @Test
    fun `Given an invalid token, When a deferred request fails, Then it is Failed`() =
        coroutineRule.runTest {
            // Given
            givenDeferredFailure(IllegalStateException("invalid_token"))

            // When
            val result = controller.issueDeferredDocument(DEFERRED_ID).first()

            // Then
            assertEquals(IssueDeferredDocumentPartialState.Failed, result)
        }

    @Test
    fun `Given no issued PID, When all documents are deleted, Then it fails and deletes nothing`() =
        coroutineRule.runTest {
            // Given
            val mdl: IssuedDocument = mock {
                on { id } doReturn "mdl"
                on { format } doReturn MsoMdocFormat(MDL_TYPE)
            }
            val deferred = mockedDeferredDocument()
            whenever(eudiWallet.getDocuments(anyOrNull())).thenReturn(listOf(mdl, deferred))
            whenever(resourceProvider.genericErrorMessage()).thenReturn("error")
            whenever(
                walletDocumentOperationController
                    .tryStartRemovingAllDocuments<DeleteAllDocumentsPartialState>(any())
            ).thenAnswer { invocation ->
                coroutineRule.testScope.async {
                    invocation.getArgument<suspend () -> DeleteAllDocumentsPartialState>(0)
                        .invoke()
                }
            }

            // When
            val result = controller.deleteAllDocuments().first()

            // Then
            assertEquals(DeleteAllDocumentsPartialState.Failure(errorMessage = "error"), result)
            verify(eudiWallet, never()).deleteDocumentById(any())
            verify(walletDocumentOperationController, never()).recordRemoval(any())
            verifyNoInteractions(
                deferredScheduleDao,
                revokedDocumentDao,
                issuerTrustDao,
                statusRefreshFailureDao,
                bookmarkDao,
                failedReIssuedDocumentDao,
            )
        }

    @Test
    fun `Given a registration that does not cover the documents, When they are requested, Then the issuance is refused before it starts`() =
        coroutineRule.runTest {
            // Given
            mockRegistration(Result.success(mockedUncoveredRegistration))

            // When
            val result = issuePid()

            // Then
            assertEquals(mockedRegistrationRefusal, result)
            verifyNothingIssued()
        }

    @Test
    fun `Given a registration that does not cover the document, When it is re-issued, Then the original is left alone`() =
        coroutineRule.runTest {
            // Given
            mockRegistration(Result.success(mockedUncoveredRegistration))

            // When
            val result = reIssuePid()

            // Then
            assertEquals(mockedRegistrationRefusal, result)
            verifyNothingIssued()
        }

    @Test
    fun `Given a registration that covers the documents, When they are requested, Then the issuance starts`() =
        coroutineRule.runTest {
            // Given
            mockRegistration(Result.success(mockedCoveringRegistration))
            mockIssuance(IssueEvent.Failure(IOException("offline")))

            // When
            val result = issuePid()

            // Then
            assertEquals(IssueDocumentsPartialState.Failure(errorMessage = DOCUMENT_ERROR), result)
            verify(configuredIssuerManager).resolveIssuerRegistration(
                issuerUrl = CONFIGURED_ISSUER,
                credentialConfigurationIds = listOf("pid"),
            )
            verify(configuredIssuerManager).issueDocumentByConfigurationIdentifiers(
                eq(CONFIGURED_ISSUER),
                eq(listOf("pid")),
                anyOrNull(),
                anyOrNull(),
                any(),
            )
        }

    @Test
    fun `Given a registration that covers the document, When it is re-issued, Then the re-issuance starts`() =
        coroutineRule.runTest {
            // Given
            mockFailedReIssuance(IOException("offline"))
            mockRegistration(Result.success(mockedCoveringRegistration))

            // When
            val result = reIssuePid()

            // Then
            assertEquals(IssueDocumentsPartialState.Failure(errorMessage = DOCUMENT_ERROR), result)
            verify(configuredIssuerManager).reissueDocument(eq("pid"), any(), anyOrNull(), any())
        }

    @Test
    fun `Given an issuer with no registration certificate, When documents are requested, Then the issuance is refused`() =
        coroutineRule.runTest {
            // Given
            val error = IllegalStateException("No registration certificate")
            mockRegistration(Result.failure(error))

            // When
            val result = issuePid()

            // Then
            assertEquals(mockedRegistrationRefusal, result)
            verify(logController).e("WalletCoreDocumentsControllerImpl", error)
            verifyNothingIssued()
        }

    @Test
    fun `Given an issuer that is not trusted, When its registration is checked, Then the issuance is refused for its access certificate`() =
        coroutineRule.runTest {
            // Given
            mockRegistration(Result.failure(IssuerNotTrustedException(message = "untrusted")))

            // When
            val results = listOf(issuePid(), reIssuePid())

            // Then
            assertEquals(List(2) { mockedAccessCertificateRefusal }, results)
            verifyNothingIssued()
        }

    @Test
    fun `Given an issuer that cannot be reached, When its registration is checked, Then the issuance fails without a refusal`() =
        coroutineRule.runTest {
            // Given
            mockRegistration(Result.failure(IOException("offline")))

            // When
            val results = listOf(issuePid(), reIssuePid())

            // Then
            assertEquals(
                List(2) { IssueDocumentsPartialState.Failure(errorMessage = DOCUMENT_ERROR) },
                results,
            )
            verifyNothingIssued()
        }

    @Test
    fun `Given the registration check is off, When documents are requested, Then no registration is asked for`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            mockIssuance(
                IssueEvent.Started(total = 1),
                IssueEvent.DocumentIssued(pid),
                IssueEvent.Finished(issuedDocuments = listOf("pid")),
            )

            // When
            val result = issuePid()

            // Then
            assertEquals(IssueDocumentsPartialState.Success(documentIds = listOf("pid")), result)
            verify(configuredIssuerManager, never()).resolveIssuerRegistration(any(), any())
        }

    @Test
    fun `Given the registration check is on, When offers are resolved, Then only the covered one can be accepted`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            whenever(walletCoreConfig.isRegistrationCheckEnabled).thenReturn(true)
            val coveredOffer = mockedOffer(mockedCoveringRegistration)

            // When
            val results = listOf(
                resolveOffer(OfferResult.Success(coveredOffer)),
                resolveOffer(OfferResult.Success(mockedOffer(mockedUncoveredRegistration))),
                resolveOffer(OfferResult.Success(mockedOffer(registration = null))),
            )

            // Then
            val refusal = ResolveDocumentOfferPartialState.IssuerNotTrusted(
                reason = UntrustedIssuerReasonDomain.REGISTRATION_CERTIFICATE,
            )
            assertEquals(
                listOf(
                    ResolveDocumentOfferPartialState.Success(
                        offer = coveredOffer,
                        issuerRegistration = mockedCoveringRegistration
                            .toIssuerRegistrationDomain(locale = Locale.ENGLISH),
                    ),
                    refusal,
                    refusal,
                ),
                results,
            )
        }

    @Test
    fun `Given the registration check is off, When an offer without a registration is resolved, Then it can be accepted`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            val offer = mockedOffer(registration = null)

            // When
            val result = resolveOffer(OfferResult.Success(offer))

            // Then
            assertEquals(
                ResolveDocumentOfferPartialState.Success(
                    offer = offer,
                    issuerRegistration = IssuerRegistrationDomain.NotEvaluated,
                ),
                result,
            )
        }

    @Test
    fun `Given an offer that cannot be resolved, When its cause is read, Then only an untrusted issuer is refused`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()

            // When
            val results = listOf(
                resolveOffer(OfferResult.Failure(IssuerNotTrustedException(message = "untrusted"))),
                resolveOffer(OfferResult.Failure(IOException("offline"))),
            )

            // Then
            assertEquals(
                listOf(
                    ResolveDocumentOfferPartialState.IssuerNotTrusted(
                        reason = UntrustedIssuerReasonDomain.ACCESS_CERTIFICATE,
                    ),
                    ResolveDocumentOfferPartialState.Failure("offline"),
                ),
                results,
            )
        }

    /**
     * 1. Core blocks one document for its issuer and defers another one.
     * 2. It finishes with the ID of the deferred document only.
     *
     * Expected result:
     * Nothing was issued, so the issuance is refused instead of shown as deferred.
     */
    @Test
    fun `Given a blocked and a deferred document, When the issuance finishes, Then it is refused`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            mockIssuance(
                IssueEvent.Started(total = 2),
                IssueEvent.DocumentFailed(
                    failedMdl,
                    IssuerNotTrustedException(message = "untrusted"),
                ),
                IssueEvent.DocumentDeferred(mockedDeferredDocument()),
                IssueEvent.Finished(issuedDocuments = listOf(DEFERRED_ID)),
            )

            // When
            val result = issuePid(prioritizeDeferred = true)

            // Then
            assertEquals(mockedAccessCertificateRefusal, result)
        }

    @Test
    fun `Given an issued and a deferred document, When deferred ones come first, Then the deferred one is reported`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            mockIssuance(
                IssueEvent.Started(total = 2),
                IssueEvent.DocumentIssued(pid),
                IssueEvent.DocumentDeferred(mockedDeferredDocument()),
                IssueEvent.Finished(issuedDocuments = listOf("pid", DEFERRED_ID)),
            )

            // When
            val result = issuePid(prioritizeDeferred = true)

            // Then
            assertEquals(
                IssueDocumentsPartialState.DeferredSuccess(
                    deferredDocuments = mapOf(DEFERRED_ID to MDL_TYPE),
                ),
                result,
            )
        }

    @Test
    fun `Given no document was issued, When the issuance finishes, Then it fails`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            mockIssuance(
                IssueEvent.Started(total = 1),
                IssueEvent.DocumentFailed(failedMdl, IOException("offline")),
                IssueEvent.Finished(issuedDocuments = emptyList()),
            )

            // When
            val result = issuePid()

            // Then
            assertEquals(IssueDocumentsPartialState.Failure(errorMessage = DOCUMENT_ERROR), result)
        }

    @Test
    fun `Given an issuer that is not trusted, When the issuance fails, Then it is refused`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            mockIssuance(IssueEvent.Failure(IssuerNotTrustedException(message = "untrusted")))

            // When
            val result = issuePid()

            // Then
            assertEquals(mockedAccessCertificateRefusal, result)
        }

    @Test
    fun `Given an issuance that fails after two documents, When it ends, Then what they need is stored`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            mockIssuance(
                IssueEvent.Started(total = 3),
                IssueEvent.DocumentIssued(pid),
                IssueEvent.DocumentDeferred(mockedDeferredDocument()),
                IssueEvent.Failure(IOException("offline")),
            )

            // When
            val result = issuePid()

            // Then
            assertEquals(IssueDocumentsPartialState.Failure(errorMessage = DOCUMENT_ERROR), result)
            verify(issuerTrustDao).store(IssuerTrust("pid", IssuerTrustVerdict.NOT_EVALUATED))
            verify(deferredScheduleDao).store(any())
        }

    @Test
    fun `Given issued documents, When the issuance finishes, Then the trust verdict of each is stored`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            mockIssuance(
                IssueEvent.Started(total = 2),
                IssueEvent.DocumentIssued(
                    pid,
                    CertificationChainValidation.Trusted(trustAnchor = mock<TrustAnchor>()),
                ),
                IssueEvent.DocumentIssued(
                    otherPid,
                    CertificationChainValidation.NotTrusted(cause = IllegalStateException()),
                ),
                IssueEvent.Finished(issuedDocuments = listOf("pid", "otherPid")),
            )

            // When
            val result = issuePid()

            // Then
            assertEquals(
                IssueDocumentsPartialState.Success(documentIds = listOf("pid", "otherPid")),
                result,
            )
            verify(issuerTrustDao).store(IssuerTrust("pid", IssuerTrustVerdict.TRUSTED))
            verify(issuerTrustDao).store(IssuerTrust("otherPid", IssuerTrustVerdict.NOT_TRUSTED))
        }

    /**
     * 1. The wallet is configured for ten copies of the PID, two of the mDL and a card with a
     *    limited lifetime.
     * 2. The issuer gives at most three copies at once.
     *
     * Expected result:
     * The wallet asks for three copies of the PID, two of the mDL and keeps the policy of the card.
     */
    @Test
    fun `Given the issuer limits the copies, When a document needs its settings, Then the wallet asks for no more`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            mockDefaultKeySettings()
            whenever(walletCoreConfig.documentIssuanceConfig).thenReturn(
                DocumentIssuanceConfig(
                    defaultPolicy = CredentialPolicy.LimitedTime(
                        reissueTriggerLifetimeLeft = 1.days,
                    ),
                    documentSpecificPolicies = mapOf(
                        DocumentIdentifier.MdocPid to CredentialPolicy.OnceOnly(
                            numberOfCredentials = 10,
                            reissueTriggerUnused = 2,
                        ),
                        DocumentIdentifier.OTHER(MDL_TYPE) to
                                CredentialPolicy.RotatingBatch(numberOfCredentials = 2),
                    ),
                    reissuanceRule = ReIssuanceRule(backgroundInterval = 1.days),
                )
            )
            val settings = mutableListOf<CreateDocumentSettings>()
            mockIssuance(
                *listOf(pidType, MDL_TYPE, "card").map { docType ->
                    IssueEvent.DocumentRequiresCreateSettings.OptionalReusePolicy(
                        offeredDocument = mockedOfferedDocument(docType, batchSize = 3),
                        resume = { settings += it },
                        cancel = {},
                    )
                }.toTypedArray(),
                IssueEvent.Finished(issuedDocuments = emptyList()),
            )

            // When
            issuePid()

            // Then
            assertEquals(
                listOf(
                    CredentialPolicy.OnceOnly(numberOfCredentials = 3, reissueTriggerUnused = 2),
                    CredentialPolicy.RotatingBatch(numberOfCredentials = 2),
                    CredentialPolicy.LimitedTime(reissueTriggerLifetimeLeft = 1.days),
                ),
                settings.map { it.credentialPolicy },
            )
        }

    @Test
    fun `Given the issuer decides how copies are used, When a document needs its settings, Then only the key settings are given`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            mockDefaultKeySettings()
            var secureArea: String? = null
            mockIssuance(
                IssueEvent.DocumentRequiresCreateSettings.MandatoryReusePolicy(
                    offeredDocument = mockedOfferedDocument(pidType, batchSize = 3),
                    resolvedReusePolicy = mock(),
                    resume = { secureAreaIdentifier, _ -> secureArea = secureAreaIdentifier },
                    cancel = {},
                ),
                IssueEvent.Finished(issuedDocuments = emptyList()),
            )

            // When
            issuePid()

            // Then
            assertEquals(AndroidKeystoreSecureArea.IDENTIFIER, secureArea)
            verify(walletCoreConfig, never()).documentIssuanceConfig
        }

    @Test
    fun `Given keys the user must unlock, When the user authenticates, Then the issuance resumes with all of them`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            val unlockedKeys = mutableListOf<Set<String>>()
            var isCancelled = false
            mockIssuance(
                mockedUserAuthentication(
                    onResume = { unlockedKeys += it },
                    onCancel = { isCancelled = true },
                )
            )

            requestPid().runFlowTest {
                val state = awaitItem() as IssueDocumentsPartialState.UserAuthRequired

                // When
                state.resultHandler.onAuthenticationSuccess()

                // Then
                assertEquals(listOf(setOf("first-key", "second-key")), unlockedKeys)
                assertFalse(isCancelled)
            }
        }

    @Test
    fun `Given keys the user must unlock, When the user does not authenticate, Then the issuance is cancelled`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            var isCancelled = false
            mockIssuance(mockedUserAuthentication(onCancel = { isCancelled = true }))

            requestPid().runFlowTest {
                val state = awaitItem() as IssueDocumentsPartialState.UserAuthRequired
                assertFalse(isCancelled)

                // When
                state.resultHandler.onAuthenticationError()

                // Then
                assertTrue(isCancelled)
            }
        }

    @Test
    fun `Given a sign-in in the browser, When its link comes back, Then the issuer that started it continues`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            mockIssuance(IssueEvent.Failure(IOException("offline")))
            val link = "eu.europa.ec.euidi://authorization"

            // When
            val beforeIssuance = controller.resumeOpenId4VciWithAuthorization(link)
            issuePid()
            val afterIssuance = controller.resumeOpenId4VciWithAuthorization(link)

            // Then
            assertFalse(beforeIssuance)
            assertTrue(afterIssuance)
            verify(configuredIssuerManager).resumeWithAuthorization(link)
            verifyNoInteractions(firstIssuerManager)
        }

    /**
     * 1. The first issuer cannot be reached.
     * 2. The second one offers a PID and a card.
     *
     * Expected result:
     * The documents of the second issuer are listed, and only the PID is marked as one.
     */
    @Test
    fun `Given an issuer that fails, When the documents on offer are fetched, Then those of the other issuer are listed`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            val metadata: CredentialIssuerMetadata = mock {
                on { credentialConfigurationsSupported } doReturn mapOf(
                    CredentialConfigurationIdentifier("pid-id") to
                            MsoMdocCredential(credentialMetadata = null, docType = pidType),
                    CredentialConfigurationIdentifier("card-id") to
                            SdJwtVcCredential(credentialMetadata = null, type = "urn:example:card"),
                )
            }
            whenever(firstIssuerManager.getIssuerMetadata(any()))
                .doSuspendableAnswer { Result.failure(IOException("offline")) }
            whenever(configuredIssuerManager.getIssuerMetadata(any()))
                .doSuspendableAnswer { Result.success(metadata) }

            // When
            val result = controller.getScopedDocuments()

            // Then
            assertEquals(
                FetchScopedDocumentsPartialState.Success(
                    documents = listOf(
                        mockedScopedDocument("pid-id", formatType = pidType, isPid = true),
                        mockedScopedDocument(
                            configurationId = "card-id",
                            formatType = "urn:example:card",
                            isPid = false,
                        ),
                    )
                ),
                result,
            )
        }

    @Test
    fun `Given several documents, When all are deleted, Then the oldest PID is deleted last`() =
        coroutineRule.runTest {
            // Given
            mockStoredPids()
            whenever(eudiWallet.deleteDocumentById(any())).thenReturn(Outcome.success(null))

            // When
            val result = controller.deleteAllDocuments().first()

            // Then
            assertEquals(DeleteAllDocumentsPartialState.Success, result)
            inOrder(eudiWallet) {
                verify(eudiWallet).deleteDocumentById("otherPid")
                verify(eudiWallet).deleteDocumentById(DEFERRED_ID)
                verify(eudiWallet).deleteDocumentById("pid")
            }
        }

    @Test
    fun `Given another removal that still runs, When all are deleted, Then it fails and deletes nothing`() =
        coroutineRule.runTest {
            // Given
            whenever(resourceProvider.genericErrorMessage()).thenReturn("error")
            whenever(
                walletDocumentOperationController
                    .tryStartRemovingAllDocuments<DeleteAllDocumentsPartialState>(any())
            ).thenReturn(null)

            // When
            val result = controller.deleteAllDocuments().first()

            // Then
            assertEquals(DeleteAllDocumentsPartialState.Failure("error"), result)
            verify(eudiWallet, never()).deleteDocumentById(any())
        }

    @Test
    fun `Given a document that cannot be deleted, When all are deleted, Then the main PID is kept and the others go`() =
        coroutineRule.runTest {
            // Given
            mockStoredPids()
            whenever(eudiWallet.deleteDocumentById("otherPid"))
                .thenReturn(Outcome.failure(IllegalStateException("not deleted")))
            whenever(eudiWallet.deleteDocumentById(DEFERRED_ID)).thenReturn(Outcome.success(null))

            // When
            val result = controller.deleteAllDocuments().first()

            // Then
            assertEquals(DeleteAllDocumentsPartialState.Failure("not deleted"), result)
            verify(eudiWallet).deleteDocumentById(DEFERRED_ID)
            verify(eudiWallet, never()).deleteDocumentById("pid")
        }

    @Test
    fun `Given the issuer has the document, When a deferred request ends, Then its verdict is stored and it is Issued`() =
        coroutineRule.runTest {
            // Given
            val issued: IssuedDocument = mock {
                on { id } doReturn DEFERRED_ID
                on { name } doReturn "mDL"
                on { format } doReturn MsoMdocFormat(MDL_TYPE)
            }
            givenDeferredResult {
                DeferredIssueResult.DocumentIssued(
                    document = issued,
                    issuerTrustResult = CertificationChainValidation.Trusted(mock<TrustAnchor>()),
                )
            }

            // When
            val result = controller.issueDeferredDocument(DEFERRED_ID).first()

            // Then
            assertEquals(IssueDeferredDocumentPartialState.Issued(mockedDeferredData), result)
            verify(issuerTrustDao).store(IssuerTrust(DEFERRED_ID, IssuerTrustVerdict.TRUSTED))
        }

    @Test
    fun `Given the issuer is not ready, When a deferred request ends, Then its interval is passed on`() =
        coroutineRule.runTest {
            // Given
            givenDeferredResult { deferred ->
                DeferredIssueResult.DocumentNotReady(document = deferred, interval = 30.seconds)
            }

            // When
            val result = controller.issueDeferredDocument(DEFERRED_ID).first()

            // Then
            assertEquals(
                IssueDeferredDocumentPartialState.NotReady(
                    deferredDocumentData = mockedDeferredData,
                    interval = 30.seconds,
                ),
                result,
            )
        }

    @Test
    fun `Given an expired transaction, When a deferred request ends, Then it is Expired`() =
        coroutineRule.runTest {
            // Given
            givenDeferredResult { deferred -> DeferredIssueResult.DocumentExpired(deferred) }

            // When
            val result = controller.issueDeferredDocument(DEFERRED_ID).first()

            // Then
            assertEquals(IssueDeferredDocumentPartialState.Expired(DEFERRED_ID), result)
        }

    @Test
    fun `Given requests may not start, When a deferred document is asked for, Then it is Paused`() =
        coroutineRule.runTest {
            // Given
            givenTwoIssuers()
            val deferred = mockedDeferredDocument()
            whenever(eudiWallet.getDocumentById(DEFERRED_ID)).thenReturn(deferred)
            whenever(walletDocumentOperationController.startCorePolling(eq(DEFERRED_ID), any()))
                .thenReturn(false)

            // When
            val result = controller.issueDeferredDocument(DEFERRED_ID).first()

            // Then
            assertEquals(IssueDeferredDocumentPartialState.Paused, result)
            verifyNoInteractions(configuredIssuerManager)
        }

    @Test
    fun `Given a document that is no longer deferred, When it is asked for, Then it is Unavailable`() =
        coroutineRule.runTest {
            // When
            val result = controller.issueDeferredDocument("pid").first()

            // Then
            assertEquals(IssueDeferredDocumentPartialState.Unavailable, result)
            verify(walletDocumentOperationController, never()).startCorePolling(any(), any())
        }

    /**
     * Two configured issuers, the first of which the old fallback would have used for any unknown
     * issuer, each with its own mocked manager.
     */
    private fun givenTwoIssuers() {
        val firstConfig: OpenId4VciManager.Config = mock()
        val configuredConfig: OpenId4VciManager.Config = mock()
        whenever(walletCoreConfig.issuersConfig).thenReturn(
            listOf(
                VciConfig(issuerUrl = "https://first.example", config = firstConfig, order = 0),
                VciConfig(issuerUrl = CONFIGURED_ISSUER, config = configuredConfig, order = 1),
            )
        )
        whenever(eudiWallet.createOpenId4VciManager(eq(firstConfig), anyOrNull()))
            .thenReturn(firstIssuerManager)
        whenever(eudiWallet.createOpenId4VciManager(eq(configuredConfig), anyOrNull()))
            .thenReturn(configuredIssuerManager)
        whenever(resourceProvider.getString(R.string.issuance_document_offer_error_issuer_not_configured))
            .thenReturn(NOT_CONFIGURED)
        whenever(resourceProvider.getString(R.string.issuance_document_offer_error_no_document))
            .thenReturn(UNREADABLE)
        whenever(resourceProvider.getString(R.string.issuance_generic_error)).thenReturn(
            DOCUMENT_ERROR
        )
        whenever(resourceProvider.genericErrorMessage()).thenReturn("error")
        whenever(resourceProvider.getLocale()).thenReturn(Locale.ENGLISH)
    }

    //region helper functions
    private fun mockUnsignedDocument(
        documentId: DocumentId,
        documentName: String,
        documentFormat: DocumentFormat,
    ): UnsignedDocument = mock {
        on { id } doReturn documentId
        on { name } doReturn documentName
        on { format } doReturn documentFormat
    }

    private fun mockFailedReIssuance(cause: Throwable) {
        givenTwoIssuers()
        doAnswer { invocation ->
            val onIssueEvent = invocation.getArgument<OpenId4VciManager.OnIssueEvent>(3)
            onIssueEvent(IssueEvent.Failure(cause))
        }.whenever(configuredIssuerManager).reissueDocument(eq("pid"), any(), anyOrNull(), any())
    }

    private fun mockPartialIssuance(vararg failures: IssueEvent.DocumentFailed) {
        givenTwoIssuers()
        doAnswer { invocation ->
            val onIssueEvent = invocation.getArgument<OpenId4VciManager.OnIssueEvent>(4)
            onIssueEvent(IssueEvent.Started(total = failures.size + 1))
            onIssueEvent(IssueEvent.DocumentIssued(pid))
            failures.forEach { failure -> onIssueEvent(failure) }
            onIssueEvent(IssueEvent.Finished(issuedDocuments = listOf(pid.id)))
        }.whenever(configuredIssuerManager).issueDocumentByConfigurationIdentifiers(
            eq(CONFIGURED_ISSUER),
            any(),
            anyOrNull(),
            anyOrNull(),
            any(),
        )
    }
    //endregion

    private fun mockedDeferredDocument(): DeferredDocument {
        val metadata: IssuerMetadata =
            mock { on { credentialIssuerIdentifier } doReturn CONFIGURED_ISSUER }
        return mock {
            on { id } doReturn DEFERRED_ID
            on { name } doReturn "mDL"
            on { format } doReturn MsoMdocFormat(MDL_TYPE)
            on { issuerMetadata } doReturn metadata
        }
    }

    /** Core answers the deferred request for [DEFERRED_ID] with a failure caused by [cause]. */
    private fun givenDeferredFailure(cause: Throwable) = givenDeferredResult { deferred ->
        DeferredIssueResult.DocumentFailed(deferred, cause)
    }

    /** Core answers the deferred request for [DEFERRED_ID] with [result]. */
    private fun givenDeferredResult(result: (DeferredDocument) -> DeferredIssueResult) {
        givenTwoIssuers()
        val deferred = mockedDeferredDocument()
        whenever(eudiWallet.getDocumentById(DEFERRED_ID)).thenReturn(deferred)
        whenever(walletDocumentOperationController.startCorePolling(eq(DEFERRED_ID), any()))
            .thenAnswer { invocation ->
                invocation.getArgument<() -> Unit>(1).invoke()
                true
            }
        doAnswer { invocation ->
            invocation.getArgument<OpenId4VciManager.OnDeferredIssueResult>(2)
                .onResult(result(deferred))
        }.whenever(configuredIssuerManager).issueDeferredDocument(
            eq(deferred),
            anyOrNull(),
            any(),
        )
    }

    private fun requestPid(prioritizeDeferred: Boolean = false) = controller.issueDocuments(
        issuanceMethod = IssuanceMethod.OPENID4VCI,
        configIds = listOf("pid"),
        issuerId = CONFIGURED_ISSUER,
        prioritizeDeferred = prioritizeDeferred,
    )

    private suspend fun issuePid(prioritizeDeferred: Boolean = false) =
        requestPid(prioritizeDeferred).first()

    private suspend fun reIssuePid() = controller.reIssueDocument(
        documentId = "pid",
        issuerId = CONFIGURED_ISSUER,
        allowAuthorizationFallback = false,
    ).first()

    private suspend fun resolveOffer(result: OfferResult): ResolveDocumentOfferPartialState {
        val link = offerByValue(CONFIGURED_ISSUER)
        doAnswer { invocation ->
            invocation.getArgument<OpenId4VciManager.OnResolvedOffer>(2).onResult(result)
        }.whenever(configuredIssuerManager).resolveDocumentOffer(eq(link), anyOrNull(), any())
        return controller.resolveDocumentOffer(link).first()
    }

    /** The registration check is on, and [result] is what Core finds out about the issuer. */
    private suspend fun mockRegistration(result: Result<RegistrationCertificateResult>) {
        givenTwoIssuers()
        whenever(walletCoreConfig.isRegistrationCheckEnabled).thenReturn(true)
        whenever(configuredIssuerManager.resolveIssuerRegistration(any(), any()))
            .doSuspendableAnswer { result }
        whenever(configuredIssuerManager.resolveIssuerRegistration(any()))
            .doSuspendableAnswer { result }
    }

    /** Core reports [events], in this order, once documents are requested from the issuer. */
    private fun mockIssuance(vararg events: IssueEvent) {
        doAnswer { invocation ->
            val onIssueEvent = invocation.getArgument<OpenId4VciManager.OnIssueEvent>(4)
            events.forEach { event -> onIssueEvent(event) }
        }.whenever(configuredIssuerManager).issueDocumentByConfigurationIdentifiers(
            eq(CONFIGURED_ISSUER),
            any(),
            anyOrNull(),
            anyOrNull(),
            any(),
        )
    }

    private fun verifyNothingIssued() {
        verify(configuredIssuerManager, never())
            .issueDocumentByConfigurationIdentifiers(any(), any(), anyOrNull(), anyOrNull(), any())
        verify(configuredIssuerManager, never()).reissueDocument(any(), any(), anyOrNull(), any())
    }

    private fun mockDefaultKeySettings() {
        val keyProtection: KeyProtectionState = mock()
        val walletConfig: EudiWalletConfig = mock {
            on { userAuthenticationTimeout } doReturn 30.seconds
        }
        whenever(eudiWallet.keyProtectionState).thenReturn(keyProtection)
        whenever(eudiWallet.config).thenReturn(walletConfig)
    }

    /** The oldest PID, another one and a deferred document. All can be removed. */
    private fun mockStoredPids() {
        whenever(pid.createdAt).thenReturn(Instant.parse("2026-01-01T00:00:00Z"))
        whenever(otherPid.createdAt).thenReturn(Instant.parse("2026-02-01T00:00:00Z"))
        val deferred = mockedDeferredDocument()
        whenever(eudiWallet.getDocuments(anyOrNull())).thenReturn(listOf(otherPid, pid, deferred))
        whenever(
            walletDocumentOperationController
                .tryStartRemovingAllDocuments<DeleteAllDocumentsPartialState>(any())
        ).thenAnswer { invocation ->
            coroutineRule.testScope.async {
                invocation.getArgument<suspend () -> DeleteAllDocumentsPartialState>(0).invoke()
            }
        }
    }

    private fun mockedOffer(registration: RegistrationCertificateResult?): Offer {
        val offeredByIssuer: CredentialOffer = mock()
        whenever(offeredByIssuer.credentialIssuerIdentifier).thenAnswer { CONFIGURED_ISSUER }
        return mock {
            on { credentialOffer } doReturn offeredByIssuer
            on { issuerRegistration } doReturn registration
        }
    }

    private fun mockedOfferedDocument(docType: String, batchSize: Int): Offer.OfferedDocument {
        val mockedOffer: Offer = mock()
        return mock {
            on { offer } doReturn mockedOffer
            on { documentFormat } doReturn MsoMdocFormat(docType)
            on { batchCredentialIssuanceSize } doReturn batchSize
        }
    }

    private fun mockedUserAuthentication(
        onResume: (keyAliases: Set<String>) -> Unit = {},
        onCancel: () -> Unit = {},
    ) = IssueEvent.DocumentRequiresUserAuth(
        document = failedMdl,
        signingAlgorithm = Algorithm.ESP256,
        keysRequireAuth = mapOf("first-key" to mock(), "second-key" to mock()),
        resume = { keyUnlockData -> onResume(keyUnlockData.keys) },
        cancel = { onCancel() },
    )

    private fun mockedScopedDocument(
        configurationId: String,
        formatType: String,
        isPid: Boolean,
    ) = ScopedDocumentDomain(
        name = LocalizedLabel(configurationId),
        configurationId = configurationId,
        credentialIssuerId = CONFIGURED_ISSUER,
        credentialIssuerOrder = 1,
        formatType = formatType,
        isPid = isPid,
    )

    private val mockedCoveringRegistration =
        RegistrationCertificateResult.Verified(registration = RegistrationCertificate())

    private val mockedUncoveredRegistration = mockedCoveringRegistration.copy(
        overProvidedAttestations = listOf(OverProvidedAttestation(format = "mso_mdoc")),
    )

    private val mockedRegistrationRefusal = IssueDocumentsPartialState.IssuerNotTrusted(
        reason = UntrustedIssuerReasonDomain.REGISTRATION_CERTIFICATE,
    )

    private val mockedAccessCertificateRefusal = IssueDocumentsPartialState.IssuerNotTrusted(
        reason = UntrustedIssuerReasonDomain.ACCESS_CERTIFICATE,
    )

    private val mockedDeferredData = DeferredDocumentDataDomain(
        documentId = DEFERRED_ID,
        formatType = MDL_TYPE,
        docName = "mDL",
    )

    private fun offerByValue(issuer: String): String {
        val offer = """{"credential_issuer":"$issuer","credential_configuration_ids":["pid"]}"""
        return "openid-credential-offer://?credential_offer=${URLEncoder.encode(offer, "UTF-8")}"
    }

    private companion object {
        const val CONFIGURED_ISSUER = "https://issuer.example"
        const val NOT_CONFIGURED = "not configured"
        const val UNREADABLE = "unreadable"
        const val DOCUMENT_ERROR = "document error"
        const val MDL_TYPE = "org.iso.18013.5.1.mDL"
        const val DEFERRED_ID = "deferred"
    }
}