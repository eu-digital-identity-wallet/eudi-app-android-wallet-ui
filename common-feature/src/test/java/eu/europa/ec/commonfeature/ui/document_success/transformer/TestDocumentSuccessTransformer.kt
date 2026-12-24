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

package eu.europa.ec.commonfeature.ui.document_success.transformer

import eu.europa.ec.corelogic.model.ClaimItemId
import eu.europa.ec.corelogic.model.ClaimPathDomain.Companion.toClaimPathDomain
import eu.europa.ec.corelogic.model.ClaimPathSegment
import eu.europa.ec.corelogic.model.ClaimType
import eu.europa.ec.corelogic.model.PresentationSelectionDomain
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockTransformToUiItemsStrings
import eu.europa.ec.testfeature.util.getMockedFullMdl
import eu.europa.ec.testfeature.util.getMockedFullPid
import eu.europa.ec.testfeature.util.getMockedPidWithLocalizedMetadata
import eu.europa.ec.testfeature.util.getMockedSdJwtFullPid
import eu.europa.ec.testfeature.util.mockedDefaultLocale
import eu.europa.ec.testfeature.util.mockedDocumentSuccessCollapsedSupportingText
import eu.europa.ec.testfeature.util.mockedDocumentSuccessNoClaimsSupportingText
import eu.europa.ec.testfeature.util.mockedMdlId
import eu.europa.ec.testfeature.util.mockedMdlWithDrivingPrivileges
import eu.europa.ec.testfeature.util.mockedMdocMdlDocType
import eu.europa.ec.testfeature.util.mockedMdocMdlNameSpace
import eu.europa.ec.testfeature.util.mockedMdocPidNameSpace
import eu.europa.ec.testfeature.util.mockedMdocPresentationSelection
import eu.europa.ec.testfeature.util.mockedPidDocName
import eu.europa.ec.testfeature.util.mockedPidId
import eu.europa.ec.testfeature.util.mockedRequestId
import eu.europa.ec.testfeature.util.mockedSdJwtPidId
import eu.europa.ec.testfeature.util.mockedSdJwtPresentationSelection
import eu.europa.ec.testfeature.util.mockedUserImageClaimKeys
import eu.europa.ec.testfeature.util.mockedVerifierName
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemLeadingContentDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.RelyingPartyDataUi
import eu.europa.ec.uilogic.component.content.ContentHeaderConfig
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.whenever
import java.util.Locale

class TestDocumentSuccessTransformer {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)

        mockTransformToUiItemsStrings(resourceProvider)
        whenever(resourceProvider.getString(R.string.document_success_collapsed_supporting_text))
            .thenReturn(mockedDocumentSuccessCollapsedSupportingText)
        whenever(resourceProvider.getString(R.string.document_success_no_claims_supporting_text))
            .thenReturn(mockedDocumentSuccessNoClaimsSupportingText)
        whenever(resourceProvider.getString(R.string.document_success_header_description))
            .thenReturn(mockedNormalDescription)
        whenever(
            resourceProvider.getString(R.string.document_success_header_description_when_error)
        )
            .thenReturn(mockedErrorDescription)
        whenever(resourceProvider.getString(R.string.document_success_relying_party_default_name))
            .thenReturn(mockedDefaultRelyingPartyName)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region transformToDocumentUi

    @Test
    fun `Given one disclosed claim, When transformToDocumentUi is called, Then the collapsed card holds that claim only`() {
        coroutineRule.runTest {
            // Given
            val selection = mockedMdocPresentationSelection(
                documentId = mockedPidId,
                namespace = mockedMdocPidNameSpace,
                dataElements = listOf("family_name"),
                queryId = "query-1",
            )

            // When
            val documentUi = transform(document = getMockedFullPid(), selection = selection)

            // Then
            val expectedDocumentUi = ExpandableListItemUi.NestedListItem(
                header = ListItemDataUi(
                    itemId = ClaimItemId.DocumentHeader(
                        docId = mockedPidId,
                        queryId = "query-1",
                    ).encode(),
                    mainContentData = ListItemMainContentDataUi.Text(text = mockedPidDocName),
                    supportingContentData = ListItemSupportingContentDataUi.Text(
                        text = mockedDocumentSuccessCollapsedSupportingText,
                    ),
                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                        iconData = AppIcons.KeyboardArrowDown,
                    ),
                ),
                nestedItems = listOf(
                    ExpandableListItemUi.SingleListItem(
                        header = ListItemDataUi(
                            itemId = ClaimItemId.Claim(
                                docId = mockedPidId,
                                queryId = "query-1",
                                path = selection.selectedClaims.single(),
                            ).encode(),
                            mainContentData = ListItemMainContentDataUi.Text(text = "ANDERSSON"),
                            overlineText = "family_name",
                        ),
                    ),
                ),
                isExpanded = false,
            )
            assertEquals(expectedDocumentUi, documentUi)
        }
    }

    @Test
    fun `Given a disclosed part of an object, When transformToDocumentUi is called, Then the other parts are left out`() {
        coroutineRule.runTest {
            // Given
            val selection = mockedSdJwtPresentationSelection(
                documentId = mockedSdJwtPidId,
                claimPaths = listOf(listOf("place_of_birth", "locality")),
            )

            // When
            val documentUi = transform(document = getMockedSdJwtFullPid(), selection = selection)

            // Then
            assertEquals(listOf("KATRINEHOLM"), documentUi.leafTexts())
        }
    }

    @Test
    fun `Given a disclosed object, When transformToDocumentUi is called, Then each of its parts is shown`() {
        coroutineRule.runTest {
            // Given
            val selection = mockedSdJwtPresentationSelection(
                documentId = mockedSdJwtPidId,
                claimPaths = listOf(listOf("place_of_birth")),
            )

            // When
            val documentUi = transform(document = getMockedSdJwtFullPid(), selection = selection)

            // Then
            assertEquals(setOf("KATRINEHOLM", "SE", "SWEDEN"), documentUi.leafTexts().toSet())
            assertEquals(3, documentUi.leafTexts().size)
        }
    }

    @Test
    fun `Given a wildcard selection, When transformToDocumentUi is called, Then the array elements it matches are shown`() {
        coroutineRule.runTest {
            // Given
            val selection = PresentationSelectionDomain(
                requestId = mockedRequestId,
                documentId = mockedSdJwtPidId,
                credentialId = "$mockedSdJwtPidId-cred",
                queryId = null,
                selectedClaims = setOf(
                    listOf(
                        ClaimPathSegment.Key("nationalities"),
                        ClaimPathSegment.AllElements,
                    ).toClaimPathDomain(ClaimType.SdJwtVc)
                ),
            )

            // When
            val documentUi = transform(document = getMockedSdJwtFullPid(), selection = selection)

            // Then
            assertEquals(listOf("SE"), documentUi.leafTexts())
        }
    }

    @Test
    fun `Given a selection that matches no stored claim, When transformToDocumentUi is called, Then there is no card`() {
        coroutineRule.runTest {
            // Given
            val selection = mockedMdocPresentationSelection(
                documentId = mockedPidId,
                namespace = mockedMdocPidNameSpace,
                dataElements = listOf("not_stored"),
            )

            // When
            val documentUi = transform(document = getMockedFullPid(), selection = selection)

            // Then
            assertNull(documentUi)
        }
    }

    @Test
    fun `Given a document shared without claims, When transformToDocumentUi is called, Then its card says so and does not open`() {
        coroutineRule.runTest {
            // Given
            val selection = mockedMdocPresentationSelection(
                documentId = mockedPidId,
                namespace = mockedMdocPidNameSpace,
                dataElements = emptyList(),
                queryId = "query-1",
            )

            // When
            val documentUi = transform(document = getMockedFullPid(), selection = selection)

            // Then
            assertEquals(
                ExpandableListItemUi.NestedListItem(
                    header = ListItemDataUi(
                        itemId = ClaimItemId.DocumentHeader(
                            docId = mockedPidId,
                            queryId = "query-1",
                        ).encode(),
                        mainContentData = ListItemMainContentDataUi.Text(text = mockedPidDocName),
                        supportingContentData = ListItemSupportingContentDataUi.Text(
                            text = mockedDocumentSuccessNoClaimsSupportingText,
                        ),
                    ),
                    nestedItems = emptyList(),
                    isExpanded = false,
                ),
                documentUi,
            )
        }
    }

    @Test
    fun `Given a disclosed portrait, When transformToDocumentUi is called, Then it is shown as an image`() {
        coroutineRule.runTest {
            // Given
            val selection = mockedMdocPresentationSelection(
                documentId = mockedMdlId,
                namespace = mockedMdocMdlNameSpace,
                dataElements = listOf("portrait"),
                docType = mockedMdocMdlDocType,
            )

            // When
            val documentUi = transform(document = getMockedFullMdl(), selection = selection)

            // Then
            val portrait = documentUi?.nestedItems?.single()?.header
            assertTrue(portrait?.leadingContentData is ListItemLeadingContentDataUi.UserImage)
            assertEquals(ListItemMainContentDataUi.Text(text = ""), portrait?.mainContentData)
        }
    }

    @Test
    fun `Given a Greek locale, When transformToDocumentUi is called, Then the document and its claims have their Greek names`() {
        coroutineRule.runTest {
            // Given
            val selection = mockedMdocPresentationSelection(
                documentId = mockedPidId,
                namespace = mockedMdocPidNameSpace,
                dataElements = listOf("given_name"),
            )

            // When
            val documentUi = transform(
                document = getMockedPidWithLocalizedMetadata(),
                selection = selection,
                locale = Locale.forLanguageTag("el-GR"),
            )

            // Then
            assertEquals(
                ListItemMainContentDataUi.Text(text = "Ταυτότητα"),
                documentUi?.header?.mainContentData
            )
            assertEquals("Όνομα", documentUi?.nestedItems?.single()?.header?.overlineText)
        }
    }

    @Test
    fun `Given several claims, When transformToDocumentUi is called, Then they are sorted by their names in the locale`() {
        coroutineRule.runTest {
            // Given
            val mdl = mockedMdlWithDrivingPrivileges()
            val selection = mockedMdocPresentationSelection(
                documentId = mdl.id,
                docType = mockedMdocMdlDocType,
                namespace = mockedMdocMdlNameSpace,
                dataElements = listOf("address", "driving_privileges"),
            )

            // When
            val englishUi = transform(document = mdl, selection = selection)
            val greekUi = transform(
                document = mdl,
                selection = selection,
                locale = Locale.forLanguageTag("el-GR"),
            )

            // Then
            assertEquals(
                listOf(
                    ListItemMainContentDataUi.Text(text = "Address"),
                    ListItemMainContentDataUi.Text(text = "Driving privileges"),
                ),
                englishUi?.nestedItems?.map { item -> item.header.mainContentData }
            )
            assertEquals(
                listOf(
                    ListItemMainContentDataUi.Text(text = "Κατηγορίες"),
                    ListItemMainContentDataUi.Text(text = "Τόπος κατοικίας"),
                ),
                greekUi?.nestedItems?.map { item -> item.header.mainContentData }
            )
        }
    }

    //endregion

    //region transformToHeaderConfig

    @Test
    fun `Given a shared document and a verified relying party, When transformToHeaderConfig is called, Then the header names it as verified`() {
        coroutineRule.runTest {
            // Given
            val documentUi = transform(
                document = getMockedFullPid(),
                selection = mockedMdocPresentationSelection(
                    documentId = mockedPidId,
                    namespace = mockedMdocPidNameSpace,
                    dataElements = listOf("family_name"),
                ),
            )

            // When
            val headerConfig = DocumentSuccessTransformer.transformToHeaderConfig(
                documentsUi = listOfNotNull(documentUi),
                relyingPartyName = mockedVerifierName,
                relyingPartyIsVerified = true,
                resourceProvider = resourceProvider,
            )

            // Then
            assertEquals(
                expectedHeaderConfig(
                    description = mockedNormalDescription,
                    name = mockedVerifierName,
                    isVerified = true,
                ),
                headerConfig
            )
        }
    }

    @Test
    fun `Given no card and a relying party without a name, When transformToHeaderConfig is called, Then the header has the default texts`() {
        // Given
        val missingNames = listOf(null, "", " ")

        // When
        val headerConfigs = missingNames.map { name ->
            DocumentSuccessTransformer.transformToHeaderConfig(
                documentsUi = emptyList(),
                relyingPartyName = name,
                relyingPartyIsVerified = false,
                resourceProvider = resourceProvider,
            )
        }

        // Then
        val expectedHeaderConfig = expectedHeaderConfig(
            description = mockedErrorDescription,
            name = mockedDefaultRelyingPartyName,
            isVerified = false,
        )
        assertEquals(List(missingNames.size) { expectedHeaderConfig }, headerConfigs)
    }

    //endregion

    //region helper functions

    private fun transform(
        document: IssuedDocument,
        selection: PresentationSelectionDomain,
        locale: Locale = mockedDefaultLocale,
    ): ExpandableListItemUi.NestedListItem? = DocumentSuccessTransformer.transformToDocumentUi(
        document = document,
        selection = selection,
        resourceProvider = resourceProvider,
        userImageClaimKeys = mockedUserImageClaimKeys,
        locale = locale,
    )

    private fun expectedHeaderConfig(
        description: String,
        name: String,
        isVerified: Boolean,
    ): ContentHeaderConfig = ContentHeaderConfig(
        description = description,
        relyingPartyData = RelyingPartyDataUi(
            logo = null,
            isVerified = isVerified,
            name = name,
            uniqueId = null,
            description = null,
        )
    )

    /** The values of the card's claims, at any depth, in the order they are shown. */
    private fun ExpandableListItemUi?.leafTexts(): List<String> = when (this) {
        null -> emptyList()
        is ExpandableListItemUi.NestedListItem -> nestedItems.flatMap { item -> item.leafTexts() }
        is ExpandableListItemUi.SingleListItem -> listOf(
            (header.mainContentData as ListItemMainContentDataUi.Text).text
        )
    }

    //endregion

    //region mocked objects
    private val mockedNormalDescription = "Mocked normal description"
    private val mockedErrorDescription = "Mocked error description"
    private val mockedDefaultRelyingPartyName = "Mocked default relying party name"
    //endregion
}