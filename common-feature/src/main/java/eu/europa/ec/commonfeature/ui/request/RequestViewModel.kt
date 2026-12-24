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

package eu.europa.ec.commonfeature.ui.request

import android.net.Uri
import eu.europa.ec.businesslogic.extension.toUri
import eu.europa.ec.commonfeature.ui.request.model.RegistrationWarningUi
import eu.europa.ec.commonfeature.ui.request.model.RelyingPartyHeaderUi
import eu.europa.ec.commonfeature.ui.request.model.RequestDataUi
import eu.europa.ec.commonfeature.ui.request.model.RequestDocumentItemUi
import eu.europa.ec.commonfeature.ui.request.model.answersEveryQuery
import eu.europa.ec.commonfeature.ui.request.model.toggleChoice
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.content.ContentErrorConfig
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.extension.toggleCheckboxState
import eu.europa.ec.uilogic.extension.toggleExpansionState
import eu.europa.ec.uilogic.mvi.MviViewModel
import eu.europa.ec.uilogic.mvi.ViewEvent
import eu.europa.ec.uilogic.mvi.ViewSideEffect
import eu.europa.ec.uilogic.mvi.ViewState
import eu.europa.ec.uilogic.navigation.helper.IntentAction
import eu.europa.ec.uilogic.navigation.helper.IntentType
import kotlinx.coroutines.Job

data class State(
    val isLoading: Boolean = true,
    val relyingPartyHeader: RelyingPartyHeaderUi? = null,
    val registrationWarning: RegistrationWarningUi? = null,
    val error: ContentErrorConfig? = null,
    val isBottomSheetOpen: Boolean = false,
    val bottomSheetClosingInProgress: Boolean = false,
    val sheetContent: RequestBottomSheetContent = RequestBottomSheetContent.Warning,
    val hasWarnedUser: Boolean = false,
    val shareAfterSheetCloses: Boolean = false,
    val presentationScopeId: String = "",

    val requestDataUi: RequestDataUi = RequestDataUi.Initial,
    val languageTags: String? = null,
    val claimsAreSelectable: Boolean = true,

    val intentAction: IntentAction? = null,
) : ViewState {
    val allowShare: Boolean
        get() {
            val claimsSatisfied = if (claimsAreSelectable) {
                requestDataUi.selectedDocuments.anyClaimChecked()
            } else {
                requestDataUi.selectedDocuments.isNotEmpty()
            }

            // a shown warning banner gates Share until its switch is flipped
            val riskAcknowledged = registrationWarning?.riskAccepted != false
            val queriesAnswered = requestDataUi.selectedCombination?.answersEveryQuery == true
            return claimsSatisfied && queriesAnswered && riskAcknowledged
        }
}

sealed class Event : ViewEvent {
    data class Init(val intentAction: IntentAction?) : Event()
    data class LanguageTagsChanged(val languageTags: String) : Event()
    data object DoWork : Event()
    data object DismissError : Event()
    data object OnBack : Event()
    data object StickyButtonPressed : Event()

    data class UserIdentificationClicked(val itemId: String) : Event()
    data class ExpandOrCollapseRequestDocumentItem(val itemId: String) : Event()

    data class TransactionDataExpansionToggled(val sectionId: String, val itemId: String) : Event()
    data class TransactionDocumentClicked(val sectionId: String, val itemId: String) : Event()

    data class CombinationSelected(val index: Int) : Event()
    data class DocumentChoiceToggled(val itemId: String) : Event()

    data object PrivacyPolicyLinkClicked : Event()

    data class RegistrationRiskToggled(val isAccepted: Boolean) : Event()

    sealed class BottomSheet : Event() {
        data class UpdateBottomSheetState(val isOpen: Boolean) : BottomSheet()
        data object FinishedClosing : BottomSheet()
        sealed class VerifierNotTrusted : BottomSheet() {
            data object Close : VerifierNotTrusted()
        }

        sealed class UserImageConfirmation : BottomSheet() {
            data object Share : UserImageConfirmation()
            data object Cancel : UserImageConfirmation()
        }
    }
}

sealed class Effect : ViewSideEffect {
    sealed class Navigation : Effect() {
        data class SwitchScreen(
            val screenRoute: String,
        ) : Navigation()

        data object Pop : Navigation()
        data object Finish : Navigation()
        data class PopTo(
            val screenRoute: String,
        ) : Navigation()

        data class OpenUrlExternally(val url: Uri) : Navigation()
    }

    data object ShowBottomSheet : Effect()
    data object CloseBottomSheet : Effect()
}

sealed class RequestBottomSheetContent {
    data object Warning : RequestBottomSheetContent()
    data object VerifierNotTrusted : RequestBottomSheetContent()

    /** Asks the user to confirm before Share discloses a picture of them, such as the portrait. */
    data object UserImageConfirmation : RequestBottomSheetContent()
}

abstract class RequestViewModel(
    protected val resourceProvider: ResourceProvider,
) : MviViewModel<Event, State, Effect>() {
    protected var viewModelJob: Job? = null

    abstract fun getNextScreen(): String

    /**
     * Loads the request, also when the user retries after an error. It starts from
     * [RequestDataUi.Initial], so that a pending language update cannot end the loading indicator
     * before the new request arrives.
     */
    abstract fun doWork()

    /**
     * Prepares the request before [doWork] loads it. Returns false when it cannot be opened; the
     * screen then keeps the error shown here.
     */
    open fun init(intentAction: IntentAction?): Boolean = true

    /** Called when the user leaves the request without sharing, before the screen closes. */
    open fun declineRequest() {}

    /**
     * Called during [NavigationType.Pop].
     * */
    open fun cleanUp() {}

    protected open fun updateDocumentAndClaimNames(languageTags: String) {}

    open fun updateData(updatedItems: List<RequestDocumentItemUi>) {
        setState {
            copy(requestDataUi = requestDataUi.withSelectedDocuments(updatedItems))
        }
    }

    /**
     * Shows a request that has arrived. The question whether to share the user's picture closes,
     * because it was about the request shown before.
     */
    protected fun showRequest(
        requestData: RequestDataUi,
        header: RelyingPartyHeaderUi,
        warning: RegistrationWarningUi?,
        requestAllowsClaimSelection: Boolean,
    ) {
        setState {
            copy(
                isLoading = false,
                error = null,
                isBottomSheetOpen = isBottomSheetOpen
                        && sheetContent !is RequestBottomSheetContent.UserImageConfirmation,
                shareAfterSheetCloses = false,
                relyingPartyHeader = header,
                registrationWarning = warning,
                requestDataUi = requestData,
                claimsAreSelectable = requestAllowsClaimSelection,
            )
        }
        updateData(updatedItems = viewState.value.requestDataUi.selectedDocuments)
    }

    /**
     * Shows the names resolved for [languageTags], unless a newer language change replaced them or
     * [doWork] is loading the request again, which resets it to [RequestDataUi.Initial]. When a
     * selection or an expansion changed since [originalRequest], the names are resolved again on
     * the latest request, so that the user's choices are kept.
     */
    protected fun applyLocalizedNames(
        languageTags: String,
        originalRequest: RequestDataUi,
        localizedRequest: RequestDataUi,
    ) {
        val state = viewState.value
        if (!state.isLoading || state.languageTags != languageTags) return

        if (state.requestDataUi.selectedCombination == null) return

        if (state.requestDataUi !== originalRequest) {
            updateDocumentAndClaimNames(languageTags)
            return
        }

        setState {
            copy(
                isLoading = false,
                requestDataUi = localizedRequest,
            )
        }
    }

    override fun setInitialState(): State {
        return State(
            error = null,
        )
    }

    override fun handleEvents(event: Event) {
        when (event) {
            is Event.LanguageTagsChanged -> onLanguageTagsChanged(event.languageTags)

            is Event.Init -> {
                if (init(event.intentAction)) doWork()
            }

            is Event.DoWork -> doWork()

            is Event.DismissError -> {
                setState {
                    copy(error = null)
                }
            }

            is Event.OnBack -> {
                if (viewState.value.bottomSheetClosingInProgress) return
                declineRequest()
                handleOnBack()
            }

            is Event.StickyButtonPressed -> {
                if (viewState.value.isLoading || !viewState.value.allowShare) return
                if (viewState.value.requestDataUi.sharesUserImage) {
                    showBottomSheet(sheetContent = RequestBottomSheetContent.UserImageConfirmation)
                } else {
                    share()
                }
            }

            is Event.UserIdentificationClicked -> {
                if (!viewState.value.claimsAreSelectable) return

                if (viewState.value.hasWarnedUser) {
                    updateUserIdentificationItem(id = event.itemId)
                } else {
                    setState {
                        copy(hasWarnedUser = true)
                    }
                    showBottomSheet(sheetContent = RequestBottomSheetContent.Warning)
                }
            }

            is Event.ExpandOrCollapseRequestDocumentItem -> {
                expandOrCollapseRequestDocumentItem(id = event.itemId)
            }

            is Event.TransactionDataExpansionToggled -> {
                setState {
                    copy(
                        requestDataUi = requestDataUi.toggleTransactionDataExpansion(
                            sectionId = event.sectionId,
                            itemId = event.itemId,
                        ),
                    )
                }
            }

            is Event.TransactionDocumentClicked -> {
                viewState.value.requestDataUi.transactionDocumentUrl(
                    sectionId = event.sectionId,
                    itemId = event.itemId,
                )?.let { safeUrl ->
                    setEffect {
                        Effect.Navigation.OpenUrlExternally(url = safeUrl.toUri())
                    }
                }
            }

            is Event.CombinationSelected -> {
                selectCombination(index = event.index)
            }

            is Event.DocumentChoiceToggled -> {
                updateData(
                    updatedItems = viewState.value.requestDataUi.selectedDocuments
                        .toggleChoice(itemId = event.itemId)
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

            is Event.RegistrationRiskToggled -> {
                setState {
                    copy(
                        registrationWarning = registrationWarning?.copy(
                            riskAccepted = event.isAccepted,
                        ),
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
                when (viewState.value.sheetContent) {
                    is RequestBottomSheetContent.Warning -> Unit
                    is RequestBottomSheetContent.VerifierNotTrusted -> {
                        handleOnBack()
                    }

                    is RequestBottomSheetContent.UserImageConfirmation -> {
                        if (viewState.value.shareAfterSheetCloses) {
                            setState { copy(shareAfterSheetCloses = false) }
                            if (!viewState.value.isLoading && viewState.value.allowShare) share()
                        }
                    }
                }
            }

            is Event.BottomSheet.VerifierNotTrusted.Close -> {
                if (!viewState.value.bottomSheetClosingInProgress) {
                    setState { copy(bottomSheetClosingInProgress = true) }
                    hideBottomSheet()
                }
            }

            is Event.BottomSheet.UserImageConfirmation.Share -> {
                if (viewState.value.isLoading) return
                setState { copy(shareAfterSheetCloses = true) }
                hideBottomSheet()
            }

            is Event.BottomSheet.UserImageConfirmation.Cancel -> {
                setState { copy(shareAfterSheetCloses = false) }
                hideBottomSheet()
            }
        }
    }

    private fun onLanguageTagsChanged(languageTags: String) {
        val tags = languageTags.ifEmpty { resourceProvider.getLocale().toLanguageTag() }
        val state = viewState.value
        if (state.languageTags == tags) return

        val shouldUpdateNames =
            state.requestDataUi.selectedCombination != null && state.error == null
        setState {
            copy(
                languageTags = tags,
                isLoading = isLoading || shouldUpdateNames,
            )
        }

        if (shouldUpdateNames) {
            updateDocumentAndClaimNames(tags)
        }
    }

    private fun share() {
        doNavigation(NavigationType.PushRoute(getNextScreen()))
    }

    private fun handleOnBack() {
        setState {
            copy(error = null)
        }
        val intentIsDcApi = viewState.value.intentAction?.type == IntentType.DC_API
        val navigationType = if (intentIsDcApi) {
            NavigationType.Finish
        } else {
            NavigationType.Pop
        }
        doNavigation(
            navigationType
        )
    }

    private fun doNavigation(navigationType: NavigationType) {
        when (navigationType) {
            is NavigationType.PushScreen -> {
                unsubscribe()
                setEffect { Effect.Navigation.SwitchScreen(navigationType.screen.screenRoute) }
            }

            is NavigationType.Pop -> {
                setEffect { Effect.Navigation.Pop }
            }

            is NavigationType.Finish -> {
                setEffect { Effect.Navigation.Finish }
            }

            is NavigationType.Deeplink -> {}

            is NavigationType.PopTo -> {
                setEffect { Effect.Navigation.PopTo(navigationType.screen.screenRoute) }
            }

            is NavigationType.PushRoute -> {
                unsubscribe()
                setEffect { Effect.Navigation.SwitchScreen(navigationType.route) }
            }
        }
    }

    /**
     * Switch the selected combination and hand its documents to [updateData], so the disclosure
     * follows the user's choice. No-op for a single combination, or an unchanged/out-of-range index.
     */
    private fun selectCombination(index: Int) {
        val data = viewState.value.requestDataUi
        if (data !is RequestDataUi.Multiple) return
        if (index !in data.combinations.indices) return
        if (index == data.selectedIndex) return

        setState {
            copy(
                requestDataUi = data
                    .copy(selectedIndex = index)
            )
        }
        updateData(updatedItems = data.combinations[index].documents)
    }

    private fun expandOrCollapseRequestDocumentItem(id: String) {
        val currentItems = viewState.value.requestDataUi.selectedDocuments

        val updatedItems = currentItems.map { requestDocument ->
            val newHeader = if (requestDocument.headerUi.header.itemId == id) {
                val newIsExpanded = !requestDocument.headerUi.isExpanded
                val newCollapsed = requestDocument.headerUi.header.copy(
                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                        iconData = if (newIsExpanded) {
                            AppIcons.KeyboardArrowUp
                        } else {
                            AppIcons.KeyboardArrowDown
                        }
                    )
                )

                requestDocument.headerUi.copy(
                    header = newCollapsed,
                    isExpanded = newIsExpanded
                )
            } else {
                requestDocument.headerUi
            }

            requestDocument.copy(
                headerUi = newHeader.copy(
                    nestedItems = newHeader.nestedItems.toggleExpansionState(id),
                )
            )
        }

        updateData(updatedItems)
    }

    private fun updateUserIdentificationItem(id: String) {
        val currentItems = viewState.value.requestDataUi.selectedDocuments

        val updatedItems: List<RequestDocumentItemUi> = currentItems.map { requestDocument ->
            requestDocument.copy(
                headerUi = requestDocument.headerUi.copy(
                    nestedItems = requestDocument.headerUi.nestedItems.map {
                        it.toggleCheckboxState(id = id)
                    }
                )
            )
        }

        updateData(updatedItems)
    }

    protected fun showBottomSheet(sheetContent: RequestBottomSheetContent) {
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

    private fun unsubscribe() {
        viewModelJob?.cancel()
    }

    override fun onCleared() {
        unsubscribe()
        cleanUp()
    }
}

/** True if any document in the list has at least one checked claim. */
private fun List<RequestDocumentItemUi>.anyClaimChecked(): Boolean {
    return any { document ->
        document.headerUi.nestedItems.anyChecked()
    }
}

/** True if any (recursively nested) leaf in the tree is a checked checkbox. */
private fun List<ExpandableListItemUi>.anyChecked(): Boolean {
    return any { item ->
        when (item) {
            is ExpandableListItemUi.NestedListItem -> item.nestedItems.anyChecked()

            is ExpandableListItemUi.SingleListItem -> {
                val trailingContentData = item.header.trailingContentData
                trailingContentData is ListItemTrailingContentDataUi.Checkbox &&
                        trailingContentData.checkboxData.isChecked
            }
        }
    }
}