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

package eu.europa.ec.issuancefeature.ui.offer

import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import eu.europa.ec.businesslogic.extension.ifEmptyOrNull
import eu.europa.ec.businesslogic.extension.toUri
import eu.europa.ec.commonfeature.config.IssuanceSuccessUiConfig
import eu.europa.ec.commonfeature.config.OfferCodeUiConfig
import eu.europa.ec.commonfeature.config.OfferUiConfig
import eu.europa.ec.commonfeature.config.PresentationMode
import eu.europa.ec.commonfeature.config.RequestUriConfig
import eu.europa.ec.commonfeature.ui.request.model.RelyingPartyHeaderUi
import eu.europa.ec.corelogic.model.IssuerRegistrationDomain
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.eudi.wallet.document.DocumentId
import eu.europa.ec.issuancefeature.di.getOrCreateCredentialOfferScope
import eu.europa.ec.issuancefeature.di.getOrNullCredentialOfferScope
import eu.europa.ec.issuancefeature.interactor.DocumentOfferInteractor
import eu.europa.ec.issuancefeature.interactor.IssueDocumentsInteractorPartialState
import eu.europa.ec.issuancefeature.interactor.ResolveDocumentOfferInteractorPartialState
import eu.europa.ec.issuancefeature.ui.offer.model.DocumentOfferUi
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.RelyingPartyDataUi
import eu.europa.ec.uilogic.component.content.ContentErrorConfig
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.mvi.MviViewModel
import eu.europa.ec.uilogic.mvi.ViewEvent
import eu.europa.ec.uilogic.mvi.ViewSideEffect
import eu.europa.ec.uilogic.mvi.ViewState
import eu.europa.ec.uilogic.navigation.IssuanceScreens
import eu.europa.ec.uilogic.navigation.PresentationScreens
import eu.europa.ec.uilogic.navigation.helper.DeepLinkType
import eu.europa.ec.uilogic.navigation.helper.generateComposableArguments
import eu.europa.ec.uilogic.navigation.helper.generateComposableNavigationLink
import eu.europa.ec.uilogic.navigation.helper.hasDeepLink
import eu.europa.ec.uilogic.navigation.helper.isOpenableExternalLink
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.net.URI

data class State(
    val offerUiConfig: OfferUiConfig,

    val isLoading: Boolean = true,
    val relyingPartyHeader: RelyingPartyHeaderUi? = null,
    val error: ContentErrorConfig? = null,
    val isInitialised: Boolean = false,
    val notifyOnAuthenticationFailure: Boolean = false,

    val documents: List<ListItemDataUi> = emptyList(),
    val noDocument: Boolean = false,
    val txCodeLength: Int? = null,

    val isBottomSheetOpen: Boolean = false,
    val bottomSheetClosingInProgress: Boolean = false,
    val sheetContent: DocumentOfferBottomSheetContent = DocumentOfferBottomSheetContent.IssuerNotTrusted,
) : ViewState {
    val allowAccept: Boolean
        get() = isInitialised && !noDocument
}

sealed class Event : ViewEvent {
    data class Init(val deepLink: Uri?) : Event()
    data class LanguageTagsChanged(val languageTags: String) : Event()
    data object BackButtonPressed : Event()
    data object OnPause : Event()
    data class OnResumeIssuance(val uri: String) : Event()
    data class OnDynamicPresentation(val uri: String) : Event()
    data object DismissError : Event()

    data class StickyButtonPressed(val context: Context) : Event()

    data object PrivacyPolicyLinkClicked : Event()

    sealed class BottomSheet : Event() {
        data class UpdateBottomSheetState(val isOpen: Boolean) : BottomSheet()
        data object FinishedClosing : BottomSheet()
        data object Close : BottomSheet()
    }
}

sealed class Effect : ViewSideEffect {
    sealed class Navigation : Effect() {
        data class SwitchScreen(
            val screenRoute: String,
            val shouldPopToSelf: Boolean = true
        ) : Navigation()

        data class PopBackStackUpTo(
            val screenRoute: String,
            val inclusive: Boolean
        ) : Navigation()

        data object Pop : Navigation()

        data class DeepLink(
            val link: Uri,
            val routeToPop: String? = null
        ) : Navigation()

        data class OpenUrlExternally(val url: Uri) : Navigation()
    }

    data object ShowBottomSheet : Effect()
    data object CloseBottomSheet : Effect()
}

sealed class DocumentOfferBottomSheetContent {
    data object IssuerNotTrusted : DocumentOfferBottomSheetContent()

    data class PartialSuccessWithUntrustedIssuer(
        val issuedDocumentIds: List<DocumentId>,
        val notIssuedDocuments: List<LocalizedLabel>,
    ) : DocumentOfferBottomSheetContent()
}

class DocumentOfferViewModel(
    private val resourceProvider: ResourceProvider,
    private val uiSerializer: UiSerializer,
    private val offerSerializedConfig: String,
    documentOfferInteractor: DocumentOfferInteractor? = null
) : MviViewModel<Event, State, Effect>() {

    private var _documentOfferInteractor: DocumentOfferInteractor? = documentOfferInteractor
    private var displayLanguageTags: String? = null
    private var resolveOfferJob: Job? = null

    private val documentOfferInteractor: DocumentOfferInteractor
        get() = _documentOfferInteractor
            ?: getOrCreateCredentialOfferScope().get<DocumentOfferInteractor>().also {
                _documentOfferInteractor = it
            }

    override fun setInitialState(): State {
        val deserializedOfferUiConfig = uiSerializer.fromBase64(
            offerSerializedConfig,
            OfferUiConfig::class.java,
            OfferUiConfig.Parser
        ) ?: throw RuntimeException("OfferUiConfig:: is Missing or invalid")

        return State(
            offerUiConfig = deserializedOfferUiConfig,
        )
    }

    override fun handleEvents(event: Event) {
        when (event) {
            is Event.Init -> {
                val state = viewState.value
                val isResolvingOffer = resolveOfferJob != null && state.isLoading
                if (!state.isInitialised && !isResolvingOffer) {
                    resolveDocumentOffer(
                        offerUri = state.offerUiConfig.offerUri,
                        deepLink = event.deepLink
                    )
                } else {
                    handleDeepLink(event.deepLink)
                }
            }

            is Event.LanguageTagsChanged -> onLanguageTagsChanged(event.languageTags)

            is Event.BackButtonPressed -> {
                if (viewState.value.bottomSheetClosingInProgress) return
                setState { copy(error = null) }
                doNavigation(viewState.value.offerUiConfig.onCancelNavigation)
            }

            is Event.DismissError -> {
                setState { copy(error = null) }
            }

            is Event.StickyButtonPressed -> {
                issueDocuments(
                    context = event.context,
                    offerUri = viewState.value.offerUiConfig.offerUri,
                    issuerName = viewState.value.relyingPartyHeader?.relyingParty?.name.ifEmptyOrNull(
                        default = resourceProvider.getString(R.string.issuance_document_offer_relying_party_default_name)
                    ),
                    onSuccessNavigation = viewState.value.offerUiConfig.onSuccessNavigation,
                    txCodeLength = viewState.value.txCodeLength
                )
            }

            is Event.PrivacyPolicyLinkClicked -> {
                val privacyPolicyUrl = viewState.value.relyingPartyHeader?.privacyPolicyUrl
                privacyPolicyUrl?.let { safeUrl ->
                    setEffect {
                        Effect.Navigation.OpenUrlExternally(url = safeUrl.toUri())
                    }
                }
            }

            is Event.OnPause -> {
                if (viewState.value.isInitialised) {
                    setState { copy(isLoading = false) }
                }
            }

            is Event.OnResumeIssuance -> {
                if (documentOfferInteractor.resumeOpenId4VciWithAuthorization(event.uri)) {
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
                                                IssuanceScreens.DocumentOffer.screenRoute
                                            )
                                        ),
                                        RequestUriConfig
                                    )
                                )
                            )
                        ),
                        shouldPopToSelf = false
                    )
                }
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
                when (val content = viewState.value.sheetContent) {
                    is DocumentOfferBottomSheetContent.IssuerNotTrusted -> {
                        doNavigation(viewState.value.offerUiConfig.onCancelNavigation)
                    }

                    is DocumentOfferBottomSheetContent.PartialSuccessWithUntrustedIssuer -> {
                        goToDocumentIssuanceSuccessScreen(
                            documentIds = content.issuedDocumentIds,
                            onSuccessNavigation = viewState.value.offerUiConfig.onSuccessNavigation,
                            notIssuedDocuments = content.notIssuedDocuments,
                        )
                    }
                }
            }

            is Event.BottomSheet.Close -> {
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
        val state = viewState.value
        val header = state.relyingPartyHeader ?: return

        viewModelScope.launch {
            val offer = documentOfferInteractor.getLocalizedOffer(
                offerUri = state.offerUiConfig.offerUri,
                languageTags = tags,
            ) ?: return@launch
            if (displayLanguageTags != tags) return@launch

            val issuer = header.relyingParty
                .copy(
                    name = offer.issuerName,
                    logo = offer.issuerLogo
                )

            setState {
                copy(
                    relyingPartyHeader = header.copy(relyingParty = issuer),
                    documents = offer.documents,
                )
            }
        }
    }

    private fun resolveDocumentOffer(offerUri: String, deepLink: Uri? = null) {
        setState {
            copy(
                isLoading = true,
                error = null
            )
        }
        resolveOfferJob?.cancel()
        resolveOfferJob = viewModelScope.launch {
            documentOfferInteractor.resolveDocumentOffer(
                offerUri = offerUri
            ).collect { response ->
                when (response) {
                    is ResolveDocumentOfferInteractorPartialState.Failure -> {
                        setState {
                            copy(
                                isLoading = false,
                                isInitialised = false,
                                error = ContentErrorConfig(
                                    errorSubTitle = response.errorMessage,
                                    onCancel = {
                                        setEvent(Event.DismissError)
                                        doNavigation(viewState.value.offerUiConfig.onCancelNavigation)
                                    }
                                )
                            )
                        }
                    }

                    is ResolveDocumentOfferInteractorPartialState.IssuerNotTrusted -> {
                        setState {
                            copy(
                                isLoading = false,
                                isInitialised = false,
                                error = null
                            )
                        }
                        showBottomSheet(sheetContent = DocumentOfferBottomSheetContent.IssuerNotTrusted)
                    }

                    is ResolveDocumentOfferInteractorPartialState.Success -> {
                        showOffer(
                            offer = response.offer,
                            txCodeLength = response.txCodeLength,
                            issuerRegistration = response.issuerRegistration,
                        )
                        handleDeepLink(deepLink)
                    }

                    is ResolveDocumentOfferInteractorPartialState.NoDocument -> {
                        showOffer(
                            offer = response.offer,
                            txCodeLength = null,
                            issuerRegistration = response.issuerRegistration,
                        )
                    }
                }
            }
        }
    }

    private fun showOffer(
        offer: DocumentOfferUi,
        txCodeLength: Int?,
        issuerRegistration: IssuerRegistrationDomain,
    ) {
        val header = buildRelyingPartyHeader(
            issuerName = offer.issuerName,
            issuerLogo = offer.issuerLogo,
            issuerRegistration = issuerRegistration,
        )
        setState {
            copy(
                isLoading = false,
                error = null,
                documents = offer.documents,
                isInitialised = true,
                noDocument = offer.documents.isEmpty(),
                txCodeLength = txCodeLength,
                relyingPartyHeader = header,
            )
        }
    }

    /**
     * The provider identity block: name and logo come from the resolved offer, the badge and the
     * registration sections from the registration-certificate evaluation. Only a verified
     * registration renders details.
     */
    private fun buildRelyingPartyHeader(
        issuerName: String,
        issuerLogo: URI?,
        issuerRegistration: IssuerRegistrationDomain,
    ): RelyingPartyHeaderUi {
        val details = when (issuerRegistration) {
            is IssuerRegistrationDomain.Verified -> issuerRegistration.details

            is IssuerRegistrationDomain.Blocked,
            is IssuerRegistrationDomain.NotVerified,
            is IssuerRegistrationDomain.NotEvaluated -> null
        }

        return RelyingPartyHeaderUi(
            relyingParty = RelyingPartyDataUi(
                logo = issuerLogo,
                isVerified = issuerRegistration is IssuerRegistrationDomain.Verified,
                name = issuerName,
                uniqueId = details?.uniqueId,
                description = null,
            ),
            intendedUse = details?.intendedUse,
            privacyPolicyUrl = details?.privacyPolicyUrl?.takeIf(::isOpenableExternalLink),
        )
    }

    private fun issueDocuments(
        context: Context,
        offerUri: String,
        issuerName: String,
        onSuccessNavigation: ConfigNavigation,
        txCodeLength: Int?
    ) {
        viewModelScope.launch {

            txCodeLength?.let {
                navigateToOfferCodeScreen(
                    offerUri = offerUri,
                    issuerName = issuerName,
                    txCodeLength = txCodeLength,
                    onSuccessNavigation = onSuccessNavigation
                )
                return@launch
            }

            setState {
                copy(
                    isLoading = true,
                    error = null
                )
            }

            documentOfferInteractor.issueDocuments(
                offerUri = offerUri,
                issuerName = issuerName,
                navigation = onSuccessNavigation
            ).collect { response ->
                when (response) {
                    is IssueDocumentsInteractorPartialState.Failure -> {
                        setState {
                            copy(
                                isLoading = false,
                                error = ContentErrorConfig(
                                    errorSubTitle = response.errorMessage,
                                    onCancel = { setEvent(Event.DismissError) }
                                )
                            )
                        }
                    }

                    is IssueDocumentsInteractorPartialState.IssuerNotTrusted -> {
                        setState {
                            copy(
                                isLoading = false,
                                error = null
                            )
                        }
                        showBottomSheet(sheetContent = DocumentOfferBottomSheetContent.IssuerNotTrusted)
                    }

                    is IssueDocumentsInteractorPartialState.PartialSuccessWithUntrustedIssuer -> {
                        setState {
                            copy(
                                isLoading = false,
                                error = null
                            )
                        }
                        showBottomSheet(
                            sheetContent = DocumentOfferBottomSheetContent.PartialSuccessWithUntrustedIssuer(
                                issuedDocumentIds = response.issuedDocumentIds,
                                notIssuedDocuments = response.notIssuedDocuments,
                            )
                        )
                    }

                    is IssueDocumentsInteractorPartialState.Success -> {
                        setState {
                            copy(
                                isLoading = false,
                                error = null,
                            )
                        }

                        goToDocumentIssuanceSuccessScreen(
                            documentIds = response.documentIds,
                            onSuccessNavigation = onSuccessNavigation,
                            notIssuedDocuments = response.notIssuedDocuments,
                        )
                    }

                    is IssueDocumentsInteractorPartialState.DeferredSuccess -> {
                        setState {
                            copy(
                                isLoading = false,
                                error = null,
                            )
                        }

                        goToSuccessScreen(route = response.successRoute)
                    }

                    is IssueDocumentsInteractorPartialState.UserAuthRequired -> {
                        documentOfferInteractor.handleUserAuthentication(
                            context = context,
                            crypto = response.crypto,
                            notifyOnAuthenticationFailure = viewState.value.notifyOnAuthenticationFailure,
                            resultHandler = response.resultHandler
                        )
                    }
                }
            }
        }
    }

    override fun onCleared() {
        getOrNullCredentialOfferScope()?.close()
    }

    private fun goToDocumentIssuanceSuccessScreen(
        documentIds: List<DocumentId>,
        onSuccessNavigation: ConfigNavigation,
        notIssuedDocuments: List<LocalizedLabel> = emptyList(),
    ) {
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
                )
            )
        }
    }

    private fun goToSuccessScreen(route: String) {
        setEffect {
            Effect.Navigation.SwitchScreen(
                screenRoute = route
            )
        }
    }

    private fun doNavigation(navigation: ConfigNavigation) {
        val navigationEffect: Effect.Navigation = when (val nav = navigation.navigationType) {
            is NavigationType.PopTo -> {
                Effect.Navigation.PopBackStackUpTo(
                    screenRoute = nav.screen.screenRoute,
                    inclusive = false
                )
            }

            is NavigationType.PushScreen -> {
                Effect.Navigation.SwitchScreen(
                    generateComposableNavigationLink(
                        screen = nav.screen,
                        arguments = generateComposableArguments(nav.arguments),
                    )
                )
            }

            is NavigationType.Deeplink -> Effect.Navigation.DeepLink(
                nav.link.toUri(),
                nav.routeToPop
            )

            is NavigationType.Pop, is NavigationType.Finish -> Effect.Navigation.Pop

            is NavigationType.PushRoute -> Effect.Navigation.SwitchScreen(nav.route)
        }

        setEffect {
            navigationEffect
        }
    }

    private fun navigateToOfferCodeScreen(
        offerUri: String,
        issuerName: String,
        txCodeLength: Int,
        onSuccessNavigation: ConfigNavigation
    ) {
        setEffect {
            Effect.Navigation.SwitchScreen(
                screenRoute = generateComposableNavigationLink(
                    IssuanceScreens.DocumentOfferCode,
                    getNavigateOfferCodeScreenArguments(
                        offerUri = offerUri,
                        issuerName = issuerName,
                        txCodeLength = txCodeLength,
                        onSuccessNavigation = onSuccessNavigation
                    )
                ),
                shouldPopToSelf = false
            )
        }
    }

    private fun getNavigateOfferCodeScreenArguments(
        offerUri: String,
        issuerName: String,
        txCodeLength: Int,
        onSuccessNavigation: ConfigNavigation
    ): String {
        return generateComposableArguments(
            mapOf(
                OfferCodeUiConfig.serializedKeyName to uiSerializer.toBase64(
                    OfferCodeUiConfig(
                        offerUri = offerUri,
                        txCodeLength = txCodeLength,
                        issuerName = issuerName,
                        onSuccessNavigation = onSuccessNavigation
                    ),
                    OfferCodeUiConfig.Parser
                ).orEmpty()
            )
        )
    }

    private fun handleDeepLink(deepLinkUri: Uri?) {
        deepLinkUri?.let { uri ->
            hasDeepLink(uri)?.let {
                when (it.type) {

                    DeepLinkType.EXTERNAL -> {
                        setEffect {
                            Effect.Navigation.DeepLink(uri)
                        }
                    }

                    else -> {}
                }
            }
        }
    }

    private fun showBottomSheet(sheetContent: DocumentOfferBottomSheetContent) {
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