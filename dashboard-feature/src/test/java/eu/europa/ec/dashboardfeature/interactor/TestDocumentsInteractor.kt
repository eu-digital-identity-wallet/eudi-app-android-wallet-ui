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

package eu.europa.ec.dashboardfeature.interactor

import eu.europa.ec.businesslogic.config.ConfigLogic
import eu.europa.ec.businesslogic.controller.storage.PrefKeys
import eu.europa.ec.businesslogic.validator.FilterValidator
import eu.europa.ec.businesslogic.validator.FilterValidatorImpl
import eu.europa.ec.businesslogic.validator.FilterValidatorPartialState
import eu.europa.ec.businesslogic.validator.model.FilterAction
import eu.europa.ec.businesslogic.validator.model.FilterElement.FilterItem
import eu.europa.ec.businesslogic.validator.model.FilterGroup
import eu.europa.ec.businesslogic.validator.model.FilterMultipleAction
import eu.europa.ec.businesslogic.validator.model.FilterSort
import eu.europa.ec.businesslogic.validator.model.FilterableAttributes
import eu.europa.ec.businesslogic.validator.model.FilterableItem
import eu.europa.ec.businesslogic.validator.model.FilterableItemPayload
import eu.europa.ec.businesslogic.validator.model.FilterableList
import eu.europa.ec.businesslogic.validator.model.Filters
import eu.europa.ec.businesslogic.validator.model.SortOrder
import eu.europa.ec.corelogic.controller.DeleteDocumentPartialState
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.model.DocumentCategories
import eu.europa.ec.corelogic.model.DocumentCategory
import eu.europa.ec.corelogic.model.DocumentIdentifier
import eu.europa.ec.corelogic.model.RevokedDocumentDomain
import eu.europa.ec.corelogic.worker.DeferredIssuanceScheduler
import eu.europa.ec.dashboardfeature.ui.documents.detail.model.DocumentIssuanceStateUi
import eu.europa.ec.dashboardfeature.ui.documents.list.model.DocumentFilterIds
import eu.europa.ec.dashboardfeature.ui.documents.list.model.DocumentUi
import eu.europa.ec.dashboardfeature.ui.documents.list.model.DocumentsFilterableAttributes
import eu.europa.ec.eudi.wallet.document.DeferredDocument
import eu.europa.ec.eudi.wallet.document.Document
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.eudi.wallet.document.UnsignedDocument
import eu.europa.ec.eudi.wallet.document.metadata.IssuerMetadata
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.copy
import eu.europa.ec.testfeature.util.getMockedFullDocuments
import eu.europa.ec.testfeature.util.getMockedFullPid
import eu.europa.ec.testfeature.util.getMockedPidWithLocalizedMetadata
import eu.europa.ec.testfeature.util.mockedDefaultLocale
import eu.europa.ec.testfeature.util.mockedDocumentAvailableCredentials
import eu.europa.ec.testfeature.util.mockedExceptionWithMessage
import eu.europa.ec.testfeature.util.mockedExceptionWithNoMessage
import eu.europa.ec.testfeature.util.mockedGenericErrorMessage
import eu.europa.ec.testfeature.util.mockedIssuerIdentifier
import eu.europa.ec.testfeature.util.mockedMdocPidFormat
import eu.europa.ec.testfeature.util.mockedPlainFailureMessage
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.extension.toFlow
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.test.assertTrue

class TestDocumentsInteractor {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var walletCoreDocumentsController: WalletCoreDocumentsController

    @Mock
    private lateinit var filterValidator: FilterValidator

    @Mock
    private lateinit var configLogic: ConfigLogic

    @Mock
    private lateinit var prefKeys: PrefKeys

    @Mock
    private lateinit var deferredIssuanceScheduler: DeferredIssuanceScheduler

    private lateinit var interactor: DocumentsInteractor

    private lateinit var closeable: AutoCloseable

    private lateinit var mockDocumentId: String
    private lateinit var mockDocumentName: String

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        runBlocking {
            whenever(deferredIssuanceScheduler.getFailedDocumentIds()).thenReturn(
                emptySet()
            )
        }

        interactor = createInteractor(filterValidator)

        whenever(resourceProvider.genericErrorMessage()).thenReturn(mockedGenericErrorMessage)
        whenever(configLogic.forcePidActivation).thenReturn(true)

        mockDocumentId = "mockDocumentId"
        mockDocumentName = "mockDocumentName"
    }

    @After
    fun after() {
        closeable.close()
    }

    private fun documentsAttributes(
        name: String = "PID",
        issuedDate: Instant? = null,
        expiryDate: Instant? = null,
        category: DocumentCategory = DocumentCategory.Government,
        isRevoked: Boolean = false,
    ): DocumentsFilterableAttributes =
        DocumentsFilterableAttributes(
            searchTags = emptyList(),
            name = name,
            expiryDate = expiryDate,
            issuedDate = issuedDate,
            issuerId = mockedIssuerIdentifier,
            issuerName = "Issuer",
            category = category,
            isRevoked = isRevoked,
        )

    //region deleteDocument
    // Case 1:
    // walletCoreDocumentsController.getAllDocuments() returns a list of Documents
    // with a size of two.

    // Case 1 Expected Result:
    // DocumentInteractorDeleteDocumentPartialState.SingleDocumentDeleted state.
    @Test
    fun `Given Case 1, When deleteDocument is called, Then Case 1 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val mockedFullDocuments = getMockedFullDocuments()
            whenever(walletCoreDocumentsController.getAllDocuments())
                .thenReturn(mockedFullDocuments)
            assert(walletCoreDocumentsController.getAllDocuments().size == 2)
            mockDeleteDocumentCall(response = DeleteDocumentPartialState.Success)

            // When
            interactor.deleteDocument(mockDocumentId).runFlowTest {
                // Then
                val expectedFlow =
                    DocumentInteractorDeleteDocumentPartialState.SingleDocumentDeleted

                assertEquals(expectedFlow, awaitItem())
            }
        }
    }

    // Case 2:
    // walletCoreDocumentsController.getAllDocuments() returns an empty list.

    // Case 2 Expected Result:
    // DocumentInteractorDeleteDocumentPartialState.AllDocumentsDeleted state
    @Test
    fun `Given Case 2, When deleteDocument is called, Then Case 2 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val mockDocumentsList = mock<List<Document>>()
            whenever(walletCoreDocumentsController.getAllDocuments()).thenReturn(mockDocumentsList)
            whenever(mockDocumentsList.isEmpty()).thenReturn(true)
            assert(walletCoreDocumentsController.getAllDocuments().isEmpty())

            mockDeleteDocumentCall(response = DeleteDocumentPartialState.Success)

            // When
            interactor.deleteDocument(mockDocumentId).runFlowTest {
                val expectedFlow = DocumentInteractorDeleteDocumentPartialState.AllDocumentsDeleted

                // Then
                assertEquals(expectedFlow, awaitItem())
            }
            verify(walletCoreDocumentsController).deleteDocument(mockDocumentId)
            verify(walletCoreDocumentsController, never()).deleteAllDocuments()
        }
    }

    // Case 3:
    // walletCoreDocumentsController.getAllDocuments() returns Failure

    // Case 3 Expected Result:
    // DocumentInteractorDeleteDocumentPartialState.Failure state.
    @Test
    fun `Given Case 3, When deleteDocument is called, Then Case 3 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockDeleteDocumentCall(
                response = DeleteDocumentPartialState.Failure(
                    errorMessage = mockedPlainFailureMessage
                )
            )

            // When
            interactor.deleteDocument(mockDocumentId).runFlowTest {
                // Then
                assertEquals(
                    DocumentInteractorDeleteDocumentPartialState.Failure(
                        errorMessage = mockedPlainFailureMessage
                    ),
                    awaitItem()
                )
            }
        }

    // Case 4:
    // walletCoreDocumentsController.deleteDocument() throws an exception with a message.

    // Case 4 Expected Result:
    // DocumentInteractorDeleteDocumentPartialState.Failure state with exception's localized message.
    @Test
    fun `Given Case 4, When deleteDocument is called, Then Case 4 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(walletCoreDocumentsController.deleteDocument(mockDocumentId))
                .thenThrow(mockedExceptionWithMessage)

            // When
            interactor.deleteDocument(mockDocumentId).runFlowTest {
                // Then
                assertEquals(
                    DocumentInteractorDeleteDocumentPartialState.Failure(
                        errorMessage = mockedExceptionWithMessage.localizedMessage!!
                    ),
                    awaitItem()
                )
            }
        }

    // Case 5:
    // walletCoreDocumentsController.deleteDocument() throws an exception with no message.

    // Case 5 Expected Result:
    // DocumentInteractorDeleteDocumentPartialState.Failure state with the generic error message.
    @Test
    fun `Given Case 5, When deleteDocument is called, Then Case 5 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(walletCoreDocumentsController.deleteDocument(mockDocumentId))
                .thenThrow(mockedExceptionWithNoMessage)

            // When
            interactor.deleteDocument(mockDocumentId).runFlowTest {
                // Then
                assertEquals(
                    DocumentInteractorDeleteDocumentPartialState.Failure(
                        errorMessage = mockedGenericErrorMessage
                    ),
                    awaitItem()
                )
            }
        }
    //endregion


    //region getDocuments

    @Test
    fun `Given two issued documents, When getDocuments is called, Then Success with the documents is emitted`() {
        coroutineRule.runTest {
            // Given
            val mockedFullDocuments = getMockedFullDocuments()
            mockShowBatchIssuanceCounterPreference(response = true)
            mockGetDocumentsBaseCalls(
                documents = mockedFullDocuments,
            )
            mockGetDocumentsResourceStrings()

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorGetDocumentsPartialState.Success)
                assertEquals(mockedFullDocuments.size, state.allDocuments.items.size)
            }
        }
    }

    @Test
    fun `Given multilingual issued and pending documents, When loaded in Greek, Then display search and sort use the Greek title`() {
        coroutineRule.runTest {
            // Given
            val issued = getMockedPidWithLocalizedMetadata()
            val pending = mockDeferredDocument(id = "pending", metadata = issued.issuerMetadata)
            mockShowBatchIssuanceCounterPreference(response = false)
            mockGetDocumentsBaseCalls(documents = listOf(issued, pending))
            mockGetDocumentsResourceStrings()
            whenever(resourceProvider.getLocale()).thenReturn(Locale.forLanguageTag("el-GR"))

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                val state = awaitItem() as DocumentInteractorGetDocumentsPartialState.Success
                assertEquals(2, state.allDocuments.items.size)
                state.allDocuments.items.forEach { item ->
                    val row = (item.payload as DocumentUi).uiData
                    val attributes = item.attributes as DocumentsFilterableAttributes
                    assertEquals(ListItemMainContentDataUi.Text("Ταυτότητα"), row.mainContentData)
                    assertEquals("Εκδότης", row.overlineText)
                    assertEquals("Ταυτότητα", attributes.name)
                    assertEquals(mockedIssuerIdentifier, attributes.issuerId)
                    assertEquals("Εκδότης", attributes.issuerName)
                    assertEquals(listOf("Ταυτότητα", "Εκδότης"), attributes.searchTags)
                }
                val filters =
                    interactor.addDynamicFilters(state.allDocuments, interactor.getFilters())
                val issuer = filters.filterGroups.single { group ->
                    group.id == DocumentFilterIds.FILTER_BY_ISSUER_GROUP_ID
                }.filters.single()
                assertEquals(mockedIssuerIdentifier, issuer.id)
                assertEquals("Εκδότης", issuer.name)
            }
        }
    }

    @Test
    fun `Given a suspended document, When getDocuments is called, Then it is labelled suspended and stays blocked`() {
        coroutineRule.runTest {
            // Given
            val mockedFullDocuments = getMockedFullDocuments()
            mockShowBatchIssuanceCounterPreference(response = true)
            mockGetDocumentsBaseCalls(
                documents = mockedFullDocuments,
                revokedDocuments = listOf(
                    RevokedDocumentDomain(
                        documentId = mockedFullDocuments.first().id,
                        isSuspended = true,
                    )
                ),
            )
            mockGetDocumentsResourceStrings()
            whenever(resourceProvider.getString(R.string.dashboard_document_suspended)).thenReturn("Suspended")

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorGetDocumentsPartialState.Success)
                val payload = state.allDocuments.items.first().payload as DocumentUi
                assertEquals(DocumentIssuanceStateUi.Revoked, payload.documentIssuanceState)
                assertEquals(
                    "Suspended",
                    (payload.uiData.supportingContentData as ListItemSupportingContentDataUi.Text).text
                )
            }
        }
    }

    @Test
    fun `Given a revoked document, When getDocuments is called, Then documentState is Revoked`() {
        coroutineRule.runTest {
            // Given
            val mockedFullDocuments = getMockedFullDocuments()
            mockShowBatchIssuanceCounterPreference(response = true)
            mockGetDocumentsBaseCalls(
                documents = mockedFullDocuments,
                revokedDocuments = listOf(
                    RevokedDocumentDomain(
                        documentId = mockedFullDocuments.first().id,
                        isSuspended = false,
                    )
                ),
            )
            mockGetDocumentsResourceStrings()

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorGetDocumentsPartialState.Success)
                val firstItem = state.allDocuments.items.first()
                val payload = firstItem.payload as DocumentUi
                assertEquals(DocumentIssuanceStateUi.Revoked, payload.documentIssuanceState)
                val lastItem = state.allDocuments.items.last()
                assertEquals(
                    DocumentIssuanceStateUi.Issued,
                    (lastItem.payload as DocumentUi).documentIssuanceState
                )
            }
        }
    }

    @Test
    fun `Given several documents, When getDocuments is called, Then the documents and the revoked ones are read once`() {
        coroutineRule.runTest {
            // Given
            mockShowBatchIssuanceCounterPreference(response = true)
            mockGetDocumentsBaseCalls(documents = getMockedFullDocuments())
            mockGetDocumentsResourceStrings()

            // When
            interactor.getDocuments().single()

            // Then
            verify(walletCoreDocumentsController).getAllDocuments()
            verify(walletCoreDocumentsController).getRevokedDocuments()
        }
    }

    /**
     * The wallet changes between the loads that the screen asks for: a check suspends the document,
     * then revokes it, then clears it, and at last the document is deleted and another one waits
     * for its issuer.
     *
     * Expected result:
     * Every load shows the documents and their state as they are then.
     */
    @Test
    fun `Given a wallet that changes, When getDocuments is called again, Then each load shows its present state`() {
        coroutineRule.runTest {
            // Given
            val document = getMockedFullDocuments().first()
            val pending = mockDeferredDocument(id = "pending", metadata = document.issuerMetadata)
            mockShowBatchIssuanceCounterPreference(response = false)
            mockGetDocumentsBaseCalls(documents = emptyList())
            mockGetDocumentsResourceStrings()
            whenever(resourceProvider.getString(R.string.dashboard_document_suspended))
                .thenReturn("Suspended")
            whenever(resourceProvider.getString(R.string.dashboard_document_revoked))
                .thenReturn("Revoked")
            val suspended = RevokedDocumentDomain(documentId = document.id, isSuspended = true)
            whenever(walletCoreDocumentsController.getAllDocuments()).thenReturn(
                listOf(document),
                listOf(document),
                listOf(document),
                listOf(pending),
            )
            whenever(walletCoreDocumentsController.getRevokedDocuments()).thenReturn(
                listOf(suspended),
                listOf(suspended.copy(isSuspended = false)),
                emptyList(),
                emptyList(),
            )

            // When
            val loads = List(4) { interactor.getDocuments().single() }.map { state ->
                val success = state as DocumentInteractorGetDocumentsPartialState.Success
                success.allDocuments.items.single().payload as DocumentUi
            }

            // Then
            assertEquals(
                listOf(document.id, document.id, document.id, pending.id),
                loads.map { load -> load.uiData.itemId },
            )
            assertEquals(
                listOf(
                    DocumentIssuanceStateUi.Revoked,
                    DocumentIssuanceStateUi.Revoked,
                    DocumentIssuanceStateUi.Issued,
                    DocumentIssuanceStateUi.Pending,
                ),
                loads.map { load -> load.documentIssuanceState },
            )
            assertEquals(
                listOf("Suspended", "Revoked"),
                loads.take(2).map { load ->
                    (load.uiData.supportingContentData as ListItemSupportingContentDataUi.Text).text
                },
            )
        }
    }

    @Test
    fun `Given a low-on-credentials document and show batch issuance counter preference is true, When getDocuments is called, Then TextWithIcon trailing is set`() {
        coroutineRule.runTest {
            // Given
            val mockedFullDocuments = getMockedFullDocuments()
            mockShowBatchIssuanceCounterPreference(response = true)
            mockGetDocumentsBaseCalls(
                documents = mockedFullDocuments,
                documentLowOnCredentials = true,
            )
            mockGetDocumentsResourceStrings()

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorGetDocumentsPartialState.Success)
                val firstItem = state.allDocuments.items.first()
                val payload = firstItem.payload as DocumentUi
                assertTrue(payload.uiData.trailingContentData is ListItemTrailingContentDataUi.TextWithIcon)
                verify(walletCoreDocumentsController).isDocumentLowOnCredentials(
                    document = mockedFullDocuments.first(),
                    availableCredentials = mockedDocumentAvailableCredentials,
                )
            }
        }
    }

    @Test
    fun `Given show batch issuance counter preference is false, When getDocuments is called, Then counter text is hidden`() {
        coroutineRule.runTest {
            // Given
            val mockedFullDocuments = getMockedFullDocuments()
            mockShowBatchIssuanceCounterPreference(response = false)
            mockGetDocumentsBaseCalls(
                documents = mockedFullDocuments,
            )
            mockGetDocumentsResourceStrings()

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorGetDocumentsPartialState.Success)
                val firstItem = state.allDocuments.items.first()
                val payload = firstItem.payload as DocumentUi
                assertTrue(payload.uiData.trailingContentData is ListItemTrailingContentDataUi.Icon)
            }
        }
    }

    @Test
    fun `Given no documents, When getDocuments is called, Then an empty list is returned`() {
        coroutineRule.runTest {
            // Given
            mockShowBatchIssuanceCounterPreference(response = true)
            whenever(walletCoreDocumentsController.getAllDocuments()).thenReturn(emptyList())
            whenever(walletCoreDocumentsController.getRevokedDocuments()).thenReturn(emptyList())
            whenever(walletCoreDocumentsController.getAllDocumentCategories())
                .thenReturn(DocumentCategories(value = emptyMap()))
            whenever(resourceProvider.getLocale())
                .thenReturn(mockedDefaultLocale)

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorGetDocumentsPartialState.Success)
                assertEquals(0, state.allDocuments.items.size)
            }
        }
    }

    @Test
    fun `Given getAllDocuments throws with message, When getDocuments is called, Then Failure is emitted`() {
        coroutineRule.runTest {
            // Given
            mockShowBatchIssuanceCounterPreference(response = true)
            whenever(walletCoreDocumentsController.getAllDocuments())
                .thenThrow(mockedExceptionWithMessage)
            whenever(walletCoreDocumentsController.getAllDocumentCategories())
                .thenReturn(DocumentCategories(value = emptyMap()))
            whenever(resourceProvider.getLocale())
                .thenReturn(mockedDefaultLocale)

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                assertEquals(
                    DocumentInteractorGetDocumentsPartialState.Failure(
                        error = mockedExceptionWithMessage.localizedMessage!!
                    ),
                    awaitItem()
                )
            }
        }
    }

    /** Without the revoked documents, a blocked one would be shown as valid. */
    @Test
    fun `Given getRevokedDocuments throws, When getDocuments is called, Then Failure is emitted`() {
        coroutineRule.runTest {
            // Given
            mockShowBatchIssuanceCounterPreference(response = true)
            mockGetDocumentsBaseCalls(documents = getMockedFullDocuments())
            whenever(walletCoreDocumentsController.getRevokedDocuments())
                .thenThrow(mockedExceptionWithMessage)
            mockGetDocumentsResourceStrings()

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                assertEquals(
                    DocumentInteractorGetDocumentsPartialState.Failure(
                        error = mockedExceptionWithMessage.localizedMessage!!
                    ),
                    awaitItem()
                )
            }
        }
    }

    @Test
    fun `Given getAllDocuments throws no message, When getDocuments is called, Then Failure with generic message is emitted`() {
        coroutineRule.runTest {
            // Given
            mockShowBatchIssuanceCounterPreference(response = true)
            whenever(walletCoreDocumentsController.getAllDocuments())
                .thenThrow(mockedExceptionWithNoMessage)
            whenever(walletCoreDocumentsController.getAllDocumentCategories())
                .thenReturn(DocumentCategories(value = emptyMap()))
            whenever(resourceProvider.getLocale())
                .thenReturn(mockedDefaultLocale)

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                assertEquals(
                    DocumentInteractorGetDocumentsPartialState.Failure(
                        error = mockedGenericErrorMessage
                    ),
                    awaitItem()
                )
            }
        }
    }
    //endregion

    /**
     * Case 7:
     * 1. No document matches the applied filters.
     *
     * Case 7 Expected Result:
     * The interactor emits an applied result with an empty document list.
     */
    @Test
    fun `Given Case 7, When onFilterStateChange is called, Then Case 7 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockOnFilterChangedEvent(
                FilterValidatorPartialState.FilterListResult.FilterListEmptyResult(
                    updatedFilters = Filters.emptyFilters(),
                    allDefaultFiltersAreSelected = false,
                )
            )

            // When
            interactor.onFilterStateChange().runFlowTest {
                // Then
                assertEquals(
                    DocumentInteractorFilterPartialState.FilterApplyResult(
                        documents = emptyList(),
                        filters = emptyList(),
                        allDefaultFiltersAreSelected = false,
                    ),
                    awaitItem(),
                )
            }
        }

    /**
     * Case 8:
     * 1. The validator returns an Education document followed by a Government document.
     *
     * Case 8 Expected Result:
     * The document list uses category order and preserves the contents of each matching document.
     */
    @Test
    fun `Given Case 8, When onFilterStateChange is called, Then Case 8 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val educationDocument =
                stubDocumentUi().copy(documentCategory = DocumentCategory.Education)
            val educationItem = mockFilterableItem.copy(payload = educationDocument)
            mockOnFilterChangedEvent(
                FilterValidatorPartialState.FilterListResult.FilterApplyResult(
                    filteredList = FilterableList(
                        items = listOf(
                            educationItem,
                            mockFilterableItem
                        )
                    ),
                    allDefaultFiltersAreSelected = false,
                    updatedFilters = Filters.emptyFilters(),
                )
            )

            // When
            interactor.onFilterStateChange().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorFilterPartialState.FilterApplyResult)
                assertEquals(
                    listOf(
                        DocumentCategory.Government to listOf(mockFilterableItem.payload),
                        DocumentCategory.Education to listOf(educationDocument),
                    ),
                    state.documents,
                )
            }
        }

    /**
     * Case 9:
     * 1. The validator updates a group with two filter options.
     *
     * Case 9 Expected Result:
     * The group keeps its name and options and starts collapsed with a down arrow.
     */
    @Test
    fun `Given Case 9, When onFilterStateChange is called, Then Case 9 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val filterGroup = mockFilters.filterGroups.single()
            mockOnFilterChangedEvent(
                FilterValidatorPartialState.FilterUpdateResult(updatedFilters = mockFilters)
            )

            // When
            interactor.onFilterStateChange().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorFilterPartialState.FilterUpdateResult)
                val group = state.filters.single()
                assertFalse(group.isExpanded)
                assertEquals(filterGroup.id, group.header.itemId)
                assertEquals(
                    ListItemMainContentDataUi.Text(filterGroup.name),
                    group.header.mainContentData
                )
                assertEquals(
                    ListItemTrailingContentDataUi.Icon(iconData = AppIcons.KeyboardArrowDown),
                    group.header.trailingContentData,
                )
                assertEquals(
                    filterGroup.filters.map { filter ->
                        filter.id to ListItemMainContentDataUi.Text(
                            filter.name
                        )
                    },
                    group.nestedItems.map { item ->
                        item.header.itemId to item.header.mainContentData
                    },
                )
            }
        }

    @Test
    fun `Given a FilterApplyResult with all four group types, When onFilterStateChange emits it, Then Checkbox and RadioButton trailing types are mapped for each`() {
        coroutineRule.runTest {
            // Given
            val multiple = FilterGroup.MultipleSelectionFilterGroup<DocumentsFilterableAttributes>(
                id = "multi",
                name = "Multi",
                filters = listOf(FilterItem(id = "m1", name = "M1", selected = true)),
                filterableAction = FilterMultipleAction { _, _ -> true },
            )
            val reversibleMultiple =
                FilterGroup.ReversibleMultipleSelectionFilterGroup<DocumentsFilterableAttributes>(
                    id = "rmulti",
                    name = "RMulti",
                    filters = listOf(FilterItem(id = "rm1", name = "RM1", selected = false)),
                    filterableAction = FilterMultipleAction { _, _ -> true },
                )
            val single = FilterGroup.SingleSelectionFilterGroup(
                id = "single",
                name = "Single",
                filters = listOf(FilterItem(id = "s1", name = "S1", selected = true)),
            )
            val reversibleSingle = FilterGroup.ReversibleSingleSelectionFilterGroup(
                id = "rsingle",
                name = "RSingle",
                filters = listOf(FilterItem(id = "rs1", name = "RS1", selected = false)),
            )

            val updatedFilters = Filters(
                filterGroups = listOf(multiple, reversibleMultiple, single, reversibleSingle),
                sortOrder = SortOrder.Ascending(isDefault = true),
            )

            mockOnFilterChangedEvent(
                FilterValidatorPartialState.FilterListResult.FilterApplyResult(
                    filteredList = FilterableList(items = emptyList()),
                    allDefaultFiltersAreSelected = true,
                    updatedFilters = updatedFilters,
                )
            )

            // When
            interactor.onFilterStateChange().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorFilterPartialState.FilterApplyResult)

                val trailing = state.filters.flatMap { nested ->
                    nested.nestedItems.map { it.header.trailingContentData }
                }
                assertTrue(trailing.any { it is ListItemTrailingContentDataUi.Checkbox })
                assertTrue(trailing.any { it is ListItemTrailingContentDataUi.RadioButton })
            }
        }
    }

    @Test
    fun `Given a FilterUpdateResult with sort config, When onFilterStateChange emits it, Then only filter groups are exposed`() {
        coroutineRule.runTest {
            // Given
            val sort = FilterSort(
                id = DocumentFilterIds.FILTER_SORT_GROUP_ID,
                name = "Sort",
                filters = listOf(FilterItem(id = "sort", name = "Sort", selected = true)),
            )
            val single = FilterGroup.SingleSelectionFilterGroup(
                id = "single",
                name = "Single",
                filters = listOf(FilterItem(id = "s1", name = "S1", selected = true)),
            )
            val updatedFilters = Filters(
                filterGroups = listOf(single),
                sortOrder = SortOrder.Descending(),
                sort = sort,
            )
            mockOnFilterChangedEvent(
                FilterValidatorPartialState.FilterUpdateResult(updatedFilters = updatedFilters)
            )

            // When
            interactor.onFilterStateChange().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorFilterPartialState.FilterUpdateResult)
                assertEquals(
                    listOf("single"),
                    state.filters.map { it.header.itemId }
                )
            }
        }
    }
    //endregion

    //region initializeFilters

    /**
     * Case 1:
     * 1. Two issuers on the same host have different English names and the same Greek name.
     * 2. The user deselects the first issuer and applies the filters in English.
     *
     * Case 1 Expected Result:
     * Only the second issuer's document remains visible across both language changes.
     * The full identifiers appear alongside the names only in Greek.
     */
    @Test
    fun `Given an applied issuer filter, When names collide after a language change, Then the selection survives`() =
        coroutineRule.runTest {
            // Given
            interactor = createInteractor(
                FilterValidatorImpl(
                    scope = coroutineRule.testScope.backgroundScope,
                    sharingStarted = SharingStarted.Eagerly,
                )
            )
            val issued = getMockedPidWithLocalizedMetadata()
            val otherIssuerId = "$mockedIssuerIdentifier/other"
            val greek = Locale.forLanguageTag("el")
            val pending = mockDeferredDocument(
                id = "pending",
                metadata = issued.issuerMetadata!!.copy(
                    credentialIssuerIdentifier = otherIssuerId,
                    issuerDisplay = listOf(
                        IssuerMetadata.IssuerDisplay(name = "Other", locale = mockedDefaultLocale),
                        IssuerMetadata.IssuerDisplay(name = "Εκδότης", locale = greek),
                    ),
                ),
            )
            mockShowBatchIssuanceCounterPreference(response = false)
            mockGetDocumentsBaseCalls(documents = listOf(issued, pending))
            mockGetDocumentsResourceStrings()
            val englishNames = mapOf(mockedIssuerIdentifier to "Issuer", otherIssuerId to "Other")

            interactor.onFilterStateChange().runFlowTest {
                interactor.initializeFilters(loadDocuments(mockedDefaultLocale))
                interactor.applyFilters()
                awaitItem()
                interactor.updateFilter(
                    filterGroupId = DocumentFilterIds.FILTER_BY_ISSUER_GROUP_ID,
                    filterId = mockedIssuerIdentifier,
                )
                awaitItem()
                interactor.applyFilters()
                assertIssuerFilters(awaitItem(), englishNames, pending)

                // When
                interactor.initializeFilters(loadDocuments(greek))
                interactor.applyFilters()

                // Then
                assertIssuerFilters(
                    result = awaitItem(),
                    expectedNames = mapOf(
                        mockedIssuerIdentifier to "Εκδότης ($mockedIssuerIdentifier)",
                        otherIssuerId to "Εκδότης ($otherIssuerId)",
                    ),
                    expectedDocument = pending,
                )

                // When
                interactor.initializeFilters(loadDocuments(mockedDefaultLocale))
                interactor.applyFilters()

                // Then
                assertIssuerFilters(awaitItem(), englishNames, pending)
            }
        }

    @Test
    fun `Given a filterable list, When initializeFilters is called, Then filterValidator#initializeValidator is invoked`() {
        // Given
        whenever(resourceProvider.getString(any())).thenReturn("mocked")
        val list = FilterableList(items = emptyList())

        // When
        interactor.initializeFilters(filterableList = list)

        // Then
        verify(filterValidator, times(1))
            .initializeValidator(
                any(),
                eq(list),
            )
    }
    //endregion

    //region getDocuments — UnsignedDocument & expired

    /**
     * 1. The scheduler reports a failure for only one of two retained Deferred documents.
     *
     * Expected result:
     * Only the ID in the current failure snapshot renders Failed.
     */
    @Test
    fun `Given a failure for one ID, When documents load, Then Failed and Pending are rendered independently`() =
        coroutineRule.runTest {
            // Given
            val failedId = "failed"
            val pendingId = "pending"
            val failed = mock<DeferredDocument>()
            whenever(failed.id).thenReturn(failedId)
            whenever(failed.name).thenReturn("Failed")
            whenever(failed.format).thenReturn(mockedMdocPidFormat)
            val pending = mock<DeferredDocument>()
            whenever(pending.id).thenReturn(pendingId)
            whenever(pending.name).thenReturn("Pending")
            whenever(pending.format).thenReturn(mockedMdocPidFormat)
            mockShowBatchIssuanceCounterPreference(false)
            mockGetDocumentsBaseCalls(listOf(failed, pending))
            mockGetDocumentsResourceStrings()
            whenever(deferredIssuanceScheduler.getFailedDocumentIds()).thenReturn(setOf(failedId))

            // When
            interactor.getDocuments().runFlowTest {
                val state = awaitItem() as DocumentInteractorGetDocumentsPartialState.Success

                // Then
                val states = state.allDocuments.items.map { item -> item.payload as DocumentUi }
                    .associate { document ->
                        document.uiData.itemId to document.documentIssuanceState
                    }
                assertEquals(DocumentIssuanceStateUi.Failed, states[failedId])
                assertEquals(DocumentIssuanceStateUi.Pending, states[pendingId])
            }
        }

    @Test
    fun `Given an UnsignedDocument among getAllDocuments, When getDocuments is called, Then it is mapped with Pending state`() {
        coroutineRule.runTest {
            // Given
            val mockedFullDocuments = getMockedFullDocuments()
            mockShowBatchIssuanceCounterPreference(response = true)
            val unsignedDoc =
                mock<UnsignedDocument>()
            whenever(unsignedDoc.id).thenReturn("unsigned-id")
            whenever(unsignedDoc.name).thenReturn("Unsigned Doc")
            whenever(unsignedDoc.format).thenReturn(mockedMdocPidFormat)
            whenever(unsignedDoc.issuerMetadata).thenReturn(null)

            @Suppress("UNCHECKED_CAST")
            whenever(walletCoreDocumentsController.getAllDocuments())
                .thenReturn(mockedFullDocuments + listOf(unsignedDoc) as List<Document>)
            whenever(walletCoreDocumentsController.getAllDocumentCategories())
                .thenReturn(DocumentCategories(value = emptyMap()))
            whenever(walletCoreDocumentsController.getRevokedDocuments()).thenReturn(emptyList())
            whenever(walletCoreDocumentsController.isDocumentLowOnCredentials(any(), any()))
                .thenReturn(false)
            whenever(resourceProvider.getLocale())
                .thenReturn(mockedDefaultLocale)
            whenever(resourceProvider.getString(any())).thenReturn("mocked")
            whenever(
                resourceProvider.getString(
                    any(),
                    any<Int>(),
                    any<Int>()
                )
            ).thenReturn("mocked-credentials-info")
            whenever(
                resourceProvider.getString(
                    any(),
                    any<String>()
                )
            ).thenReturn("mocked-expiry-message")

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorGetDocumentsPartialState.Success)
                val unsignedItem = state.allDocuments.items.firstOrNull {
                    (it.payload as? DocumentUi)?.uiData?.itemId == "unsigned-id"
                }
                assertNotNull(unsignedItem)
                val payload = unsignedItem!!.payload as DocumentUi
                assertEquals(DocumentIssuanceStateUi.Pending, payload.documentIssuanceState)
            }
        }
    }

    /**
     * Given a PID whose credential expired in the past.
     */
    @Test
    fun `Given an expired IssuedDocument, When getDocuments is called, Then documentIssuanceState is Expired`() {
        coroutineRule.runTest {
            // Given
            mockShowBatchIssuanceCounterPreference(response = true)
            val expiredPid = getMockedFullPid().copy(
                validUntil = Result.success(Instant.parse("2020-01-01T00:00:00Z")),
            )
            mockGetDocumentsBaseCalls(
                documents = listOf(expiredPid),
            )
            mockGetDocumentsResourceStrings()

            // When
            interactor.getDocuments().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorGetDocumentsPartialState.Success)
                val payload = state.allDocuments.items.first().payload as DocumentUi
                assertEquals(DocumentIssuanceStateUi.Expired, payload.documentIssuanceState)
            }
        }
    }
    //endregion

    //region onFilterStateChange — non-DocumentUi payload

    @Test
    fun `Given a FilterApplyResult that contains a non-DocumentUi payload, When onFilterStateChange emits it, Then that item is filtered out`() {
        coroutineRule.runTest {
            // Given
            val foreignItem = FilterableItem(
                payload = ForeignDocPayload,
                attributes = object : FilterableAttributes {
                    override val searchTags: List<String> = emptyList()
                },
            )
            mockOnFilterChangedEvent(
                FilterValidatorPartialState.FilterListResult.FilterApplyResult(
                    filteredList = FilterableList(items = listOf(foreignItem)),
                    allDefaultFiltersAreSelected = true,
                    updatedFilters = Filters.emptyFilters(),
                )
            )

            // When
            interactor.onFilterStateChange().runFlowTest {
                // Then
                val state = awaitItem()
                assertTrue(state is DocumentInteractorFilterPartialState.FilterApplyResult)
                val total = state.documents.sumOf { it.second.size }
                assertEquals(0, total)
            }
        }
    }

    private object ForeignDocPayload : FilterableItemPayload
    //endregion

    //region getFilters lambdas

    @Test
    fun `Given the filter strings, When getFilters is called, Then the expected static filter groups are returned`() {
        // Given
        whenever(resourceProvider.getString(any())).thenReturn("mocked")

        // When
        val filters = interactor.getFilters()

        // Then
        val ids = filters.filterGroups.map { it.id }
        assertEquals(
            listOf(
                DocumentFilterIds.FILTER_BY_PERIOD_GROUP_ID,
                DocumentFilterIds.FILTER_BY_ISSUER_GROUP_ID,
                DocumentFilterIds.FILTER_BY_DOCUMENT_CATEGORY_GROUP_ID,
                DocumentFilterIds.FILTER_BY_STATE_GROUP_ID,
            ),
            ids
        )
        assertEquals(
            DocumentFilterIds.FILTER_SORT_GROUP_ID,
            filters.sort?.id
        )
    }

    @Test
    fun `Given the default sort filter, When its selector is applied, Then it returns the normalized document name`() {
        // Given
        whenever(resourceProvider.getString(any())).thenReturn("mocked")
        val attrs = documentsAttributes(
            name = "PID",
        )
        val sort = interactor.getFilters().sort!!

        @Suppress("UNCHECKED_CAST")
        val defaultSort =
            sort.filters[0].filterableAction as FilterAction.Sort<DocumentsFilterableAttributes, String>

        // Then
        assertEquals(
            listOf(DocumentFilterIds.FILTER_SORT_DEFAULT),
            sort.filters.map { it.id },
        )
        assertEquals("pid", defaultSort.selector(attrs))
    }

    @Test
    fun `Given issuer filters, When the predicate is applied, Then only the issuer ID determines a match`() {
        // Given
        whenever(resourceProvider.getString(any())).thenReturn("mocked")
        val group = interactor.getFilters().filterGroups.single { filterGroup ->
            filterGroup.id == DocumentFilterIds.FILTER_BY_ISSUER_GROUP_ID
        }

        @Suppress("UNCHECKED_CAST")
        val action =
            (group as FilterGroup.MultipleSelectionFilterGroup<DocumentsFilterableAttributes>)
                .filterableAction
        val attributes = documentsAttributes()
        val translated = FilterItem(
            id = mockedIssuerIdentifier,
            name = "Εκδότης",
            selected = true,
            isDefault = true,
        )
        val sameName = translated.copy(
            id = "$mockedIssuerIdentifier/other",
            name = attributes.issuerName,
        )

        // When
        val matchesTranslated = action.predicate(attributes, translated)
        val matchesSameName = action.predicate(attributes, sameName)

        // Then
        assertTrue(matchesTranslated)
        assertFalse(matchesSameName)
    }

    @Test
    fun `Given category filter items, When the category filter predicate is applied, Then it matches by category id`() {
        // Given
        whenever(resourceProvider.getString(any())).thenReturn("mocked")
        val group = interactor.getFilters().filterGroups.first {
            it.id == DocumentFilterIds.FILTER_BY_DOCUMENT_CATEGORY_GROUP_ID
        }

        @Suppress("UNCHECKED_CAST")
        val action =
            (group as FilterGroup.MultipleSelectionFilterGroup<DocumentsFilterableAttributes>)
                .filterableAction
        val category = DocumentCategory.Government
        val matchFilter = FilterItem(
            id = category.id.toString(),
            name = "Government",
            selected = true,
            isDefault = false,
        )
        val nonMatchFilter = FilterItem(
            id = "9999",
            name = "Other",
            selected = true,
            isDefault = false,
        )

        // Then
        assertTrue(action.predicate(documentsAttributes(category = category), matchFilter))
        assertTrue(!action.predicate(documentsAttributes(category = category), nonMatchFilter))
    }

    @Test
    fun `Given valid, expired, revoked and other filter items, When the state filter predicate is applied, Then the valid, expired, revoked and else arms all evaluate`() {
        // Given
        whenever(resourceProvider.getString(any())).thenReturn("mocked")
        val group = interactor.getFilters().filterGroups.first {
            it.id == DocumentFilterIds.FILTER_BY_STATE_GROUP_ID
        }

        @Suppress("UNCHECKED_CAST")
        val action =
            (group as FilterGroup.MultipleSelectionFilterGroup<DocumentsFilterableAttributes>)
                .filterableAction
        val validFilter = FilterItem(
            id = DocumentFilterIds.FILTER_BY_STATE_VALID,
            name = "Valid",
            selected = true,
            isDefault = true,
        )
        val expiredFilter = FilterItem(
            id = DocumentFilterIds.FILTER_BY_STATE_EXPIRED,
            name = "Expired",
            selected = true,
            isDefault = false,
        )
        val revokedFilter = FilterItem(
            id = DocumentFilterIds.FILTER_BY_STATE_REVOKED,
            name = "Revoked",
            selected = true,
            isDefault = false,
        )
        val otherFilter = FilterItem(
            id = "other",
            name = "Other",
            selected = true,
            isDefault = false,
        )
        val nullExpiry = documentsAttributes(expiryDate = null, isRevoked = false)
        val expired =
            documentsAttributes(
                expiryDate = Instant.parse("2020-01-01T00:00:00Z"),
                isRevoked = false,
            )
        val valid =
            documentsAttributes(
                expiryDate = Instant.parse("2099-01-01T00:00:00Z"),
                isRevoked = false,
            )
        val revoked = documentsAttributes(expiryDate = null, isRevoked = true)

        // Then
        assertTrue(action.predicate(valid, validFilter))
        assertTrue(action.predicate(nullExpiry, validFilter))
        assertTrue(!action.predicate(revoked, validFilter))

        assertTrue(action.predicate(expired, expiredFilter))
        assertTrue(!action.predicate(valid, expiredFilter))

        assertTrue(action.predicate(revoked, revokedFilter))
        assertTrue(!action.predicate(valid, revokedFilter))

        assertTrue(action.predicate(valid, otherFilter))
    }
    //endregion

    //region addDynamicFilters default parameter
    // The interface declares `filters: Filters = Filters.emptyFilters()`. Calling without
    // the filters argument exercises the default-parameter synthetic.
    /**
     * The default filters is Filters.emptyFilters(), which has empty filterGroups.
     */
    @Test
    fun `Given documents and no filters argument, When addDynamicFilters is called, Then the default emptyFilters is used`() {
        // Given
        whenever(resourceProvider.getString(any())).thenReturn("mocked")
        val documents = FilterableList(items = emptyList())

        // When
        val result = interactor.addDynamicFilters(documents = documents)

        // Then
        assertEquals(0, result.filterGroups.size)
    }
    //endregion

    //region addDynamicFilters & period predicates

    /**
     * Case 1:
     * 1. Two documents have missing or blank issuer identifiers.
     * 2. Another issuer has an identifier but no display name.
     *
     * Case 1 Expected Result:
     * The unknown documents share one filter. Only the known issuer displays an identifier.
     */
    @Test
    fun `Given incomplete issuer metadata, When filters are built, Then only real identifiers appear in labels`() =
        coroutineRule.runTest {
            // Given
            val issued = getMockedPidWithLocalizedMetadata()
            val metadata = issued.issuerMetadata!!
            val unnamed = issued.copy(issuerMetadata = metadata.copy(issuerDisplay = emptyList()))
            val missing = mockDeferredDocument(id = "missing", metadata = null)
            val blank = mockDeferredDocument(
                id = "blank",
                metadata = metadata.copy(credentialIssuerIdentifier = "   "),
            )
            mockShowBatchIssuanceCounterPreference(response = false)
            mockGetDocumentsBaseCalls(
                documents = listOf(blank, missing, unnamed),
            )
            mockGetDocumentsResourceStrings()
            whenever(resourceProvider.getString(R.string.documents_screen_filters_unknown_issuer))
                .thenReturn("Unknown")
            val documents = loadDocuments(mockedDefaultLocale)

            // When
            val result = interactor.addDynamicFilters(documents, interactor.getFilters())

            // Then
            val issuers = result.filterGroups.single { group ->
                group.id == DocumentFilterIds.FILTER_BY_ISSUER_GROUP_ID
            }.filters
            assertEquals(2, issuers.size)
            assertEquals(
                mapOf(
                    DocumentFilterIds.FILTER_BY_ISSUER_UNKNOWN to "Unknown",
                    mockedIssuerIdentifier to "Unknown ($mockedIssuerIdentifier)",
                ),
                issuers.associate { issuer -> issuer.id to issuer.name },
            )
        }

    /**
     * Case 2:
     * 1. Two documents from one issuer carry different versions of its name.
     * 2. A second issuer uses the same name as the first document's issuer.
     * 3. A third issuer has a unique name.
     *
     * Case 2 Expected Result:
     * Each issuer has one filter. Only duplicate names include IDs. Both categories remain.
     */
    @Test
    fun `Given several documents per issuer, When filters are built, Then only conflicting names include IDs`() {
        // Given
        whenever(resourceProvider.getString(any())).thenReturn("mocked")
        val firstId = "$mockedIssuerIdentifier/first"
        val secondId = "$mockedIssuerIdentifier/second"
        val acme = documentsAttributes(category = DocumentCategory.Government)
            .copy(issuerId = firstId, issuerName = "Acme")
        val school = documentsAttributes(category = DocumentCategory.Education)
            .copy(issuerId = "$mockedIssuerIdentifier/school", issuerName = "School")
        val documents = FilterableList(
            items = listOf(
                acme,
                acme.copy(issuerName = "Old name"),
                acme.copy(issuerId = secondId),
                school,
            ).map { attributes ->
                FilterableItem(
                    payload = stubDocumentUi(),
                    attributes = attributes
                )
            }
        )
        val initialFilters = interactor.getFilters()

        // When
        val result = interactor.addDynamicFilters(documents, initialFilters)

        // Then
        val issuerGroup = result.filterGroups.single { group ->
            group.id == DocumentFilterIds.FILTER_BY_ISSUER_GROUP_ID
        }
        val categoryGroup = result.filterGroups.single { group ->
            group.id == DocumentFilterIds.FILTER_BY_DOCUMENT_CATEGORY_GROUP_ID
        }
        assertEquals(
            listOf("Acme ($firstId)", "Acme ($secondId)", "School"),
            issuerGroup.filters.map { filter -> filter.name },
        )
        assertEquals(2, categoryGroup.filters.size)
    }

    @Test
    @Suppress("UNCHECKED_CAST") // FilterAction.Filter<T> is erased at runtime — the test asserts the predicate type from the filter group definition.
    fun `Given documents expiring at different times, When the period filter predicates are applied, Then the default issuance and expiry-window predicates evaluate as expected`() {
        // Given
        whenever(resourceProvider.getString(any())).thenReturn("mocked")
        val periodGroup = interactor.getFilters().filterGroups.first {
            it.id == DocumentFilterIds.FILTER_BY_PERIOD_GROUP_ID
        }

        val defaultPred =
            periodGroup.filters[0].filterableAction as FilterAction.Filter<DocumentsFilterableAttributes>
        val next7Pred =
            periodGroup.filters[1].filterableAction as FilterAction.Filter<DocumentsFilterableAttributes>
        val next30Pred =
            periodGroup.filters[2].filterableAction as FilterAction.Filter<DocumentsFilterableAttributes>
        val beyond30Pred =
            periodGroup.filters[3].filterableAction as FilterAction.Filter<DocumentsFilterableAttributes>
        val expiredPred =
            periodGroup.filters[4].filterableAction as FilterAction.Filter<DocumentsFilterableAttributes>

        val dummyFilter = FilterItem(
            id = "x", name = "x", selected = true, isDefault = false,
        )

        val expired = documentsAttributes(
            expiryDate = Instant.parse("2020-01-01T00:00:00Z"),
        )
        val tomorrow = documentsAttributes(
            expiryDate = Instant.now().plus(1, ChronoUnit.DAYS),
        )
        val nextMonth = documentsAttributes(
            expiryDate = Instant.now().plus(20, ChronoUnit.DAYS),
        )
        val farFuture = documentsAttributes(
            expiryDate = Instant.now().plus(365, ChronoUnit.DAYS),
        )

        // Then
        assertTrue(defaultPred.predicate(expired, dummyFilter))
        assertTrue(next7Pred.predicate(tomorrow, dummyFilter))
        assertTrue(!next7Pred.predicate(farFuture, dummyFilter))
        assertTrue(next30Pred.predicate(nextMonth, dummyFilter))
        assertTrue(!next30Pred.predicate(farFuture, dummyFilter))
        assertTrue(beyond30Pred.predicate(farFuture, dummyFilter))
        assertTrue(!beyond30Pred.predicate(tomorrow, dummyFilter))
        assertTrue(expiredPred.predicate(expired, dummyFilter))
        assertTrue(!expiredPred.predicate(farFuture, dummyFilter))
    }

    private fun stubDocumentUi(): DocumentUi = DocumentUi(
        documentIssuanceState = DocumentIssuanceStateUi.Issued,
        uiData = ListItemDataUi(
            itemId = "any",
            mainContentData = ListItemMainContentDataUi.Text("any"),
        ),
        documentIdentifier = DocumentIdentifier.MdocPid,
        documentCategory = DocumentCategory.Government,
    )
    //endregion

    //region filterValidator delegation
    // These tests verify the simple delegation methods to filterValidator.

    @Test
    fun `Given a search query, When applySearch is called, Then filterValidator#applySearch is invoked`() {
        // When
        interactor.applySearch(query = "abc")

        // Then
        verify(filterValidator, times(1)).applySearch("abc")
    }

    @Test
    fun `Given a filter validator, When revertFilters is called, Then filterValidator#revertFilters is invoked`() {
        // When
        interactor.revertFilters()

        // Then
        verify(filterValidator, times(1)).revertFilters()
    }

    @Test
    fun `Given a group id and a filter id, When updateFilter is called, Then filterValidator#updateFilter is invoked`() {
        // When
        interactor.updateFilter(filterGroupId = "groupId", filterId = "filterId")

        // Then
        verify(filterValidator, times(1))
            .updateFilter("groupId", "filterId")
    }

    @Test
    fun `Given a sort id, When updateSort is called, Then filterValidator#updateSort is invoked`() {
        // When
        interactor.updateSort(filterId = "sortId")

        // Then
        verify(filterValidator, times(1))
            .updateSort("sortId")
    }

    @Test
    fun `Given a filter validator, When applyFilters is called, Then filterValidator#applyFilters is invoked`() {
        // When
        interactor.applyFilters()

        // Then
        verify(filterValidator, times(1)).applyFilters()
    }

    @Test
    fun `Given a filter validator, When resetFilters is called, Then filterValidator#resetFilters is invoked`() {
        // When
        interactor.resetFilters()

        // Then
        verify(filterValidator, times(1)).resetFilters()
    }
    //endregion

    //region helper functions
    private fun createInteractor(filterValidator: FilterValidator) = DocumentsInteractorImpl(
        resourceProvider = resourceProvider,
        walletCoreDocumentsController = walletCoreDocumentsController,
        filterValidator = filterValidator,
        configLogic = configLogic,
        prefKeys = prefKeys,
        deferredIssuanceScheduler = deferredIssuanceScheduler,
    )

    private fun mockDeferredDocument(id: String, metadata: IssuerMetadata?): DeferredDocument {
        val pending = mock<DeferredDocument>()
        whenever(pending.id).thenReturn(id)
        whenever(pending.name).thenReturn("Pending")
        whenever(pending.format).thenReturn(mockedMdocPidFormat)
        whenever(pending.issuerMetadata).thenReturn(metadata)
        return pending
    }

    private suspend fun loadDocuments(locale: Locale): FilterableList {
        whenever(resourceProvider.getLocale()).thenReturn(locale)
        val result = interactor.getDocuments().single()
        assertTrue(result is DocumentInteractorGetDocumentsPartialState.Success)
        return result.allDocuments
    }

    private fun assertIssuerFilters(
        result: DocumentInteractorFilterPartialState,
        expectedNames: Map<String, String>,
        expectedDocument: Document,
    ) {
        assertTrue(result is DocumentInteractorFilterPartialState.FilterApplyResult)
        val issuers = result.filters.single { group ->
            group.header.itemId == DocumentFilterIds.FILTER_BY_ISSUER_GROUP_ID
        }.nestedItems
        val names = issuers.associate { issuer ->
            val name = issuer.header.mainContentData as ListItemMainContentDataUi.Text
            issuer.header.itemId to name.text
        }
        val selected = issuers.single { issuer ->
            val checkbox =
                issuer.header.trailingContentData as ListItemTrailingContentDataUi.Checkbox
            checkbox.checkboxData.isChecked
        }
        assertEquals(expectedNames, names)
        assertEquals(
            expectedDocument.issuerMetadata?.credentialIssuerIdentifier,
            selected.header.itemId,
        )
        assertEquals(expectedDocument.id, result.documents.single().second.single().uiData.itemId)
    }

    private fun mockShowBatchIssuanceCounterPreference(response: Boolean) {
        whenever(suspend { prefKeys.getShowBatchIssuanceCounter() }).thenReturn(response)
    }

    private suspend fun mockGetDocumentsBaseCalls(
        documents: List<Document>,
        revokedDocuments: List<RevokedDocumentDomain> = emptyList(),
        documentLowOnCredentials: Boolean = false,
    ) {
        whenever(walletCoreDocumentsController.getAllDocuments())
            .thenReturn(documents)
        whenever(walletCoreDocumentsController.getAllDocumentCategories())
            .thenReturn(DocumentCategories(value = emptyMap()))
        whenever(walletCoreDocumentsController.getRevokedDocuments())
            .thenReturn(revokedDocuments)
        whenever(walletCoreDocumentsController.isDocumentLowOnCredentials(any(), any()))
            .thenReturn(documentLowOnCredentials)
    }

    private fun mockGetDocumentsResourceStrings(
        genericString: String = "mocked",
        credentialsInfoText: String = "mocked-credentials-info",
        expiryMessage: String = "mocked-expiry-message",
    ) {
        whenever(resourceProvider.getLocale())
            .thenReturn(mockedDefaultLocale)
        whenever(resourceProvider.getString(any()))
            .thenReturn(genericString)
        whenever(
            resourceProvider.getString(
                any(),
                any<Int>(),
                any<Int>()
            )
        ).thenReturn(credentialsInfoText)
        whenever(
            resourceProvider.getString(
                any(),
                any<String>()
            )
        ).thenReturn(expiryMessage)
    }

    private fun mockDeleteDocumentCall(response: DeleteDocumentPartialState) {
        whenever(walletCoreDocumentsController.deleteDocument(anyString()))
            .thenReturn(response.toFlow())
    }

    private fun mockOnFilterChangedEvent(response: FilterValidatorPartialState) {
        whenever(filterValidator.onFilterStateChange())
            .thenReturn(response.toFlow())
    }
    //endregion

    //region Mock domain models
    private val mockFilterableItem = FilterableItem(
        payload = DocumentUi(
            documentIssuanceState = DocumentIssuanceStateUi.Pending,
            uiData = ListItemDataUi(
                itemId = "sumo",
                mainContentData = ListItemMainContentDataUi.Text("test"),
                overlineText = null,
                supportingContentData = null,
                leadingContentData = null,
                trailingContentData = null
            ),
            documentIdentifier = DocumentIdentifier.MdocPid,
            documentCategory = DocumentCategory.Government,
        ), attributes = object : FilterableAttributes {
            override val searchTags: List<String>
                get() = listOf("docName", "issuerName")
        })

    private val mockFilters = Filters(
        filterGroups = listOf(
            FilterGroup.SingleSelectionFilterGroup(
                id = "group",
                name = "Group",
                filters = listOf(
                    FilterItem(
                        id = "f1",
                        name = "Filter1",
                        selected = true,
                        isDefault = true
                    ),
                    FilterItem(
                        id = "f2",
                        name = "Filter 2",
                        selected = false,
                        isDefault = false
                    )
                )
            )
        ), sortOrder = SortOrder.Ascending()
    )
    //endregion
}