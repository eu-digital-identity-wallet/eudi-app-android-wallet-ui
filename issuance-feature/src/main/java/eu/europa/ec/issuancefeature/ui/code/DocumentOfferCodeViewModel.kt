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

package eu.europa.ec.issuancefeature.ui.code

import android.content.Context
import androidx.lifecycle.viewModelScope
import eu.europa.ec.authenticationlogic.secure.SecurePin
import eu.europa.ec.businesslogic.extension.ifEmptyOrNull
import eu.europa.ec.commonfeature.config.IssuanceSuccessUiConfig
import eu.europa.ec.commonfeature.config.OfferCodeUiConfig
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.eudi.wallet.document.DocumentId
import eu.europa.ec.issuancefeature.di.getOrCreateCredentialOfferScope
import eu.europa.ec.issuancefeature.interactor.DocumentOfferInteractor
import eu.europa.ec.issuancefeature.interactor.IssueDocumentsInteractorPartialState
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.content.ContentErrorConfig
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.mvi.MviViewModel
import eu.europa.ec.uilogic.mvi.ViewEvent
import eu.europa.ec.uilogic.mvi.ViewSideEffect
import eu.europa.ec.uilogic.mvi.ViewState
import eu.europa.ec.uilogic.navigation.IssuanceScreens
import eu.europa.ec.uilogic.navigation.helper.generateComposableArguments
import eu.europa.ec.uilogic.navigation.helper.generateComposableNavigationLink
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.launch

data class State(
    val offerCodeUiConfig: OfferCodeUiConfig,

    val isLoading: Boolean = false,
    val error: ContentErrorConfig? = null,
    val notifyOnAuthenticationFailure: Boolean = false,

    val screenTitle: String,
    val screenSubtitle: String,

    val isBottomSheetOpen: Boolean = false,
    val bottomSheetClosingInProgress: Boolean = false,
    val sheetContent: DocumentOfferCodeBottomSheetContent = DocumentOfferCodeBottomSheetContent.IssuerNotTrusted,
) : ViewState

sealed class Event : ViewEvent {
    data class LanguageTagsChanged(val languageTags: String) : Event()
    data object Pop : Event()
    data object DismissError : Event()
    data class OnPinEntered(val code: SecurePin, val context: Context) : Event()

    sealed class BottomSheet : Event() {
        data class UpdateBottomSheetState(val isOpen: Boolean) : BottomSheet()
        data object FinishedClosing : BottomSheet()
        data object Close : BottomSheet()
    }
}

sealed class Effect : ViewSideEffect {
    sealed class Navigation : Effect() {
        data class SwitchScreen(
            val screenRoute: String
        ) : Navigation()

        data object Pop : Navigation()
    }

    data object ShowBottomSheet : Effect()
    data object CloseBottomSheet : Effect()
}

sealed class DocumentOfferCodeBottomSheetContent {
    data object IssuerNotTrusted : DocumentOfferCodeBottomSheetContent()

    data class PartialSuccessWithUntrustedIssuer(
        val issuedDocumentIds: List<DocumentId>,
        val notIssuedDocuments: List<LocalizedLabel>,
    ) : DocumentOfferCodeBottomSheetContent()
}

class DocumentOfferCodeViewModel(
    private val resourceProvider: ResourceProvider,
    private val uiSerializer: UiSerializer,
    private val offerCodeSerializedConfig: String,
    documentOfferInteractor: DocumentOfferInteractor? = null
) : MviViewModel<Event, State, Effect>() {

    private var _documentOfferInteractor: DocumentOfferInteractor? = documentOfferInteractor
    private var displayLanguageTags: String? = null

    private val documentOfferInteractor: DocumentOfferInteractor
        get() = _documentOfferInteractor
            ?: getOrCreateCredentialOfferScope().get<DocumentOfferInteractor>().also {
                _documentOfferInteractor = it
            }

    override fun setInitialState(): State {
        val deserializedOfferCodeUiConfig = uiSerializer.fromBase64(
            offerCodeSerializedConfig,
            OfferCodeUiConfig::class.java,
            OfferCodeUiConfig.Parser
        ) ?: throw RuntimeException("OfferCodeUiConfig:: is Missing or invalid")
        return State(
            offerCodeUiConfig = deserializedOfferCodeUiConfig,
            screenTitle = calculateScreenTitle(issuerName = deserializedOfferCodeUiConfig.issuerName),
            screenSubtitle = calculateScreenCaption(txCodeLength = deserializedOfferCodeUiConfig.txCodeLength)
        )
    }

    override fun handleEvents(event: Event) {
        when (event) {
            is Event.LanguageTagsChanged -> onLanguageTagsChanged(event.languageTags)

            is Event.Pop -> {
                if (viewState.value.bottomSheetClosingInProgress) return
                pop()
            }

            is Event.DismissError -> {
                setState { copy(error = null) }
            }

            is Event.OnPinEntered -> {
                issueDocuments(
                    context = event.context,
                    offerUri = viewState.value.offerCodeUiConfig.offerUri,
                    issuerName = viewState.value.offerCodeUiConfig.issuerName,
                    onSuccessNavigation = viewState.value.offerCodeUiConfig.onSuccessNavigation,
                    pinCode = event.code
                )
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
                    is DocumentOfferCodeBottomSheetContent.IssuerNotTrusted -> {
                        pop()
                    }

                    is DocumentOfferCodeBottomSheetContent.PartialSuccessWithUntrustedIssuer -> {
                        goToDocumentIssuanceSuccessScreen(
                            documentIds = content.issuedDocumentIds,
                            onSuccessNavigation = viewState.value.offerCodeUiConfig.onSuccessNavigation,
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

        viewModelScope.launch {
            val config = viewState.value.offerCodeUiConfig
            val issuerName = documentOfferInteractor.getLocalizedIssuerName(
                offerUri = config.offerUri,
                languageTags = tags,
            ).ifEmptyOrNull(default = config.issuerName)
            if (displayLanguageTags != tags) return@launch

            setState {
                copy(
                    offerCodeUiConfig = offerCodeUiConfig.copy(issuerName = issuerName),
                    screenTitle = calculateScreenTitle(issuerName = issuerName),
                    screenSubtitle = calculateScreenCaption(txCodeLength = offerCodeUiConfig.txCodeLength),
                )
            }
        }
    }

    private fun issueDocuments(
        context: Context,
        offerUri: String,
        issuerName: String,
        onSuccessNavigation: ConfigNavigation,
        pinCode: SecurePin
    ) {
        viewModelScope.launch {

            setState {
                copy(
                    isLoading = true,
                    error = null
                )
            }

            documentOfferInteractor.issueDocuments(
                offerUri = offerUri,
                issuerName = issuerName,
                navigation = onSuccessNavigation,
                txCode = pinCode
            ).collect { response ->
                when (response) {
                    is IssueDocumentsInteractorPartialState.Failure -> setState {
                        copy(
                            isLoading = false,
                            error = ContentErrorConfig(
                                errorSubTitle = response.errorMessage,
                                onCancel = { setEvent(Event.DismissError) }
                            )
                        )
                    }

                    is IssueDocumentsInteractorPartialState.IssuerNotTrusted -> {
                        setState {
                            copy(
                                isLoading = false,
                                error = null
                            )
                        }
                        showBottomSheet(sheetContent = DocumentOfferCodeBottomSheetContent.IssuerNotTrusted)
                    }

                    is IssueDocumentsInteractorPartialState.PartialSuccessWithUntrustedIssuer -> {
                        setState {
                            copy(
                                isLoading = false,
                                error = null
                            )
                        }
                        showBottomSheet(
                            sheetContent = DocumentOfferCodeBottomSheetContent.PartialSuccessWithUntrustedIssuer(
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
                            onSuccessNavigation = viewState.value.offerCodeUiConfig.onSuccessNavigation,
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

    private fun pop() {
        setState { copy(error = null) }
        setEffect { Effect.Navigation.Pop }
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

    private fun calculateScreenTitle(issuerName: String): String = resourceProvider.getString(
        R.string.issuance_code_title,
        issuerName
    )

    private fun calculateScreenCaption(txCodeLength: Int): String =
        resourceProvider.getString(R.string.issuance_code_caption, txCodeLength)

    private fun showBottomSheet(sheetContent: DocumentOfferCodeBottomSheetContent) {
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