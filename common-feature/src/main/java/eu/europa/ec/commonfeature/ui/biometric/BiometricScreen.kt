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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import eu.europa.ec.authenticationlogic.secure.SecurePin
import eu.europa.ec.commonfeature.config.BiometricMode
import eu.europa.ec.commonfeature.config.BiometricUiConfig
import eu.europa.ec.commonfeature.config.OnBackNavigationConfig
import eu.europa.ec.commonfeature.util.TestTag
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.uilogic.component.AppIconAndText
import eu.europa.ec.uilogic.component.AppIconAndTextDataUi
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ThemeColorKey
import eu.europa.ec.uilogic.component.content.ContentHeader
import eu.europa.ec.uilogic.component.content.ContentHeaderConfig
import eu.europa.ec.uilogic.component.content.ContentScreen
import eu.europa.ec.uilogic.component.content.ImePaddingConfig
import eu.europa.ec.uilogic.component.content.ScreenNavigateAction
import eu.europa.ec.uilogic.component.preview.PreviewTheme
import eu.europa.ec.uilogic.component.preview.ThemeModePreviews
import eu.europa.ec.uilogic.component.toColor
import eu.europa.ec.uilogic.component.utils.LifecycleEffect
import eu.europa.ec.uilogic.component.utils.OncePerViewModelEffect
import eu.europa.ec.uilogic.component.utils.SIZE_MEDIUM
import eu.europa.ec.uilogic.component.utils.SPACING_LARGE
import eu.europa.ec.uilogic.component.utils.SPACING_SMALL
import eu.europa.ec.uilogic.component.wrap.SecurePinTextFieldState
import eu.europa.ec.uilogic.component.wrap.WrapIconButton
import eu.europa.ec.uilogic.component.wrap.WrapSecurePinTextField
import eu.europa.ec.uilogic.component.wrap.rememberSecurePinTextFieldState
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.FlowCompletion
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.extension.applyTestTag
import eu.europa.ec.uilogic.extension.cacheUri
import eu.europa.ec.uilogic.extension.finish
import eu.europa.ec.uilogic.extension.paddingFrom
import eu.europa.ec.uilogic.extension.resetBackStack
import eu.europa.ec.uilogic.extension.setBackStackFlowCancelled
import eu.europa.ec.uilogic.extension.setBackStackFlowSuccess
import eu.europa.ec.uilogic.navigation.CommonScreens
import eu.europa.ec.uilogic.navigation.helper.handleDeepLinkAction
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow

@Composable
fun BiometricScreen(
    navController: NavController,
    viewModel: BiometricViewModel
) {
    val state: State by viewModel.viewState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pinInputState = rememberSecurePinTextFieldState(
        expectedPinLength = state.quickPinSize
    )

    ContentScreen(
        isLoading = state.isLoading,
        navigatableAction = if (state.isBackable) {
            ScreenNavigateAction.BACKABLE
        } else {
            ScreenNavigateAction.NONE
        },
        onBack = {
            viewModel.setEvent(Event.OnNavigateBack)
        },
        contentErrorConfig = state.error,
        imePaddingConfig = ImePaddingConfig.ONLY_CONTENT
    ) {
        Body(
            state = state,
            effectFlow = viewModel.effect,
            onEventSent = { event -> viewModel.setEvent(event) },
            onNavigationRequested = { navigationEffect ->
                when (navigationEffect) {
                    is Effect.Navigation.SwitchScreen -> {
                        navController.navigate(navigationEffect.screen) {
                            popUpTo(CommonScreens.Biometric.screenRoute) { inclusive = true }
                        }
                    }

                    is Effect.Navigation.LaunchBiometricsSystemScreen -> {
                        viewModel.setEvent(Event.LaunchBiometricSystemScreen)
                    }

                    is Effect.Navigation.PopBackStackUpTo -> {
                        when (navigationEffect.indicateFlowCompletion) {
                            FlowCompletion.CANCEL -> {
                                navController.setBackStackFlowCancelled(
                                    navigationEffect.screenRoute
                                )
                            }

                            FlowCompletion.SUCCESS -> {
                                navController.setBackStackFlowSuccess(
                                    navigationEffect.screenRoute
                                )
                            }

                            FlowCompletion.NONE -> {
                                navController.resetBackStack(
                                    navigationEffect.screenRoute
                                )
                            }
                        }
                        navController.popBackStack(
                            route = navigationEffect.screenRoute,
                            inclusive = navigationEffect.inclusive
                        )
                    }

                    is Effect.Navigation.Deeplink -> {
                        navigationEffect.routeToPop?.let { route ->
                            context.cacheUri(navigationEffect.link)
                            if (navigationEffect.isPreAuthorization) {
                                navController.navigate(route) {
                                    popUpTo(CommonScreens.Biometric.screenRoute) {
                                        inclusive = true
                                    }
                                }
                            } else {
                                navController.popBackStack(
                                    route = route,
                                    inclusive = false
                                )
                            }
                        } ?: handleDeepLinkAction(navController, navigationEffect.link)

                    }

                    is Effect.Navigation.Pop -> navController.popBackStack()
                    is Effect.Navigation.Finish -> context.finish()
                }
            },
            padding = it,
            pinInputState = pinInputState
        )
    }

    OncePerViewModelEffect(viewModel) {
        viewModel.setEvent(Event.Init)
    }

    LifecycleEffect(
        lifecycleOwner = LocalLifecycleOwner.current,
        lifecycleEvent = Lifecycle.Event.ON_RESUME
    ) {
        viewModel.setEvent(Event.OnResume)
    }
}

@Composable
private fun Body(
    state: State,
    effectFlow: Flow<Effect>,
    onEventSent: ((event: Event) -> Unit),
    onNavigationRequested: ((navigationEffect: Effect.Navigation) -> Unit),
    padding: PaddingValues,
    pinInputState: SecurePinTextFieldState
) {

    // Get application context.
    val context = LocalContext.current

    Column(
        Modifier
            .fillMaxSize()
            .paddingFrom(padding, bottom = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            MainContent(
                state = state,
                onEventSent = onEventSent,
                pinInputState = pinInputState,
            )
        }

        if (state.userBiometricsAreEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 5.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                WrapIconButton(
                    iconData = AppIcons.TouchId,
                    onClick = {
                        onEventSent(
                            Event.OnBiometricsClicked(
                                context = context,
                                shouldThrowErrorIfNotAvailable = true
                            )
                        )
                    }
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        effectFlow.onEach { effect ->
            when (effect) {
                is Effect.Navigation -> {
                    onNavigationRequested(effect)
                }

                is Effect.InitializeBiometricAuthOnCreate -> {
                    onEventSent(
                        Event.OnBiometricsClicked(
                            context = context,
                            shouldThrowErrorIfNotAvailable = false,
                        )
                    )
                }
            }
        }.collect()
    }
}

@Composable
private fun MainContent(
    state: State,
    onEventSent: (event: Event) -> Unit,
    pinInputState: SecurePinTextFieldState
) {
    when (val mode = state.config.mode) {
        is BiometricMode.Default -> {
            val description = if (state.userBiometricsAreEnabled) {
                mode.descriptionWhenBiometricsEnabled
            } else {
                mode.descriptionWhenBiometricsNotEnabled
            }
            ContentHeader(
                modifier = Modifier.fillMaxWidth(),
                config = ContentHeaderConfig(description = description)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = SPACING_SMALL.dp)
            ) {
                Text(
                    modifier = Modifier
                        .applyTestTag(TestTag.BiometricScreen.PIN_TEXT)
                        .fillMaxWidth()
                        .padding(vertical = SPACING_SMALL.dp),
                    text = mode.textAbovePin,
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    )
                )

                PinFieldLayout(
                    modifier = Modifier.fillMaxWidth(),
                    state = state,
                    pinInputState = pinInputState,
                    hintText = mode.textAbovePin,
                    onPinInput = { quickPin ->
                        onEventSent(Event.OnQuickPinLengthChanged(quickPin))
                    },
                    onPinComplete = { securePin ->
                        onEventSent(Event.OnQuickPinEntered(securePin))
                    }
                )
            }
        }

        is BiometricMode.Login -> {
            AppIconAndText(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = SPACING_LARGE.dp),
                appIconAndTextData = AppIconAndTextDataUi(),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = SPACING_LARGE.dp),
                verticalArrangement = Arrangement.spacedBy(SPACING_SMALL.dp, Alignment.Top)
            ) {
                Text(
                    text = mode.title,
                    modifier = Modifier.applyTestTag(TestTag.BiometricScreen.PIN_TITLE),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    )
                )

                val subtitle = if (state.userBiometricsAreEnabled) {
                    mode.subTitleWhenBiometricsEnabled
                } else {
                    mode.subTitleWhenBiometricsNotEnabled
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    )
                )
                state.deviceLockNotice?.let { safeNotice ->
                    Text(
                        text = safeNotice,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = ThemeColorKey.Warning.toColor()
                        )
                    )
                }
            }

            PinFieldLayout(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = SPACING_LARGE.dp),
                state = state,
                pinInputState = pinInputState,
                hintText = stringResource(R.string.biometric_default_mode_text_above_pin_field),
                onPinInput = { quickPin ->
                    onEventSent(Event.OnQuickPinLengthChanged(quickPin))
                },
                onPinComplete = { securePin ->
                    onEventSent(Event.OnQuickPinEntered(securePin))
                }
            )
        }
    }
}

@Composable
private fun PinFieldLayout(
    modifier: Modifier = Modifier,
    state: State,
    pinInputState: SecurePinTextFieldState,
    hintText: String,
    onPinInput: (Int) -> Unit,
    onPinComplete: (SecurePin) -> Unit,
) {
    WrapSecurePinTextField(
        modifier = modifier,
        state = pinInputState,
        hintText = hintText,
        onPinLengthChanged = onPinInput,
        onPinComplete = onPinComplete,
        hasError = !state.quickPinError.isNullOrEmpty() || state.isLockedOut,
        errorMessage = state.lockoutMessage ?: state.quickPinError,
        pinWidth = 42.dp,
        focusOnCreate = !state.userBiometricsAreEnabled &&
                !state.isLockedOut &&
                !state.isBlockedByDeviceLock,
        shouldHideKeyboardOnCompletion = true,
        enabled = !state.isLoading && !state.isLockedOut && !state.isBlockedByDeviceLock
    )
}

/**
 * Preview composable of [Body].
 */
@ThemeModePreviews
@Composable
private fun BiometricScreenPreview() {
    PreviewTheme {
        Body(
            state = State(
                config = BiometricUiConfig(
                    mode = BiometricMode.Default(
                        descriptionWhenBiometricsEnabled = stringResource(R.string.loading_biometry_biometrics_enabled_description),
                        descriptionWhenBiometricsNotEnabled = stringResource(R.string.loading_biometry_biometrics_not_enabled_description),
                        textAbovePin = stringResource(R.string.biometric_default_mode_text_above_pin_field),
                    ),
                    isPreAuthorization = true,
                    onSuccessNavigation = ConfigNavigation(
                        navigationType = NavigationType.PushScreen(CommonScreens.Biometric)
                    ),
                    onBackNavigationConfig = OnBackNavigationConfig(
                        onBackNavigation = ConfigNavigation(
                            navigationType = NavigationType.PushScreen(CommonScreens.Biometric),
                        ),
                        hasToolbarBackIcon = true
                    )
                )
            ),
            effectFlow = Channel<Effect>().receiveAsFlow(),
            onEventSent = {},
            onNavigationRequested = {},
            padding = PaddingValues(SIZE_MEDIUM.dp),
            pinInputState = rememberSecurePinTextFieldState(expectedPinLength = 6)
        )
    }
}