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

package eu.europa.ec.presentationfeature.interactor

import android.content.Intent
import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.controller.WalletCorePresentationController
import eu.europa.ec.corelogic.model.ClaimItemId
import eu.europa.ec.corelogic.model.PresentationSelectionDomain
import eu.europa.ec.eudi.wallet.document.format.SdJwtVcData
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockTransformToUiItemsStrings
import eu.europa.ec.testfeature.util.copy
import eu.europa.ec.testfeature.util.getMockedFullMdl
import eu.europa.ec.testfeature.util.getMockedFullPid
import eu.europa.ec.testfeature.util.getMockedPidWithLocalizedMetadata
import eu.europa.ec.testfeature.util.getMockedSdJwtFullPid
import eu.europa.ec.testfeature.util.mockedDocumentSuccessBannerText
import eu.europa.ec.testfeature.util.mockedDocumentSuccessNoClaimsSupportingText
import eu.europa.ec.testfeature.util.mockedExceptionWithMessage
import eu.europa.ec.testfeature.util.mockedExceptionWithNoMessage
import eu.europa.ec.testfeature.util.mockedGenericErrorMessage
import eu.europa.ec.testfeature.util.mockedMdlWithDrivingPrivileges
import eu.europa.ec.testfeature.util.mockedMdocMdlDocType
import eu.europa.ec.testfeature.util.mockedMdocMdlNameSpace
import eu.europa.ec.testfeature.util.mockedMdocPidNameSpace
import eu.europa.ec.testfeature.util.mockedMdocPresentationSelection
import eu.europa.ec.testfeature.util.mockedPidId
import eu.europa.ec.testfeature.util.mockedSdJwtPidFormat
import eu.europa.ec.testfeature.util.mockedSdJwtPidId
import eu.europa.ec.testfeature.util.mockedSdJwtPresentationSelection
import eu.europa.ec.testfeature.util.mockedUserImageClaimKeys
import eu.europa.ec.testfeature.util.mockedVerifierName
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemLeadingContentDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.RelyingPartyDataUi
import eu.europa.ec.uilogic.component.content.ContentHeaderConfig
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import eu.europa.ec.uilogic.config.ConfigUILogic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.net.URI
import java.util.Locale

class TestPresentationSuccessInteractor {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var walletCoreDocumentsController: WalletCoreDocumentsController

    @Mock
    private lateinit var walletCorePresentationController: WalletCorePresentationController

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var configUILogic: ConfigUILogic

    @Mock
    private lateinit var logController: LogController

    @Mock
    private lateinit var pendingIntent: Intent

    private lateinit var interactor: PresentationSuccessInteractor

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(configUILogic.userImageClaimKeys).thenReturn(mockedUserImageClaimKeys)

        interactor = PresentationSuccessInteractorImpl(
            walletCoreDocumentsController = walletCoreDocumentsController,
            resourceProvider = resourceProvider,
            walletCorePresentationController = walletCorePresentationController,
            configUILogic = configUILogic,
            logController = logController,
        )

        whenever(resourceProvider.genericErrorMessage()).thenReturn(mockedGenericErrorMessage)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region initiatorRoute
    @Test
    fun `Given an initiatorRoute on the controller, When initiatorRoute is accessed, Then walletCorePresentationController#initiatorRoute is returned`() {
        // Given
        whenever(walletCorePresentationController.initiatorRoute).thenReturn(mockedInitiatorRoute)

        // When
        val result = interactor.initiatorRoute

        // Then
        assertEquals(mockedInitiatorRoute, result)
    }
    //endregion

    //region redirectUri
    @Test
    fun `Given a redirectUri on the controller, When redirectUri is accessed, Then walletCorePresentationController#redirectUri is returned`() {
        // Given
        val expectedUri = URI(mockedRedirectUriString)
        whenever(walletCorePresentationController.redirectUri).thenReturn(expectedUri)

        // When
        val result = interactor.redirectUri

        // Then
        assertEquals(expectedUri, result)
    }
    //endregion

    //region getPendingIntent
    @Test
    fun `Given a pendingIntent on the controller, When getPendingIntent is called, Then walletCorePresentationController#pendingIntent is returned`() {
        // Given
        whenever(walletCorePresentationController.pendingIntent).thenReturn(pendingIntent)

        // When
        val result = interactor.getPendingIntent()

        // Then
        assertEquals(pendingIntent, result)
    }
    //endregion

    //region stopPresentation
    @Test
    fun `Given a presentation controller, When stopPresentation is called, Then walletCorePresentationController#stopPresentation is invoked`() {
        // When
        interactor.stopPresentation()

        // Then
        verify(walletCorePresentationController, times(1)).stopPresentation()
    }
    //endregion

    //region setScopeId
    @Test
    fun `Given a scopeId, When setScopeId is called, Then presentationScopeId is set to the provided scopeId`() {
        // Given
        val mockScopeId = "mockScopeId"

        // When
        interactor.setScopeId(mockScopeId)

        // Then
        assertEquals(mockScopeId, interactor.presentationScopeId)
    }
    //endregion

    //region constructor default
    // the null-controller default: construction must not trigger the lazy Koin lookup
    @Test
    fun `Given no walletCorePresentationController, When the interactor is constructed, Then the default presentation scope id is used`() {
        // When
        val newInteractor = PresentationSuccessInteractorImpl(
            walletCoreDocumentsController = walletCoreDocumentsController,
            resourceProvider = resourceProvider,
            configUILogic = configUILogic,
            logController = logController,
        )

        // Then
        assertEquals("DefaultPresentationScopeId", newInteractor.presentationScopeId)
    }
    //endregion

    //region getUiItems

    // Case 1:
    // 1. walletCorePresentationController.disclosedDocuments returns null.
    // 2. walletCorePresentationController.verifierName returns null.
    // 3. walletCorePresentationController.verifierIsFullyVerified returns null
    //    (the `== true` check will evaluate to false, so isVerified is false).

    // Case 1 Expected Result:
    // Success state with:
    //  - an empty documentsUi list,
    //  - headerConfig whose description is the error-case string,
    //  - relyingPartyData with the default name and isVerified = false.
    @Test
    fun `Given Case 1, When getUiItems is called, Then Case 1 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            whenever(walletCorePresentationController.disclosedDocuments).thenReturn(null)
            whenever(walletCorePresentationController.verifierName).thenReturn(null)
            whenever(walletCorePresentationController.verifierIsFullyVerified).thenReturn(null)
            mockSuccessHeaderStrings()

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val expectedResult = PresentationSuccessInteractorGetUiItemsPartialState.Success(
                    documentsUi = emptyList(),
                    headerConfig = ContentHeaderConfig(
                        description = mockedErrorDescription,
                        relyingPartyData = RelyingPartyDataUi(
                            logo = null,
                            isVerified = false,
                            name = mockedDefaultRelyingPartyName,
                            uniqueId = null,
                            description = null,
                        )
                    ),
                    bannerText = mockedDocumentSuccessBannerText,
                )
                assertEquals(expectedResult, awaitItem())
            }
        }
    }

    // Case 2:
    // 1. A PID and an mDL are disclosed together. The PID lacks a Greek family name.
    // 2. The locale provider returns Greek on its first call and English on subsequent calls.
    // 3. walletCorePresentationController.verifierName returns a non-empty name.
    // 4. walletCorePresentationController.verifierIsFullyVerified returns true.

    // Case 2 Expected Result:
    // Success state with:
    //  - both cards using the same Greek locale for sorting and display,
    //  - the PID showing the given name in Greek and the family name in English,
    //  - headerConfig whose description is the standard string,
    //  - relyingPartyData with the verifier's name and isVerified = true.
    @Test
    fun `Given Case 2, When getUiItems is called, Then Case 2 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val pid = getMockedPidWithLocalizedMetadata()
            val pidSelection = mockedMdocPresentationSelection(
                documentId = mockedPidId,
                namespace = mockedMdocPidNameSpace,
                dataElements = listOf("given_name", "family_name"),
            )
            val mdlSelection = mockMdlSelectionWithDrivingPrivileges()

            whenever(walletCorePresentationController.disclosedDocuments)
                .thenReturn(mutableListOf(pidSelection, mdlSelection))
            whenever(walletCoreDocumentsController.getDocumentById(documentId = mockedPidId))
                .thenReturn(pid)
            whenever(walletCorePresentationController.verifierName).thenReturn(mockedVerifierName)
            whenever(walletCorePresentationController.verifierIsFullyVerified).thenReturn(true)
            mockSuccessHeaderStrings()
            mockTransformToUiItemsStrings(resourceProvider)
            whenever(resourceProvider.getLocale()).thenReturn(
                Locale.forLanguageTag("el-GR"),
                Locale.ENGLISH
            )

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val result = awaitItem()
                assertTrue(result is PresentationSuccessInteractorGetUiItemsPartialState.Success)
                result as PresentationSuccessInteractorGetUiItemsPartialState.Success

                verify(resourceProvider, times(1)).getLocale()
                assertEquals(2, result.documentsUi.size)
                val docUi = result.documentsUi.first()
                assertEquals(
                    ClaimItemId.DocumentHeader(
                        docId = mockedPidId,
                        queryId = null
                    ).encode(),
                    docUi.header.itemId
                )
                assertEquals(
                    ListItemMainContentDataUi.Text(text = "Ταυτότητα"),
                    docUi.header.mainContentData
                )
                assertEquals(
                    ListItemSupportingContentDataUi.Text(
                        text = mockedDocumentSupportingText,
                    ),
                    docUi.header.supportingContentData
                )
                assertEquals(
                    ListItemTrailingContentDataUi.Icon(iconData = AppIcons.KeyboardArrowDown),
                    docUi.header.trailingContentData
                )
                assertEquals(false, docUi.isExpanded)
                assertEquals(
                    listOf("Family name", "Όνομα"),
                    docUi.nestedItems.map { item -> item.header.overlineText },
                )
                assertEquals(
                    listOf(
                        ListItemMainContentDataUi.Text("Κατηγορίες"),
                        ListItemMainContentDataUi.Text("Τόπος κατοικίας"),
                    ),
                    result.documentsUi.last().nestedItems.map { group -> group.header.mainContentData },
                )

                assertEquals(
                    ContentHeaderConfig(
                        description = mockedNormalDescription,
                        relyingPartyData = RelyingPartyDataUi(
                            logo = null,
                            isVerified = true,
                            name = mockedVerifierName,
                            uniqueId = null,
                            description = null,
                        )
                    ),
                    result.headerConfig
                )
            }
        }
    }

    // Case 3:
    // 1. walletCorePresentationController.disclosedDocuments returns a list with one DisclosedDocument
    //    whose only claim the document does not have (so transformPathsToDomainClaims yields no
    //    claims and the document is not added to documentsUi).
    // 2. walletCoreDocumentsController.getDocumentById returns the mocked PID IssuedDocument.

    // Case 3 Expected Result:
    // Success state with:
    //  - an empty documentsUi list,
    //  - headerConfig whose description is the error-case string.
    @Test
    fun `Given Case 3, When getUiItems is called, Then Case 3 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val pid = getMockedFullPid()
            val disclosedDocument = mockedMdocPresentationSelection(
                documentId = mockedPidId,
                namespace = mockedMdocPidNameSpace,
                dataElements = listOf("not_stored"),
            )

            whenever(walletCorePresentationController.disclosedDocuments)
                .thenReturn(mutableListOf(disclosedDocument))
            whenever(walletCoreDocumentsController.getDocumentById(documentId = mockedPidId))
                .thenReturn(pid)
            whenever(walletCorePresentationController.verifierName).thenReturn(mockedVerifierName)
            whenever(walletCorePresentationController.verifierIsFullyVerified).thenReturn(true)
            mockSuccessHeaderStrings()

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val expectedResult = PresentationSuccessInteractorGetUiItemsPartialState.Success(
                    documentsUi = emptyList(),
                    headerConfig = ContentHeaderConfig(
                        description = mockedErrorDescription,
                        relyingPartyData = RelyingPartyDataUi(
                            logo = null,
                            isVerified = true,
                            name = mockedVerifierName,
                            uniqueId = null,
                            description = null,
                        )
                    ),
                    bannerText = mockedDocumentSuccessBannerText,
                )
                assertEquals(expectedResult, awaitItem())
            }
        }
    }

    /**
     * A document shared without claims, because the request named only its type, has a card, and
     * the header announces it.
     */
    @Test
    fun `Given a document shared without claims, When getUiItems is called, Then its card has no details`() {
        coroutineRule.runTest {
            // Given
            mockTransformToUiItemsStrings(resourceProvider)
            val disclosedDocument = mockedMdocPresentationSelection(
                documentId = mockedPidId,
                namespace = mockedMdocPidNameSpace,
                dataElements = emptyList(),
            )
            val pid = getMockedFullPid()
            whenever(walletCorePresentationController.disclosedDocuments)
                .thenReturn(mutableListOf(disclosedDocument))
            whenever(walletCoreDocumentsController.getDocumentById(documentId = mockedPidId))
                .thenReturn(pid)
            whenever(walletCorePresentationController.verifierName).thenReturn(mockedVerifierName)
            whenever(walletCorePresentationController.verifierIsFullyVerified).thenReturn(true)
            mockSuccessHeaderStrings()

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val result =
                    awaitItem() as PresentationSuccessInteractorGetUiItemsPartialState.Success
                val documentUi = result.documentsUi.single()
                assertEquals(
                    ListItemSupportingContentDataUi.Text(
                        text = mockedDocumentSuccessNoClaimsSupportingText,
                    ),
                    documentUi.header.supportingContentData,
                )
                assertTrue(documentUi.nestedItems.isEmpty())
                assertEquals(mockedNormalDescription, result.headerConfig.description)
            }
        }
    }

    // Case 4:
    // 1. walletCorePresentationController.disclosedDocuments returns a list with one DisclosedDocument.
    // 2. walletCoreDocumentsController.getDocumentById throws (so the per-document try/catch is exercised
    //    and the document is skipped).

    // Case 4 Expected Result:
    // Success state with:
    //  - an empty documentsUi list,
    //  - headerConfig whose description is the error-case string.
    // The exception is logged.
    @Test
    fun `Given Case 4, When getUiItems is called, Then Case 4 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val disclosedDocument = mockedMdocPresentationSelection(
                documentId = mockedPidId,
                namespace = mockedMdocPidNameSpace,
                dataElements = listOf("family_name"),
            )

            whenever(walletCorePresentationController.disclosedDocuments)
                .thenReturn(mutableListOf(disclosedDocument))
            whenever(walletCoreDocumentsController.getDocumentById(documentId = mockedPidId))
                .thenThrow(mockedExceptionWithMessage)
            whenever(walletCorePresentationController.verifierName).thenReturn(mockedVerifierName)
            whenever(walletCorePresentationController.verifierIsFullyVerified).thenReturn(false)
            mockSuccessHeaderStrings()

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val expectedResult = PresentationSuccessInteractorGetUiItemsPartialState.Success(
                    documentsUi = emptyList(),
                    headerConfig = ContentHeaderConfig(
                        description = mockedErrorDescription,
                        relyingPartyData = RelyingPartyDataUi(
                            logo = null,
                            isVerified = false,
                            name = mockedVerifierName,
                            uniqueId = null,
                            description = null,
                        )
                    ),
                    bannerText = mockedDocumentSuccessBannerText,
                )
                assertEquals(expectedResult, awaitItem())
                verify(logController).e(
                    "PresentationSuccessInteractorImpl",
                    mockedExceptionWithMessage
                )
            }
        }
    }

    // Case 5:
    // 1. The outer Flow body throws an exception with a localized message
    //    (here, walletCorePresentationController.verifierName access throws).

    // Case 5 Expected Result:
    // Failed state with the thrown exception's localized message.
    @Test
    fun `Given Case 5, When getUiItems is called, Then Case 5 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            whenever(walletCorePresentationController.disclosedDocuments).thenReturn(null)
            whenever(walletCorePresentationController.verifierIsFullyVerified).thenReturn(false)
            whenever(walletCorePresentationController.verifierName)
                .thenThrow(mockedExceptionWithMessage)

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val expectedResult = PresentationSuccessInteractorGetUiItemsPartialState.Failed(
                    errorMessage = mockedExceptionWithMessage.localizedMessage!!
                )
                assertEquals(expectedResult, awaitItem())
            }
        }
    }

    // Case 6:
    // 1. The outer Flow body throws an exception with no message.

    // Case 6 Expected Result:
    // Failed state with the generic error message.
    @Test
    fun `Given Case 6, When getUiItems is called, Then Case 6 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            whenever(walletCorePresentationController.disclosedDocuments).thenReturn(null)
            whenever(walletCorePresentationController.verifierIsFullyVerified).thenReturn(false)
            whenever(walletCorePresentationController.verifierName)
                .thenThrow(mockedExceptionWithNoMessage)

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val expectedResult = PresentationSuccessInteractorGetUiItemsPartialState.Failed(
                    errorMessage = mockedGenericErrorMessage
                )
                assertEquals(expectedResult, awaitItem())
            }
        }
    }

    // Case 7:
    // 1. walletCorePresentationController.disclosedDocuments returns two selections for the
    //    SAME physical document, originating from two different DCQL queries.
    // 2. walletCoreDocumentsController.getDocumentById returns the mocked PID for both.

    // Case 7 Expected Result:
    // Success state with two documentsUi cards whose header item ids are distinct —
    // identity is (docId, queryId), so expand/collapse state cannot couple across the two cards.
    @Test
    fun `Given Case 7, When getUiItems is called, Then two same-document cards get distinct header ids`() {
        coroutineRule.runTest {
            // Given
            val pid = getMockedFullPid()
            val selectionQuery1 = mockedMdocPresentationSelection(
                documentId = mockedPidId,
                namespace = mockedMdocPidNameSpace,
                dataElements = listOf("family_name"),
                queryId = "query-1",
            )
            val selectionQuery2 = mockedMdocPresentationSelection(
                documentId = mockedPidId,
                namespace = mockedMdocPidNameSpace,
                dataElements = listOf("given_name"),
                queryId = "query-2",
            )

            whenever(walletCorePresentationController.disclosedDocuments)
                .thenReturn(mutableListOf(selectionQuery1, selectionQuery2))
            whenever(walletCoreDocumentsController.getDocumentById(documentId = mockedPidId))
                .thenReturn(pid)
            whenever(walletCorePresentationController.verifierName).thenReturn(mockedVerifierName)
            whenever(walletCorePresentationController.verifierIsFullyVerified).thenReturn(true)
            mockSuccessHeaderStrings()
            mockTransformToUiItemsStrings(resourceProvider)

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val result = awaitItem()
                assertTrue(result is PresentationSuccessInteractorGetUiItemsPartialState.Success)
                result as PresentationSuccessInteractorGetUiItemsPartialState.Success

                assertEquals(2, result.documentsUi.size)
                assertEquals(
                    listOf(
                        ClaimItemId.DocumentHeader(
                            docId = mockedPidId,
                            queryId = "query-1"
                        ).encode(),
                        ClaimItemId.DocumentHeader(
                            docId = mockedPidId,
                            queryId = "query-2"
                        ).encode(),
                    ),
                    result.documentsUi.map { it.header.itemId }
                )
            }
        }
    }

    // Case 8:
    // 1. walletCorePresentationController.disclosedDocuments returns two selections for the
    //    SAME SD-JWT document, originating from two different DCQL queries, both disclosing
    //    the same nested claim (place_of_birth -> locality).
    // 2. walletCoreDocumentsController.getDocumentById returns the mocked SD-JWT PID for both.

    // Case 8 Expected Result:
    // Success state with two documentsUi cards where EVERY rendered item id — card headers,
    // nested group headers AND claim leaves — is unique across the whole screen. Nested ids are
    // (docId, queryId)-scoped, so expanding the place_of_birth group on one card cannot
    // co-expand its twin on the other.
    @Test
    fun `Given Case 8, When getUiItems is called, Then nested item ids are distinct across same-document cards`() {
        coroutineRule.runTest {
            // Given
            val sdJwtPid = getMockedSdJwtFullPid()
            val selectionQuery1 = mockedSdJwtPresentationSelection(
                documentId = mockedSdJwtPidId,
                claimPaths = listOf(listOf("place_of_birth", "locality")),
                queryId = "query-1",
            )
            val selectionQuery2 = mockedSdJwtPresentationSelection(
                documentId = mockedSdJwtPidId,
                claimPaths = listOf(listOf("place_of_birth", "locality")),
                queryId = "query-2",
            )

            whenever(walletCorePresentationController.disclosedDocuments)
                .thenReturn(mutableListOf(selectionQuery1, selectionQuery2))
            whenever(walletCoreDocumentsController.getDocumentById(documentId = mockedSdJwtPidId))
                .thenReturn(sdJwtPid)
            whenever(walletCorePresentationController.verifierName).thenReturn(mockedVerifierName)
            whenever(walletCorePresentationController.verifierIsFullyVerified).thenReturn(true)
            mockSuccessHeaderStrings()
            mockTransformToUiItemsStrings(resourceProvider)

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val result = awaitItem()
                assertTrue(result is PresentationSuccessInteractorGetUiItemsPartialState.Success)
                result as PresentationSuccessInteractorGetUiItemsPartialState.Success

                assertEquals(2, result.documentsUi.size)
                result.documentsUi.forEach { docUi ->
                    assertTrue(docUi.nestedItems.isNotEmpty())
                }
                val allItemIds = result.documentsUi.flatMap { collectItemIds(it) }
                assertEquals(allItemIds.size, allItemIds.toSet().size)
            }
        }
    }

    /**
     * Case 9:
     * 1. The disclosed mDL contains an address and driving privileges.
     * 2. The language changes from English to Greek between calls to getUiItems.
     *
     * Case 9 Expected Result:
     * The localized groups reverse their order and each retains its original ID.
     */
    @Test
    fun `Given a disclosed mDL, When the language changes, Then groups sort by their new titles and keep their IDs`() {
        coroutineRule.runTest {
            // Given
            val mdlSelection = mockMdlSelectionWithDrivingPrivileges()
            whenever(walletCorePresentationController.disclosedDocuments)
                .thenReturn(mutableListOf(mdlSelection))
            mockSuccessHeaderStrings()
            mockTransformToUiItemsStrings(resourceProvider)
            lateinit var englishGroupIds: List<String>

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val result =
                    awaitItem() as PresentationSuccessInteractorGetUiItemsPartialState.Success
                val groups = result.documentsUi.single().nestedItems
                assertEquals(
                    listOf(
                        ListItemMainContentDataUi.Text("Address"),
                        ListItemMainContentDataUi.Text("Driving privileges"),
                    ),
                    groups.map { group -> group.header.mainContentData },
                )
                englishGroupIds = groups.map { group -> group.header.itemId }
                assertEquals(2, englishGroupIds.distinct().size)
            }

            // When
            whenever(resourceProvider.getLocale()).thenReturn(Locale.forLanguageTag("el-GR"))
            interactor.getUiItems().runFlowTest {
                // Then
                val result =
                    awaitItem() as PresentationSuccessInteractorGetUiItemsPartialState.Success
                val groups = result.documentsUi.single().nestedItems
                assertEquals(
                    listOf(
                        ListItemMainContentDataUi.Text("Κατηγορίες"),
                        ListItemMainContentDataUi.Text("Τόπος κατοικίας"),
                    ),
                    groups.map { group -> group.header.mainContentData },
                )
                assertEquals(
                    englishGroupIds.reversed(),
                    groups.map { group -> group.header.itemId })
            }
        }
    }

    /**
     * Case 10:
     * 1. Three documents were shared: one that is no longer stored, one whose data cannot be read
     *    and the mDL.
     *
     * Case 10 Expected Result:
     * Success state with the card of the mDL only, and one logged failure for each other document.
     */
    @Test
    fun `Given shared documents that cannot be shown, When getUiItems is called, Then the others are shown and each failure is logged`() {
        coroutineRule.runTest {
            // Given
            val unreadableSdJwtPid = getMockedSdJwtFullPid().copy(
                data = SdJwtVcData(
                    format = mockedSdJwtPidFormat,
                    issuerMetadata = null,
                    sdJwtVc = "unreadable",
                )
            )
            val mdlSelection = mockMdlSelectionWithDrivingPrivileges()
            whenever(walletCorePresentationController.disclosedDocuments).thenReturn(
                mutableListOf(
                    mockedMdocPresentationSelection(
                        documentId = mockedPidId,
                        namespace = mockedMdocPidNameSpace,
                        dataElements = listOf("family_name"),
                    ),
                    mockedSdJwtPresentationSelection(
                        documentId = mockedSdJwtPidId,
                        claimPaths = listOf(listOf("family_name")),
                    ),
                    mdlSelection,
                )
            )
            whenever(walletCoreDocumentsController.getDocumentById(documentId = mockedPidId))
                .thenReturn(null)
            whenever(walletCoreDocumentsController.getDocumentById(documentId = mockedSdJwtPidId))
                .thenReturn(unreadableSdJwtPid)
            mockSuccessHeaderStrings()
            mockTransformToUiItemsStrings(resourceProvider)

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val result =
                    awaitItem() as PresentationSuccessInteractorGetUiItemsPartialState.Success
                assertEquals(
                    ClaimItemId.DocumentHeader(
                        docId = mdlSelection.documentId,
                        queryId = null,
                    ).encode(),
                    result.documentsUi.single().header.itemId
                )
                assertEquals(mockedNormalDescription, result.headerConfig.description)
                verify(logController, times(2))
                    .e(eq("PresentationSuccessInteractorImpl"), any<Exception>())
            }
        }
    }

    /**
     * Case 11:
     * 1. The disclosed mDL contains the portrait, whose key is in configUILogic.userImageClaimKeys.
     *
     * Case 11 Expected Result:
     * The claim is an image of the holder and not a text.
     */
    @Test
    fun `Given a disclosed portrait, When getUiItems is called, Then it is an image of the holder`() {
        coroutineRule.runTest {
            // Given
            val mdl = getMockedFullMdl()
            val portraitSelection = mockedMdocPresentationSelection(
                documentId = mdl.id,
                docType = mockedMdocMdlDocType,
                namespace = mockedMdocMdlNameSpace,
                dataElements = listOf("portrait"),
            )
            whenever(walletCorePresentationController.disclosedDocuments)
                .thenReturn(mutableListOf(portraitSelection))
            whenever(walletCoreDocumentsController.getDocumentById(documentId = mdl.id))
                .thenReturn(mdl)
            mockSuccessHeaderStrings()
            mockTransformToUiItemsStrings(resourceProvider)

            // When
            interactor.getUiItems().runFlowTest {
                // Then
                val result =
                    awaitItem() as PresentationSuccessInteractorGetUiItemsPartialState.Success
                val portrait = result.documentsUi.single().nestedItems.single().header
                assertTrue(portrait.leadingContentData is ListItemLeadingContentDataUi.UserImage)
                assertEquals(ListItemMainContentDataUi.Text(text = ""), portrait.mainContentData)
            }
        }
    }

    //endregion

    //region helper functions
    /** Collects the item id of [item] and of every item nested under it, depth-first. */
    private fun collectItemIds(item: ExpandableListItemUi): List<String> {
        return when (item) {
            is ExpandableListItemUi.SingleListItem -> listOf(item.header.itemId)

            is ExpandableListItemUi.NestedListItem ->
                listOf(item.header.itemId) + item.nestedItems.flatMap { collectItemIds(it) }
        }
    }

    private suspend fun mockMdlSelectionWithDrivingPrivileges(): PresentationSelectionDomain {
        val mdl = mockedMdlWithDrivingPrivileges()
        whenever(walletCoreDocumentsController.getDocumentById(documentId = mdl.id)).thenReturn(mdl)
        return mockedMdocPresentationSelection(
            documentId = mdl.id,
            docType = mockedMdocMdlDocType,
            namespace = mockedMdocMdlNameSpace,
            dataElements = listOf("address", "driving_privileges"),
        )
    }

    private fun mockSuccessHeaderStrings() {
        whenever(resourceProvider.getString(R.string.document_success_header_description_when_error))
            .thenReturn(mockedErrorDescription)
        whenever(resourceProvider.getString(R.string.document_success_header_description))
            .thenReturn(mockedNormalDescription)
        whenever(resourceProvider.getString(R.string.document_success_relying_party_default_name))
            .thenReturn(mockedDefaultRelyingPartyName)
        whenever(resourceProvider.getString(R.string.document_success_collapsed_supporting_text))
            .thenReturn(mockedDocumentSupportingText)
        whenever(resourceProvider.getString(R.string.document_success_no_claims_supporting_text))
            .thenReturn(mockedDocumentSuccessNoClaimsSupportingText)
        whenever(resourceProvider.getString(R.string.document_success_banner_text))
            .thenReturn(mockedDocumentSuccessBannerText)
    }
    //endregion

    //region mocked objects
    private val mockedInitiatorRoute = "mockedInitiatorRoute"
    private val mockedRedirectUriString = "https://example.com/redirect"
    private val mockedErrorDescription = "Mocked error description"
    private val mockedNormalDescription = "Mocked normal description"
    private val mockedDefaultRelyingPartyName = "Mocked default relying party name"
    private val mockedDocumentSupportingText = "Mocked document supporting text"
    //endregion
}