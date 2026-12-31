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

import android.content.Intent
import android.security.keystore.KeyInfo
import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.businesslogic.controller.storage.PrefKeys
import eu.europa.ec.corelogic.config.ReaderAuthenticationEnforcement
import eu.europa.ec.corelogic.config.WalletCoreConfig
import eu.europa.ec.corelogic.di.WalletCoreScope
import eu.europa.ec.corelogic.model.ClaimPathDomain
import eu.europa.ec.corelogic.model.ClaimPathSegment
import eu.europa.ec.corelogic.model.PresentationSelectionDomain
import eu.europa.ec.eudi.iso18013.transfer.TransferEvent
import eu.europa.ec.eudi.iso18013.transfer.response.Request
import eu.europa.ec.eudi.iso18013.transfer.response.RequestProcessor
import eu.europa.ec.eudi.iso18013.transfer.response.Response
import eu.europa.ec.eudi.iso18013.transfer.response.ResponseResult
import eu.europa.ec.eudi.wallet.EudiWallet
import eu.europa.ec.eudi.wallet.dcapi.DCAPIException
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.eudi.wallet.document.KeyProtectionState
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runFlowTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.timeout
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.multipaz.claim.MdocClaim
import org.multipaz.credential.Credential
import org.multipaz.credential.SecureAreaBoundCredential
import org.multipaz.crypto.Algorithm
import org.multipaz.crypto.SignatureVerificationException
import org.multipaz.crypto.X509CertChain
import org.multipaz.document.Document
import org.multipaz.openid.dcql.DcqlCredentialQuery
import org.multipaz.presentment.PresentmentCredentialMatch
import org.multipaz.presentment.PresentmentCredentialMatchSource
import org.multipaz.presentment.PresentmentCredentialMatchSourceIso18013
import org.multipaz.presentment.PresentmentCredentialMatchSourceOpenID4VP
import org.multipaz.presentment.PresentmentSelection
import org.multipaz.request.Iso18013RequesterIdentity
import org.multipaz.request.MdocRequestedClaim
import org.multipaz.request.Requester
import org.multipaz.request.RequesterIdentity
import org.multipaz.securearea.AndroidKeystoreKeyInfo
import org.multipaz.securearea.AndroidKeystoreKeyUnlockData
import org.multipaz.securearea.AndroidKeystoreSecureArea
import org.multipaz.securearea.KeyUnlockData
import org.multipaz.trustmanagement.TrustMetadata
import org.robolectric.RobolectricTestRunner
import java.net.URI
import java.security.Key
import java.security.KeyFactorySpi
import java.security.KeyPairGenerator
import java.security.KeyStoreSpi
import java.security.PrivateKey
import java.security.Provider
import java.security.PublicKey
import java.security.Security
import java.security.spec.KeySpec
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The controller's [WalletCorePresentationController.events] run Wallet Core's listener on
 * `Dispatchers.IO` (through `safeAsync`), so these tests use real dispatchers and wait for each
 * state with a timeout, as `TestWalletCoreDocumentsController` waits for its listener.
 */
@RunWith(RobolectricTestRunner::class)
class TestWalletCorePresentationController {

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var prefKeys: PrefKeys

    @Mock
    private lateinit var walletCoreConfig: WalletCoreConfig

    @Mock
    private lateinit var logController: LogController

    @Mock
    private lateinit var eudiWallet: EudiWallet

    private lateinit var remotePresentationStatus: RemotePresentationStatus

    private lateinit var controller: WalletCorePresentationController

    private lateinit var closeable: AutoCloseable

    private val androidKeyStoreProvider = FakeAndroidKeyStoreProvider(mockedKeyStore())

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(resourceProvider.genericErrorMessage()).thenReturn("error")
        whenever(resourceProvider.getLocale()).thenReturn(Locale.US)
        whenever(walletCoreConfig.readerAuthenticationEnforcement)
            .thenReturn(ReaderAuthenticationEnforcement.ENFORCE_IF_PRESENT)
        remotePresentationStatus = RemotePresentationStatus()
        controller = createController(walletCore = eudiWallet)
        controller.setConfig(PresentationControllerConfig.Ble(initiator = "initiator"))
        Security.addProvider(androidKeyStoreProvider)
    }

    @After
    fun after() {
        Security.removeProvider(androidKeyStoreProvider.name)
        controller.stopPresentation()
        closeable.close()
    }

    private fun createController(walletCore: EudiWallet?): WalletCorePresentationController =
        WalletCorePresentationControllerImpl(
            resourceProvider = resourceProvider,
            prefKeys = prefKeys,
            walletCoreConfig = walletCoreConfig,
            logController = logController,
            remotePresentationStatus = remotePresentationStatus,
            dispatcher = Dispatchers.Default,
            walletCore = walletCore,
        )

    /**
     * 1. The app has no session yet, so the wallet cannot be opened.
     * 2. The session exists. The QR code is started twice more.
     *
     * Expected result:
     * The first start fails. The second one reads the session and opens the wallet, which is then
     * kept.
     */
    @Test
    fun `Given a wallet that is not open, When it opens and is used again, Then the session is not read again`() {
        // Given
        runBlocking {
            whenever(prefKeys.getSessionId()).thenReturn("", "session")
        }
        startKoin {
            modules(module { scope<WalletCoreScope> { scoped { eudiWallet } } })
        }

        try {
            val controller = createController(walletCore = null)

            // When
            val failure = runCatching { controller.startQrEngagement() }.exceptionOrNull()
            repeat(2) { controller.startQrEngagement() }

            // Then
            assertEquals("Missing SessionId", failure?.message)
            verify(eudiWallet, times(2)).startProximityPresentation()
            runBlocking {
                verify(prefKeys, times(2)).getSessionId()
            }
        } finally {
            stopKoin()
        }
    }

    @Test
    fun `Given NFC engagement cannot be enabled, When it is toggled, Then the failure is logged`() {
        // Given
        val error = IllegalStateException("NFC")
        whenever(eudiWallet.enableNFCEngagement(any())).thenThrow(error)

        // When
        controller.toggleNfcEngagement(componentActivity = mock(), toggle = true)

        // Then
        verify(logController).e("WalletCorePresentationControllerImpl", error)
    }

    @Test
    fun `Given a reader whose authentication is not trusted, When its request arrives, Then the presentation is blocked before consent`() {
        // When
        val state = receiveEach(processedRequest(hasReaderAuthentication = true)).single()

        // Then
        assertEquals(TransferEventPartialState.VerifierNotTrusted, state)
        assertNull(controller.verifierName)
        assertEquals(false, controller.verifierIsFullyVerified)
    }

    @Test
    fun `Given a reader that sends no reader authentication, When its request arrives, Then it reaches consent`() {
        // When
        val state = receiveEach(processedRequest(hasReaderAuthentication = false)).single()

        // Then
        assertTrue("state was $state", state is TransferEventPartialState.RequestReceived)
    }

    @Test
    fun `Given reader authentication always required, When a reader that sends none makes a request, Then the presentation is blocked before consent`() {
        // Given
        whenever(walletCoreConfig.readerAuthenticationEnforcement)
            .thenReturn(ReaderAuthenticationEnforcement.ALWAYS_REQUIRE)

        // When
        val state = receiveEach(processedRequest(hasReaderAuthentication = false)).single()

        // Then
        assertEquals(TransferEventPartialState.VerifierNotTrusted, state)
    }

    @Test
    fun `Given a trusted request was received, When a refused request follows in the session, Then the first one cannot be sent`() {
        // Given
        val states = receiveEach(
            processedRequest(hasReaderAuthentication = true, isReaderTrusted = true),
            processedRequest(hasReaderAuthentication = true),
        )
        approve(states[0])

        // When
        val sent = runBlocking { controller.sendRequestedDocuments() }

        // Then
        assertTrue("states were $states", states[0] is TransferEventPartialState.RequestReceived)
        assertEquals(TransferEventPartialState.VerifierNotTrusted, states[1])
        assertNull(controller.verifierName)
        assertTrue("sent was $sent", sent is SendRequestedDocumentsPartialState.Failure)
        verify(eudiWallet, never()).sendResponse(any())
    }

    @Test
    fun `Given an invalid signature, When proximity receives it, Then consent is blocked`() {
        // Given
        val failure = RequestProcessor.ProcessedRequest.Failure(
            error = SignatureVerificationException("Reader authentication failed")
        )

        // When
        val state = receiveEach(failure).single()

        // Then
        assertEquals(TransferEventPartialState.VerifierNotTrusted, state)
        assertEquals(false, controller.verifierIsFullyVerified)
    }

    @Test
    fun `Given an invalid reader signature, When DC API wraps it, Then consent is blocked`() {
        // Given
        controller.setConfig(PresentationControllerConfig.DcApi("initiator", startIntent = mock()))
        val failure = RequestProcessor.ProcessedRequest.Failure(
            error = DCAPIException(
                message = "Could not process device request",
                cause = SignatureVerificationException("Reader authentication failed"),
            )
        )

        // When
        val states = receiveEach(
            processedRequest(hasReaderAuthentication = true, isReaderTrusted = true),
            failure,
        )
        approve(states[0])
        val sent = runBlocking { controller.sendRequestedDocuments() }

        // Then
        assertTrue(states[0] is TransferEventPartialState.RequestReceived)
        assertEquals(TransferEventPartialState.VerifierNotTrusted, states[1])
        assertNull(controller.verifierName)
        assertEquals(false, controller.verifierIsFullyVerified)
        assertTrue(sent is SendRequestedDocumentsPartialState.Failure)
        verify(eudiWallet, never()).sendResponse(any())
    }

    @Test
    fun `Given a trusted request, When the next fails, Then the first cannot be sent`() {
        // Given
        val error = "Reader authentication failed"
        val states = receiveEach(
            processedRequest(hasReaderAuthentication = true, isReaderTrusted = true),
            RequestProcessor.ProcessedRequest.Failure(error = IllegalStateException(error)),
        )
        approve(states[0])

        // When
        val sent = runBlocking { controller.sendRequestedDocuments() }

        // Then
        assertTrue(states[0] is TransferEventPartialState.RequestReceived)
        assertEquals(TransferEventPartialState.Error(error), states[1])
        assertNull(controller.verifierName)
        assertEquals(false, controller.verifierIsFullyVerified)
        assertTrue(sent is SendRequestedDocumentsPartialState.Failure)
        verify(eudiWallet, never()).sendResponse(any())
    }

    @Test
    fun `Given a refused request, When an allowed request follows in the session, Then the allowed one is sent`() {
        // Given
        val states = receiveEach(
            processedRequest(hasReaderAuthentication = true),
            processedRequest(hasReaderAuthentication = true, isReaderTrusted = true),
        )
        approve(states[1])

        // When
        val sent = runBlocking { controller.sendRequestedDocuments() }

        // Then
        assertEquals(TransferEventPartialState.VerifierNotTrusted, states[0])
        assertTrue("states were $states", states[1] is TransferEventPartialState.RequestReceived)
        assertEquals(SendRequestedDocumentsPartialState.RequestSent, sent)
        verify(eudiWallet).sendResponse(any())
    }

    @Test
    fun `Given another request replaced the approved one, When the documents are sent, Then nothing is sent`() =
        runBlocking {
            // Given
            approve(receiveEach(processedRequest()).single())
            receiveNext(processedRequest())

            // When
            val sent = controller.sendRequestedDocuments()

            // Then
            assertEquals(mockedNotSentFailure, sent)
            verify(eudiWallet, never()).sendResponse(any())
        }

    @Test
    fun `Given a screen that still shows the replaced request, When its choice is sent, Then nothing is sent`() =
        runBlocking {
            // Given
            val (replaced, _) = receiveEach(
                processedRequest(),
                processedRequest(),
            )
            approve(replaced)

            // When
            val sent = controller.sendRequestedDocuments()

            // Then
            assertEquals(mockedNotSentFailure, sent)
            verify(eudiWallet, never()).sendResponse(any())
        }

    @Test
    fun `Given a refused request replaced the approved one, When the documents are sent, Then nothing is sent`() =
        runBlocking {
            // Given
            approve(receiveEach(processedRequest()).single())
            receiveNext(processedRequest(hasReaderAuthentication = true))

            // When
            val sent = controller.sendRequestedDocuments()

            // Then
            assertEquals(mockedNotSentFailure, sent)
            verify(eudiWallet, never()).sendResponse(any())
        }

    @Test
    fun `Given an unreadable request replaced the approved one, When the documents are sent, Then nothing is sent`() =
        runBlocking {
            // Given
            approve(receiveEach(processedRequest()).single())
            val conflictingMatches =
                listOf(mockedMatch(), mockedMatch(claimNames = listOf("given_name")))
            receiveNext(processedRequest(matches = conflictingMatches))

            // When
            val sent = controller.sendRequestedDocuments()

            // Then
            assertEquals(mockedNotSentFailure, sent)
            verify(eudiWallet, never()).sendResponse(any())
        }

    @Test
    fun `Given nothing was selected, When the documents are sent, Then nothing is sent`() =
        runBlocking {
            // Given
            receiveEach(processedRequest())
            controller.updateRequestedDocuments(emptyList())

            // When
            val sent = controller.sendRequestedDocuments()

            // Then
            assertEquals(mockedNotSentFailure, sent)
            verify(eudiWallet, never()).sendResponse(any())
        }

    @Test
    fun `Given a proximity request replaced a remote one, When the documents are sent, Then nothing is sent`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            approve(receiveEach(processedRequest()).single())
            receiveNext(processedRequest())

            // When
            val sent = controller.sendRequestedDocuments()

            // Then
            assertEquals(SendRequestedDocumentsPartialState.Failure(error = "error"), sent)
            verify(eudiWallet, never()).sendResponse(any())
        }

    @Test
    fun `Given the user approved the request that replaced another, When the documents are sent, Then they are sent`() =
        runBlocking {
            // Given
            val (replaced, current) = receiveEach(
                processedRequest(),
                processedRequest(),
            )
            approve(replaced)
            approve(current)

            // When
            val sent = controller.sendRequestedDocuments()

            // Then
            assertEquals(SendRequestedDocumentsPartialState.RequestSent, sent)
            verify(eudiWallet).sendResponse(any())
        }

    @Test
    fun `Given a remote send that failed, When the same documents are sent again, Then they are sent`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            val request = processedRequest()
            val response = ResponseResult.Success(response = mock<Response>())
            whenever(request.generateResponse(any(), any()))
                .thenReturn(ResponseResult.Failure(IllegalStateException("failed")), response)
            approve(receiveEach(request).single())
            val failed = controller.sendRequestedDocuments()

            // When
            val sent = controller.sendRequestedDocuments()

            // Then
            assertEquals(SendRequestedDocumentsPartialState.Failure(error = "failed"), failed)
            assertEquals(SendRequestedDocumentsPartialState.RequestSent, sent)
            verify(eudiWallet).sendResponse(any())
        }

    @Test
    fun `Given the user kept one of two claims, When the documents are sent, Then only that claim is sent`() =
        runBlocking {
            // Given
            val match = mockedMatch(claimNames = listOf("family_name", "birth_date"))
            val request = processedRequest(matches = listOf(match))
            val familyName = listOf(ClaimPathSegment.Key("family_name"))
            approve(receiveEach(request).single()) { claim -> claim.segments == familyName }

            // When
            val sent = controller.sendRequestedDocuments()

            // Then
            assertEquals(SendRequestedDocumentsPartialState.RequestSent, sent)
            val sentMatch = sentSelection(request).matches.single()
            assertEquals(
                listOf("family_name"),
                sentMatch.claims.keys.map { (it as MdocRequestedClaim).dataElementName },
            )
            assertSame(match.source, sentMatch.source)
            assertSame(match.transactionData, sentMatch.transactionData)
        }

    @Test
    fun `Given a request that asks for no claims, When the documents are sent, Then the document is sent without claims`() =
        runBlocking {
            // Given
            val match = mockedMatch(claimNames = emptyList())
            val request = processedRequest(matches = listOf(match))
            approve(receiveEach(request).single())

            // When
            val sent = controller.sendRequestedDocuments()

            // Then
            assertEquals(SendRequestedDocumentsPartialState.RequestSent, sent)
            val sentMatch = sentSelection(request).matches.single()
            assertTrue(sentMatch.claims.isEmpty())
            assertSame(match.source, sentMatch.source)
        }

    @Test
    fun `Given a request for two documents, When the user keeps one, Then only that document is sent`() =
        runBlocking {
            // Given
            val request = processedRequest(
                matches = listOf(
                    mockedMatch(documentId = "first", credentialId = "firstCredential"),
                    mockedMatch(documentId = "second", credentialId = "secondCredential"),
                ),
            )
            approve(receiveEach(request).single())
            controller.updateRequestedDocuments(
                controller.disclosedDocuments?.filter { it.documentId == "second" }
            )

            // When
            controller.sendRequestedDocuments()

            // Then
            assertEquals(
                listOf("second"),
                sentSelection(request).matches.map { it.credential.document.identifier },
            )
        }

    @Test
    fun `Given a choice the request does not contain, When the documents are sent, Then nothing is sent`() =
        runBlocking {
            // Given
            val request = processedRequest()
            approve(receiveEach(request).single())
            controller.updateRequestedDocuments(
                controller.disclosedDocuments?.map { it.copy(credentialId = "other") }
            )

            // When
            val sent = controller.sendRequestedDocuments()

            // Then
            assertEquals(
                SendRequestedDocumentsPartialState.Failure(
                    error = "No stored match for selection (documentId=document, " +
                            "credentialId=other, queryId=null)",
                ),
                sent,
            )
            verify(request, never()).generateResponse(any(), any())
            verify(eudiWallet, never()).sendResponse(any())
        }

    @Test
    fun `Given one credential that answers two queries, When the documents are sent, Then each query gets its own claims`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            val request = processedRequest(
                matches = listOf(
                    mockedMatch(claimNames = listOf("family_name"), source = mockedQuery("name")),
                    mockedMatch(claimNames = listOf("birth_date"), source = mockedQuery("birth")),
                ),
            )
            approve(receiveEach(request).single())

            // When
            controller.sendRequestedDocuments()

            // Then
            assertEquals(
                mapOf("name" to listOf("family_name"), "birth" to listOf("birth_date")),
                sentSelection(request).matches.associate { match ->
                    val source = match.source as PresentmentCredentialMatchSourceOpenID4VP
                    source.credentialQuery.id to
                            match.claims.keys.map { (it as MdocRequestedClaim).dataElementName }
                },
            )
        }

    @Test
    fun `Given the same match in two combinations, When the request arrives, Then it reaches consent`() {
        // Given
        val combinations = List(2) { PresentmentSelection(matches = listOf(mockedMatch())) }
        val request = processedRequest()
        whenever(request.presentmentSelections).thenReturn(combinations)

        // When
        val state = receiveEach(request).single()

        // Then
        assertTrue("state was $state", state is TransferEventPartialState.RequestReceived)
    }

    @Test
    fun `Given keys that need no authentication, When the key unlock is checked, Then the request is ready to be sent`() =
        runBlocking {
            // Given
            mockKeyProtection(userAuthenticationRequired = false)
            approve(receiveEach(processedRequest()).single())

            // When
            val states = controller.checkForKeyUnlock().toList()

            // Then
            assertEquals(listOf(CheckKeyUnlockPartialState.RequestIsReadyToBeSent), states)
        }

    @Test
    fun `Given one credential that answers two queries, When the key unlock is checked, Then the user is asked once`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            mockKeyProtection(userAuthenticationRequired = true)
            mockStoredKey(documentId = "document", keyAlias = "key")
            val request = processedRequest(
                matches = listOf(
                    mockedMatch(source = mockedQuery("first")),
                    mockedMatch(source = mockedQuery("second")),
                ),
            )
            approve(receiveEach(request).single())

            // When
            val state = controller.checkForKeyUnlock().toList().single()

            // Then
            val prompt = (state as CheckKeyUnlockPartialState.UserAuthenticationRequired)
                .authenticationData
                .single()
            prompt.onAuthenticationSuccess()
            controller.sendRequestedDocuments()
            assertEquals(mapOf("credential" to "key"), sentKeyAliases(request))
        }

    @Test
    fun `Given two credentials, When the user authenticates for each, Then each one is sent with its own unlock data`() =
        runBlocking {
            // Given
            mockKeyProtection(userAuthenticationRequired = true)
            mockStoredKey(documentId = "first", keyAlias = "firstKey")
            mockStoredKey(documentId = "second", keyAlias = "secondKey")
            val request = processedRequest(
                matches = listOf(
                    mockedMatch(documentId = "first", credentialId = "firstCredential"),
                    mockedMatch(documentId = "second", credentialId = "secondCredential"),
                ),
            )
            approve(receiveEach(request).single())
            val state = controller.checkForKeyUnlock().toList().single()

            // When
            (state as CheckKeyUnlockPartialState.UserAuthenticationRequired)
                .authenticationData
                .forEach { it.onAuthenticationSuccess() }
            controller.sendRequestedDocuments()

            // Then
            assertEquals(
                mapOf("firstCredential" to "firstKey", "secondCredential" to "secondKey"),
                sentKeyAliases(request),
            )
        }

    @Test
    fun `Given an authentication for an earlier attempt, When the key unlock is checked again, Then its unlock data is not used`() =
        runBlocking {
            // Given
            mockKeyProtection(userAuthenticationRequired = true)
            mockStoredKey(documentId = "document", keyAlias = "key")
            val request = processedRequest()
            approve(receiveEach(request).single())
            val state = controller.checkForKeyUnlock().toList().single()
            (state as CheckKeyUnlockPartialState.UserAuthenticationRequired)
                .authenticationData
                .single()
                .onAuthenticationSuccess()

            // When
            controller.checkForKeyUnlock().toList()
            controller.sendRequestedDocuments()

            // Then
            assertTrue(sentKeyAliases(request).isEmpty())
        }

    @Test
    fun `Given a document that is no longer in the wallet, When the key unlock is checked, Then it fails`() =
        runBlocking {
            // Given
            mockKeyProtection(userAuthenticationRequired = true)
            approve(receiveEach(processedRequest()).single())

            // When
            val states = controller.checkForKeyUnlock().toList()

            // Then
            assertEquals(
                listOf(CheckKeyUnlockPartialState.Failure(error = "Document not found")),
                states,
            )
        }

    @Test
    fun `Given BLE dispatch started, When transport fails, Then mark the send failed`() =
        runBlocking {
            // Given
            approve(receiveEach(processedRequest(hasReaderAuthentication = false)).single())
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())
            val error = "Bluetooth transport closed"

            // When
            controller.sendRequestedDocuments()
            listener.firstValue.onTransferEvent(TransferEvent.Error(IllegalStateException(error)))

            // Then
            assertEquals(
                ResponseReceivedPartialState.Failure(error, isProximitySendFailure = true),
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
        }

    @Test
    fun `Given a BLE response is pending, When dispatch throws, Then mark the send failed`() =
        runBlocking {
            // Given
            approve(receiveEach(processedRequest(hasReaderAuthentication = false)).single())
            val error = "Bluetooth transport closed"
            doThrow(IllegalStateException(error)).whenever(eudiWallet).sendResponse(any())

            // When
            val result = controller.sendRequestedDocuments()

            // Then
            assertEquals(
                SendRequestedDocumentsPartialState.Failure(error, isProximitySendFailure = true),
                result,
            )
        }

    @Test
    fun `Given a BLE response is pending, When generation fails, Then keep the ordinary error`() =
        runBlocking {
            // Given
            val request = processedRequest(hasReaderAuthentication = false)
            val error = "Could not prepare response"
            whenever(request.generateResponse(any(), any())).thenThrow(IllegalStateException(error))
            approve(receiveEach(request).single())

            // When
            val result = controller.sendRequestedDocuments()

            // Then
            assertEquals(SendRequestedDocumentsPartialState.Failure(error), result)
            verify(eudiWallet, never()).sendResponse(any())
        }

    @Test
    fun `Given an earlier BLE send, When another request fails, Then keep the ordinary error`() =
        runBlocking {
            // Given
            approve(receiveEach(processedRequest(hasReaderAuthentication = false)).single())
            controller.sendRequestedDocuments()
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())
            val error = "The reader disconnected"

            // When
            listener.firstValue.onTransferEvent(
                TransferEvent.RequestReceived(
                    processedRequest = processedRequest(hasReaderAuthentication = false),
                    request = mock<Request>(),
                )
            )
            listener.firstValue.onTransferEvent(TransferEvent.Error(IllegalStateException(error)))

            // Then
            assertEquals(
                ResponseReceivedPartialState.Failure(error),
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
        }

    @Test
    fun `Given an active BLE session, When Close and cleanup stop it, Then stop once`() =
        runBlocking {
            // Given
            receiveEach(processedRequest(hasReaderAuthentication = false))

            // When
            withTimeout(EVENT_TIMEOUT) { controller.stopProximityPresentation() }
            controller.stopPresentation()
            withTimeout(EVENT_TIMEOUT) { controller.stopProximityPresentation() }

            // Then
            inOrder(eudiWallet) {
                verify(eudiWallet).removeTransferEventListener(any())
                verify(eudiWallet).stopProximityPresentation()
                verifyNoMoreInteractions()
            }
        }

    @Test
    fun `Given a remote request, When declineRequest is called, Then the presentation is stopped before the refusal is sent`() {
        // Given
        controller.setConfig(remoteConfig)
        receiveEach(processedRequest(hasReaderAuthentication = false))
        clearInvocations(eudiWallet)

        // When
        controller.declineRequest()

        // Then
        inOrder(eudiWallet) {
            verify(eudiWallet).stopProximityPresentation()
            verify(eudiWallet).rejectRemotePresentation()
        }
    }

    @Test
    fun `Given a declined remote request, When declineRequest is called again, Then no second refusal is sent`() {
        // Given
        controller.setConfig(remoteConfig)
        receiveEach(processedRequest(hasReaderAuthentication = false))
        controller.declineRequest()

        // When
        controller.declineRequest()

        // Then
        verify(eudiWallet).rejectRemotePresentation()
    }

    @Test
    fun `Given a remote request that was shared, When declineRequest is called, Then no refusal is sent`() {
        // Given
        controller.setConfig(remoteConfig)
        approve(receiveEach(processedRequest(hasReaderAuthentication = false)).single())
        runBlocking { controller.sendRequestedDocuments() }

        // When
        controller.declineRequest()

        // Then
        verify(eudiWallet).sendResponse(any())
        verify(eudiWallet, never()).rejectRemotePresentation()
    }

    @Test
    fun `Given a remote request that could not be prepared for sharing, When declineRequest is called, Then the refusal is sent`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            val request = processedRequest(hasReaderAuthentication = false)
            whenever(request.generateResponse(any(), any())).thenThrow(IllegalStateException())
            approve(receiveEach(request).single())
            controller.sendRequestedDocuments()

            // When
            controller.declineRequest()

            // Then
            verify(eudiWallet).rejectRemotePresentation()
        }

    @Test
    fun `Given a remote request the wallet refused, When declineRequest is called, Then no refusal is sent`() {
        // Given
        controller.setConfig(remoteConfig)
        receiveEach(
            processedRequest(hasReaderAuthentication = false),
            processedRequest(hasReaderAuthentication = true),
        )

        // When
        controller.declineRequest()

        // Then
        verify(eudiWallet, never()).rejectRemotePresentation()
    }

    @Test
    fun `Given no request or one from a proximity reader, When declineRequest is called, Then no refusal is sent`() {
        // When
        controller.declineRequest()
        receiveEach(processedRequest(hasReaderAuthentication = false))
        controller.declineRequest()

        // Then
        verify(eudiWallet, never()).rejectRemotePresentation()
    }

    @Test
    fun `Given a remote request that was not answered, When the result of another request arrives, Then it is not reported`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            val received = receiveEach(processedRequest(hasReaderAuthentication = false)).single()
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())

            // When
            listener.firstValue.onTransferEvent(TransferEvent.ResponseSent)
            listener.firstValue.onTransferEvent(TransferEvent.Redirect(mockedRedirectUri))
            listener.firstValue.onTransferEvent(TransferEvent.Rejected(mockedRedirectUri))
            listener.firstValue.onTransferEvent(TransferEvent.Error(IllegalStateException()))

            // Then
            assertNull(controller.redirectUri)

            // When
            approve(received)
            controller.sendRequestedDocuments()
            listener.firstValue.onTransferEvent(TransferEvent.ResponseSent)

            // Then
            assertEquals(
                ResponseReceivedPartialState.Success,
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
        }

    @Test
    fun `Given a remote request that has not arrived, When an error arrives, Then it is reported`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            receiveEach()
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())
            val error = "The verifier is not available"

            // When
            listener.firstValue.onTransferEvent(TransferEvent.Error(IllegalStateException(error)))

            // Then
            assertEquals(
                ResponseReceivedPartialState.Failure(error),
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
        }

    @Test
    fun `Given a remote request that was shared, When an error arrives, Then it is reported`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            approve(receiveEach(processedRequest(hasReaderAuthentication = false)).single())
            controller.sendRequestedDocuments()
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())
            val error = "The verifier is not available"

            // When
            listener.firstValue.onTransferEvent(TransferEvent.Error(IllegalStateException(error)))

            // Then
            assertEquals(
                ResponseReceivedPartialState.Failure(error),
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
        }

    @Test
    fun `Given a remote request that was shared, When its result arrives, Then it is reported`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            approve(receiveEach(processedRequest(hasReaderAuthentication = false)).single())
            controller.sendRequestedDocuments()
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())

            // When
            listener.firstValue.onTransferEvent(TransferEvent.Redirect(mockedRedirectUri))

            // Then
            assertEquals(
                ResponseReceivedPartialState.Redirect(mockedRedirectUri),
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
            assertEquals(mockedRedirectUri, controller.redirectUri)
        }

    @Test
    fun `Given a proximity request that was shared, When its result arrives, Then it is reported`() =
        runBlocking {
            // Given
            receiveEach(processedRequest(hasReaderAuthentication = false))
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())

            // When
            listener.firstValue.onTransferEvent(TransferEvent.ResponseSent)

            // Then
            assertEquals(
                ResponseReceivedPartialState.Success,
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
        }

    @Test
    fun `Given a proximity request that was not answered, When the connection is lost, Then the send failed`() =
        runBlocking {
            // Given
            receiveEach(processedRequest(hasReaderAuthentication = false))
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())

            // When
            listener.firstValue.onTransferEvent(
                TransferEvent.Error(Error(mockedPeerDisconnectedError))
            )

            // Then
            assertEquals(
                ResponseReceivedPartialState.Failure(
                    error = mockedPeerDisconnectedError,
                    isProximitySendFailure = true,
                ),
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
        }

    @Test
    fun `Given a proximity request that was not answered, When the reader ends the session, Then the send failed`() =
        runBlocking {
            // Given
            receiveEach(processedRequest(hasReaderAuthentication = false))
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())

            // When
            listener.firstValue.onTransferEvent(TransferEvent.Disconnected)

            // Then
            assertEquals(
                ResponseReceivedPartialState.Failure(
                    error = "error",
                    isProximitySendFailure = true,
                ),
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
        }

    @Test
    fun `Given a proximity response that was sent, When the connection is lost, Then it stays a success`() =
        runBlocking {
            // Given
            receiveEach(processedRequest(hasReaderAuthentication = false))
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())
            listener.firstValue.onTransferEvent(TransferEvent.ResponseSent)

            // When
            listener.firstValue.onTransferEvent(
                TransferEvent.Error(Error(mockedPeerDisconnectedError))
            )

            // Then
            assertEquals(
                listOf(ResponseReceivedPartialState.Success, ResponseReceivedPartialState.Success),
                withTimeout(EVENT_TIMEOUT) {
                    controller.mappedCallbackStateFlow().take(2).toList()
                },
            )
        }

    @Test
    fun `Given a proximity response that was sent, When the reader ends the session, Then it stays a success`() =
        runBlocking {
            // Given
            receiveEach(processedRequest(hasReaderAuthentication = false))
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())
            listener.firstValue.onTransferEvent(TransferEvent.ResponseSent)

            // When
            listener.firstValue.onTransferEvent(TransferEvent.Disconnected)

            // Then
            assertEquals(
                listOf(ResponseReceivedPartialState.Success, ResponseReceivedPartialState.Success),
                withTimeout(EVENT_TIMEOUT) {
                    controller.mappedCallbackStateFlow().take(2).toList()
                },
            )
        }

    @Test
    fun `Given an earlier response, When the reader leaves before the next one is sent, Then the send failed`() =
        runBlocking {
            // Given
            receiveEach(processedRequest(hasReaderAuthentication = false))
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())
            listener.firstValue.onTransferEvent(TransferEvent.ResponseSent)
            listener.firstValue.onTransferEvent(
                TransferEvent.RequestReceived(
                    processedRequest = processedRequest(hasReaderAuthentication = false),
                    request = mock<Request>(),
                )
            )

            // When
            listener.firstValue.onTransferEvent(TransferEvent.Disconnected)
            withTimeout(EVENT_TIMEOUT) {
                controller.events.first { it is TransferEventPartialState.Disconnected }
            }

            // Then
            assertEquals(
                ResponseReceivedPartialState.Failure(
                    error = "error",
                    isProximitySendFailure = true,
                ),
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
        }

    @Test
    fun `Given a remote request that was shared, When its transfer is cancelled, Then only its result is reported`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            approve(receiveEach(processedRequest(hasReaderAuthentication = false)).single())
            controller.sendRequestedDocuments()
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())

            // When
            listener.firstValue.onTransferEvent(TransferEvent.Disconnected)
            listener.firstValue.onTransferEvent(TransferEvent.Rejected(redirectUri = null))

            // Then
            assertEquals(
                ResponseReceivedPartialState.Rejected(redirectUri = null),
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
        }

    @Test
    fun `Given a DC API request, When another session ends before its result, Then only its result is reported`() =
        runBlocking {
            // Given
            controller.setConfig(
                PresentationControllerConfig.DcApi("initiator", startIntent = mock())
            )
            receiveEach(processedRequest(hasReaderAuthentication = false))
            val listener = argumentCaptor<TransferEvent.Listener>()
            verify(eudiWallet).addTransferEventListener(listener.capture())
            val intent = mock<Intent>()

            // When
            listener.firstValue.onTransferEvent(TransferEvent.Disconnected)
            listener.firstValue.onTransferEvent(TransferEvent.IntentToSend(intent))

            // Then
            assertEquals(
                ResponseReceivedPartialState.IntentToSend(intent),
                withTimeout(EVENT_TIMEOUT) { controller.mappedCallbackStateFlow().first() },
            )
        }

    /**
     * The untrusted verifier is recognised by the text of the library's own error. A change of that
     * text in a new version of the library is not seen here, so it needs a look at each update.
     */
    @Test
    fun `Given a remote request from an untrusted verifier, When its error arrives, Then the verifier is not trusted`() {
        // Given
        controller.setConfig(remoteConfig)
        receiveEach()

        // When
        registeredListener().onTransferEvent(TransferEvent.Error(mockedUntrustedVerifierError))

        // Then
        assertEquals(TransferEventPartialState.VerifierNotTrusted, firstEvent())
    }

    @Test
    fun `Given a DC API request from an untrusted verifier, When it arrives, Then the verifier is not trusted`() {
        // Given
        controller.setConfig(dcApiConfig)

        // When
        val states = receiveEach(
            RequestProcessor.ProcessedRequest.Failure(error = mockedUntrustedVerifierError)
        )

        // Then
        assertEquals(listOf(TransferEventPartialState.VerifierNotTrusted), states)
    }

    @Test
    fun `Given another error in the signature of a request, When it arrives, Then it is reported as an error`() {
        // Given
        controller.setConfig(remoteConfig)
        receiveEach()

        // When
        registeredListener().onTransferEvent(
            TransferEvent.Error(mockedRequestError("Invalid signature"))
        )

        // Then
        assertEquals(TransferEventPartialState.Error(error = "error"), firstEvent())
    }

    @Test
    fun `Given a shared remote request, When the session ends after its redirect, Then only the redirect is reported`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            approve(receiveEach(processedRequest()).single())
            controller.sendRequestedDocuments()
            val listener = registeredListener()

            // When
            listener.onTransferEvent(TransferEvent.Redirect(mockedRedirectUri))
            listener.onTransferEvent(TransferEvent.Disconnected)

            // Then
            controller.mappedCallbackStateFlow().runFlowTest {
                assertEquals(ResponseReceivedPartialState.Redirect(mockedRedirectUri), awaitItem())
            }
        }

    /**
     * 1. The user shared a remote request, and the loading screen follows its result.
     * 2. Wallet Core reports every event that can end it.
     *
     * Expected result:
     * Each event reaches the screen as its own state, with its link or its error.
     */
    @Test
    fun `Given a shared remote request, When its events arrive, Then the loading screen gets a state for each`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            mockKeyProtection(userAuthenticationRequired = false)
            approve(receiveEach(processedRequest()).single())
            controller.sendRequestedDocuments()
            val listener = registeredListener()
            val intent = mock<Intent>()

            controller.observeSentDocumentsRequest().runFlowTest {
                val beforeResult = awaitItem()

                // When
                val states = listOf(
                    TransferEvent.Redirect(mockedRedirectUri),
                    TransferEvent.Rejected(redirectUri = mockedRedirectUri),
                    TransferEvent.IntentToSend(intent),
                    TransferEvent.Error(IllegalStateException("not sent")),
                    TransferEvent.ResponseSent,
                ).map { event ->
                    listener.onTransferEvent(event)
                    awaitItem()
                }

                // Then
                assertEquals(WalletCorePartialState.RequestIsReadyToBeSent, beforeResult)
                assertEquals(
                    listOf(
                        WalletCorePartialState.Redirect(mockedRedirectUri),
                        WalletCorePartialState.Rejected(redirectUri = mockedRedirectUri),
                        WalletCorePartialState.IntentToSend(intent),
                        WalletCorePartialState.Failure(error = "not sent"),
                        WalletCorePartialState.Success,
                    ),
                    states,
                )
            }
        }

    @Test
    fun `Given a proximity send that failed, When the loading screen follows it, Then the state says so`() =
        runBlocking {
            // Given
            mockKeyProtection(userAuthenticationRequired = false)
            approve(receiveEach(processedRequest()).single())
            controller.sendRequestedDocuments()

            controller.observeSentDocumentsRequest().runFlowTest {
                val beforeResult = awaitItem()

                // When
                registeredListener().onTransferEvent(
                    TransferEvent.Error(IllegalStateException("not sent"))
                )

                // Then
                assertEquals(WalletCorePartialState.RequestIsReadyToBeSent, beforeResult)
                assertEquals(
                    WalletCorePartialState.Failure(
                        error = "not sent",
                        isProximitySendFailure = true,
                    ),
                    awaitItem(),
                )
            }
        }

    @Test
    fun `Given a key that cannot be unlocked, When the loading screen follows the request, Then it fails`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            mockKeyProtection(userAuthenticationRequired = true)
            approve(receiveEach(processedRequest()).single())

            // Then
            controller.observeSentDocumentsRequest().runFlowTest {
                assertEquals(WalletCorePartialState.Failure("Document not found"), awaitItem())
            }
        }

    @Test
    fun `Given an OpenID4VP request, When it is opened, Then a proximity session is stopped first and it is in progress`() {
        // Given
        controller.setConfig(remoteConfig)

        // When
        receiveEach(processedRequest())
        awaitOpenId4VpStart()

        // Then
        assertTrue(remotePresentationStatus.isInProgress)
        inOrder(eudiWallet) {
            verify(eudiWallet).addTransferEventListener(any())
            verify(eudiWallet).stopProximityPresentation()
            verify(eudiWallet).startRemotePresentation(any(), anyOrNull())
        }
    }

    @Test
    fun `Given a DC API request, When it is opened, Then a proximity session is stopped first and it is in progress`() {
        // Given
        controller.setConfig(dcApiConfig)

        // When
        receiveEach(processedRequest())
        awaitDcApiStart()

        // Then
        assertTrue(remotePresentationStatus.isInProgress)
        inOrder(eudiWallet) {
            verify(eudiWallet).addTransferEventListener(any())
            verify(eudiWallet).stopProximityPresentation()
            verify(eudiWallet).startDCAPIPresentation(any())
        }
    }

    @Test
    fun `Given a proximity presentation, When a request arrives, Then no remote presentation is in progress and nothing is stopped`() {
        // When
        receiveEach(processedRequest())

        // Then
        assertFalse(remotePresentationStatus.isInProgress)
        verify(eudiWallet, never()).stopProximityPresentation()
    }

    @Test
    fun `Given a proximity presentation, When a reader connects, Then the connection is reported and its session stays`() =
        runBlocking {
            // Given
            receiveEach()

            // When
            registeredListener().onTransferEvent(TransferEvent.Connected)

            // Then
            assertEquals(
                TransferEventPartialState.Connected,
                withTimeout(EVENT_TIMEOUT) { controller.events.first() },
            )
            verify(eudiWallet, never()).stopProximityPresentation()
        }

    @Test
    fun `Given a remote presentation, When it is stopped, Then it is no longer in progress`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            receiveEach(processedRequest())

            // When
            controller.stopPresentation()

            // Then
            awaitNoRemotePresentation()
        }

    @Test
    fun `Given a remote request that cannot be opened, When it fails, Then it is no longer in progress`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            whenever(eudiWallet.startRemotePresentation(any(), anyOrNull()))
                .thenThrow(IllegalStateException("Not supported scheme"))

            // When
            val state = withTimeout(EVENT_TIMEOUT) { controller.events.first() }

            // Then
            assertEquals(TransferEventPartialState.Error(error = "Not supported scheme"), state)
            awaitNoRemotePresentation()
        }

    @Test
    fun `Given a newer remote presentation, When the earlier one ends, Then one is still in progress`() {
        // Given
        val newer = mock<WalletCorePresentationController>()
        remotePresentationStatus.start(controller)
        remotePresentationStatus.start(newer)

        // When
        remotePresentationStatus.end(controller)

        // Then
        assertTrue(remotePresentationStatus.isInProgress)
    }

    @Test
    fun `Given an approved OpenID4VP request, When a reader still connects, Then the request is declined and nothing is sent`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            approve(receiveEach(processedRequest()).single())
            awaitOpenId4VpStart()
            val listener = registeredListener()
            clearInvocations(eudiWallet)

            // When
            listener.onTransferEvent(TransferEvent.Connected)

            // Then
            assertEquals(
                TransferEventPartialState.Error(error = "error"),
                withTimeout(EVENT_TIMEOUT) { controller.events.take(2).toList() }.last(),
            )
            assertEquals(
                SendRequestedDocumentsPartialState.Failure(error = "error"),
                controller.sendRequestedDocuments(),
            )
            inOrder(eudiWallet) {
                verify(eudiWallet).stopProximityPresentation()
                verify(eudiWallet).rejectRemotePresentation()
            }
            verify(eudiWallet, never()).sendResponse(any())
        }

    @Test
    fun `Given an approved DC API request, When a reader still connects, Then the request ends and nothing is sent`() =
        runBlocking {
            // Given
            controller.setConfig(dcApiConfig)
            approve(receiveEach(processedRequest()).single())
            awaitDcApiStart()
            val listener = registeredListener()
            clearInvocations(eudiWallet)

            // When
            listener.onTransferEvent(TransferEvent.Connected)

            // Then
            assertEquals(
                TransferEventPartialState.Error(error = "error"),
                withTimeout(EVENT_TIMEOUT) { controller.events.take(2).toList() }.last(),
            )
            assertEquals(
                SendRequestedDocumentsPartialState.Failure(error = "error"),
                controller.sendRequestedDocuments(),
            )
            verify(eudiWallet).stopProximityPresentation()
            verify(eudiWallet, never()).rejectRemotePresentation()
            verify(eudiWallet, never()).sendResponse(any())
        }

    @Test
    fun `Given a response that is being generated, When a reader still connects, Then nothing is sent`() =
        runBlocking {
            // Given
            val request = processedRequest()
            controller.setConfig(remoteConfig)
            approve(receiveEach(request).single())
            awaitOpenId4VpStart()
            val listener = registeredListener()
            whenever(request.generateResponse(any(), any())).thenAnswer {
                listener.onTransferEvent(TransferEvent.Connected)
                ResponseResult.Success(response = mock<Response>())
            }

            // When
            val state = controller.sendRequestedDocuments()

            // Then
            assertEquals(SendRequestedDocumentsPartialState.Failure(error = "error"), state)
            verify(eudiWallet, never()).sendResponse(any())
        }

    @Test
    fun `Given a remote request that has not arrived, When a reader still connects, Then only its session ends`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            receiveEach()
            awaitOpenId4VpStart()
            val listener = registeredListener()
            clearInvocations(eudiWallet)

            // When
            listener.onTransferEvent(TransferEvent.Connected)
            listener.onTransferEvent(
                TransferEvent.RequestReceived(
                    processedRequest = processedRequest(),
                    request = mock<Request>(),
                )
            )

            // Then
            verify(eudiWallet).stopProximityPresentation()
            verify(eudiWallet, never()).rejectRemotePresentation()
            approve(withTimeout(EVENT_TIMEOUT) { controller.events.first() })
            assertEquals(
                SendRequestedDocumentsPartialState.RequestSent,
                controller.sendRequestedDocuments(),
            )
        }

    @Test
    fun `Given an answered remote request, When a reader still connects, Then the result is still reported`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            approve(receiveEach(processedRequest()).single())
            controller.sendRequestedDocuments()
            val listener = registeredListener()

            // When
            listener.onTransferEvent(TransferEvent.Connected)
            listener.onTransferEvent(TransferEvent.ResponseSent)

            // Then
            val states = withTimeout(EVENT_TIMEOUT) { controller.events.take(2).toList() }
            assertTrue(states.first() is TransferEventPartialState.RequestReceived)
            assertEquals(TransferEventPartialState.ResponseSent, states.last())
            verify(eudiWallet, never()).rejectRemotePresentation()
        }

    @Test
    fun `Given a reader that connected after the answer, When the user tries again, Then nothing more is sent`() =
        runBlocking {
            // Given
            controller.setConfig(remoteConfig)
            approve(receiveEach(processedRequest()).single())
            controller.sendRequestedDocuments()
            registeredListener().onTransferEvent(TransferEvent.Connected)

            // When
            val state = controller.sendRequestedDocuments()

            // Then
            assertEquals(SendRequestedDocumentsPartialState.Failure(error = "error"), state)
            verify(eudiWallet).sendResponse(any())
        }

    private fun awaitOpenId4VpStart() {
        verify(eudiWallet, timeout(EVENT_TIMEOUT.inWholeMilliseconds))
            .startRemotePresentation(any(), anyOrNull())
    }

    private fun awaitDcApiStart() {
        verify(eudiWallet, timeout(EVENT_TIMEOUT.inWholeMilliseconds))
            .startDCAPIPresentation(any())
    }

    private fun registeredListener(): TransferEvent.Listener {
        val listener = argumentCaptor<TransferEvent.Listener>()
        verify(eudiWallet).addTransferEventListener(listener.capture())
        return listener.firstValue
    }

    private fun firstEvent(): TransferEventPartialState = runBlocking {
        withTimeout(EVENT_TIMEOUT) { controller.events.first() }
    }

    private suspend fun awaitNoRemotePresentation() = withTimeout(EVENT_TIMEOUT) {
        while (remotePresentationStatus.isInProgress) delay(10.milliseconds)
    }

    private val remoteConfig = PresentationControllerConfig.OpenId4VP(
        uri = "eudi-openid4vp://verifier.example",
        initiator = "initiator",
    )

    private val dcApiConfig = PresentationControllerConfig.DcApi(
        initiator = "initiator",
        startIntent = mock(),
    )

    private val mockedRedirectUri = URI("https://verifier.example/result")

    private val mockedUntrustedVerifierError = mockedRequestError("Untrusted x5c")

    /**
     * The error the OpenID4VP library raises for a request object it refuses. Wallet Core does not
     * pass the library's types on to the app, so the error is built by name.
     */
    private fun mockedRequestError(cause: String): Throwable {
        val error = Class.forName("$OPENID4VP_PACKAGE.RequestValidationError\$InvalidJarJwt")
            .getConstructor(String::class.java)
            .newInstance(cause)
        return Class.forName("$OPENID4VP_PACKAGE.AuthorizationRequestException")
            .constructors
            .single()
            .newInstance(error) as Throwable
    }

    private val mockedNotSentFailure = SendRequestedDocumentsPartialState.Failure(
        error = "error",
        isProximitySendFailure = true,
    )

    private val mockedPeerDisconnectedError = "Peer disconnected without proper session termination"

    /**
     * Starts the presentation events and hands each of [requests], in order, to the listener the
     * controller registered with Wallet Core, returning the state each one produced. Call it once
     * per test: the events replay their last two states to a new collector.
     */
    private fun receiveEach(
        vararg requests: RequestProcessor.ProcessedRequest,
    ): List<TransferEventPartialState> = runBlocking {
        val states = Channel<TransferEventPartialState>(capacity = Channel.UNLIMITED)
        val collector = launch(Dispatchers.Default) {
            controller.events.collect { states.send(it) }
        }
        val listener = argumentCaptor<TransferEvent.Listener>()
        verify(
            eudiWallet,
            timeout(EVENT_TIMEOUT.inWholeMilliseconds)
        ).addTransferEventListener(listener.capture())

        val received = requests.map { request ->
            listener.firstValue.onTransferEvent(
                TransferEvent.RequestReceived(
                    processedRequest = request,
                    request = mock<Request>()
                )
            )
            withTimeout(EVENT_TIMEOUT) { states.receive() }
        }
        collector.cancel()

        received
    }

    /** Hands [request] to the listener [receiveEach] registered, as a later one of the session. */
    private fun receiveNext(request: RequestProcessor.ProcessedRequest) {
        val listener = argumentCaptor<TransferEvent.Listener>()
        verify(eudiWallet).addTransferEventListener(listener.capture())
        listener.firstValue.onTransferEvent(
            TransferEvent.RequestReceived(
                processedRequest = request,
                request = mock<Request>(),
            )
        )
    }

    /**
     * Approves the claims of [received] that [isKept] keeps; everything it asks for by default, as
     * the request screen does when it shows it.
     */
    private fun approve(
        received: TransferEventPartialState,
        isKept: (ClaimPathDomain) -> Boolean = { true },
    ) {
        val matches = (received as TransferEventPartialState.RequestReceived)
            .combinationsDomain
            .single()
            .matches

        controller.updateRequestedDocuments(
            matches.map { match ->
                PresentationSelectionDomain(
                    requestId = match.requestId,
                    documentId = match.documentId,
                    credentialId = match.credentialId,
                    queryId = match.queryId,
                    selectedClaims = match.requestedClaims.filter(isKept).toSet(),
                )
            }
        )
    }

    /** What the controller handed to [request] as the user's choice. */
    private suspend fun sentSelection(
        request: RequestProcessor.ProcessedRequest.Success,
    ): PresentmentSelection {
        val selection = argumentCaptor<PresentmentSelection>()
        verify(request).generateResponse(selection.capture(), any())
        return selection.firstValue
    }

    /** The key that the unlock data handed to [request] opens, by credential. */
    private suspend fun sentKeyAliases(
        request: RequestProcessor.ProcessedRequest.Success,
    ): Map<String, String> {
        val keyUnlockData = argumentCaptor<Map<String, KeyUnlockData>>()
        verify(request).generateResponse(any(), keyUnlockData.capture())
        return keyUnlockData.firstValue.mapValues { (_, unlockData) ->
            (unlockData as AndroidKeystoreKeyUnlockData).alias
        }
    }

    /** Stores a document whose current credential is bound to [keyAlias] of the Keystore. */
    private suspend fun mockStoredKey(documentId: String, keyAlias: String) {
        val mockedKeyInfo = mock<AndroidKeystoreKeyInfo> {
            on { algorithm } doReturn Algorithm.ESP256
        }
        val mockedSecureArea = mock<AndroidKeystoreSecureArea>()
        whenever(mockedSecureArea.getKeyInfo(keyAlias)).thenReturn(mockedKeyInfo)
        val mockedCredential = mock<SecureAreaBoundCredential> {
            on { secureArea } doReturn mockedSecureArea
            on { alias } doReturn keyAlias
        }
        val mockedDocument = mock<IssuedDocument>()
        whenever(mockedDocument.findCredential(anyOrNull())).thenReturn(mockedCredential)
        whenever(eudiWallet.getDocumentById(documentId)).thenReturn(mockedDocument)
    }

    private fun mockKeyProtection(userAuthenticationRequired: Boolean) {
        whenever(eudiWallet.keyProtectionState).thenReturn(
            KeyProtectionState(
                userAuthenticationRequired = userAuthenticationRequired,
                useStrongBox = false,
            )
        )
    }

    private fun mockedKeyStore(): KeyStoreSpi {
        val key = KeyPairGenerator.getInstance("EC").generateKeyPair().private
        return mock { on { engineGetKey(any(), anyOrNull()) } doReturn key }
    }

    private fun mockedQuery(id: String) = PresentmentCredentialMatchSourceOpenID4VP(
        credentialQuery = mock<DcqlCredentialQuery> { on { this.id } doReturn id }
    )

    /** The same document by default, so that only the request tells two approvals apart. */
    private fun mockedMatch(
        claimNames: List<String> = listOf("family_name"),
        documentId: String = "document",
        credentialId: String = "credential",
        source: PresentmentCredentialMatchSource = PresentmentCredentialMatchSourceIso18013(
            docRequest = mock()
        ),
    ): PresentmentCredentialMatch {
        val mockedDocument = mock<Document> { on { identifier } doReturn documentId }
        val mockedCredential = mock<Credential> {
            on { document } doReturn mockedDocument
            on { identifier } doReturn credentialId
        }

        return PresentmentCredentialMatch(
            credential = mockedCredential,
            claims = claimNames.associate { claimName ->
                MdocRequestedClaim(
                    docType = "eu.europa.ec.eudi.pid.1",
                    namespaceName = "eu.europa.ec.eudi.pid.1",
                    dataElementName = claimName,
                    intentToRetain = false,
                ) to mock<MdocClaim>()
            },
            source = source,
            transactionData = emptyList(),
            transactionUserInput = emptyMap(),
        )
    }

    /**
     * An mdoc reader's request for [matches]: it names a requester identity only when it carried
     * reader authentication, and has trust metadata only when that is trusted. Its response, should
     * it be sent, is an empty success.
     */
    private fun processedRequest(
        hasReaderAuthentication: Boolean = false,
        isReaderTrusted: Boolean = false,
        matches: List<PresentmentCredentialMatch> = listOf(mockedMatch()),
    ): RequestProcessor.ProcessedRequest.Success {
        val identities: List<RequesterIdentity> =
            if (hasReaderAuthentication) {
                listOf(Iso18013RequesterIdentity(certChain = mock<X509CertChain>()))
            } else {
                emptyList()
            }
        val metadata = if (isReaderTrusted) TrustMetadata(displayName = "Reader") else null

        val request: RequestProcessor.ProcessedRequest.Success = mock {
            on { requester } doReturn Requester(requesterIdentities = identities)
            on { trustMetadata } doReturn metadata
            on { presentmentSelections } doReturn listOf(PresentmentSelection(matches = matches))
            on { generateResponse(any(), any()) } doReturn
                    ResponseResult.Success(response = mock<Response>())
        }
        whenever(request.getOrThrow()).thenReturn(request)

        return request
    }

    /**
     * The Android Keystore, which does not exist under Robolectric, as far as reading a signing key
     * needs it: [keyStore] holds the key, which the user unlocks for a period of time.
     */
    private class FakeAndroidKeyStoreProvider(
        private val keyStore: KeyStoreSpi,
    ) : Provider("AndroidKeyStore", 1.0, "Test") {

        override fun getService(type: String, algorithm: String): Service? = when (type) {
            "KeyStore" -> service(type, algorithm, keyStore)
            "KeyFactory" -> service(type, algorithm, FakeKeyFactory())
            else -> null
        }

        private fun service(type: String, algorithm: String, instance: Any) =
            object : Service(this, type, algorithm, instance.javaClass.name, null, null) {
                override fun newInstance(constructorParameter: Any?): Any = instance

                override fun supportsParameter(parameter: Any?): Boolean = true
            }
    }

    private class FakeKeyFactory : KeyFactorySpi() {

        override fun <T : KeySpec> engineGetKeySpec(key: Key, keySpec: Class<T>): T? =
            keySpec.cast(
                mock<KeyInfo> { on { userAuthenticationValidityDurationSeconds } doReturn 30 }
            )

        override fun engineGeneratePublic(keySpec: KeySpec): PublicKey? = null

        override fun engineGeneratePrivate(keySpec: KeySpec): PrivateKey? = null

        override fun engineTranslateKey(key: Key): Key = key
    }

    private companion object {
        val EVENT_TIMEOUT = 10.seconds

        const val OPENID4VP_PACKAGE = "eu.europa.ec.eudi.openid4vp"
    }
}
