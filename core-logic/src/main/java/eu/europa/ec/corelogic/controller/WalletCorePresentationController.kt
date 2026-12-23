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
import androidx.activity.ComponentActivity
import eu.europa.ec.authenticationlogic.model.BiometricCrypto
import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.businesslogic.controller.storage.PrefKeys
import eu.europa.ec.businesslogic.extension.safeAsync
import eu.europa.ec.businesslogic.extension.toUri
import eu.europa.ec.corelogic.config.WalletCoreConfig
import eu.europa.ec.corelogic.di.WalletCoreScope
import eu.europa.ec.corelogic.di.getOrCreateKoinScope
import eu.europa.ec.corelogic.extension.hasInvalidReaderSignature
import eu.europa.ec.corelogic.extension.isRefusedByReaderAuthentication
import eu.europa.ec.corelogic.extension.toClaimPath
import eu.europa.ec.corelogic.extension.toRegistrationStatusDomain
import eu.europa.ec.corelogic.model.AuthenticationDataDomain
import eu.europa.ec.corelogic.model.PresentationCombinationDomain
import eu.europa.ec.corelogic.model.PresentationMatchDomain
import eu.europa.ec.corelogic.model.PresentationSelectionDomain
import eu.europa.ec.corelogic.model.RegistrationStatusDomain
import eu.europa.ec.corelogic.model.RelyingPartyDomain
import eu.europa.ec.corelogic.model.identityKey
import eu.europa.ec.corelogic.model.requesterUniqueIdOrNull
import eu.europa.ec.corelogic.model.resolveRequesterName
import eu.europa.ec.corelogic.util.EudiWalletListenerWrapper
import eu.europa.ec.eudi.iso18013.transfer.TransferEvent
import eu.europa.ec.eudi.iso18013.transfer.response.RequestProcessor
import eu.europa.ec.eudi.iso18013.transfer.toKotlinResult
import eu.europa.ec.eudi.wallet.EudiWallet
import eu.europa.ec.eudi.wallet.dcapi.process.openid4vp.ProcessedOpenId4VpDCAPIRequest
import eu.europa.ec.eudi.wallet.document.DocumentExtensions.getDefaultKeyUnlockData
import eu.europa.ec.eudi.wallet.transfer.openId4vp.dcql.ProcessedDcqlRequest
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.multipaz.presentment.CredentialPresentmentSetOptionMemberMatch
import org.multipaz.presentment.CredentialSelection
import org.multipaz.securearea.KeyUnlockData
import java.net.URI
import java.util.concurrent.atomic.AtomicReference

sealed class PresentationControllerConfig(val initiatorRoute: String) {
    data class OpenId4VP(val uri: String, val initiator: String) :
        PresentationControllerConfig(initiator)

    data class Ble(val initiator: String) : PresentationControllerConfig(initiator)

    data class DcApi(val initiator: String, val startIntent: Intent) :
        PresentationControllerConfig(initiator)
}

sealed class TransferEventPartialState {
    data object Connected : TransferEventPartialState()
    data object Connecting : TransferEventPartialState()
    data object Disconnected : TransferEventPartialState()
    data class Error(
        val error: String,
        val isProximitySendFailure: Boolean = false,
    ) : TransferEventPartialState()

    data class QrEngagementReady(val qrCode: String) : TransferEventPartialState()
    data class RequestReceived(
        val combinationsDomain: List<PresentationCombinationDomain>,
        val relyingParty: RelyingPartyDomain,
    ) : TransferEventPartialState()

    data object VerifierNotTrusted : TransferEventPartialState()

    data object ResponseSent : TransferEventPartialState()
    data class Redirect(val uri: URI) : TransferEventPartialState()
    data class Rejected(val redirectUri: URI?) : TransferEventPartialState()
    data class IntentToSend(val intent: Intent) : TransferEventPartialState()
}

sealed class CheckKeyUnlockPartialState {
    data class Failure(val error: String) : CheckKeyUnlockPartialState()
    data class UserAuthenticationRequired(
        val authenticationData: List<AuthenticationDataDomain>,
    ) : CheckKeyUnlockPartialState()

    data object RequestIsReadyToBeSent : CheckKeyUnlockPartialState()
}

sealed class SendRequestedDocumentsPartialState {
    data class Failure(
        val error: String,
        val isProximitySendFailure: Boolean = false,
    ) : SendRequestedDocumentsPartialState()

    data object RequestSent : SendRequestedDocumentsPartialState()
}

sealed class ResponseReceivedPartialState {
    data object Success : ResponseReceivedPartialState()
    data class Redirect(val uri: URI) : ResponseReceivedPartialState()
    data class Rejected(val redirectUri: URI?) : ResponseReceivedPartialState()
    data class Failure(
        val error: String,
        val isProximitySendFailure: Boolean = false,
    ) : ResponseReceivedPartialState()

    data class IntentToSend(val intent: Intent) : ResponseReceivedPartialState()
}

sealed class WalletCorePartialState {
    data class UserAuthenticationRequired(
        val authenticationData: List<AuthenticationDataDomain>,
    ) : WalletCorePartialState()

    data class Failure(
        val error: String,
        val isProximitySendFailure: Boolean = false,
    ) : WalletCorePartialState()

    data object Success : WalletCorePartialState()
    data class Redirect(val uri: URI) : WalletCorePartialState()
    data class Rejected(val redirectUri: URI?) : WalletCorePartialState()
    data object RequestIsReadyToBeSent : WalletCorePartialState()
    data class IntentToSend(val intent: Intent) : WalletCorePartialState()
}

/**
 * The app's single entry point to a live presentation session (one instance per presentation,
 * inside the per-presentation Koin scope). Requests are exposed as pure-domain
 * [PresentationCombinationDomain]s and the raw Wallet Core SDK matches never leave the controller,
 * so no Wallet Core types reach the UI.
 * */
interface WalletCorePresentationController {
    /**
     * Hot flow of the Wallet Core SDK's status callbacks. The SDK listener attaches on first collection
     * (shared `Lazily`, which is also what starts the configured transport) and is removed when
     * the per-presentation scope is cancelled, ending the presentation.
     * */
    val events: SharedFlow<TransferEventPartialState>

    /**
     * The user's pending disclosure decision — one [PresentationSelectionDomain] per match kept.
     * (The per-credential [KeyUnlockData] captured during the biometric step lives in the
     * controller, not on the selection.)
     * */
    val disclosedDocuments: List<PresentationSelectionDomain>?

    /**
     * Verifier name so it can be retrieve across screens
     * */
    val verifierName: String?

    val verifierIsFullyVerified: Boolean?

    /**
     * Indicates whether the received request permits per-claim disclosure.
     *
     * Returns `false` for DCQL requests (including OpenID4VP over DC-API), as these protocols
     * validate the selection as a complete set. Returns `true` for standard ISO-18013-5 requests
     * where the user can selectively disclose specific attributes.
     *
     * @throws IllegalStateException if accessed before a request has been received and processed.
     */
    val requestAllowsClaimSelection: Boolean

    /**
     * Who started the presentation
     * */
    val initiatorRoute: String

    val redirectUri: URI?

    val pendingIntent: Intent?

    /**
     * Set [PresentationControllerConfig]
     * */
    fun setConfig(config: PresentationControllerConfig)

    /**
     * Terminates the presentation and kills the coroutine scope that [events] live in.
     * */
    fun stopPresentation()

    /** Stops the proximity session and waits for teardown before starting another. */
    suspend fun stopProximityPresentation()

    /**
     * Tells the verifier of an OpenID4VP request that the user declined it. Does nothing when the
     * wallet refused the request before showing it, or when it was already answered by sharing or
     * declining it.
     */
    fun declineRequest()

    /**
     * Starts QR engagement. This will trigger [events] emission.
     *
     * [TransferEventPartialState.QrEngagementReady] -> QR String to show QR
     *
     * [TransferEventPartialState.Connecting] -> Connecting
     *
     * [TransferEventPartialState.Connected] -> Connected. We can proceed to the next screen
     * */
    fun startQrEngagement()

    /**
     * Enable/Disable NFC service
     * */
    fun toggleNfcEngagement(componentActivity: ComponentActivity, toggle: Boolean)

    /**
     * Emits the key-unlock step for the send flow:
     * [CheckKeyUnlockPartialState.UserAuthenticationRequired] (one biometric prompt per
     * credential) when the config requires authentication, otherwise
     * [CheckKeyUnlockPartialState.RequestIsReadyToBeSent].
     * */
    fun checkForKeyUnlock(): Flow<CheckKeyUnlockPartialState>

    /**
     * Build the Wallet Core [CredentialSelection] from [disclosedDocuments] and
     * dispatch it to the Wallet Core SDK. Proximity transport errors during dispatch are
     * reported separately from preparation errors, because the session cannot be reused. Nothing
     * is sent when [disclosedDocuments] is empty or was chosen for an earlier request.
     */
    suspend fun sendRequestedDocuments(): SendRequestedDocumentsPartialState

    fun updateRequestedDocuments(disclosedDocuments: List<PresentationSelectionDomain>?)

    fun mappedCallbackStateFlow(): Flow<ResponseReceivedPartialState>

    /**
     * Merges [checkForKeyUnlock] and [mappedCallbackStateFlow] into the single
     * [WalletCorePartialState] stream the loading screen observes.
     * */
    fun observeSentDocumentsRequest(): Flow<WalletCorePartialState>
}

/**
 * Whether a remote presentation, over OpenID4VP or the Digital Credentials API, is in progress.
 * The NFC engagement service reads it to refuse readers meanwhile: Wallet Core reports every
 * presentation to the same listeners and records it in one current history entry, so a reader that
 * connects would take the place of the request the user is answering.
 */
class RemotePresentationStatus {

    private val current = AtomicReference<WalletCorePresentationController?>(null)

    val isInProgress: Boolean
        get() = current.get() != null

    internal fun start(presentation: WalletCorePresentationController) {
        current.set(presentation)
    }

    /** Does nothing when another remote presentation has started since. */
    internal fun end(presentation: WalletCorePresentationController) {
        current.compareAndSet(presentation, null)
    }
}

class WalletCorePresentationControllerImpl(
    private val resourceProvider: ResourceProvider,
    private val prefKeys: PrefKeys,
    private val walletCoreConfig: WalletCoreConfig,
    private val logController: LogController,
    private val remotePresentationStatus: RemotePresentationStatus,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    walletCore: EudiWallet? = null,
) : WalletCorePresentationController {

    private var _eudiWallet: EudiWallet? = walletCore

    private val eudiWallet: EudiWallet
        get() {

            val sessionId = runBlocking(Dispatchers.IO) { prefKeys.getSessionId() }

            if (sessionId.isEmpty()) {
                throw RuntimeException("Missing SessionId")
            }

            return _eudiWallet
                ?: getOrCreateKoinScope<WalletCoreScope>(sessionId).get<EudiWallet>()
                    .also {
                        _eudiWallet = it
                    }
        }

    private val genericErrorMessage = resourceProvider.genericErrorMessage()

    private val coroutineScope = CoroutineScope(dispatcher + SupervisorJob())
    private val stopProximityJob = CoroutineScope(dispatcher).launch(start = CoroutineStart.LAZY) {
        coroutineScope.coroutineContext.job.cancelAndJoin()
        eudiWallet.stopProximityPresentation()
    }

    private lateinit var _config: PresentationControllerConfig

    override var disclosedDocuments: List<PresentationSelectionDomain>? = null

    // The Wallet Core SDK request, held from the onRequestReceived callback until send.
    private var processedRequest: RequestProcessor.ProcessedRequest.Success? = null

    /**
     * The number of [processedRequest] in this session. After its reader leaves, another one can
     * connect over NFC and replace the request while the user is still confirming the share. Every
     * match and selection carries the number of its own request, so a choice the user made for one
     * request is never sent as the answer to another.
     */
    private var requestId: Int = 0

    // Raw Wallet Core SDK matches kept only here (keyed by documentId/credentialId/queryId) so the
    // UI-facing types stay free of Wallet Core types; re-paired to the domain selections at send.
    private var matchByKey: Map<Triple<String, String, String?>, CredentialPresentmentSetOptionMemberMatch> =
        emptyMap()

    // Per-credential key-unlock data captured in [checkForKeyUnlock], consumed by
    // [sendRequestedDocuments]; kept here rather than on the UI-facing selection.
    private val keyUnlockDataByCredentialId: MutableMap<String, KeyUnlockData> = mutableMapOf()

    override var verifierName: String? = null

    /**
     * Whether the last request received was refused or failed processing, or was ended by a reader
     * that connected during a remote presentation; [sendRequestedDocuments] then fails, whatever
     * request is still held from earlier in the session.
     */
    private var isRequestRefused: Boolean = false

    @Volatile
    private var hasDispatchedProximityResponse: Boolean = false

    /** Whether Wallet Core reported that the response to the last request was sent. */
    @Volatile
    private var isResponseSent: Boolean = false

    /** Whether the user's answer to the OpenID4VP request, to share or to decline, was sent. */
    @Volatile
    private var hasAnsweredRemoteRequest: Boolean = false

    override var verifierIsFullyVerified: Boolean? = null

    override val requestAllowsClaimSelection: Boolean
        get() = processedRequest?.let {
            it !is ProcessedDcqlRequest && it !is ProcessedOpenId4VpDCAPIRequest
        } ?: error("requestAllowsClaimSelection read before a request was received")

    override val initiatorRoute: String
        get() = requireConfig().initiatorRoute

    override var redirectUri: URI? = null

    override var pendingIntent: Intent? = null

    override fun setConfig(config: PresentationControllerConfig) {
        _config = config
    }

    override val events: SharedFlow<TransferEventPartialState> = callbackFlow {
        val eventListenerWrapper = EudiWalletListenerWrapper(
            onQrEngagementReady = { qrCode ->
                trySendBlocking(
                    TransferEventPartialState.QrEngagementReady(qrCode = qrCode)
                )
            },
            onConnected = {
                if (requireConfig() is PresentationControllerConfig.Ble) {
                    trySendBlocking(
                        TransferEventPartialState.Connected
                    )
                } else if (endLateReaderSession()) {
                    trySendBlocking(
                        TransferEventPartialState.Error(error = genericErrorMessage)
                    )
                }
            },
            onConnecting = {
                trySendBlocking(
                    TransferEventPartialState.Connecting
                )
            },
            onDisconnected = {
                trySendBlocking(
                    TransferEventPartialState.Disconnected
                )
            },
            onError = { throwable ->
                if (processedRequest == null || isAnswerExpected()) {
                    trySendBlocking(
                        if (throwable.isUntrustedVerifierRejection()) {
                            TransferEventPartialState.VerifierNotTrusted
                        } else {
                            TransferEventPartialState.Error(
                                error = throwable.message.orEmpty().ifEmpty { genericErrorMessage },
                                isProximitySendFailure = hasDispatchedProximityResponse,
                            )
                        }
                    )
                }
            },
            onRequestReceived = { result ->
                hasDispatchedProximityResponse = false
                isResponseSent = false
                trySendBlocking(handleRequestReceived(result))
            },
            onResponseSent = {
                if (isAnswerExpected()) {
                    isResponseSent = true
                    trySendBlocking(
                        TransferEventPartialState.ResponseSent
                    )
                }
            },
            onRedirect = { uri ->
                if (isAnswerExpected()) {
                    redirectUri = uri

                    trySendBlocking(
                        TransferEventPartialState.Redirect(
                            uri = uri
                        )
                    )
                }
            },

            onRejected = { uri ->
                if (isAnswerExpected()) {
                    trySendBlocking(TransferEventPartialState.Rejected(redirectUri = uri))
                }
            },

            intentToSend = { intent ->
                pendingIntent = intent
                trySendBlocking(
                    TransferEventPartialState.IntentToSend(intent = intent)
                )
            }
        )

        addListener(eventListenerWrapper)
        awaitClose {
            removeListener(eventListenerWrapper)
            if (requireConfig() !is PresentationControllerConfig.Ble) {
                eudiWallet.stopProximityPresentation()
            }
        }
    }.onStart {
        if (requireConfig() !is PresentationControllerConfig.Ble) {
            remotePresentationStatus.start(this@WalletCorePresentationControllerImpl)
        }
    }.onCompletion {
        remotePresentationStatus.end(this@WalletCorePresentationControllerImpl)
    }.safeAsync {
        TransferEventPartialState.Error(
            error = it.localizedMessage ?: resourceProvider.genericErrorMessage()
        )
    }.shareIn(coroutineScope, SharingStarted.Lazily, 2)

    override fun startQrEngagement() {
        eudiWallet.startProximityPresentation()
    }

    override fun toggleNfcEngagement(componentActivity: ComponentActivity, toggle: Boolean) {
        try {
            if (toggle) {
                eudiWallet.enableNFCEngagement(componentActivity)
            } else {
                eudiWallet.disableNFCEngagement(componentActivity)
            }
        } catch (e: Exception) {
            logController.e(javaClass.simpleName, e)
        }
    }

    override fun checkForKeyUnlock(): Flow<CheckKeyUnlockPartialState> {
        return flow {
            disclosedDocuments?.let { selections ->

                // fresh per send attempt
                keyUnlockDataByCredentialId.clear()

                val authenticationData = mutableListOf<AuthenticationDataDomain>()

                if (eudiWallet.keyProtectionState.userAuthenticationRequired) {

                    // one prompt per credential, not per selection: a multi-query request can
                    // disclose the same credential under several queryIds and its key unlocks
                    // once, so distinctBy avoids N identical biometric prompts
                    val distinctCredentialSelections = selections.distinctBy { it.credentialId }

                    for (selection in distinctCredentialSelections) {
                        val kud =
                            eudiWallet.getDefaultKeyUnlockData(documentId = selection.documentId)
                        val cryptoObject = kud?.getCryptoObjectForSigning()

                        authenticationData.add(
                            AuthenticationDataDomain(
                                crypto = BiometricCrypto(cryptoObject),
                                onAuthenticationSuccess = {
                                    if (kud != null) {
                                        keyUnlockDataByCredentialId[selection.credentialId] = kud
                                    }
                                }
                            )
                        )
                    }

                    emit(
                        CheckKeyUnlockPartialState.UserAuthenticationRequired(
                            authenticationData
                        )
                    )

                } else {
                    emit(
                        CheckKeyUnlockPartialState.RequestIsReadyToBeSent
                    )
                }
            }
        }.safeAsync {
            CheckKeyUnlockPartialState.Failure(
                error = it.localizedMessage ?: genericErrorMessage
            )
        }
    }

    override suspend fun sendRequestedDocuments(): SendRequestedDocumentsPartialState {
        val selectionsDomain = disclosedDocuments
            ?: return SendRequestedDocumentsPartialState.Failure(error = genericErrorMessage)
        val processed = processedRequest
            ?: return SendRequestedDocumentsPartialState.Failure(error = genericErrorMessage)
        if (isRequestRefused || selectionsDomain.none { it.requestId == requestId }) {
            return SendRequestedDocumentsPartialState.Failure(
                error = genericErrorMessage,
                isProximitySendFailure = requireConfig() is PresentationControllerConfig.Ble,
            )
        }

        var isProximityDispatch = false
        return runCatching {
            // re-pair each selection domain to its Wallet Core match by (documentId, credentialId, queryId),
            // then keep only the user-confirmed claims; copy() keeps source/transactionData so the
            // processor can re-associate the originating query.
            val walletCoreMatches = selectionsDomain.map { selectionDomain ->
                // every selection came from a stored match, so this must resolve; if it ever
                // doesn't, fail loudly rather than silently under-disclose
                val match = matchByKey[Triple(
                    selectionDomain.documentId,
                    selectionDomain.credentialId,
                    selectionDomain.queryId
                )] ?: error(
                    "No stored match for selection (documentId=${selectionDomain.documentId}, " +
                            "credentialId=${selectionDomain.credentialId}, queryId=${selectionDomain.queryId})"
                )
                match.copy(
                    claims = match
                        .claims
                        .filterKeys { requestedClaim ->
                            requestedClaim.toClaimPath() in selectionDomain.selectedClaims
                        }
                )
            }

            val walletCoreSelection = CredentialSelection(matches = walletCoreMatches)

            val keyUnlockData = selectionsDomain.mapNotNull { selectionDomain ->
                keyUnlockDataByCredentialId[selectionDomain.credentialId]?.let { keyUnlockData ->
                    selectionDomain.credentialId to keyUnlockData
                }
            }.toMap()

            val generatedResponse = processed.generateResponse(
                selection = walletCoreSelection,
                keyUnlockData = keyUnlockData,
            ).toKotlinResult().getOrThrow()
            val wallet = eudiWallet
            isProximityDispatch = requireConfig() is PresentationControllerConfig.Ble
            check(!isRequestRefused) { genericErrorMessage }
            if (isProximityDispatch) {
                hasDispatchedProximityResponse = true
            }
            hasAnsweredRemoteRequest = true
            wallet.sendResponse(generatedResponse.response)
            SendRequestedDocumentsPartialState.RequestSent
        }.getOrElse { exception ->
            if (exception is CancellationException) throw exception

            SendRequestedDocumentsPartialState.Failure(
                error = exception.localizedMessage ?: genericErrorMessage,
                isProximitySendFailure = isProximityDispatch,
            )
        }
    }

    override fun mappedCallbackStateFlow(): Flow<ResponseReceivedPartialState> {
        return events.mapNotNull { response ->
            when (response) {

                is TransferEventPartialState.Error -> {
                    if (response.error == "Peer disconnected without proper session termination") {
                        getEndedSessionState(error = response.error)
                    } else {
                        ResponseReceivedPartialState.Failure(
                            error = response.error,
                            isProximitySendFailure = response.isProximitySendFailure,
                        )
                    }
                }

                is TransferEventPartialState.Redirect -> {
                    ResponseReceivedPartialState.Redirect(uri = response.uri)
                }

                is TransferEventPartialState.Rejected -> {
                    ResponseReceivedPartialState.Rejected(redirectUri = response.redirectUri)
                }

                is TransferEventPartialState.Disconnected -> {
                    getEndedSessionState(error = genericErrorMessage)
                }

                is TransferEventPartialState.ResponseSent -> ResponseReceivedPartialState.Success

                is TransferEventPartialState.IntentToSend -> {
                    ResponseReceivedPartialState.IntentToSend(intent = response.intent)
                }

                else -> null
            }
        }.safeAsync {
            ResponseReceivedPartialState.Failure(
                error = it.localizedMessage ?: genericErrorMessage
            )
        }
    }

    override fun observeSentDocumentsRequest(): Flow<WalletCorePartialState> =
        merge(checkForKeyUnlock(), mappedCallbackStateFlow()).map { response ->
            when (response) {
                is CheckKeyUnlockPartialState.Failure -> {
                    WalletCorePartialState.Failure(response.error)
                }

                is CheckKeyUnlockPartialState.UserAuthenticationRequired -> {
                    WalletCorePartialState.UserAuthenticationRequired(response.authenticationData)
                }

                is ResponseReceivedPartialState.Failure -> {
                    WalletCorePartialState.Failure(
                        error = response.error,
                        isProximitySendFailure = response.isProximitySendFailure,
                    )
                }

                is ResponseReceivedPartialState.Redirect -> {
                    WalletCorePartialState.Redirect(
                        uri = response.uri
                    )
                }

                is ResponseReceivedPartialState.Rejected -> {
                    WalletCorePartialState.Rejected(redirectUri = response.redirectUri)
                }

                is CheckKeyUnlockPartialState.RequestIsReadyToBeSent -> {
                    WalletCorePartialState.RequestIsReadyToBeSent
                }

                is ResponseReceivedPartialState.IntentToSend -> {
                    WalletCorePartialState.IntentToSend(intent = response.intent)
                }

                else -> {
                    WalletCorePartialState.Success
                }
            }
        }.safeAsync {
            WalletCorePartialState.Failure(
                error = it.localizedMessage ?: genericErrorMessage
            )
        }

    override fun updateRequestedDocuments(disclosedDocuments: List<PresentationSelectionDomain>?) {
        this.disclosedDocuments = disclosedDocuments
    }

    override fun stopPresentation() {
        if (::_config.isInitialized && _config is PresentationControllerConfig.Ble) {
            stopProximityJob.start()
            return
        }
        coroutineScope.cancel()
        CoroutineScope(dispatcher).launch {
            eudiWallet.stopProximityPresentation()
        }
    }

    override suspend fun stopProximityPresentation() {
        stopProximityJob.join()
    }

    /**
     * Stops the presentation before it sends the refusal. Wallet Core reports a delivered refusal
     * with the events of a delivered response, and would record the presentation as completed; once
     * stopped, the history keeps it as not completed.
     */
    override fun declineRequest() {
        if (processedRequest == null || isRequestRefused) return
        if (requireConfig() !is PresentationControllerConfig.OpenId4VP) return
        if (hasAnsweredRemoteRequest) return
        hasAnsweredRemoteRequest = true
        eudiWallet.stopProximityPresentation()
        eudiWallet.rejectRemotePresentation()
    }

    /**
     * Whether a reported result can be for this session's answer. The result of a request declined
     * just before reaches the listener of the next OpenID4VP request too, and must not end it. An
     * error that is reported before the request has arrived is about opening the request.
     */
    private fun isAnswerExpected(): Boolean =
        requireConfig() !is PresentationControllerConfig.OpenId4VP || hasAnsweredRemoteRequest

    /**
     * How the end of the session is reported. Once the response was sent it is a success, even
     * when Wallet Core reports the reader's disconnection as an error. A reader that leaves
     * earlier has received nothing and its session cannot be used again, so it is a failed
     * proximity send. Null for an OpenID4VP or DC API request whose response was not reported as
     * sent: its own result is reported instead.
     */
    private fun getEndedSessionState(error: String): ResponseReceivedPartialState? = when {
        isResponseSent -> ResponseReceivedPartialState.Success

        requireConfig() is PresentationControllerConfig.Ble -> ResponseReceivedPartialState.Failure(
            error = error,
            isProximitySendFailure = true,
        )

        else -> null
    }

    /**
     * Projects a received Wallet Core request into one of three [TransferEventPartialState]s:
     * [TransferEventPartialState.RequestReceived], [TransferEventPartialState.VerifierNotTrusted], or
     * [TransferEventPartialState.Error]. Wrapped in `runCatching` so a throw (ours or the SDK's)
     * becomes an Error state rather than crashing the listener.
     *
     * The app's reader gate applies [WalletCoreConfig.readerAuthenticationEnforcement] before
     * consent. A refusal emits [TransferEventPartialState.VerifierNotTrusted] and prevents a send
     * that has not started yet from answering an earlier request of the same session. An mdoc
     * reader without authentication, where the policy allows it, reaches consent with a warning
     * that its identity could not be verified.
     */
    private fun handleRequestReceived(
        result: RequestProcessor.ProcessedRequest,
    ): TransferEventPartialState {
        return runCatching {
            val success = result.getOrThrow()

            if (success.isRefusedByReaderAuthentication(
                    enforcement = walletCoreConfig.readerAuthenticationEnforcement
                )
            ) {
                markRequestRefused()
                return@runCatching TransferEventPartialState.VerifierNotTrusted
            }

            requestId++
            processedRequest = success

            // untrusted OpenID4VP never reaches this success path (rejected at resolution; see
            // getOrElse / onError). both identity values are taken off the object built here —
            // derived once, read by every later screen
            val relyingParty = buildRelyingParty(request = success)
            verifierName = relyingParty.name
            verifierIsFullyVerified = relyingParty.isFullyVerified

            val combinationsDomain = success.buildCombinationsDomain(requestId = requestId)

            matchByKey = success.buildMatchByKey()
            isRequestRefused = false

            TransferEventPartialState.RequestReceived(
                combinationsDomain = combinationsDomain,
                relyingParty = relyingParty,
            )
        }.getOrElse { throwable ->
            markRequestRefused()
            // OpenID4VP over the DC-API delivers the untrusted-verifier rejection as a
            // ProcessedRequest.Failure, which getOrThrow() surfaces here
            if (throwable.hasInvalidReaderSignature() || throwable.isUntrustedVerifierRejection()) {
                TransferEventPartialState.VerifierNotTrusted
            } else {
                TransferEventPartialState.Error(
                    error = throwable.localizedMessage ?: genericErrorMessage
                )
            }
        }
    }

    /**
     * Ends the session of a reader that connects during a remote presentation. Only a reader that
     * tapped before the presentation started can still do so. Its connection has already taken the
     * place of the user's request in Wallet Core's history, and shared data has to be recorded, so
     * nothing more is sent for a request that has arrived. One that is not answered yet is
     * declined.
     *
     * @return Whether the request ended without an answer from the user.
     */
    private fun endLateReaderSession(): Boolean {
        eudiWallet.stopProximityPresentation()
        if (processedRequest == null) return false
        isRequestRefused = true
        if (hasAnsweredRemoteRequest) return false
        if (requireConfig() is PresentationControllerConfig.OpenId4VP) {
            eudiWallet.rejectRemotePresentation()
        }
        return true
    }

    private fun markRequestRefused() {
        isRequestRefused = true
        verifierName = null
        verifierIsFullyVerified = false
    }

    /**
     * Both trust layers of the received request, projected into the domain — transport-blind:
     *
     * - the registration outcome comes straight from the Wallet Core evaluation attached to the
     *   request; one that carried no evaluation lands on [RegistrationStatusDomain.NotEvaluated].
     * - trust metadata is Wallet Core's uniform access-certificate verdict across every transport
     *   (OpenID4VP, proximity, both DC-API protocols): non-null only when the chain validated
     *   against the configured trust source. Its display name is the verifier's legal name on
     *   OpenID4VP and the reader certificate's CN on the mdoc transports.
     */
    private fun buildRelyingParty(
        request: RequestProcessor.ProcessedRequest.Success,
    ): RelyingPartyDomain {
        val trustMetadata = request.trustMetadata
        val registration = request.wrpRegistration
            .toRegistrationStatusDomain(locale = resourceProvider.getLocale())

        return RelyingPartyDomain(
            name = registration.resolveRequesterName(
                accessCertificateName = trustMetadata?.displayName,
            ),
            uniqueId = registration.requesterUniqueIdOrNull(),
            hasTrustedAccessCertificate = trustMetadata != null,
            logoUri = null,
            registration = registration,
        )
    }

    /**
     * Registers [listener] and opens the request of a remote presentation, which first ends the
     * session of a proximity reader.
     */
    private fun addListener(listener: TransferEvent.Listener) {
        val safeConfig = requireConfig()

        eudiWallet.addTransferEventListener(listener)

        if (safeConfig !is PresentationControllerConfig.Ble) {
            eudiWallet.stopProximityPresentation()
        }

        when (safeConfig) {
            is PresentationControllerConfig.OpenId4VP -> {
                eudiWallet.startRemotePresentation(safeConfig.uri.toUri())
            }

            is PresentationControllerConfig.Ble -> {
                // No-op
            }

            is PresentationControllerConfig.DcApi -> {
                eudiWallet.startDCAPIPresentation(safeConfig.startIntent)
            }
        }
    }

    private fun removeListener(listener: TransferEvent.Listener) {
        requireConfig()
        eudiWallet.removeTransferEventListener(listener)
    }

    private fun requireConfig(): PresentationControllerConfig {
        if (!::_config.isInitialized) {
            throw IllegalStateException(
                "setConfig() must be called before using the WalletCorePresentationController"
            )
        }
        return _config
    }
}

private fun Throwable.isUntrustedVerifierRejection(): Boolean {
    //TODO: replace this rendered-cause match with a typed check once Core surfaces a
    // dedicated untrusted-verifier error instead of an implementation-only openid4vp exception
    return toString().contains(other = "Untrusted x5c", ignoreCase = true)
}

private fun RequestProcessor.ProcessedRequest.Success.buildCombinationsDomain(
    requestId: Int,
): List<PresentationCombinationDomain> {
    return presentmentSelections.map { selection ->
        PresentationCombinationDomain(
            matches = selection.matches.map { match ->
                PresentationMatchDomain.from(match = match, requestId = requestId)
            },
        )
    }
}

/**
 * The send-time lookup `(documentId, credentialId, queryId)` → raw Wallet Core match that
 * [sendRequestedDocuments][WalletCorePresentationController.sendRequestedDocuments] re-pairs each selection against.
 *
 * An identity can recur across combinations (one credential satisfying the same query in each), so
 * they're collapsed to one match. The copies are equivalent, so the first wins; a `check` fails
 * loudly if they ever differ, rather than re-pairing consent to the wrong claims.
 */
private fun RequestProcessor.ProcessedRequest.Success.buildMatchByKey():
        Map<Triple<String, String, String?>, CredentialPresentmentSetOptionMemberMatch> {
    return presentmentSelections
        .flatMap { it.matches }
        .groupBy { it.identityKey }
        .mapValues { (identityKey, matches) ->
            matches.first().also { first ->
                check(matches.all { it.claims.keys == first.claims.keys }) {
                    "Conflicting matches for the same identity $identityKey: " +
                            "different claim sets for one (document, credential, query)"
                }
            }
        }
}
