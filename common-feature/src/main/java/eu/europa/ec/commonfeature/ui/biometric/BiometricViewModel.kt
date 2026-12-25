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

package eu.europa.ec.commonfeature.ui.biometric

import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import eu.europa.ec.authenticationlogic.controller.authentication.BiometricsAuthenticate
import eu.europa.ec.authenticationlogic.controller.authentication.BiometricsAvailability
import eu.europa.ec.authenticationlogic.secure.SecurePin
import eu.europa.ec.businesslogic.extension.toUri
import eu.europa.ec.commonfeature.config.BiometricMode
import eu.europa.ec.commonfeature.config.BiometricUiConfig
import eu.europa.ec.commonfeature.interactor.BiometricInteractor
import eu.europa.ec.commonfeature.interactor.DeviceLockNotice
import eu.europa.ec.commonfeature.interactor.QuickPinInteractorPinValidPartialState
import eu.europa.ec.commonfeature.util.LockoutCountdown
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.content.ContentErrorConfig
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.FlowCompletion
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.mvi.MviViewModel
import eu.europa.ec.uilogic.mvi.ViewEvent
import eu.europa.ec.uilogic.mvi.ViewSideEffect
import eu.europa.ec.uilogic.mvi.ViewState
import eu.europa.ec.uilogic.navigation.CommonScreens
import eu.europa.ec.uilogic.navigation.helper.generateComposableArguments
import eu.europa.ec.uilogic.navigation.helper.generateComposableNavigationLink
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.launch

sealed class Event : ViewEvent {
    data class OnBiometricsClicked(
        val context: Context,
        val shouldThrowErrorIfNotAvailable: Boolean
    ) : Event()

    data object LaunchBiometricSystemScreen : Event()
    data object OnNavigateBack : Event()
    data object OnErrorDismiss : Event()
    data object Init : Event()
    data object OnResume : Event()
    data class OnQuickPinEntered(val quickPin: SecurePin) : Event()

    /**
     * [length] is 0 when the field clears itself after a complete PIN. An error shown by then stays
     * until the user types again.
     */
    data class OnQuickPinLengthChanged(val length: Int) : Event()
}

data class State(
    val isLoading: Boolean = false,
    val error: ContentErrorConfig? = null,
    val config: BiometricUiConfig,
    val quickPinError: String? = null,
    val userBiometricsAreEnabled: Boolean = false,
    val isBackable: Boolean = false,
    val notifyOnAuthenticationFailure: Boolean = false,
    val quickPinSize: Int = 6,
    val isLockedOut: Boolean = false,
    val lockoutMessage: String? = null,
    val deviceLockNotice: String? = null,
    val isBlockedByDeviceLock: Boolean = false,
) : ViewState

sealed class Effect : ViewSideEffect {
    data object InitializeBiometricAuthOnCreate : Effect()
    sealed class Navigation : Effect() {
        data class SwitchScreen(
            val screen: String,
            val screenPopUpTo: String
        ) : Navigation()

        data class PopBackStackUpTo(
            val screenRoute: String,
            val inclusive: Boolean,
            val indicateFlowCompletion: FlowCompletion
        ) : Navigation()

        data object LaunchBiometricsSystemScreen : Navigation()
        data class Deeplink(
            val link: Uri,
            val isPreAuthorization: Boolean,
            val routeToPop: String? = null
        ) : Navigation()

        data object Pop : Navigation()
        data object Finish : Navigation()
    }
}

class BiometricViewModel(
    private val biometricInteractor: BiometricInteractor,
    private val resourceProvider: ResourceProvider,
    private val uiSerializer: UiSerializer,
    private val biometricConfig: String
) : MviViewModel<Event, State, Effect>() {

    private val biometricUiConfig
        get() = viewState.value.config

    private val lockoutCountdown = LockoutCountdown(
        scope = viewModelScope,
        resourceProvider = resourceProvider,
        maxFailedPinAttempts = biometricInteractor.maxFailedPinAttempts,
        getPinLockoutState = biometricInteractor::getPinLockoutState,
        onStart = { message ->
            setState {
                copy(
                    isLockedOut = true,
                    isLoading = false,
                    quickPinError = null,
                    lockoutMessage = message
                )
            }
        },
        onTick = { message -> setState { copy(lockoutMessage = message) } },
        onEnd = { setState { copy(isLockedOut = false, lockoutMessage = null) } },
    )

    private var isAuthenticating: Boolean = false

    override fun setInitialState(): State {
        val config = uiSerializer.fromBase64(
            biometricConfig,
            BiometricUiConfig::class.java,
            BiometricUiConfig.Parser
        ) ?: throw RuntimeException("BiometricUiConfig:: is Missing or invalid")
        return State(
            config = config,
            userBiometricsAreEnabled = false,
            isBackable = config.onBackNavigationConfig.isBackable
        )
    }

    override fun handleEvents(event: Event) {
        when (event) {
            is Event.Init -> {
                checkDeviceLock()
                viewModelScope.launch {
                    val userBiometricsAreEnabled = biometricInteractor.getBiometricUserSelection()
                    setState {
                        copy(userBiometricsAreEnabled = userBiometricsAreEnabled)
                    }
                    lockoutCountdown.startIfLockedOut()
                    if (
                        biometricUiConfig.shouldInitializeBiometricAuthOnCreate
                        && userBiometricsAreEnabled
                    ) {
                        setEffect {
                            Effect.InitializeBiometricAuthOnCreate
                        }
                    }
                }
            }

            is Event.OnBiometricsClicked -> {
                if (isAuthenticating || viewState.value.isBlockedByDeviceLock) return
                setState { copy(error = null) }
                when (val availability = biometricInteractor.getBiometricsAvailability()) {
                    is BiometricsAvailability.CanAuthenticate -> authenticate(
                        event.context
                    )

                    is BiometricsAvailability.NonEnrolled -> {
                        if (!event.shouldThrowErrorIfNotAvailable) {
                            return
                        }
                        setEffect {
                            Effect.Navigation.LaunchBiometricsSystemScreen
                        }
                    }

                    is BiometricsAvailability.Failure -> {
                        if (!event.shouldThrowErrorIfNotAvailable) {
                            return
                        }
                        setState {
                            copy(
                                error = ContentErrorConfig(
                                    errorSubTitle = availability.errorMessage,
                                    onCancel = { setEvent(Event.OnErrorDismiss) }
                                )
                            )
                        }
                    }
                }
            }

            is Event.LaunchBiometricSystemScreen -> {
                setState { copy(error = null) }
                biometricInteractor.launchBiometricSystemScreen()
            }

            is Event.OnNavigateBack -> {
                setState { copy(error = null) }
                biometricUiConfig.onBackNavigationConfig.onBackNavigation?.let {
                    doNavigation(
                        navigation = it,
                        flowSucceeded = false
                    )
                }
            }

            is Event.OnErrorDismiss -> setState {
                copy(error = null)
            }

            is Event.OnResume -> checkDeviceLock()

            is Event.OnQuickPinEntered -> {
                if (viewState.value.isLockedOut || viewState.value.isBlockedByDeviceLock) {
                    event.quickPin.close()
                    return
                }
                setState {
                    copy(
                        quickPinError = null
                    )
                }
                authorizeWithPin(event.quickPin)
            }

            is Event.OnQuickPinLengthChanged -> {
                if (viewState.value.isLockedOut || event.length == 0) {
                    return
                }
                setState {
                    copy(
                        quickPinError = null
                    )
                }
            }
        }
    }

    /**
     * Shows at login, as setup does, whether the device lacks a screen lock, and blocks the PIN and
     * biometrics while the configuration requires one, so that a screen lock removed after setup is
     * noticed. Checked again on resume, after the user may have set one in the device settings.
     * Other uses of this screen, such as confirming a presentation, are not affected.
     */
    private fun checkDeviceLock() {
        if (biometricUiConfig.mode !is BiometricMode.Login) return
        val notice = biometricInteractor.getDeviceLockNotice()
        setState {
            copy(
                deviceLockNotice = notice?.message,
                isBlockedByDeviceLock = notice is DeviceLockNotice.Blocking,
            )
        }
    }

    private fun authorizeWithPin(pin: SecurePin) {

        if (pin.length != viewState.value.quickPinSize) {
            pin.close()
            return
        }

        setState {
            copy(
                isLoading = true
            )
        }

        viewModelScope.launch {
            biometricInteractor.isPinValid(pin)
                .collect {
                    when (it) {
                        is QuickPinInteractorPinValidPartialState.Failed -> {
                            setState {
                                copy(
                                    quickPinError = it.errorMessage,
                                    isLoading = false
                                )
                            }
                        }

                        is QuickPinInteractorPinValidPartialState.LockedOut -> {
                            setState { copy(isLoading = false) }
                            lockoutCountdown.start(it.remaining)
                        }

                        is QuickPinInteractorPinValidPartialState.Success -> {
                            lockoutCountdown.stop()
                            authenticationSuccess()
                        }
                    }
                }
        }
    }

    private fun authenticate(context: Context) {

        if (isAuthenticating) return
        isAuthenticating = true

        biometricInteractor.authenticateWithBiometrics(
            context = context,
            notifyOnAuthenticationFailure = viewState.value.notifyOnAuthenticationFailure
        ) {
            when (it) {
                is BiometricsAuthenticate.Success -> {
                    viewModelScope.launch {
                        try {
                            biometricInteractor.resetPinThrottle()
                            lockoutCountdown.stop()
                            authenticationSuccess()
                        } finally {
                            isAuthenticating = false
                        }
                    }
                }

                is BiometricsAuthenticate.Failed -> {
                    isAuthenticating = false
                    setState {
                        copy(
                            error = ContentErrorConfig(
                                errorSubTitle = it.errorMessage,
                                onCancel = { setEvent(Event.OnErrorDismiss) }
                            )
                        )
                    }
                }

                is BiometricsAuthenticate.Cancelled -> {
                    isAuthenticating = false
                }
            }
        }
    }

    private fun authenticationSuccess() {
        if (biometricUiConfig.isPreAuthorization) {
            biometricInteractor.unlockSession()
        }
        doNavigation(
            navigation = biometricUiConfig.onSuccessNavigation,
            flowSucceeded = true
        )
    }

    private fun doNavigation(
        navigation: ConfigNavigation,
        screenRoute: String = CommonScreens.Biometric.screenRoute,
        flowSucceeded: Boolean
    ) {
        navigate(navigation, screenRoute, flowSucceeded)
    }

    private fun navigate(
        navigation: ConfigNavigation,
        screenRoute: String = CommonScreens.Biometric.screenRoute,
        flowSucceeded: Boolean
    ) {
        val navigationEffect: Effect.Navigation = when (val nav = navigation.navigationType) {

            is NavigationType.PopTo -> {
                Effect.Navigation.PopBackStackUpTo(
                    screenRoute = nav.screen.screenRoute,
                    inclusive = false,
                    indicateFlowCompletion = when (navigation.indicateFlowCompletion) {
                        FlowCompletion.SUCCESS -> if (flowSucceeded) FlowCompletion.SUCCESS else FlowCompletion.NONE
                        FlowCompletion.NONE -> FlowCompletion.NONE
                    }
                )
            }

            is NavigationType.PushScreen -> {
                Effect.Navigation.SwitchScreen(
                    screen = generateComposableNavigationLink(
                        screen = nav.screen,
                        arguments = generateComposableArguments(nav.arguments)
                    ),
                    screenPopUpTo = screenRoute
                )
            }

            is NavigationType.PushRoute -> {
                Effect.Navigation.SwitchScreen(
                    screen = nav.route,
                    screenPopUpTo = screenRoute
                )
            }

            is NavigationType.Deeplink -> Effect.Navigation.Deeplink(
                link = nav.link.toUri(),
                isPreAuthorization = viewState.value.config.isPreAuthorization,
                routeToPop = nav.routeToPop
            )

            is NavigationType.Pop -> Effect.Navigation.Pop
            is NavigationType.Finish -> Effect.Navigation.Finish
        }

        setEffect {
            navigationEffect
        }
    }
}