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

package eu.europa.ec.issuancefeature.interactor

import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.model.IssuerTrustVerdictDomain
import eu.europa.ec.eudi.wallet.document.DeferredDocument
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.issuancefeature.util.mockedErrorDescription
import eu.europa.ec.issuancefeature.util.mockedGreekMdlName
import eu.europa.ec.issuancefeature.util.mockedMdlLabel
import eu.europa.ec.issuancefeature.util.mockedMdocPidClaims
import eu.europa.ec.issuancefeature.util.mockedPhotoIdLabel
import eu.europa.ec.issuancefeature.util.mockedSdJwtPidClaims
import eu.europa.ec.issuancefeature.util.mockedSuccessDescription
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockGetUiItemsStrings
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockIssuerName
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockTransformToDocumentDetailsDomainStrings
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockTransformToUiItemsStrings
import eu.europa.ec.testfeature.util.getMockedMdlWithBasicFields
import eu.europa.ec.testfeature.util.getMockedPidWithBasicFields
import eu.europa.ec.testfeature.util.getMockedPidWithBasicFieldsAndMetadata
import eu.europa.ec.testfeature.util.getMockedSdJwtPidWithBasicFields
import eu.europa.ec.testfeature.util.mockedDefaultLocale
import eu.europa.ec.testfeature.util.mockedDocumentSuccessCollapsedSupportingText
import eu.europa.ec.testfeature.util.mockedGenericErrorMessage
import eu.europa.ec.testfeature.util.mockedIssuanceSuccessBannerText
import eu.europa.ec.testfeature.util.mockedIssuerLogo
import eu.europa.ec.testfeature.util.mockedIssuerName
import eu.europa.ec.testfeature.util.mockedMdlDocName
import eu.europa.ec.testfeature.util.mockedMdlWithDrivingPrivileges
import eu.europa.ec.testfeature.util.mockedPhotoIdDocName
import eu.europa.ec.testfeature.util.mockedPidId
import eu.europa.ec.testfeature.util.mockedSdJwtPidId
import eu.europa.ec.testfeature.util.mockedUserImageClaimKeys
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.RelyingPartyDataUi
import eu.europa.ec.uilogic.component.ThemeColorKey
import eu.europa.ec.uilogic.component.content.ContentHeaderConfig
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import eu.europa.ec.uilogic.config.ConfigUILogic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.net.URI
import java.util.Locale

class TestDocumentIssuanceSuccessInteractor {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var walletCoreDocumentsController: WalletCoreDocumentsController

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var configUILogic: ConfigUILogic

    @Mock
    private lateinit var logController: LogController

    private lateinit var interactor: DocumentIssuanceSuccessInteractor

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(configUILogic.userImageClaimKeys).thenReturn(mockedUserImageClaimKeys)

        interactor = DocumentIssuanceSuccessInteractorImpl(
            resourceProvider = resourceProvider,
            walletCoreDocumentsController = walletCoreDocumentsController,
            configUILogic = configUILogic,
            logController = logController,
        )

        whenever(resourceProvider.genericErrorMessage()).thenReturn(mockedGenericErrorMessage)
        whenever(resourceProvider.getLocale()).thenReturn(mockedDefaultLocale)

        mockIssuerName(resourceProvider = resourceProvider, name = mockedIssuerName)
        mockTransformToUiItemsStrings(
            resourceProvider = resourceProvider,
        )
        runBlocking { mockGetIssuerTrustVerdictCall(response = IssuerTrustVerdictDomain.TRUSTED) }
    }

    @After
    fun after() {
        closeable.close()
    }

    //region getUiItems

    // Case 1:
    // When getUiItems() is called with a list containing one DocumentId (MsoMdoc):
    // walletCoreDocumentsController.getDocumentById() returns a valid IssuedDocument,
    // The document has issuer metadata (name and logo) and valid claims.

    //  Case 1 Expected Result:
    // 	DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success is emitted, with:
    // 	documentsUi: A list containing one ExpandableListItemUi.NestedListItem with document name and mapped claims,
    // 	headerConfig: Includes the issuer’s name.

    @Test
    fun `Given Case 1, When getUiItems is called, Then Success state with full document UI and header config is returned`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = false)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )

            val mockedPidWithBasicFields = getMockedPidWithBasicFields()
            mockGetDocumentByIdCall(response = mockedPidWithBasicFields)

            // When
            interactor.getUiItems(
                documentIds = listOf(mockedPidId)
            ).runFlowTest {
                // Then
                assertEquals(
                    DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success(
                        documentsUi = listOf(
                            ExpandableListItemUi.NestedListItem(
                                header = ListItemDataUi(
                                    itemId = mockedPidId,
                                    mainContentData = ListItemMainContentDataUi.Text(text = mockedPidWithBasicFields.name),
                                    supportingContentData = mockedDocumentSuccessCollapsedSupportingContent,
                                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                                        iconData = AppIcons.KeyboardArrowDown
                                    )
                                ),
                                nestedItems = mockedMdocPidClaims,
                                isExpanded = false
                            )
                        ),
                        headerConfig = ContentHeaderConfig(
                            description = mockedSuccessDescription,
                            relyingPartyData = RelyingPartyDataUi(
                                logo = null,
                                isVerified = true,
                                name = mockedIssuerName,
                                uniqueId = null,
                                description = null,
                            )
                        ),
                        bannerText = mockedIssuanceSuccessBannerText,
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 2:
    // When getUiItems() is called with a list containing one DocumentId (SdJwt):
    // walletCoreDocumentsController.getDocumentById() returns a valid IssuedDocument,
    // The document has issuer metadata (name and logo) and valid claims.

    //  Case 2 Expected Result:
    // 	DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success is emitted, with:
    // 	documentsUi: A list containing one ExpandableListItemUi.NestedListItem with document name and mapped claims

    @Test
    fun `Given Case 2, When getUiItems is called, Then Success state with full document UI is returned`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = false)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )

            val mockedSdJwtPidWithBasicFields = getMockedSdJwtPidWithBasicFields()
            mockGetDocumentByIdCall(response = mockedSdJwtPidWithBasicFields)

            // When
            interactor.getUiItems(
                documentIds = listOf(mockedSdJwtPidId)
            ).runFlowTest {
                // Then
                assertEquals(
                    DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success(
                        headerConfig = ContentHeaderConfig(
                            description = mockedSuccessDescription,
                            relyingPartyData = RelyingPartyDataUi(
                                logo = null,
                                isVerified = true,
                                name = mockedIssuerName,
                                uniqueId = null,
                                description = null,
                            )
                        ),
                        documentsUi = listOf(
                            ExpandableListItemUi.NestedListItem(
                                header = ListItemDataUi(
                                    itemId = mockedSdJwtPidId,
                                    mainContentData = ListItemMainContentDataUi.Text(text = mockedSdJwtPidWithBasicFields.name),
                                    supportingContentData = mockedDocumentSuccessCollapsedSupportingContent,
                                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                                        iconData = AppIcons.KeyboardArrowDown
                                    )
                                ),
                                nestedItems = mockedSdJwtPidClaims,
                                isExpanded = false
                            )
                        ),
                        bannerText = mockedIssuanceSuccessBannerText,
                    ),
                    awaitItem()
                )
            }
        }
    }


    // Case 3:
    // When getUiItems() is called with multiple DocumentIds, one of type MsoMdoc and one of type SD-JWT:
    // One document is fetched successfully,
    // Another document throws an exception from getDocumentById().

    // Case 3 Expected Result:
    // DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success is emitted, with:
    // documentsUi: A list containing only the successfully retrieved document
    // The exception is logged.

    @Test
    fun `Given Case 3, When getUiItems is called, Then Success state with one document UI is returned`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = false)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )

            val mockedPidWithBasicFields = getMockedPidWithBasicFields()
            mockGetDocumentByIdCall(response = mockedPidWithBasicFields)
            mockSdJwtGetDocumentByIdCall(docId = mockedSdJwtPidId, response = null)

            // When
            interactor.getUiItems(
                documentIds = listOf(mockedPidWithBasicFields.id, mockedSdJwtPidId)
            ).runFlowTest {
                // Then
                assertEquals(
                    DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success(
                        documentsUi = listOf(
                            ExpandableListItemUi.NestedListItem(
                                header = ListItemDataUi(
                                    itemId = mockedPidWithBasicFields.id,
                                    mainContentData = ListItemMainContentDataUi.Text(text = mockedPidWithBasicFields.name),
                                    supportingContentData = mockedDocumentSuccessCollapsedSupportingContent,
                                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                                        iconData = AppIcons.KeyboardArrowDown
                                    )
                                ),
                                nestedItems = mockedMdocPidClaims,
                                isExpanded = false
                            )
                        ),
                        headerConfig = ContentHeaderConfig(
                            description = mockedSuccessDescription,
                            relyingPartyData = RelyingPartyDataUi(
                                logo = null,
                                isVerified = true,
                                name = mockedIssuerName,
                                uniqueId = null,
                                description = null,
                            )
                        ),
                        bannerText = mockedIssuanceSuccessBannerText,
                    ),
                    awaitItem()
                )
                verify(logController).e(
                    eq("DocumentIssuanceSuccessInteractorImpl"),
                    any<NullPointerException>()
                )
            }
        }
    }

    // Case 4:
    // When getUiItems() is called with multiple DocumentIds,
    // and all calls to walletCoreDocumentsController.getDocumentById() throw exceptions.

    // Case 4 Expected Result:
    // DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success is emitted, with:
    // documentsUi: An empty list

    @Test
    fun `Given Case 4, When getUiItems is called, Then Success state with empty list is returned`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = true)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )
            mockGetDocumentByIdCall(response = null)
            mockSdJwtGetDocumentByIdCall(docId = mockedSdJwtPidId, response = null)

            // When
            interactor.getUiItems(
                documentIds = listOf(getMockedMdlWithBasicFields().id, mockedSdJwtPidId)
            ).runFlowTest {
                // Then
                assertEquals(
                    DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success(
                        documentsUi = listOf(),
                        headerConfig = ContentHeaderConfig(
                            description = mockedErrorDescription,
                            relyingPartyData = RelyingPartyDataUi(
                                logo = null,
                                isVerified = false,
                                name = mockedIssuerName,
                                uniqueId = null,
                                description = null,
                            )
                        ),
                        bannerText = mockedIssuanceSuccessBannerText,
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 5:
    // When getUiItems() is called with an empty list.

    // Case 5 Expected Result:
    // DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success is emitted, with:
    // documentsUi: An empty list

    @Test
    fun `Given Case 5, When getUiItems is called, Then Success state with empty list is returned`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = true)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )
            mockGetDocumentByIdCall(response = null)
            mockSdJwtGetDocumentByIdCall(docId = mockedSdJwtPidId, response = null)

            // When
            interactor.getUiItems(
                documentIds = listOf()
            ).runFlowTest {
                // Then
                assertEquals(
                    DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success(
                        documentsUi = listOf(),
                        headerConfig = ContentHeaderConfig(
                            description = mockedErrorDescription,
                            relyingPartyData = RelyingPartyDataUi(
                                logo = null,
                                isVerified = false,
                                name = mockedIssuerName,
                                uniqueId = null,
                                description = null,
                            )
                        ),
                        bannerText = mockedIssuanceSuccessBannerText,
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 6:
    // When getUiItems() is called with documents that are successfully fetched.

    // Case 6 Expected Result:
    // DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success is emitted, with:
    // documentsUi: A list of all successfully fetched documents.

    @Test
    fun `Given Case 6, When getUiItems is called, Then Success state with full document UI list is returned`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = false)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )

            val mockedPidWithBasicFields = getMockedPidWithBasicFields()
            mockGetDocumentByIdCall(response = mockedPidWithBasicFields)

            val mockedSdJwtPidWithBasicFields = getMockedSdJwtPidWithBasicFields()
            mockSdJwtGetDocumentByIdCall(
                docId = mockedSdJwtPidId,
                response = mockedSdJwtPidWithBasicFields
            )

            // When
            interactor.getUiItems(
                documentIds = listOf(mockedPidId, mockedSdJwtPidId)
            ).runFlowTest {
                // Then
                assertEquals(
                    DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success(
                        headerConfig = ContentHeaderConfig(
                            description = mockedSuccessDescription,
                            relyingPartyData = RelyingPartyDataUi(
                                logo = null,
                                isVerified = true,
                                name = mockedIssuerName,
                                uniqueId = null,
                                description = null,
                            )
                        ),
                        documentsUi = listOf(
                            ExpandableListItemUi.NestedListItem(
                                header = ListItemDataUi(
                                    itemId = mockedPidId,
                                    mainContentData = ListItemMainContentDataUi.Text(text = mockedPidWithBasicFields.name),
                                    supportingContentData = mockedDocumentSuccessCollapsedSupportingContent,
                                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                                        iconData = AppIcons.KeyboardArrowDown
                                    )
                                ),
                                nestedItems = mockedMdocPidClaims,
                                isExpanded = false
                            ),
                            ExpandableListItemUi.NestedListItem(
                                header = ListItemDataUi(
                                    itemId = mockedSdJwtPidId,
                                    mainContentData = ListItemMainContentDataUi.Text(text = mockedSdJwtPidWithBasicFields.name),
                                    supportingContentData = mockedDocumentSuccessCollapsedSupportingContent,
                                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                                        iconData = AppIcons.KeyboardArrowDown
                                    )
                                ),
                                nestedItems = mockedSdJwtPidClaims,
                                isExpanded = false
                            )
                        ),
                        bannerText = mockedIssuanceSuccessBannerText,
                    ),
                    awaitItem()
                )
                verify(resourceProvider, times(1)).getLocale()
            }
        }
    }

    // Case 7:
    // When getUiItems() is called, and an unexpected exception occurs during the process

    // Case 7 Expected Result:
    // DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Failed is emitted, containing:
    // errorMessage: The localized message from the thrown exception.

    @Test
    fun `Given Case 7, When getUiItems is called, Then Failure state is returned`() {
        coroutineRule.runTest {
            // Given
            val specificErrorMessage = "Document retrieval failed!"
            val expectedException = RuntimeException(specificErrorMessage)
            whenever(resourceProvider.getLocale()).thenThrow(expectedException)

            // When
            interactor.getUiItems(
                documentIds = listOf(mockedPidId, mockedSdJwtPidId)
            ).runFlowTest {
                // Then
                assertEquals(
                    DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Failed(
                        errorMessage = expectedException.localizedMessage!!
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 7B:
    // Same as Case 7 but the thrown exception has no message, so the generic error is used.
    @Test
    fun `Given Case 7B, When getUiItems is called with no-message exception, Then Failure with generic error is returned`() {
        coroutineRule.runTest {
            // Given
            whenever(resourceProvider.getLocale()).thenThrow(RuntimeException())

            // When
            interactor.getUiItems(
                documentIds = listOf(mockedPidId)
            ).runFlowTest {
                // Then
                assertEquals(
                    DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Failed(
                        errorMessage = mockedGenericErrorMessage
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 8:
    // When getUiItems() is called with a list containing one DocumentId with valid metadata:
    // walletCoreDocumentsController.getDocumentById() returns a valid IssuedDocument,
    // The document has issuer metadata (name and logo) and valid claims.

    //  Case 8 Expected Result:
    // 	DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success is emitted, with:
    // 	documentsUi: A list containing one ExpandableListItemUi.NestedListItem with document name and mapped claims,
    // 	headerConfig: Includes the issuer’s name and logo.

    @Test
    fun `Given Case 8, When getUiItems is called, Then Success state is returned`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = false)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )

            val mockedPidWithBasicFieldsAndMetadata = getMockedPidWithBasicFieldsAndMetadata()
            mockGetDocumentByIdCall(response = mockedPidWithBasicFieldsAndMetadata)
            whenever(
                walletCoreDocumentsController.getIssuerLogo(
                    mockedPidWithBasicFieldsAndMetadata,
                    mockedDefaultLocale
                )
            )
                .thenReturn(URI.create(mockedIssuerLogo))

            // When
            interactor.getUiItems(
                documentIds = listOf(mockedPidId)
            ).runFlowTest {
                // Then
                assertEquals(
                    DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success(
                        documentsUi = listOf(
                            ExpandableListItemUi.NestedListItem(
                                header = ListItemDataUi(
                                    itemId = mockedPidId,
                                    mainContentData = ListItemMainContentDataUi.Text(text = mockedPidWithBasicFieldsAndMetadata.name),
                                    supportingContentData = mockedDocumentSuccessCollapsedSupportingContent,
                                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                                        iconData = AppIcons.KeyboardArrowDown
                                    )
                                ),
                                nestedItems = mockedMdocPidClaims,
                                isExpanded = false
                            )
                        ),
                        headerConfig = ContentHeaderConfig(
                            description = mockedSuccessDescription,
                            relyingPartyData = RelyingPartyDataUi(
                                logo = URI.create(mockedIssuerLogo),
                                isVerified = true,
                                name = mockedIssuerName,
                                uniqueId = null,
                                description = null,
                            )
                        ),
                        bannerText = mockedIssuanceSuccessBannerText,
                    ),
                    awaitItem()
                )
            }
        }
    }

    /**
     * Case 9:
     * 1. The issued mDL contains an address and driving privileges.
     * 2. The language changes from English to Greek between calls to getUiItems.
     *
     * Case 9 Expected Result:
     * The localized groups reverse their order and each retains its original ID.
     */
    @Test
    fun `Given an issued mDL, When the language changes, Then groups sort by their new titles and keep their IDs`() {
        coroutineRule.runTest {
            // Given
            val mdl = mockedMdlWithDrivingPrivileges()
            mockGetDocumentByIdCall(response = mdl)
            mockHeaderConfigDescription(isErrorCase = false)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )
            lateinit var englishGroupIds: List<String>

            // When
            interactor.getUiItems(documentIds = listOf(mdl.id)).runFlowTest {
                // Then
                val result =
                    awaitItem() as DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success
                val document = result.documentsUi.single()
                assertEquals(mdl.id, document.header.itemId)
                assertEquals(
                    listOf(
                        ListItemMainContentDataUi.Text("Address"),
                        ListItemMainContentDataUi.Text("Driving privileges"),
                    ),
                    document.nestedItems.map { group -> group.header.mainContentData },
                )
                englishGroupIds = document.nestedItems.map { group -> group.header.itemId }
                assertEquals(2, englishGroupIds.distinct().size)
            }

            // When
            whenever(resourceProvider.getLocale()).thenReturn(Locale.forLanguageTag("el-GR"))
            interactor.getUiItems(documentIds = listOf(mdl.id)).runFlowTest {
                // Then
                val result =
                    awaitItem() as DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success
                val document = result.documentsUi.single()
                assertEquals(mdl.id, document.header.itemId)
                assertEquals(
                    listOf(
                        ListItemMainContentDataUi.Text("Κατηγορίες"),
                        ListItemMainContentDataUi.Text("Τόπος κατοικίας"),
                    ),
                    document.nestedItems.map { group -> group.header.mainContentData },
                )
                assertEquals(
                    englishGroupIds.reversed(),
                    document.nestedItems.map { group -> group.header.itemId },
                )
            }
        }
    }

    @Test
    fun `Given the issuer was not trusted, When getUiItems is called, Then the document is marked and the header is not verified`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = false)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockIssuerTrustNotConfirmedString()

            val mockedPidWithBasicFields = getMockedPidWithBasicFields()
            mockGetDocumentByIdCall(response = mockedPidWithBasicFields)
            mockGetIssuerTrustVerdictCall(response = IssuerTrustVerdictDomain.NOT_TRUSTED)

            // When
            interactor.getUiItems(
                documentIds = listOf(mockedPidId)
            ).runFlowTest {
                // Then
                assertEquals(
                    DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success(
                        documentsUi = listOf(
                            ExpandableListItemUi.NestedListItem(
                                header = ListItemDataUi(
                                    itemId = mockedPidId,
                                    mainContentData = ListItemMainContentDataUi.Text(text = mockedPidWithBasicFields.name),
                                    supportingContentData = mockedIssuerTrustNotConfirmedSupportingContent,
                                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                                        iconData = AppIcons.KeyboardArrowDown
                                    )
                                ),
                                nestedItems = mockedMdocPidClaims,
                                isExpanded = false
                            )
                        ),
                        headerConfig = ContentHeaderConfig(
                            description = mockedSuccessDescription,
                            relyingPartyData = RelyingPartyDataUi(
                                logo = null,
                                isVerified = false,
                                name = mockedIssuerName,
                                uniqueId = null,
                                description = null,
                            )
                        ),
                        bannerText = mockedIssuanceSuccessBannerText,
                    ),
                    awaitItem()
                )
            }
        }
    }

    @Test
    fun `Given the stored issuer trust cannot be read, When getUiItems is called, Then the document is shown and the failure is logged`() {
        coroutineRule.runTest {
            // Given
            val error = IllegalStateException("unreadable")
            mockHeaderConfigDescription(isErrorCase = false)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )
            whenever(resourceProvider.getString(R.string.generic_issuer_verification_unavailable))
                .thenReturn("")
            mockGetDocumentByIdCall(response = getMockedPidWithBasicFields())
            whenever(walletCoreDocumentsController.getIssuerTrustVerdict(mockedPidId))
                .thenThrow(error)

            // When
            interactor.getUiItems(documentIds = listOf(mockedPidId)).runFlowTest {
                // Then
                val result =
                    awaitItem() as DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success
                assertEquals(1, result.documentsUi.size)
                verify(logController).e("DocumentIssuanceSuccessInteractorImpl", error)
            }
        }
    }

    @Test
    fun `Given one of two documents is deferred, When getUiItems is called, Then only the issued one is shown and no failure is logged`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = false)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )
            mockGetDocumentByIdCall(response = getMockedPidWithBasicFields())
            whenever(walletCoreDocumentsController.getDocumentById(mockedSdJwtPidId))
                .thenReturn(mock<DeferredDocument>())

            // When
            interactor.getUiItems(
                documentIds = listOf(mockedSdJwtPidId, mockedPidId)
            ).runFlowTest {
                // Then
                val result =
                    awaitItem() as DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success
                assertEquals(listOf(mockedPidId), result.documentsUi.map { it.header.itemId })
                verifyNoInteractions(logController)
            }
        }
    }

    @Test
    fun `Given the work is cancelled, When getUiItems is called, Then no failure is logged`() {
        coroutineRule.runTest {
            // Given
            mockGetDocumentByIdCall(response = getMockedPidWithBasicFields())
            whenever(walletCoreDocumentsController.getIssuerTrustVerdict(mockedPidId))
                .thenAnswer { throw CancellationException("stopped") }

            // When
            interactor.getUiItems(documentIds = listOf(mockedPidId)).runFlowTest {
                awaitItem()
            }

            // Then
            verifyNoInteractions(logController)
        }
    }

    @Test
    fun `Given one of two issuers was not trusted, When getUiItems is called, Then only that document is marked and the header is not verified`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = false)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )
            mockIssuerTrustNotConfirmedString()

            val mockedPidWithBasicFields = getMockedPidWithBasicFields()
            mockGetDocumentByIdCall(response = mockedPidWithBasicFields)

            val mockedSdJwtPidWithBasicFields = getMockedSdJwtPidWithBasicFields()
            mockSdJwtGetDocumentByIdCall(
                docId = mockedSdJwtPidId,
                response = mockedSdJwtPidWithBasicFields
            )
            mockGetIssuerTrustVerdictCall(
                documentId = mockedSdJwtPidId,
                response = IssuerTrustVerdictDomain.NOT_TRUSTED,
            )

            // When
            interactor.getUiItems(
                documentIds = listOf(mockedPidId, mockedSdJwtPidId)
            ).runFlowTest {
                // Then
                val success =
                    awaitItem() as DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success

                assertEquals(
                    listOf(
                        mockedDocumentSuccessCollapsedSupportingContent,
                        mockedIssuerTrustNotConfirmedSupportingContent,
                    ),
                    success.documentsUi.map { it.header.supportingContentData }
                )
                assertEquals(false, success.headerConfig.relyingPartyData?.isVerified)
            }
        }
    }

    // Case 12:
    // 1. The PID was issued, but the Photo ID and mDL failed.
    // 2. Only the mDL has a Greek translation.
    //
    // Case 12 Expected Result:
    // The warning follows the current language and preserves the other name and its position.
    @Test
    fun `Given partial issuance, When the language changes, Then the warning uses the available translations`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = false)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )
            mockGetDocumentByIdCall(response = getMockedPidWithBasicFields())
            val notIssuedDocuments = listOf(mockedPhotoIdLabel, mockedMdlLabel)
            val englishWarning = mockNotIssuedWarning(mockedMdlDocName)
            val greekWarning = mockNotIssuedWarning(mockedGreekMdlName)

            listOf(
                mockedDefaultLocale to englishWarning,
                Locale.forLanguageTag("el-GR") to greekWarning,
                mockedDefaultLocale to englishWarning,
            ).forEach { (locale, expectedWarning) ->
                // When
                whenever(resourceProvider.getLocale()).thenReturn(locale)
                interactor.getUiItems(
                    documentIds = listOf(mockedPidId),
                    notIssuedDocuments = notIssuedDocuments,
                ).runFlowTest {
                    // Then
                    val success =
                        awaitItem() as DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success
                    assertEquals(mockedPidId, success.documentsUi.single().header.itemId)
                    assertEquals(expectedWarning, success.warningText)
                }
            }
        }
    }

    @Test
    fun `Given every document was issued, When getUiItems is called, Then the success state has no warning`() {
        coroutineRule.runTest {
            // Given
            mockHeaderConfigDescription(isErrorCase = true)
            mockTransformToDocumentDetailsDomainStrings(resourceProvider)
            mockGetUiItemsStrings(
                resourceProvider = resourceProvider,
                supportingText = mockedDocumentSuccessCollapsedSupportingText,
            )
            mockGetDocumentByIdCall(response = null)

            // When
            interactor.getUiItems(
                documentIds = listOf(),
                notIssuedDocuments = listOf(),
            ).runFlowTest {
                // Then
                val success =
                    awaitItem() as DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success

                assertNull(success.warningText)
            }
        }
    }

    //endregion

    //region Mock Calls

    private fun mockNotIssuedWarning(mdlName: String): String {
        val names = "$mockedPhotoIdDocName, $mdlName"
        val warning = "These documents were not added to your wallet: $names."
        whenever(resourceProvider.getString(R.string.issuance_success_not_issued_text, names))
            .thenReturn(warning)
        return warning
    }

    private fun mockHeaderConfigDescription(
        isErrorCase: Boolean
    ) {
        val description = if (isErrorCase) mockedErrorDescription else mockedSuccessDescription

        if (isErrorCase) {
            whenever(resourceProvider.getString(R.string.issuance_success_header_description_when_error))
                .thenReturn(description)
        } else {
            whenever(resourceProvider.getString(R.string.issuance_success_header_description))
                .thenReturn(description)
        }

        whenever(resourceProvider.getString(R.string.issuance_success_banner_text))
            .thenReturn(mockedIssuanceSuccessBannerText)
    }

    private fun mockGetDocumentByIdCall(response: IssuedDocument?) {
        whenever(walletCoreDocumentsController.getDocumentById(anyString()))
            .thenReturn(response)
    }

    private fun mockSdJwtGetDocumentByIdCall(docId: String, response: IssuedDocument?) {
        whenever(walletCoreDocumentsController.getDocumentById(docId))
            .thenReturn(response)
    }

    private suspend fun mockGetIssuerTrustVerdictCall(response: IssuerTrustVerdictDomain?) {
        whenever(walletCoreDocumentsController.getIssuerTrustVerdict(anyString()))
            .thenReturn(response)
    }

    private suspend fun mockGetIssuerTrustVerdictCall(
        documentId: String,
        response: IssuerTrustVerdictDomain?,
    ) {
        whenever(walletCoreDocumentsController.getIssuerTrustVerdict(documentId))
            .thenReturn(response)
    }

    private fun mockIssuerTrustNotConfirmedString() {
        whenever(resourceProvider.getString(R.string.generic_issuer_trust_not_confirmed))
            .thenReturn(mockedIssuerTrustNotConfirmedText)
    }

    //endregion

    //region Mocked objects needed for tests.
    private val mockedDocumentSuccessCollapsedSupportingContent =
        ListItemSupportingContentDataUi.Text(
            text = mockedDocumentSuccessCollapsedSupportingText,
        )

    private val mockedIssuerTrustNotConfirmedText = "Issuer trust not confirmed"

    private val mockedIssuerTrustNotConfirmedSupportingContent =
        ListItemSupportingContentDataUi.Text(
            text = mockedIssuerTrustNotConfirmedText,
            textColorKey = ThemeColorKey.Warning,
        )
    //endregion
}