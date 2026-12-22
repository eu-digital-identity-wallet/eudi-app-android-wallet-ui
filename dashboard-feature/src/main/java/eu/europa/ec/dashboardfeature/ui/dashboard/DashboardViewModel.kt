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

package eu.europa.ec.dashboardfeature.ui.dashboard

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.viewModelScope
import eu.europa.ec.commonfeature.config.OfferUiConfig
import eu.europa.ec.commonfeature.config.PresentationMode
import eu.europa.ec.commonfeature.config.RequestUriConfig
import eu.europa.ec.commonfeature.config.TrustMarkMode
import eu.europa.ec.commonfeature.config.TrustMarkUiConfig
import eu.europa.ec.commonfeature.model.PinFlow
import eu.europa.ec.corelogic.model.RevokedDocumentDataDomain
import eu.europa.ec.dashboardfeature.interactor.DashboardInteractor
import eu.europa.ec.dashboardfeature.ui.dashboard.model.SideMenuItemUi
import eu.europa.ec.dashboardfeature.ui.dashboard.model.SideMenuTypeUi
import eu.europa.ec.eudi.wallet.document.DocumentId
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ModalOptionUi
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.mvi.MviViewModel
import eu.europa.ec.uilogic.mvi.ViewEvent
import eu.europa.ec.uilogic.mvi.ViewSideEffect
import eu.europa.ec.uilogic.mvi.ViewState
import eu.europa.ec.uilogic.navigation.CommonScreens
import eu.europa.ec.uilogic.navigation.DashboardScreens
import eu.europa.ec.uilogic.navigation.helper.DeepLinkType
import eu.europa.ec.uilogic.navigation.helper.IntentAction
import eu.europa.ec.uilogic.navigation.helper.IntentType
import eu.europa.ec.uilogic.navigation.helper.generateComposableArguments
import eu.europa.ec.uilogic.navigation.helper.generateComposableNavigationLink
import eu.europa.ec.uilogic.navigation.helper.hasDeepLink
import eu.europa.ec.uilogic.navigation.helper.hasIntentAction
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.launch

data class State(

    // side menu
    val isSideMenuVisible: Boolean = false,
    val sideMenuTitle: String,
    val sideMenuOptions: List<SideMenuItemUi>,
    val sideMenuAnimation: SideMenuAnimation = SideMenuAnimation.SLIDE,
    val menuAnimationDuration: Int = 1500,

    val isBottomSheetOpen: Boolean = false,
    val sheetContent: DashboardBottomSheetContent = DashboardBottomSheetContent.DocumentRevocation,
    val revokedDocumentOptions: List<ModalOptionUi<Event.BottomSheet.DocumentRevocation.OptionListItemForRevokedDocumentSelected>>,
) : ViewState

sealed class Event : ViewEvent {
    data class Init(
        val intent: Intent?
    ) : Event()

    data object Pop : Event()

    data class DocumentRevocationNotificationReceived(
        val payload: List<RevokedDocumentDataDomain>
    ) : Event()

    // side menu events
    sealed class SideMenu : Event() {
        data object Open : SideMenu()
        data object Close : SideMenu()
        data class ItemClicked(val itemType: SideMenuTypeUi) : SideMenu()
    }

    sealed class BottomSheet : Event() {
        data class UpdateBottomSheetState(val isOpen: Boolean) : BottomSheet()

        sealed class DocumentRevocation : BottomSheet() {
            data class LanguageTagsChanged(val languageTags: String) : DocumentRevocation()

            data class OptionListItemForRevokedDocumentSelected(
                val documentId: String
            ) : DocumentRevocation()
        }
    }
}

sealed class Effect : ViewSideEffect {
    sealed class Navigation : Effect() {
        data object Pop : Navigation()
        data class SwitchScreen(
            val screenRoute: String,
            val popUpToScreenRoute: String = DashboardScreens.Dashboard.screenRoute,
            val inclusive: Boolean = false,
        ) : Navigation()

        data class OpenDeepLinkAction(val deepLinkUri: Uri, val arguments: String?) :
            Navigation()

        data class OpenIntentAction(
            val intentAction: IntentAction,
            val arguments: String?
        ) : Navigation()

        data object OnAppSettings : Navigation()
        data object OnSystemSettings : Navigation()
        data class OpenUrlExternally(val url: Uri) : Navigation()
    }

    data class ShareLogFile(val intent: Intent, val chooserTitle: String) : Effect()

    data object ShowBottomSheet : Effect()
    data object CloseBottomSheet : Effect()
}

sealed class DashboardBottomSheetContent {
    data object DocumentRevocation : DashboardBottomSheetContent()
}

enum class SideMenuAnimation {
    SLIDE, FADE
}

class DashboardViewModel(
    private val dashboardInteractor: DashboardInteractor,
    private val uiSerializer: UiSerializer,
    private val resourceProvider: ResourceProvider,
) : MviViewModel<Event, State, Effect>() {

    private var revokedDocumentsLanguageTag: String? = null

    override fun setInitialState(): State {
        return State(
            sideMenuTitle = resourceProvider.getString(R.string.dashboard_side_menu_title),
            sideMenuOptions = dashboardInteractor.getSideMenuOptions(),
            revokedDocumentOptions = emptyList(),
        )
    }

    override fun handleEvents(event: Event) {
        when (event) {
            is Event.Init -> {
                dashboardInteractor.scheduleBackgroundWork()
                handleDeepLink(event.intent)
            }

            is Event.Pop -> setEffect { Effect.Navigation.Pop }

            is Event.SideMenu.ItemClicked -> {
                handleSideMenuItemClicked(event.itemType)
            }

            is Event.SideMenu.Close -> {
                setState {
                    copy(
                        isSideMenuVisible = false,
                        sideMenuAnimation = SideMenuAnimation.SLIDE
                    )
                }
            }

            is Event.SideMenu.Open -> {
                setState {
                    copy(
                        isSideMenuVisible = true,
                        sideMenuAnimation = SideMenuAnimation.SLIDE
                    )
                }
            }

            is Event.DocumentRevocationNotificationReceived -> {
                showBottomSheet(event.payload)
            }

            is Event.BottomSheet.UpdateBottomSheetState -> {
                setState {
                    copy(isBottomSheetOpen = event.isOpen)
                }
            }

            is Event.BottomSheet.DocumentRevocation.LanguageTagsChanged -> {
                onLanguageTagsChanged(event.languageTags)
            }

            is Event.BottomSheet.DocumentRevocation.OptionListItemForRevokedDocumentSelected -> {
                hideBottomSheet()
                goToDocumentDetails(docId = event.documentId)
            }

        }
    }

    private fun goToDocumentDetails(docId: DocumentId) {
        setEffect {
            Effect.Navigation.SwitchScreen(
                screenRoute = generateComposableNavigationLink(
                    screen = DashboardScreens.DocumentDetails,
                    arguments = generateComposableArguments(
                        mapOf(
                            "documentId" to docId
                        )
                    )
                )
            )
        }
    }

    private fun showBottomSheet(revokedDocuments: List<RevokedDocumentDataDomain>) {
        revokedDocumentsLanguageTag = resourceProvider.getLocale().toLanguageTag()
        setState {
            copy(
                sheetContent = DashboardBottomSheetContent.DocumentRevocation,
                revokedDocumentOptions = getDocumentRevocationBottomSheetOptions(revokedDocuments),
            )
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

    private fun hideSideMenu() {
        setState {
            copy(
                isSideMenuVisible = false,
                sideMenuAnimation = SideMenuAnimation.FADE
            )
        }
    }

    private fun onLanguageTagsChanged(languageTags: String) {
        val tag = languageTags.substringBefore(',')
            .ifEmpty { resourceProvider.getLocale().toLanguageTag() }
        val state = viewState.value
        if (!state.isBottomSheetOpen || revokedDocumentsLanguageTag == tag) return
        revokedDocumentsLanguageTag = tag

        val options = state.revokedDocumentOptions
        viewModelScope.launch {
            val names = dashboardInteractor.getLocalizedRevokedDocumentNames(
                documentIds = options.map { option -> option.event.documentId },
                languageTag = tag,
            )
            val current = viewState.value
            if (!current.isBottomSheetOpen || current.revokedDocumentOptions !== options ||
                revokedDocumentsLanguageTag != tag
            ) return@launch

            setState {
                copy(
                    revokedDocumentOptions = options.map { option ->
                        names[option.event.documentId]?.let { name ->
                            option.copy(title = name)
                        } ?: option
                    }
                )
            }
        }
    }

    private fun getDocumentRevocationBottomSheetOptions(
        revokedDocumentData: List<RevokedDocumentDataDomain>,
    ): List<ModalOptionUi<Event.BottomSheet.DocumentRevocation.OptionListItemForRevokedDocumentSelected>> {
        return revokedDocumentData.map { document ->
            ModalOptionUi(
                title = document.name,
                trailingIcon = AppIcons.KeyboardArrowRight,
                event = Event.BottomSheet.DocumentRevocation.OptionListItemForRevokedDocumentSelected(
                    documentId = document.id
                )
            )
        }
    }

    private fun handleSideMenuItemClicked(itemType: SideMenuTypeUi) {
        when (itemType) {
            SideMenuTypeUi.CHANGE_PIN -> {
                val nextScreenRoute = generateComposableNavigationLink(
                    screen = CommonScreens.QuickPin,
                    arguments = generateComposableArguments(
                        mapOf("pinFlow" to PinFlow.UPDATE)
                    )
                )

                hideSideMenu()
                setEffect { Effect.Navigation.SwitchScreen(screenRoute = nextScreenRoute) }
            }

            SideMenuTypeUi.SETTINGS -> {
                hideSideMenu()
                setEffect { Effect.Navigation.SwitchScreen(screenRoute = DashboardScreens.Settings.screenRoute) }
            }

            SideMenuTypeUi.ABOUT -> {
                val nextScreenRoute = generateComposableNavigationLink(
                    screen = CommonScreens.TrustMark,
                    arguments = generateComposableArguments(
                        mapOf(
                            TrustMarkUiConfig.serializedKeyName to uiSerializer.toBase64(
                                model = TrustMarkUiConfig(
                                    mode = TrustMarkMode.About
                                ),
                                parser = TrustMarkUiConfig.Parser,
                            ).orEmpty()
                        )
                    )
                )

                hideSideMenu()
                setEffect { Effect.Navigation.SwitchScreen(screenRoute = nextScreenRoute) }
            }
        }
    }

    private fun handleDeepLink(intent: Intent?) {
        intent?.data?.let { uri ->
            hasDeepLink(uri)?.let {
                val arguments: String? = when (it.type) {
                    DeepLinkType.OPENID4VP -> {
                        generateComposableArguments(
                            mapOf(
                                RequestUriConfig.serializedKeyName to uiSerializer.toBase64(
                                    RequestUriConfig(
                                        PresentationMode.OpenId4Vp(
                                            uri.toString(),
                                            DashboardScreens.Dashboard.screenRoute
                                        )
                                    ),
                                    RequestUriConfig.Parser
                                )
                            )
                        )
                    }

                    DeepLinkType.CREDENTIAL_OFFER -> {
                        generateComposableArguments(
                            mapOf(
                                OfferUiConfig.serializedKeyName to uiSerializer.toBase64(
                                    OfferUiConfig(
                                        offerUri = it.link.toString(),
                                        onSuccessNavigation = ConfigNavigation(
                                            navigationType = NavigationType.PopTo(
                                                screen = DashboardScreens.Dashboard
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
                    }

                    else -> null
                }
                setEffect {
                    Effect.Navigation.OpenDeepLinkAction(
                        deepLinkUri = uri,
                        arguments = arguments
                    )
                }
            }
        } ?: hasIntentAction(intent)?.let { action ->
            when (action.type) {
                IntentType.DC_API -> {
                    val arguments: String = generateComposableArguments(
                        mapOf(
                            RequestUriConfig.serializedKeyName to uiSerializer.toBase64(
                                RequestUriConfig(
                                    PresentationMode.DcApi(
                                        initiatorRoute = DashboardScreens.Dashboard.screenRoute
                                    )
                                ),
                                RequestUriConfig.Parser
                            )
                        )
                    )

                    setEffect {
                        Effect.Navigation.OpenIntentAction(
                            intentAction = action,
                            arguments = arguments
                        )
                    }
                }
            }
        }
    }
}