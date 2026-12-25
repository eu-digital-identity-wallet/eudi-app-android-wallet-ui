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

import eu.europa.ec.commonfeature.extension.toRequestClaimItems
import eu.europa.ec.commonfeature.extension.userImageItemIds
import eu.europa.ec.commonfeature.ui.request.model.DocumentFormatDomain
import eu.europa.ec.commonfeature.ui.request.model.DocumentPayloadDomain
import eu.europa.ec.commonfeature.ui.request.model.RegistrationWarningUi
import eu.europa.ec.commonfeature.ui.request.model.RegistrationWarningVariantUi
import eu.europa.ec.commonfeature.ui.request.model.RequestCombinationUi
import eu.europa.ec.commonfeature.ui.request.model.RequestDataUi
import eu.europa.ec.commonfeature.ui.request.model.RequestDocumentItemUi
import eu.europa.ec.corelogic.model.ClaimDomain
import eu.europa.ec.corelogic.model.ClaimItemId
import eu.europa.ec.corelogic.model.ClaimPathDomain
import eu.europa.ec.corelogic.model.ClaimType
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.testfeature.util.mockedDefaultLocale
import eu.europa.ec.testfeature.util.mockedMdocPidNameSpace
import eu.europa.ec.testfeature.util.mockedPidDocName
import eu.europa.ec.testfeature.util.mockedPidId
import eu.europa.ec.testfeature.util.mockedUserImageClaimKeys
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import eu.europa.ec.uilogic.extension.toggleCheckboxState
import eu.europa.ec.uilogic.navigation.helper.IntentAction
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock

class TestRequestViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    /** The shared request logic, with the flow-specific parts reduced to a fixed next screen. */
    private class FakeRequestViewModel(
        private val canBeOpened: Boolean = true,
    ) : RequestViewModel(resourceProvider = mock()) {

        var isWorkStarted = false
            private set

        var documentsToShare: List<RequestDocumentItemUi> = emptyList()
            private set

        override fun getNextScreen(): String = NEXT_SCREEN

        override fun init(intentAction: IntentAction?): Boolean = canBeOpened

        override fun doWork() {
            isWorkStarted = true
        }

        override fun updateData(updatedItems: List<RequestDocumentItemUi>) {
            super.updateData(updatedItems)
            documentsToShare = updatedItems
        }

        fun show(
            document: RequestDocumentItemUi,
            claimsAreSelectable: Boolean = true,
            registrationWarning: RegistrationWarningUi? = null,
        ) {
            setState {
                copy(
                    isLoading = false,
                    requestDataUi = RequestDataUi.Single(combination = document.toCombination()),
                    claimsAreSelectable = claimsAreSelectable,
                    registrationWarning = registrationWarning,
                )
            }
        }

        /** Shows [document] as a request that arrived from the reader. */
        fun receive(document: RequestDocumentItemUi) {
            showRequest(
                requestData = RequestDataUi.Single(combination = document.toCombination()),
                header = mock(),
                warning = null,
                requestAllowsClaimSelection = true,
            )
        }

        fun showOptions(vararg documents: RequestDocumentItemUi) {
            showOptions(documents.map { listOf(it) }, claimsAreSelectable = true)
        }

        fun showOptions(
            options: List<List<RequestDocumentItemUi>>,
            claimsAreSelectable: Boolean,
        ) {
            setState {
                copy(
                    isLoading = false,
                    requestDataUi = RequestDataUi.Multiple(
                        combinations = options.map { it.toCombination() },
                        selectedIndex = 0,
                    ),
                    claimsAreSelectable = claimsAreSelectable,
                )
            }
        }

        private fun RequestDocumentItemUi.toCombination() = listOf(this).toCombination()

        private fun List<RequestDocumentItemUi>.toCombination() = RequestCombinationUi(
            documents = this,
            matches = emptyList(),
            transactionData = null,
        )
    }

    private lateinit var viewModel: FakeRequestViewModel

    @Before
    fun before() {
        viewModel = FakeRequestViewModel()
    }

    @Test
    fun `Given a document without the portrait, When Share is pressed, Then the PIN screen opens straight away`() =
        coroutineRule.runTest {
            // Given
            viewModel.show(document(keys = listOf("family_name")))

            viewModel.effect.runFlowTest {
                // When
                viewModel.handleEvents(Event.StickyButtonPressed)

                // Then
                assertEquals(Effect.Navigation.SwitchScreen(NEXT_SCREEN), awaitItem())
            }
        }

    @Test
    fun `Given a document with the portrait, When Share is pressed, Then a confirmation is asked first`() =
        coroutineRule.runTest {
            // Given
            viewModel.show(document(keys = listOf("family_name", "portrait")))

            viewModel.effect.runFlowTest {
                // When
                viewModel.handleEvents(Event.StickyButtonPressed)

                // Then
                assertEquals(Effect.ShowBottomSheet, awaitItem())
                assertEquals(
                    RequestBottomSheetContent.UserImageConfirmation,
                    viewModel.viewState.value.sheetContent
                )
                expectNoEvents()
            }
        }

    @Test
    fun `Given the portrait confirmation, When Share is confirmed, Then sharing goes ahead once the sheet has closed`() =
        coroutineRule.runTest {
            // Given
            viewModel.show(document(keys = listOf("portrait")))

            viewModel.effect.runFlowTest {
                // When
                viewModel.handleEvents(Event.StickyButtonPressed)

                // Then
                assertEquals(Effect.ShowBottomSheet, awaitItem())

                // When
                viewModel.handleEvents(Event.BottomSheet.UserImageConfirmation.Share)

                // Then
                assertEquals(Effect.CloseBottomSheet, awaitItem())
                expectNoEvents()

                // When
                viewModel.handleEvents(Event.BottomSheet.FinishedClosing)

                // Then
                assertEquals(Effect.Navigation.SwitchScreen(NEXT_SCREEN), awaitItem())
                assertFalse(viewModel.viewState.value.shareAfterSheetCloses)
            }
        }

    @Test
    fun `Given the portrait confirmation, When it is cancelled, Then nothing is shared`() =
        coroutineRule.runTest {
            // Given
            viewModel.show(document(keys = listOf("portrait")))

            viewModel.effect.runFlowTest {
                // When
                viewModel.handleEvents(Event.StickyButtonPressed)

                // Then
                assertEquals(Effect.ShowBottomSheet, awaitItem())

                // When
                viewModel.handleEvents(Event.BottomSheet.UserImageConfirmation.Cancel)

                // Then
                assertEquals(Effect.CloseBottomSheet, awaitItem())

                // When
                viewModel.handleEvents(Event.BottomSheet.FinishedClosing)
                coroutineRule.testScope.runCurrent()

                // Then
                expectNoEvents()
            }
        }

    @Test
    fun `Given the portrait confirmation is open, When another request arrives, Then the confirmation closes`() {
        // Given
        viewModel.show(document(keys = listOf("portrait")))
        viewModel.handleEvents(Event.StickyButtonPressed)
        viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = true))

        // When
        viewModel.receive(document(keys = listOf("family_name", "portrait")))

        // Then
        assertFalse(viewModel.viewState.value.isBottomSheetOpen)
    }

    @Test
    fun `Given the portrait confirmation is closing, When another request arrives, Then nothing is shared`() =
        coroutineRule.runTest {
            // Given
            viewModel.show(document(keys = listOf("portrait")))

            viewModel.effect.runFlowTest {
                viewModel.handleEvents(Event.StickyButtonPressed)
                assertEquals(Effect.ShowBottomSheet, awaitItem())
                viewModel.handleEvents(Event.BottomSheet.UserImageConfirmation.Share)
                assertEquals(Effect.CloseBottomSheet, awaitItem())

                // When
                viewModel.receive(document(keys = listOf("family_name", "portrait")))
                viewModel.handleEvents(Event.BottomSheet.FinishedClosing)
                coroutineRule.testScope.runCurrent()

                // Then
                expectNoEvents()
            }
        }

    @Test
    fun `Given another sheet is open, When another request arrives, Then the sheet stays`() {
        // Given
        viewModel.show(document(keys = listOf("family_name")))
        viewModel.handleEvents(Event.UserIdentificationClicked(itemId = "family_name"))
        viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = true))

        // When
        viewModel.receive(document(keys = listOf("family_name")))

        // Then
        assertEquals(RequestBottomSheetContent.Warning, viewModel.viewState.value.sheetContent)
        assertTrue(viewModel.viewState.value.isBottomSheetOpen)
    }

    @Test
    fun `Given an unticked portrait, When Share is pressed, Then no confirmation is needed`() =
        coroutineRule.runTest {
            // Given
            viewModel.show(
                document(
                    keys = listOf(
                        "family_name",
                        "portrait"
                    )
                ).withUnchecked("portrait")
            )

            viewModel.effect.runFlowTest {
                // When
                viewModel.handleEvents(Event.StickyButtonPressed)

                // Then
                assertEquals(Effect.Navigation.SwitchScreen(NEXT_SCREEN), awaitItem())
            }
        }

    @Test
    fun `Given a request that can be opened or not, When the screen opens, Then only the first is loaded`() {
        // Given
        val openable = FakeRequestViewModel(canBeOpened = true)
        val refused = FakeRequestViewModel(canBeOpened = false)

        // When
        openable.handleEvents(Event.Init(intentAction = null))
        refused.handleEvents(Event.Init(intentAction = null))

        // Then
        assertTrue(openable.isWorkStarted)
        assertFalse(refused.isWorkStarted)
    }

    @Test
    fun `Given claims the user can choose, When none is ticked, Then Share is off`() {
        // Given
        val document = document(keys = listOf("family_name"))

        // When
        viewModel.show(document)
        val withOneTicked = viewModel.viewState.value.allowShare
        viewModel.show(document.withUnchecked("family_name"))
        val withNoneTicked = viewModel.viewState.value.allowShare

        // Then
        assertTrue(withOneTicked)
        assertFalse(withNoneTicked)
    }

    @Test
    fun `Given claims shared as a whole, When the document is shown, Then Share is on without a tick`() {
        // When
        viewModel.show(
            document = document(keys = listOf("family_name"), selectable = false),
            claimsAreSelectable = false,
        )

        // Then
        assertTrue(viewModel.viewState.value.allowShare)
    }

    @Test
    fun `Given a document shared without claims, When it is shown, Then Share is on`() {
        // When
        viewModel.show(
            document = document(keys = emptyList(), selectable = false),
            claimsAreSelectable = false,
        )

        // Then
        assertTrue(viewModel.viewState.value.allowShare)
    }

    @Test
    fun `Given a warning about the requester, When the user accepts it or takes that back, Then Share follows`() {
        // Given
        viewModel.show(
            document = document(keys = listOf("family_name")),
            registrationWarning = RegistrationWarningUi(
                variant = RegistrationWarningVariantUi.NOT_VERIFIED,
                riskAccepted = false,
            ),
        )
        val beforeAccepting = viewModel.viewState.value.allowShare

        // When
        viewModel.handleEvents(Event.RegistrationRiskToggled(isAccepted = true))
        val afterAccepting = viewModel.viewState.value.allowShare
        viewModel.handleEvents(Event.RegistrationRiskToggled(isAccepted = false))
        val afterTakingBack = viewModel.viewState.value.allowShare

        // Then
        assertFalse(beforeAccepting)
        assertTrue(afterAccepting)
        assertFalse(afterTakingBack)
    }

    @Test
    fun `Given Share is off, When it is pressed, Then nothing happens`() =
        coroutineRule.runTest {
            // Given
            viewModel.show(document(keys = listOf("family_name")).withUnchecked("family_name"))

            viewModel.effect.runFlowTest {
                // When
                viewModel.handleEvents(Event.StickyButtonPressed)
                coroutineRule.testScope.runCurrent()

                // Then
                expectNoEvents()
            }
        }

    @Test
    fun `Given two options, When the second is chosen, Then its documents are the ones to share`() {
        // Given
        val first = document(keys = listOf("family_name"), docId = "first")
        val second = document(keys = listOf("family_name"), docId = "second")
        viewModel.showOptions(first, second)

        // When
        viewModel.handleEvents(Event.CombinationSelected(index = 1))

        // Then
        assertEquals(listOf(second), viewModel.viewState.value.requestDataUi.selectedDocuments)
        assertEquals(listOf(second), viewModel.documentsToShare)
    }

    @Test
    fun `Given two options, When one that does not exist is chosen, Then the choice stays`() {
        // Given
        val first = document(keys = listOf("family_name"), docId = "first")
        val second = document(keys = listOf("family_name"), docId = "second")
        viewModel.showOptions(first, second)

        // When
        viewModel.handleEvents(Event.CombinationSelected(index = 2))

        // Then
        assertEquals(listOf(first), viewModel.viewState.value.requestDataUi.selectedDocuments)
    }

    @Test
    fun `Given a ticked claim, When it is pressed twice, Then the user is warned first and it is unticked next`() {
        // Given
        val document = document(keys = listOf("family_name"))
        val claimId = document.headerUi.nestedItems.single().header.itemId
        viewModel.show(document)

        // When
        viewModel.handleEvents(Event.UserIdentificationClicked(itemId = claimId))
        val afterWarning = viewModel.viewState.value
        viewModel.handleEvents(Event.UserIdentificationClicked(itemId = claimId))

        // Then
        assertEquals(RequestBottomSheetContent.Warning, afterWarning.sheetContent)
        assertTrue(afterWarning.allowShare)
        assertFalse(viewModel.viewState.value.allowShare)
        assertEquals(
            listOf(document.withUnchecked("family_name")),
            viewModel.documentsToShare
        )
    }

    /**
     * Two documents of one query that accepts several. Share is off while none is ticked, on with
     * one or both ticked, and off again when the last tick is taken back.
     */
    @Test
    fun `Given documents to choose from, When they are ticked and unticked, Then Share needs at least one`() {
        // Given
        viewModel.showOptions(options = listOf(mockedChoices), claimsAreSelectable = false)
        val allowsShare = mutableListOf(viewModel.viewState.value.allowShare)

        // When
        listOf("first", "second", "first", "second").forEach { docId ->
            viewModel.handleEvents(Event.DocumentChoiceToggled(itemId = docId))
            allowsShare.add(viewModel.viewState.value.allowShare)
        }

        // Then
        assertEquals(listOf(false, true, true, true, false), allowsShare)
    }

    /** A document that is always shared answers its own query, not the one to choose for. */
    @Test
    fun `Given a document that is always shared, When none is ticked for the other query, Then Share is off`() {
        // Given
        val required = document(
            keys = listOf("family_name"),
            selectable = false,
            docId = "required",
            queryId = "query_1",
        )
        val options = listOf(mockedChoices + required)
        viewModel.showOptions(options = options, claimsAreSelectable = false)
        val allowsShareWithoutTick = viewModel.viewState.value.allowShare

        // When
        viewModel.handleEvents(Event.DocumentChoiceToggled(itemId = "second"))

        // Then
        assertFalse(allowsShareWithoutTick)
        assertTrue(viewModel.viewState.value.allowShare)
    }

    /** A document that is always shared stays so when its choice is asked to change. */
    @Test
    fun `Given a document that is always shared, When its choice is toggled, Then it stays shared`() {
        // Given
        val document = document(keys = listOf("family_name"), selectable = false)
        viewModel.show(document, claimsAreSelectable = false)

        // When
        viewModel.handleEvents(Event.DocumentChoiceToggled(itemId = mockedPidId))

        // Then
        assertEquals(listOf(document), viewModel.documentsToShare)
        assertTrue(viewModel.viewState.value.allowShare)
    }

    /** The ticks of an option are kept while another option is selected. */
    @Test
    fun `Given a ticked document, When the user selects another option and returns, Then it is still ticked`() {
        // Given
        val other = document(keys = listOf("family_name"), selectable = false, docId = "other")
        val options = listOf(mockedChoices, listOf(other))
        viewModel.showOptions(options = options, claimsAreSelectable = false)

        // When
        viewModel.handleEvents(Event.DocumentChoiceToggled(itemId = "second"))
        viewModel.handleEvents(Event.CombinationSelected(index = 1))
        viewModel.handleEvents(Event.CombinationSelected(index = 0))

        // Then
        assertEquals(listOf(false, true), viewModel.documentsToShare.map { it.isChosen })
    }

    /**
     * Two documents to choose from, only the first with the portrait. Sharing the second asks for
     * no confirmation, because the portrait is not sent.
     */
    @Test
    fun `Given a portrait in a document that is not ticked, When Share is pressed, Then no confirmation is needed`() =
        coroutineRule.runTest {
            // Given
            val options = listOf(
                document(keys = listOf("portrait"), docId = "first", isChosen = false),
                document(keys = listOf("family_name"), docId = "second", isChosen = true),
            )
            viewModel.showOptions(options = listOf(options), claimsAreSelectable = true)

            viewModel.effect.runFlowTest {
                // When
                viewModel.handleEvents(Event.StickyButtonPressed)

                // Then
                assertEquals(Effect.Navigation.SwitchScreen(NEXT_SCREEN), awaitItem())
            }
        }

    private val mockedChoices = listOf("first", "second").map { docId ->
        document(
            keys = listOf("family_name"),
            selectable = false,
            docId = docId,
            queryId = "query_0",
            isChosen = false,
        )
    }

    private fun document(
        keys: List<String>,
        selectable: Boolean = true,
        docId: String = mockedPidId,
        queryId: String? = null,
        isChosen: Boolean? = null,
    ): RequestDocumentItemUi {
        val payload = DocumentPayloadDomain(
            docName = LocalizedLabel(mockedPidDocName),
            docId = docId,
            docFormatDomain = DocumentFormatDomain.MsoMdoc,
            docClaimsDomain = keys.map { key ->
                ClaimDomain.Primitive(
                    key = key,
                    title = LocalizedLabel(key),
                    path = ClaimPathDomain.ofPlainKeys(
                        names = listOf(key),
                        type = ClaimType.MsoMdoc(namespace = mockedMdocPidNameSpace),
                    ),
                    value = "value",
                    isRequired = false,
                )
            },
            queryId = queryId,
        )
        return RequestDocumentItemUi(
            domainPayload = payload,
            userImageItemIds = payload.userImageItemIds(mockedUserImageClaimKeys),
            isChosen = isChosen,
            headerUi = ExpandableListItemUi.NestedListItem(
                header = ListItemDataUi(
                    itemId = docId,
                    mainContentData = ListItemMainContentDataUi.Text(mockedPidDocName),
                ),
                nestedItems = payload.toRequestClaimItems(
                    userImageClaimKeys = mockedUserImageClaimKeys,
                    claimsAreSelectable = selectable,
                    locale = mockedDefaultLocale,
                    currentItems = emptyList(),
                ),
                isExpanded = false,
            ),
        )
    }

    private fun RequestDocumentItemUi.withUnchecked(key: String): RequestDocumentItemUi {
        val itemId = ClaimItemId.Claim(
            docId = domainPayload.docId,
            queryId = domainPayload.queryId,
            path = ClaimPathDomain.ofPlainKeys(
                names = listOf(key),
                type = ClaimType.MsoMdoc(namespace = mockedMdocPidNameSpace),
            ),
        ).encode()
        return copy(
            headerUi = headerUi.copy(
                nestedItems = headerUi.nestedItems.map { item -> item.toggleCheckboxState(id = itemId) },
            ),
        )
    }

    private companion object {
        const val NEXT_SCREEN = "BIOMETRIC"
    }
}