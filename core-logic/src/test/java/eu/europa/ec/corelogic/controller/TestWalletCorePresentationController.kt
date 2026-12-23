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
import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.businesslogic.controller.storage.PrefKeys
import eu.europa.ec.corelogic.config.ReaderAuthenticationEnforcement
import eu.europa.ec.corelogic.config.WalletCoreConfig
import eu.europa.ec.corelogic.model.PresentationSelectionDomain
import eu.europa.ec.eudi.iso18013.transfer.TransferEvent
import eu.europa.ec.eudi.iso18013.transfer.response.Request
import eu.europa.ec.eudi.iso18013.transfer.response.RequestProcessor
import eu.europa.ec.eudi.iso18013.transfer.response.Response
import eu.europa.ec.eudi.iso18013.transfer.response.ResponseResult
import eu.europa.ec.eudi.wallet.EudiWallet
import eu.europa.ec.eudi.wallet.dcapi.DCAPIException
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.timeout
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.multipaz.claim.MdocClaim
import org.multipaz.credential.Credential
import org.multipaz.crypto.SignatureVerificationException
import org.multipaz.crypto.X509CertChain
import org.multipaz.document.Document
import org.multipaz.presentment.CredentialMatchSourceIso18013
import org.multipaz.presentment.CredentialPresentmentSetOptionMemberMatch
import org.multipaz.presentment.CredentialSelection
import org.multipaz.request.Iso18013RequesterIdentity
import org.multipaz.request.MdocRequestedClaim
import org.multipaz.request.Requester
import org.multipaz.request.RequesterIdentity
import org.multipaz.trustmanagement.TrustMetadata
import org.robolectric.RobolectricTestRunner
import java.net.URI
import java.util.Locale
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

    private lateinit var controller: WalletCorePresentationController

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        runBlocking {
            whenever(prefKeys.getSessionId()).thenReturn("session")
        }
        whenever(resourceProvider.genericErrorMessage()).thenReturn("error")
        whenever(resourceProvider.getLocale()).thenReturn(Locale.US)
        whenever(walletCoreConfig.readerAuthenticationEnforcement)
            .thenReturn(ReaderAuthenticationEnforcement.ENFORCE_IF_PRESENT)
        controller = WalletCorePresentationControllerImpl(
            resourceProvider = resourceProvider,
            prefKeys = prefKeys,
            walletCoreConfig = walletCoreConfig,
            logController = logController,
            dispatcher = Dispatchers.Default,
            walletCore = eudiWallet,
        )
        controller.setConfig(PresentationControllerConfig.Ble(initiator = "initiator"))
    }

    @After
    fun after() {
        controller.stopPresentation()
        closeable.close()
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
            val conflictingMatches = listOf(mockedMatch(), mockedMatch(claimName = "given_name"))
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

    private val remoteConfig = PresentationControllerConfig.OpenId4VP(
        uri = "eudi-openid4vp://verifier.example",
        initiator = "initiator",
    )

    private val mockedRedirectUri = URI("https://verifier.example/result")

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

    /** Approves everything [received] asks for, as the request screen does when it shows it. */
    private fun approve(received: TransferEventPartialState) {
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
                    selectedClaims = match.requestedClaims.toSet(),
                )
            }
        )
    }

    /** The same document each time, so that only the request tells two approvals apart. */
    private fun mockedMatch(
        claimName: String = "family_name",
    ): CredentialPresentmentSetOptionMemberMatch {
        val mockedDocument = mock<Document> { on { identifier } doReturn "document" }
        val mockedCredential = mock<Credential> {
            on { document } doReturn mockedDocument
            on { identifier } doReturn "credential"
        }
        val requestedClaim = MdocRequestedClaim(
            docType = "eu.europa.ec.eudi.pid.1",
            namespaceName = "eu.europa.ec.eudi.pid.1",
            dataElementName = claimName,
            intentToRetain = false,
        )

        return CredentialPresentmentSetOptionMemberMatch(
            credential = mockedCredential,
            claims = mapOf(requestedClaim to mock<MdocClaim>()),
            source = CredentialMatchSourceIso18013(docRequest = mock()),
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
        matches: List<CredentialPresentmentSetOptionMemberMatch> = listOf(mockedMatch()),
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
            on { presentmentSelections } doReturn listOf(CredentialSelection(matches = matches))
            on { generateResponse(any(), any()) } doReturn
                    ResponseResult.Success(response = mock<Response>())
        }
        whenever(request.getOrThrow()).thenReturn(request)

        return request
    }

    private companion object {
        val EVENT_TIMEOUT = 10.seconds
    }
}
