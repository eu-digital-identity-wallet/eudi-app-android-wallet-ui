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

package eu.europa.ec.proximityfeature.ui.loading

import android.content.Context
import androidx.lifecycle.viewModelScope
import eu.europa.ec.authenticationlogic.controller.authentication.DeviceAuthenticationResult
import eu.europa.ec.commonfeature.ui.loading.Effect
import eu.europa.ec.commonfeature.ui.loading.Event
import eu.europa.ec.commonfeature.ui.loading.LoadingViewModel
import eu.europa.ec.corelogic.model.AuthenticationDataDomain
import eu.europa.ec.proximityfeature.interactor.ProximityLoadingInteractor
import eu.europa.ec.proximityfeature.interactor.ProximityLoadingObserveResponsePartialState
import eu.europa.ec.proximityfeature.interactor.ProximityLoadingSendRequestedDocumentPartialState
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.content.ContentErrorConfig
import eu.europa.ec.uilogic.component.content.ContentHeaderConfig
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.navigation.ProximityScreens
import eu.europa.ec.uilogic.navigation.Screen
import eu.europa.ec.uilogic.navigation.helper.generateComposableArguments
import eu.europa.ec.uilogic.navigation.helper.generateComposableNavigationLink
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.DurationUnit
import kotlin.time.toDuration

class ProximityLoadingViewModel(
    private val resourceProvider: ResourceProvider,
    private val interactor: ProximityLoadingInteractor,
    private val presentationScopeId: String
) : LoadingViewModel() {

    private var observationJob: Job? = null
    private var closeFailedSendJob: Job? = null
    private var hasProximitySendFailed = false

    override fun getHeaderConfig(): ContentHeaderConfig {
        return ContentHeaderConfig(
            description = resourceProvider.getString(R.string.loading_header_description),
        )
    }

    override fun getPreviousScreen(): Screen {
        return ProximityScreens.Request
    }

    override fun getCallerScreen(): Screen {
        return ProximityScreens.Loading
    }

    private fun getNextScreen(): String {
        return generateComposableNavigationLink(
            screen = ProximityScreens.Success,
            arguments = generateComposableArguments(
                mapOf("scopeId" to presentationScopeId)
            )
        )
    }

    override fun getCancellableTimeout(): Duration = 5.toDuration(DurationUnit.SECONDS)

    override fun doWork(context: Context) {
        observationJob?.cancel()
        observationJob = viewModelScope.launch {

            interactor.setScopeId(presentationScopeId)

            interactor.observeResponse().collect { response ->
                if (hasProximitySendFailed) return@collect
                when (response) {
                    is ProximityLoadingObserveResponsePartialState.Failure -> {
                        showFailure(response.error, response.isProximitySendFailure) {
                            setEvent(Event.DoWork(context))
                        }
                    }

                    is ProximityLoadingObserveResponsePartialState.Success -> {
                        onSuccess()
                    }

                    is ProximityLoadingObserveResponsePartialState.RequestReadyToBeSent -> {
                        sendRequestedDocuments(event = Event.DoWork(context))
                    }

                    is ProximityLoadingObserveResponsePartialState.UserAuthenticationRequired -> {
                        val popEffect = Effect.Navigation.PopBackStackUpTo(
                            screenRoute = ProximityScreens.Request.screenRoute,
                            inclusive = false
                        )

                        openAuthenticationPrompt(
                            context,
                            popEffect,
                            response.authenticationData,
                            {
                                sendRequestedDocuments(event = Event.DoWork(context))
                            }
                        )
                    }
                }
            }
        }
    }

    private fun sendRequestedDocuments(event: Event) {
        viewModelScope.launch {
            when (val result = interactor.sendRequestedDocuments()) {
                is ProximityLoadingSendRequestedDocumentPartialState.Success -> { /*no op*/
                }

                is ProximityLoadingSendRequestedDocumentPartialState.Failure -> {
                    showFailure(result.error, result.isProximitySendFailure) { setEvent(event) }
                }
            }
        }
    }

    private fun showFailure(error: String, isProximitySendFailure: Boolean, onRetry: () -> Unit) {
        if (hasProximitySendFailed) return
        hasProximitySendFailed = isProximitySendFailure
        setState {
            copy(
                error = ContentErrorConfig(
                    errorSubTitle = error,
                    onRetry = if (isProximitySendFailure) null else onRetry,
                    onCancel = {
                        if (isProximitySendFailure) {
                            closeFailedSend()
                        } else {
                            setEvent(Event.DismissError)
                            doNavigation(NavigationType.PopTo(getPreviousScreen()))
                        }
                    }
                )
            )
        }
    }

    private fun closeFailedSend() {
        if (closeFailedSendJob != null) return
        observationJob?.cancel()
        closeFailedSendJob = viewModelScope.launch {
            val initiatorRoute = interactor.initiatorRoute
            interactor.stopProximityPresentation()
            setState { copy(error = null) }
            setEffect {
                Effect.Navigation.PopBackStackUpTo(screenRoute = initiatorRoute, inclusive = false)
            }
        }
    }

    private fun openAuthenticationPrompt(
        context: Context,
        popEffect: Effect,
        authenticationDataList: List<AuthenticationDataDomain>,
        sendRequestedDocumentsAction: () -> Unit,
        index: Int = 0,
    ) {
        val authenticationData = authenticationDataList.getOrNull(index)
        if (authenticationData == null) {
            setState {
                copy(
                    error = ContentErrorConfig(
                        errorSubTitle = resourceProvider.genericErrorMessage(),
                        onCancel = {
                            setEvent(Event.DismissError)
                            doNavigation(NavigationType.PopTo(getPreviousScreen()))
                        },
                        onRetry = null,
                    )
                )
            }
            return
        }
        val isFinalAuthentication = index == authenticationDataList.lastIndex
        interactor.handleUserAuthentication(
            context = context,
            crypto = authenticationData.crypto,
            notifyOnAuthenticationFailure = viewState.value.notifyOnAuthenticationFailure,
            resultHandler = DeviceAuthenticationResult(
                onAuthenticationSuccess = {
                    viewModelScope.launch {
                        authenticationData.onAuthenticationSuccess()
                        if (isFinalAuthentication) {
                            sendRequestedDocumentsAction()
                        } else {
                            delay(500.milliseconds)
                            openAuthenticationPrompt(
                                context,
                                popEffect,
                                authenticationDataList,
                                sendRequestedDocumentsAction,
                                index + 1
                            )
                        }
                    }
                },
                onAuthenticationError = {
                    viewModelScope.launch {
                        setEffect { popEffect }
                    }
                }
            )
        )
    }

    private fun onSuccess() {
        setState {
            copy(
                error = null
            )
        }
        doNavigation(NavigationType.PushRoute(getNextScreen()))
    }
}