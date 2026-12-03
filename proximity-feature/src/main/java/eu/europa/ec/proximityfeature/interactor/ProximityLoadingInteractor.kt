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

package eu.europa.ec.proximityfeature.interactor

import android.content.Context
import eu.europa.ec.authenticationlogic.controller.authentication.BiometricsAvailability
import eu.europa.ec.authenticationlogic.controller.authentication.DeviceAuthenticationResult
import eu.europa.ec.authenticationlogic.model.BiometricCrypto
import eu.europa.ec.commonfeature.interactor.DeviceAuthenticationInteractor
import eu.europa.ec.commonfeature.interactor.ScopedPresentationInteractor
import eu.europa.ec.commonfeature.interactor.ScopedPresentationInteractorDelegate
import eu.europa.ec.corelogic.controller.SendRequestedDocumentsPartialState
import eu.europa.ec.corelogic.controller.WalletCorePartialState
import eu.europa.ec.corelogic.controller.WalletCorePresentationController
import eu.europa.ec.corelogic.model.AuthenticationDataDomain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull

sealed class ProximityLoadingObserveResponsePartialState {
    data class UserAuthenticationRequired(
        val authenticationData: List<AuthenticationDataDomain>,
    ) : ProximityLoadingObserveResponsePartialState()

    data class Failure(
        val error: String,
        val isProximitySendFailure: Boolean = false,
    ) : ProximityLoadingObserveResponsePartialState()

    data object Success : ProximityLoadingObserveResponsePartialState()
    data object RequestReadyToBeSent : ProximityLoadingObserveResponsePartialState()
}

sealed class ProximityLoadingSendRequestedDocumentPartialState {
    data class Failure(
        val error: String,
        val isProximitySendFailure: Boolean = false,
    ) : ProximityLoadingSendRequestedDocumentPartialState()

    data object Success : ProximityLoadingSendRequestedDocumentPartialState()
}

interface ProximityLoadingInteractor : ScopedPresentationInteractor {
    val initiatorRoute: String
    suspend fun stopProximityPresentation()
    fun observeResponse(): Flow<ProximityLoadingObserveResponsePartialState>
    suspend fun sendRequestedDocuments(): ProximityLoadingSendRequestedDocumentPartialState
    fun handleUserAuthentication(
        context: Context,
        crypto: BiometricCrypto,
        notifyOnAuthenticationFailure: Boolean,
        resultHandler: DeviceAuthenticationResult,
    )
}

class ProximityLoadingInteractorImpl(
    private val deviceAuthenticationInteractor: DeviceAuthenticationInteractor,
    walletCorePresentationController: WalletCorePresentationController? = null
) : ProximityLoadingInteractor,
    ScopedPresentationInteractorDelegate(walletCorePresentationController) {

    override val initiatorRoute: String
        get() = walletCorePresentationController.initiatorRoute

    override suspend fun stopProximityPresentation() {
        walletCorePresentationController.stopProximityPresentation()
    }

    override fun observeResponse(): Flow<ProximityLoadingObserveResponsePartialState> =
        walletCorePresentationController.observeSentDocumentsRequest().mapNotNull { response ->
            when (response) {
                is WalletCorePartialState.Failure -> ProximityLoadingObserveResponsePartialState.Failure(
                    error = response.error,
                    isProximitySendFailure = response.isProximitySendFailure,
                )

                is WalletCorePartialState.Redirect,
                is WalletCorePartialState.Rejected,
                is WalletCorePartialState.IntentToSend -> null

                is WalletCorePartialState.Success -> ProximityLoadingObserveResponsePartialState.Success
                is WalletCorePartialState.UserAuthenticationRequired -> {
                    ProximityLoadingObserveResponsePartialState.UserAuthenticationRequired(
                        response.authenticationData
                    )
                }

                is WalletCorePartialState.RequestIsReadyToBeSent -> ProximityLoadingObserveResponsePartialState.RequestReadyToBeSent
            }
        }

    override fun handleUserAuthentication(
        context: Context,
        crypto: BiometricCrypto,
        notifyOnAuthenticationFailure: Boolean,
        resultHandler: DeviceAuthenticationResult,
    ) {
        when (deviceAuthenticationInteractor.getBiometricsAvailability(crypto)) {
            is BiometricsAvailability.CanAuthenticate -> {
                deviceAuthenticationInteractor.authenticateWithBiometrics(
                    context = context,
                    crypto = crypto,
                    notifyOnAuthenticationFailure = notifyOnAuthenticationFailure,
                    resultHandler = resultHandler
                )
            }

            is BiometricsAvailability.NonEnrolled -> {
                resultHandler.onAuthenticationError()
                deviceAuthenticationInteractor.launchBiometricSystemScreen(crypto)
            }

            is BiometricsAvailability.Failure -> {
                resultHandler.onAuthenticationError()
            }
        }
    }

    override suspend fun sendRequestedDocuments(): ProximityLoadingSendRequestedDocumentPartialState {
        return when (val result = walletCorePresentationController.sendRequestedDocuments()) {
            is SendRequestedDocumentsPartialState.RequestSent -> ProximityLoadingSendRequestedDocumentPartialState.Success
            is SendRequestedDocumentsPartialState.Failure -> ProximityLoadingSendRequestedDocumentPartialState.Failure(
                error = result.error,
                isProximitySendFailure = result.isProximitySendFailure,
            )
        }
    }
}