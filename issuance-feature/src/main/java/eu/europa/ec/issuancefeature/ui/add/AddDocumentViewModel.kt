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

package eu.europa.ec.issuancefeature.ui.add

import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import eu.europa.ec.authenticationlogic.controller.authentication.DeviceAuthenticationResult
import eu.europa.ec.commonfeature.config.IssuanceFlowType
import eu.europa.ec.commonfeature.config.IssuanceSuccessUiConfig
import eu.europa.ec.commonfeature.config.IssuanceUiConfig
import eu.europa.ec.commonfeature.config.OfferUiConfig
import eu.europa.ec.commonfeature.config.PresentationMode
import eu.europa.ec.commonfeature.config.QrScanFlow
import eu.europa.ec.commonfeature.config.QrScanUiConfig
import eu.europa.ec.commonfeature.config.RequestUriConfig
import eu.europa.ec.corelogic.controller.IssuanceMethod
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.issuancefeature.interactor.AddDocumentInteractor
import eu.europa.ec.issuancefeature.interactor.AddDocumentInteractorIssueDocumentsPartialState
import eu.europa.ec.issuancefeature.interactor.AddDocumentInteractorScopedPartialState
import eu.europa.ec.issuancefeature.ui.add.model.AddDocumentOptions
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.content.ContentErrorConfig
import eu.europa.ec.uilogic.component.content.ScreenNavigateAction
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.mvi.MviViewModel
import eu.europa.ec.uilogic.mvi.ViewEvent
import eu.europa.ec.uilogic.mvi.ViewSideEffect
import eu.europa.ec.uilogic.mvi.ViewState
import eu.europa.ec.uilogic.navigation.CommonScreens
import eu.europa.ec.uilogic.navigation.DashboardScreens
import eu.europa.ec.uilogic.navigation.IssuanceScreens
import eu.europa.ec.uilogic.navigation.PresentationScreens
import eu.europa.ec.uilogic.navigation.helper.DeepLinkAction
import eu.europa.ec.uilogic.navigation.helper.DeepLinkType
import eu.europa.ec.uilogic.navigation.helper.generateComposableArguments
import eu.europa.ec.uilogic.navigation.helper.generateComposableNavigationLink
import eu.europa.ec.uilogic.navigation.helper.hasDeepLink
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class State(
    val navigatableAction: ScreenNavigateAction,

    val issuanceConfig: IssuanceUiConfig,

    val isLoading: Boolean = false,
    val error: ContentErrorConfig? = null,
    val isInitialised: Boolean = false,
    val notifyOnAuthenticationFailure: Boolean = false,

    val title: String = "",
    val subtitle: String = "",
    val options: AddDocumentOptions = emptyList(),
    val noOptions: Boolean = false,

    val isBottomSheetOpen: Boolean = false,
    val bottomSheetClosingInProgress: Boolean = false,
    val sheetContent: AddDocumentBottomSheetContent = AddDocumentBottomSheetContent.IssuerNotTrusted,
) : ViewState

sealed class Event : ViewEvent {
    data class Init(val deepLink: Uri?) : Event()
    data class LanguageTagsChanged(val languageTags: String) : Event()
    data object GoToQrScan : Event()
    data object OnBack : Event()
    data object Pop : Event()
    data object OnPause : Event()
    data class OnResumeIssuance(val uri: String) : Event()
    data class OnDynamicPresentation(val uri: String) : Event()
    data object Finish : Event()
    data object DismissError : Event()
    data class IssueDocument(
        val issuanceMethod: IssuanceMethod,
        val issuerId: String,
        val configIds: List<String>,
        val context: Context
    ) : Event()

    sealed class BottomSheet : Event() {
        data class UpdateBottomSheetState(val isOpen: Boolean) : BottomSheet()
        data object FinishedClosing : BottomSheet()

        sealed class IssuerNotTrusted : BottomSheet() {
            data object CloseButtonPressed : IssuerNotTrusted()
        }

        sealed class NoTrustedIssuers : BottomSheet() {
            data object Close : NoTrustedIssuers()
        }
    }
}

sealed class Effect : ViewSideEffect {
    sealed class Navigation : Effect() {
        data object Pop : Navigation()
        data object Finish : Navigation()
        data class SwitchScreen(val screenRoute: String, val inclusive: Boolean) : Navigation()
        data class OpenDeepLinkAction(val deepLinkUri: Uri, val arguments: String?) : Navigation()
    }

    data object ShowBottomSheet : Effect()
    data object CloseBottomSheet : Effect()
}

sealed class AddDocumentBottomSheetContent {
    data object IssuerNotTrusted : AddDocumentBottomSheetContent()
    data object NoTrustedIssuers : AddDocumentBottomSheetContent()
}

class AddDocumentViewModel(
    private val addDocumentInteractor: AddDocumentInteractor,
    private val resourceProvider: ResourceProvider,
    private val uiSerializer: UiSerializer,
    private val issuanceConfig: String,
) : MviViewModel<Event, State, Effect>() {

    private var issuanceJob: Job? = null
    private var displayLanguageTags: String? = null

    override fun setInitialState(): State {
        val deserializedConfig: IssuanceUiConfig = uiSerializer.fromBase64(
            payload = issuanceConfig,
            model = IssuanceUiConfig::class.java,
            parser = IssuanceUiConfig.Parser
        ) ?: throw RuntimeException("IssuanceUiConfig:: is Missing or invalid")

        return State(
            issuanceConfig = deserializedConfig,
            navigatableAction = getNavigatableAction(deserializedConfig.flowType),
            title = resourceProvider.getString(R.string.issuance_add_document_title),
            subtitle = resourceProvider.getString(R.string.issuance_add_document_subtitle),
        )
    }

    override fun handleEvents(event: Event) {
        when (event) {
            is Event.Init -> {
                val state = viewState.value
                if (state.options.isEmpty() && !state.isLoading) {
                    getOptions(event, event.deepLink)
                } else {
                    handleDeepLink(event.deepLink)
                }
            }

            is Event.LanguageTagsChanged -> onLanguageTagsChanged(event.languageTags)

            is Event.OnBack -> {
                if (viewState.value.bottomSheetClosingInProgress) return
                getOnBackAction(viewState.value.issuanceConfig.flowType).invoke()
            }

            is Event.Pop -> setEffect { Effect.Navigation.Pop }

            is Event.DismissError -> {
                setState { copy(error = null) }
            }

            is Event.IssueDocument -> {
                issueDocument(
                    issuanceMethod = event.issuanceMethod,
                    configIds = event.configIds,
                    issuerId = event.issuerId,
                    context = event.context
                )
            }

            is Event.Finish -> setEffect { Effect.Navigation.Finish }

            is Event.OnPause -> {
                if (viewState.value.isInitialised) {
                    setState { copy(isLoading = false) }
                }
            }

            is Event.OnResumeIssuance -> {
                if (addDocumentInteractor.resumeOpenId4VciWithAuthorization(event.uri)) {
                    setState { copy(isLoading = true) }
                }
            }

            is Event.OnDynamicPresentation -> {
                setEffect {
                    Effect.Navigation.SwitchScreen(
                        generateComposableNavigationLink(
                            PresentationScreens.PresentationRequest,
                            generateComposableArguments(
                                mapOf(
                                    RequestUriConfig.serializedKeyName to uiSerializer.toBase64(
                                        RequestUriConfig(
                                            PresentationMode.OpenId4Vp(
                                                event.uri,
                                                IssuanceScreens.AddDocument.screenRoute
                                            )
                                        ),
                                        RequestUriConfig.Parser
                                    )
                                )
                            )
                        ),
                        inclusive = false
                    )
                }
            }

            is Event.GoToQrScan -> {
                navigateToQrScanScreen()
            }

            is Event.BottomSheet.UpdateBottomSheetState -> {
                setState {
                    copy(
                        isBottomSheetOpen = event.isOpen,
                        bottomSheetClosingInProgress = if (event.isOpen) false
                        else bottomSheetClosingInProgress,
                    )
                }
            }

            is Event.BottomSheet.FinishedClosing -> {
                when (viewState.value.sheetContent) {
                    is AddDocumentBottomSheetContent.NoTrustedIssuers -> {
                        val onClosed = getOnNoTrustedIssuersClosedAction(
                            flowType = viewState.value.issuanceConfig.flowType
                        )

                        if (onClosed != null) {
                            onClosed.invoke()
                        } else {
                            setState { copy(bottomSheetClosingInProgress = false) }
                        }
                    }

                    is AddDocumentBottomSheetContent.IssuerNotTrusted -> Unit
                }
            }

            is Event.BottomSheet.IssuerNotTrusted.CloseButtonPressed -> {
                hideBottomSheet()
            }

            is Event.BottomSheet.NoTrustedIssuers.Close -> {
                if (!viewState.value.bottomSheetClosingInProgress) {
                    setState { copy(bottomSheetClosingInProgress = true) }
                    hideBottomSheet()
                }
            }
        }
    }

    private fun onLanguageTagsChanged(languageTags: String) {
        val tags = languageTags.ifEmpty { resourceProvider.getLocale().toLanguageTag() }
        if (displayLanguageTags == tags) return
        displayLanguageTags = tags
        val currentOptions = viewState.value.options
        if (currentOptions.isEmpty()) return

        viewModelScope.launch {
            val options = addDocumentInteractor.updateLocalizedNames(
                currentOptions = currentOptions,
                languageTags = tags,
            )
            if (displayLanguageTags == tags) {
                setState { copy(options = options) }
            }
        }
    }

    private fun getOptions(event: Event, deepLinkUri: Uri?) {

        setState {
            copy(
                isLoading = true,
                error = null
            )
        }

        viewModelScope.launch {
            addDocumentInteractor.getAddDocumentOption(
                flowType = viewState.value.issuanceConfig.flowType
            ).collect { response ->
                when (response) {
                    is AddDocumentInteractorScopedPartialState.Success -> {
                        setState {
                            copy(
                                error = null,
                                options = response.options,
                                noOptions = false,
                                isInitialised = true,
                                isLoading = false
                            )
                        }
                        handleDeepLink(deepLinkUri)
                    }

                    is AddDocumentInteractorScopedPartialState.Failure -> {

                        val deepLinkAction = getDeepLinkAction(deepLinkUri)

                        setState {
                            copy(
                                error = if (deepLinkAction == null) {
                                    ContentErrorConfig(
                                        onRetry = { setEvent(event) },
                                        errorSubTitle = response.error,
                                        onCancel = { setEvent(Event.DismissError) }
                                    )
                                } else {
                                    null
                                },
                                options = emptyList(),
                                noOptions = false,
                                isInitialised = true,
                                isLoading = false
                            )
                        }
                        deepLinkAction?.let {
                            handleDeepLink(it.first, it.second)
                        }
                    }

                    is AddDocumentInteractorScopedPartialState.NoTrustedIssuers -> {

                        val deepLinkAction = getDeepLinkAction(deepLinkUri)

                        setState {
                            copy(
                                error = null,
                                options = emptyList(),
                                noOptions = false,
                                isInitialised = true,
                                isLoading = false
                            )
                        }

                        if (deepLinkAction == null) {
                            showBottomSheet(
                                sheetContent = AddDocumentBottomSheetContent.NoTrustedIssuers
                            )
                        } else {
                            handleDeepLink(deepLinkAction.first, deepLinkAction.second)
                        }
                    }

                    is AddDocumentInteractorScopedPartialState.NoOptions -> {
                        setState {
                            copy(
                                error = null,
                                options = emptyList(),
                                noOptions = true,
                                isInitialised = true,
                                isLoading = false
                            )
                        }
                    }
                }
            }
        }
    }

    private fun issueDocument(
        issuanceMethod: IssuanceMethod,
        issuerId: String,
        configIds: List<String>,
        context: Context
    ) {
        issuanceJob?.cancel()
        issuanceJob = viewModelScope.launch {

            setState {
                copy(
                    isLoading = true,
                    error = null
                )
            }

            addDocumentInteractor.issueDocuments(
                issuanceMethod = issuanceMethod,
                issuerId = issuerId,
                configIds = configIds
            ).collect { response ->
                when (response) {
                    is AddDocumentInteractorIssueDocumentsPartialState.Failure -> {
                        setState {
                            copy(
                                error = ContentErrorConfig(
                                    onRetry = null,
                                    errorSubTitle = response.errorMessage,
                                    onCancel = { setEvent(Event.DismissError) }
                                ),
                                isLoading = false
                            )
                        }
                    }

                    is AddDocumentInteractorIssueDocumentsPartialState.IssuerNotTrusted -> {
                        setState {
                            copy(
                                error = null,
                                isLoading = false
                            )
                        }
                        showBottomSheet(sheetContent = AddDocumentBottomSheetContent.IssuerNotTrusted)
                    }

                    is AddDocumentInteractorIssueDocumentsPartialState.Success -> {
                        setState {
                            copy(
                                error = null,
                                isLoading = false
                            )
                        }
                        navigateToDocumentIssuanceSuccessScreen(
                            documentIds = response.documentIds,
                            notIssuedDocuments = response.notIssuedDocuments,
                        )
                    }

                    is AddDocumentInteractorIssueDocumentsPartialState.DeferredSuccess -> {
                        setState {
                            copy(
                                error = null,
                                isLoading = false
                            )
                        }
                        navigateToGenericSuccessScreen(
                            route = addDocumentInteractor.buildGenericSuccessRouteForDeferred(
                                viewState.value.issuanceConfig.flowType
                            )
                        )
                    }

                    is AddDocumentInteractorIssueDocumentsPartialState.UserAuthRequired -> {
                        addDocumentInteractor.handleUserAuth(
                            context = context,
                            crypto = response.crypto,
                            notifyOnAuthenticationFailure = viewState.value.notifyOnAuthenticationFailure,
                            resultHandler = DeviceAuthenticationResult(
                                onAuthenticationSuccess = {
                                    response.resultHandler.onAuthenticationSuccess()
                                },
                                onAuthenticationError = {
                                    response.resultHandler.onAuthenticationError()
                                }
                            )
                        )
                    }
                }
            }
        }
    }

    private fun navigateToDocumentIssuanceSuccessScreen(
        documentIds: List<String>,
        notIssuedDocuments: List<LocalizedLabel>,
    ) {
        val onSuccessNavigation = when (viewState.value.issuanceConfig.flowType) {
            is IssuanceFlowType.NoDocument -> ConfigNavigation(
                navigationType = NavigationType.PushScreen(
                    screen = DashboardScreens.Dashboard,
                    popUpToScreen = IssuanceScreens.AddDocument
                )
            )

            is IssuanceFlowType.ExtraDocument -> ConfigNavigation(
                navigationType = NavigationType.PopTo(
                    screen = DashboardScreens.Dashboard
                )
            )
        }

        setEffect {
            Effect.Navigation.SwitchScreen(
                screenRoute = generateComposableNavigationLink(
                    screen = IssuanceScreens.DocumentIssuanceSuccess,
                    arguments = generateComposableArguments(
                        mapOf(
                            IssuanceSuccessUiConfig.serializedKeyName to uiSerializer.toBase64(
                                model = IssuanceSuccessUiConfig(
                                    documentIds = documentIds,
                                    notIssuedDocuments = notIssuedDocuments,
                                    onSuccessNavigation = onSuccessNavigation,
                                ),
                                parser = IssuanceSuccessUiConfig.Parser
                            ).orEmpty()
                        )
                    )
                ),
                inclusive = false
            )
        }
    }

    private fun navigateToGenericSuccessScreen(route: String) {
        setEffect {
            Effect.Navigation.SwitchScreen(
                screenRoute = route,
                inclusive = true
            )
        }
    }

    private fun navigateToQrScanScreen() {
        setEffect {
            Effect.Navigation.SwitchScreen(
                screenRoute = generateComposableNavigationLink(
                    screen = CommonScreens.QrScan,
                    arguments = generateComposableArguments(
                        mapOf(
                            QrScanUiConfig.serializedKeyName to uiSerializer.toBase64(
                                QrScanUiConfig(
                                    title = resourceProvider.getString(R.string.issuance_qr_scan_title),
                                    subTitle = resourceProvider.getString(R.string.issuance_qr_scan_subtitle),
                                    qrScanFlow = QrScanFlow.Issuance(viewState.value.issuanceConfig.flowType)
                                ),
                                QrScanUiConfig.Parser
                            )
                        )
                    )
                ),
                inclusive = false
            )
        }
    }

    private fun getNavigatableAction(flowType: IssuanceFlowType): ScreenNavigateAction {
        return when (flowType) {
            is IssuanceFlowType.NoDocument -> ScreenNavigateAction.NONE
            is IssuanceFlowType.ExtraDocument -> ScreenNavigateAction.BACKABLE
        }
    }

    private fun getOnBackAction(flowType: IssuanceFlowType): (() -> Unit) {
        return when (flowType) {
            is IssuanceFlowType.NoDocument -> {
                { setEvent(Event.Finish) }
            }

            is IssuanceFlowType.ExtraDocument -> {
                { setEvent(Event.Pop) }
            }
        }
    }

    /**
     * What to run once the "no verified issuer" notice has closed and the list is empty, or `null`
     * to stay on this screen. This is deliberately not [getOnBackAction]. With no document yet,
     * this screen is where issuance starts, so backing out of it closes the app. It would also
     * take away the toolbar's scan action, which is the only remaining way to get a document. That
     * action still works, because a credential offer carries its own issuer.
     */
    private fun getOnNoTrustedIssuersClosedAction(flowType: IssuanceFlowType): (() -> Unit)? {
        return when (flowType) {
            is IssuanceFlowType.NoDocument -> null

            // the dashboard behind this screen offers its own add-document and scan entry points,
            // so backing out loses nothing
            is IssuanceFlowType.ExtraDocument -> {
                { setEvent(Event.Pop) }
            }
        }
    }

    private fun getDeepLinkAction(deepLinkUri: Uri?): Pair<Uri, DeepLinkAction>? {
        return deepLinkUri?.let { uri ->
            hasDeepLink(uri)?.let {
                uri to it
            }
        }
    }

    private fun handleDeepLink(deepLinkUri: Uri?) {
        getDeepLinkAction(deepLinkUri)?.let { pair ->
            handleDeepLink(pair.first, pair.second)
        }
    }

    private fun handleDeepLink(uri: Uri, action: DeepLinkAction) {
        when (action.type) {
            DeepLinkType.CREDENTIAL_OFFER -> {
                setEffect {
                    Effect.Navigation.OpenDeepLinkAction(
                        deepLinkUri = uri,
                        arguments = generateComposableArguments(
                            mapOf(
                                OfferUiConfig.serializedKeyName to uiSerializer.toBase64(
                                    OfferUiConfig(
                                        offerUri = action.link.toString(),
                                        onSuccessNavigation = ConfigNavigation(
                                            navigationType = NavigationType.PushScreen(
                                                screen = DashboardScreens.Dashboard,
                                                popUpToScreen = IssuanceScreens.AddDocument
                                            )
                                        ),
                                        onCancelNavigation = ConfigNavigation(
                                            navigationType = NavigationType.Pop
                                        )
                                    ),
                                    OfferUiConfig.Parser
                                )
                            )
                        )
                    )
                }
            }

            DeepLinkType.EXTERNAL -> {
                setEffect {
                    Effect.Navigation.OpenDeepLinkAction(
                        deepLinkUri = uri,
                        arguments = null
                    )
                }
            }

            else -> {}
        }
    }

    private fun showBottomSheet(sheetContent: AddDocumentBottomSheetContent) {
        setState {
            copy(sheetContent = sheetContent)
        }
        setEffect {
            Effect.ShowBottomSheet
        }
    }

    private fun hideBottomSheet() {
        setEffect {
            Effect.CloseBottomSheet
        }
    }
}