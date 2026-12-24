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

package eu.europa.ec.commonfeature.ui.request.transformer

import eu.europa.ec.businesslogic.provider.UuidProvider
import eu.europa.ec.commonfeature.ui.request.model.DocumentFormatDomain
import eu.europa.ec.commonfeature.ui.request.model.RequestCombinationUi
import eu.europa.ec.commonfeature.ui.request.model.RequestDataUi
import eu.europa.ec.commonfeature.ui.request.model.RequestDocumentItemUi
import eu.europa.ec.commonfeature.ui.request.model.toggleChoice
import eu.europa.ec.corelogic.model.ClaimDomain
import eu.europa.ec.corelogic.model.ClaimItemId
import eu.europa.ec.corelogic.model.ClaimPathDomain
import eu.europa.ec.corelogic.model.ClaimPathDomain.Companion.toClaimPathDomain
import eu.europa.ec.corelogic.model.ClaimPathSegment
import eu.europa.ec.corelogic.model.ClaimType
import eu.europa.ec.corelogic.model.OveraskedClaimDomain
import eu.europa.ec.corelogic.model.PresentationCombinationDomain
import eu.europa.ec.corelogic.model.PresentationMatchDomain
import eu.europa.ec.corelogic.model.PresentationTransactionDataDomain
import eu.europa.ec.eudi.sdjwt.vc.ClaimPathElement
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.eudi.wallet.document.format.MsoMdocData
import eu.europa.ec.eudi.wallet.document.format.MsoMdocFormat
import eu.europa.ec.eudi.wallet.document.format.SdJwtVcClaim
import eu.europa.ec.eudi.wallet.document.format.SdJwtVcData
import eu.europa.ec.eudi.wallet.document.format.SdJwtVcFormat
import eu.europa.ec.eudi.wallet.document.metadata.IssuerMetadata
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockTransactionDataStrings
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockTransformToUiItemsStrings
import eu.europa.ec.testfeature.util.copy
import eu.europa.ec.testfeature.util.getMockedMdlWithBasicFields
import eu.europa.ec.testfeature.util.getMockedPidWithBasicFields
import eu.europa.ec.testfeature.util.getMockedPidWithLocalizedMetadata
import eu.europa.ec.testfeature.util.getMockedSdJwtFullPid
import eu.europa.ec.testfeature.util.mockedClaimMetadata
import eu.europa.ec.testfeature.util.mockedMdlId
import eu.europa.ec.testfeature.util.mockedMdlWithDrivingPrivileges
import eu.europa.ec.testfeature.util.mockedMdocClaim
import eu.europa.ec.testfeature.util.mockedMdocMdlDocType
import eu.europa.ec.testfeature.util.mockedMdocMdlNameSpace
import eu.europa.ec.testfeature.util.mockedMdocPidDocType
import eu.europa.ec.testfeature.util.mockedMdocPidNameSpace
import eu.europa.ec.testfeature.util.mockedMdocPresentationMatch
import eu.europa.ec.testfeature.util.mockedNonSelectableClaims
import eu.europa.ec.testfeature.util.mockedPidDocName
import eu.europa.ec.testfeature.util.mockedPidId
import eu.europa.ec.testfeature.util.mockedRequestId
import eu.europa.ec.testfeature.util.mockedRequestNoClaimsSupportingText
import eu.europa.ec.testfeature.util.mockedSdJwtPidId
import eu.europa.ec.testfeature.util.mockedSdJwtPidVct
import eu.europa.ec.testfeature.util.mockedSdJwtVcClaim
import eu.europa.ec.testfeature.util.mockedSelectableClaims
import eu.europa.ec.testfeature.util.mockedTransactionDataApproval
import eu.europa.ec.testfeature.util.mockedTransactionQueryId
import eu.europa.ec.testfeature.util.mockedUserBase64Portrait
import eu.europa.ec.testfeature.util.mockedUserImageClaimKeys
import eu.europa.ec.testfeature.util.mockedUuid
import eu.europa.ec.testfeature.util.mockedValidMdlWithBasicFieldsRequestMatch
import eu.europa.ec.testfeature.util.mockedValidPidWithBasicFieldsRequestMatch
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemLeadingContentDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.ThemeColorKey
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import eu.europa.ec.uilogic.extension.toggleCheckboxState
import eu.europa.ec.uilogic.extension.toggleExpansionState
import eu.europa.ec.uilogic.extension.withExpansionIcon
import eu.europa.ec.uilogic.extension.withExpansionStateFrom
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.util.Locale

class TestRequestTransformer {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var uuidProvider: UuidProvider

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)

        // The transformer reads the locale, the boolean/gender value strings and the document
        // header's collapsed supporting text while building the rows; this helper stubs all of them.
        mockTransformToUiItemsStrings(resourceProvider)
        // The warning line of a not-registered (overasked) claim row.
        whenever(resourceProvider.getString(R.string.request_claim_not_registered_supporting_text))
            .thenReturn(mockedNotRegisteredSupportingText)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region transformToCombinationsUi

    // Case 1:
    // A single combination holding a single (non-revoked) PID match, against a storage PID
    // that holds only the "basic fields".
    //
    // Case 1 Expected Result:
    // One combination with one document item whose claim tree is the intersection
    // of the verifier's requested claims and the claims actually stored — the two requested
    // fields the document does NOT store ("portrait", "issuing_country") are filtered out.
    /**
     * 8 of the 10 requested claims are stored on the basic-fields PID.
     */
    @Test
    fun `Given a single combination, When transformToCombinationsUi, Then it projects requested-and-stored claims only`() {
        coroutineRule.runTest {
            // Given
            val storageDocuments = listOf(getMockedPidWithBasicFields())
            val combinationsDomain = listOf(
                PresentationCombinationDomain(
                    matches = listOf(
                        mockedValidPidWithBasicFieldsRequestMatch
                    )
                )
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = storageDocuments,
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            assertEquals(1, combinationsUi.size)
            val items = combinationsUi.single().documents
            assertEquals(1, items.size)

            val payload = items.single().domainPayload
            assertEquals(mockedPidId, payload.docId)
            assertEquals(mockedPidDocName, payload.docName.resolve(Locale.ENGLISH))
            assertEquals(DocumentFormatDomain.MsoMdoc, payload.docFormatDomain)
            assertEquals(null, payload.queryId)

            assertEquals(8, payload.docClaimsDomain.countLeaves())
            val leafKeys = payload.docClaimsDomain.leafKeys()
            assertFalse("portrait" in leafKeys)
            assertFalse("issuing_country" in leafKeys)
        }
    }

    @Test
    fun `Given a request for the portrait of an mDL that stores it, When transformToCombinationsUi, Then the portrait stays selected and Share would disclose it`() {
        coroutineRule.runTest {
            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(getMockedMdlWithBasicFields()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = listOf(
                    PresentationCombinationDomain(
                        matches = listOf(
                            mockedValidMdlWithBasicFieldsRequestMatch
                        )
                    )
                ),
                claimsAreSelectable = true,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val requestDataUi = RequestDataUi.of(combinationsUi)
            assertTrue("portrait" in requestDataUi.selectedDocuments.single().domainPayload.docClaimsDomain.leafKeys())
            assertTrue(requestDataUi.requestsUserImage)
            assertTrue(requestDataUi.sharesUserImage)
        }
    }

    @Test
    fun `Given the requested portrait is not stored, When transformToCombinationsUi, Then the portrait notice and confirmation do not apply`() {
        coroutineRule.runTest {
            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = listOf(
                    PresentationCombinationDomain(
                        matches = listOf(
                            mockedValidPidWithBasicFieldsRequestMatch
                        )
                    )
                ),
                claimsAreSelectable = false,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val requestDataUi = RequestDataUi.of(combinationsUi)
            assertFalse(requestDataUi.requestsUserImage)
            assertFalse(requestDataUi.sharesUserImage)
        }
    }

    // Case 2:
    // Two combinations, each holding one match.
    //
    // Case 2 Expected Result:
    // The projection is 1:1 — two combinations, the first rendering only the PID and the second
    // only the mDL.
    @Test
    fun `Given multiple combinations, When transformToCombinationsUi, Then each projects to its own combination`() {
        coroutineRule.runTest {
            // Given
            val storageDocuments = listOf(
                getMockedPidWithBasicFields(),
                getMockedMdlWithBasicFields()
            )
            val combinationsDomain = listOf(
                PresentationCombinationDomain(
                    matches = listOf(
                        mockedValidPidWithBasicFieldsRequestMatch
                    )
                ),
                PresentationCombinationDomain(
                    matches = listOf(
                        mockedValidMdlWithBasicFieldsRequestMatch
                    )
                ),
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = storageDocuments,
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            assertEquals(2, combinationsUi.size)
            assertEquals(mockedPidId, combinationsUi[0].documents.single().domainPayload.docId)
            assertEquals(mockedMdlId, combinationsUi[1].documents.single().domainPayload.docId)
            verify(resourceProvider, times(1)).getLocale()
        }
    }

    // Case 3:
    // A single combination holding two matches (PID + mDL).
    //
    // Case 3 Expected Result:
    // Both matches materialise into one combination, one item each — several matches
    // under one combination collapse into a single RequestCombinationUi, not several combinations.
    @Test
    fun `Given a combination with several matches, When transformToCombinationsUi, Then all matches share one combination`() {
        coroutineRule.runTest {
            // Given
            val storageDocuments = listOf(
                getMockedPidWithBasicFields(),
                getMockedMdlWithBasicFields()
            )
            val combinationsDomain = listOf(
                PresentationCombinationDomain(
                    matches = listOf(
                        mockedValidPidWithBasicFieldsRequestMatch,
                        mockedValidMdlWithBasicFieldsRequestMatch,
                    )
                )
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = storageDocuments,
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            assertEquals(1, combinationsUi.size)
            val items = combinationsUi.single().documents
            assertEquals(2, items.size)
            assertEquals(mockedPidId, items[0].domainPayload.docId)
            assertEquals(mockedMdlId, items[1].domainPayload.docId)
        }
    }

    // Case 4:
    // A single combination that carries no matches.
    //
    // Case 4 Expected Result:
    // The combination is preserved but renders no items — the 1:1 projection never
    // drops a combination, only its content.
    @Test
    fun `Given a combination with no matches, When transformToCombinationsUi, Then the combination has no items`() {
        coroutineRule.runTest {
            // Given
            val storageDocuments = listOf(getMockedPidWithBasicFields())
            val combinationsDomain = listOf(
                PresentationCombinationDomain(matches = emptyList())
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = storageDocuments,
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            assertEquals(1, combinationsUi.size)
            assertTrue(combinationsUi.single().documents.isEmpty())
        }
    }

    // Case 5:
    // No combinations at all.
    //
    // Case 5 Expected Result:
    // An empty list of combinations.
    @Test
    fun `Given no combinations, When transformToCombinationsUi, Then the result is empty`() {
        coroutineRule.runTest {
            // Given
            val storageDocuments = listOf(getMockedPidWithBasicFields())

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = storageDocuments,
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = emptyList(),
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            assertTrue(combinationsUi.isEmpty())
        }
    }

    // Case 6:
    // A combination whose match references a document the wallet does not store.
    //
    // Case 6 Expected Result:
    // The unmatched document is skipped, so the combination renders no items (rather than crashing
    // or fabricating an empty document).
    /**
     * Only the PID is in storage, but the combination asks for the mDL.
     */
    @Test
    fun `Given a match for a non-stored document, When transformToCombinationsUi, Then it is skipped`() {
        coroutineRule.runTest {
            // Given
            val storageDocuments = listOf(getMockedPidWithBasicFields())
            val combinationsDomain = listOf(
                PresentationCombinationDomain(
                    matches = listOf(
                        mockedValidMdlWithBasicFieldsRequestMatch
                    )
                )
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = storageDocuments,
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            assertEquals(1, combinationsUi.size)
            assertTrue(combinationsUi.single().documents.isEmpty())
        }
    }

    // Case 7:
    // 1. The PID is an SD-JWT VC whose claims include a nested "address" object.
    // 2. The verifier requests a single nested leaf, ["address", "country"].
    //
    // Case 7 Expected Result:
    // One combination whose claim tree contains an "address" group holding only the "country" leaf —
    // the sibling address leaves the verifier did not ask for are filtered out.
    @Test
    fun `Given a nested SD-JWT leaf request, When transformToCombinationsUi, Then only that leaf is grouped`() {
        coroutineRule.runTest {
            // Given
            val match = sdJwtPidMatch(sdJwtKeyPath("address", "country"))
            val combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match)))

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(getMockedSdJwtFullPid()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedNonSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val claims = combinationsUi.single().documents.single().domainPayload.docClaimsDomain
            assertEquals(listOf("country"), claims.group("address").items.leafKeys())
        }
    }

    // Case 8:
    // 1. The PID is an SD-JWT VC whose claims include a nested "address" object.
    // 2. The verifier requests the parent ["address"] (no specific leaf).
    //
    // Case 8 Expected Result:
    // One combination whose "address" group holds every stored address leaf — an ancestor request
    // releases all of its descendants.
    @Test
    fun `Given an ancestor SD-JWT request, When transformToCombinationsUi, Then all descendant leaves are released`() {
        coroutineRule.runTest {
            // Given
            val match = sdJwtPidMatch(sdJwtKeyPath("address"))
            val combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match)))

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(getMockedSdJwtFullPid()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedNonSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val claims = combinationsUi.single().documents.single().domainPayload.docClaimsDomain
            assertEquals(
                setOf(
                    "postal_code", "country", "region",
                    "house_number", "street_address", "locality",
                ),
                claims.group("address").items.leafKeys().toSet(),
            )
        }
    }

    // Case 9:
    // 1. The PID is an SD-JWT VC whose claims include a "nationalities" array.
    // 2. The verifier requests a specific array element, ["nationalities", 0].
    //
    // Case 9 Expected Result:
    // One combination whose "nationalities" group surfaces the addressed array element as a leaf.
    @Test
    fun `Given an SD-JWT array index request, When transformToCombinationsUi, Then the element is surfaced`() {
        coroutineRule.runTest {
            // Given
            val match = sdJwtPidMatch(
                sdJwtPath(ClaimPathSegment.Key("nationalities"), ClaimPathSegment.Index(0)),
            )
            val combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match)))

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(getMockedSdJwtFullPid()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedNonSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val claims = combinationsUi.single().documents.single().domainPayload.docClaimsDomain
            assertEquals(1, claims.group("nationalities").items.countLeaves())
        }
    }

    // Case 10:
    // 1. The PID is an SD-JWT VC whose claims include a "nationalities" array.
    // 2. The verifier requests the wildcard ["nationalities", null] (any element).
    //
    // Case 10 Expected Result:
    // The wildcard matches the stored array element, so the "nationalities" group still
    // surfaces it — wildcard-to-index resolution works end-to-end through the transformer.
    @Test
    fun `Given an SD-JWT array wildcard request, When transformToCombinationsUi, Then matching elements are surfaced`() {
        coroutineRule.runTest {
            // Given
            val match = sdJwtPidMatch(
                sdJwtPath(ClaimPathSegment.Key("nationalities"), ClaimPathSegment.AllElements),
            )
            val combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match)))

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(getMockedSdJwtFullPid()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedNonSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val claims = combinationsUi.single().documents.single().domainPayload.docClaimsDomain
            assertEquals(1, claims.group("nationalities").items.countLeaves())
        }
    }

    // Case 11:
    // 1. A combination whose match carries an empty (malformed) claim path, against a
    //    stored PID of the same claim type.
    //
    // Case 11 Expected Result:
    // Nothing is surfaced — an empty path matches no stored claim, so the combination renders no items
    // instead of releasing every claim of that type.
    @Test
    fun `Given an empty claim path in a match, When transformToCombinationsUi, Then nothing is surfaced`() {
        coroutineRule.runTest {
            // Given
            val malformedMatch = PresentationMatchDomain(
                requestId = mockedRequestId,
                documentId = mockedPidId,
                credentialId = "$mockedPidId-cred",
                queryId = null,
                allowsMultiple = false,
                transactionData = emptyList(),
                requestedClaims = listOf(
                    ClaimPathDomain(
                        segments = emptyList(),
                        type = ClaimType.MsoMdoc(namespace = mockedMdocPidNameSpace),
                    )
                ),
            )
            val combinationsDomain = listOf(
                PresentationCombinationDomain(
                    matches = listOf(malformedMatch)
                )
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            assertEquals(1, combinationsUi.size)
            assertTrue(combinationsUi.single().documents.isEmpty())
        }
    }

    // Case 12:
    // 1. One combination holds two matches for the same document, from two different queries
    //    (different queryIds).
    //
    // Case 12 Expected Result:
    // The combination holds two document items whose document-header item ids are distinct — identity is
    // (docId, queryId), so expand/collapse state on one card cannot couple to the other.
    @Test
    fun `Given two queries on the same document, When transformToCombinationsUi, Then header ids are distinct`() {
        coroutineRule.runTest {
            // Given
            val matchQuery1 = pidMatch("family_name").copy(queryId = "query-1")
            val matchQuery2 = pidMatch("given_name").copy(queryId = "query-2")
            val combinationsDomain = listOf(
                PresentationCombinationDomain(matches = listOf(matchQuery1, matchQuery2))
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val items = combinationsUi.single().documents
            assertEquals(2, items.size)
            val headerIds = items.map { it.headerUi.header.itemId }
            assertEquals(2, headerIds.toSet().size)
        }
    }

    // Case 13:
    // 1. The two-nationalities PID stores BOTH array elements ("GR", "SE").
    // 2. The verifier requests a single concrete element, ["nationalities", 0].
    //
    // Case 13 Expected Result:
    // Exactly the addressed element renders — the sibling element is provably absent.
    @Test
    fun `Given a two-element array and an index request, When transformToCombinationsUi, Then only the addressed element surfaces`() {
        coroutineRule.runTest {
            // Given
            val match = twoNationalitiesPidMatch(
                sdJwtPath(
                    ClaimPathSegment.Key("nationalities"), ClaimPathSegment.Index(0)
                ),
            )

            // When
            val combinations = transform(
                storageDocuments = listOf(mockedTwoNationalitiesSdJwtPid()),
                combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
                claimsAreSelectable = mockedNonSelectableClaims,
            )

            // Then
            val nationalities = combinations.single().documents.single().domainPayload
                .docClaimsDomain.group("nationalities").items
            val leaf = nationalities.single() as ClaimDomain.Primitive
            assertEquals("0", leaf.key)
            assertEquals("GR", leaf.value)
        }
    }

    // Case 14:
    // 1. The two-nationalities PID stores BOTH array elements ("GR", "SE").
    // 2. The verifier requests the trailing wildcard, ["nationalities", null].
    //
    // Case 14 Expected Result:
    // Every element renders — the wildcard releases the whole array.
    @Test
    fun `Given a two-element array and a wildcard request, When transformToCombinationsUi, Then every element surfaces`() {
        coroutineRule.runTest {
            // Given
            val match = twoNationalitiesPidMatch(
                sdJwtPath(
                    ClaimPathSegment.Key("nationalities"), ClaimPathSegment.AllElements
                ),
            )

            // When
            val combinations = transform(
                storageDocuments = listOf(mockedTwoNationalitiesSdJwtPid()),
                combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
                claimsAreSelectable = mockedNonSelectableClaims,
            )

            // Then
            val leaves = combinations.single().documents.single().domainPayload
                .docClaimsDomain.group("nationalities").items
                .filterIsInstance<ClaimDomain.Primitive>()
            assertEquals(listOf("GR", "SE"), leaves.map { it.value })
        }
    }

    // Case 15:
    // The same single-PID combination as Case 1, projected once selectable (BLE / DC-API) and
    // once read-only (OpenID4VP).
    //
    // Case 15 Expected Result:
    // Both builds materialise the identical claim tree, but only the selectable build carries
    // leaf checkboxes — the read-only build renders no checkbox anywhere.
    /**
     * Identical claim tree, but checkboxes only on the selectable build.
     */
    @Test
    fun `Given claimsAreSelectable is false, When transformToCombinationsUi, Then no leaf carries a checkbox`() {
        coroutineRule.runTest {
            // Given
            val storageDocuments = listOf(getMockedPidWithBasicFields())
            val combinationsDomain = listOf(
                PresentationCombinationDomain(
                    matches = listOf(
                        mockedValidPidWithBasicFieldsRequestMatch
                    )
                )
            )

            // When
            val selectable = transform(
                storageDocuments = storageDocuments,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedSelectableClaims,
            )
            val readOnly = transform(
                storageDocuments = storageDocuments,
                combinationsDomain = combinationsDomain,
                claimsAreSelectable = mockedNonSelectableClaims,
            )

            // Then
            assertEquals(
                selectable.single().documents.single().domainPayload.docClaimsDomain.countLeaves(),
                readOnly.single().documents.single().domainPayload.docClaimsDomain.countLeaves(),
            )
            assertTrue(selectable.single().documents.hasAnyCheckbox())
            assertFalse(readOnly.single().documents.hasAnyCheckbox())
        }
    }

    // Case 16:
    // 1. The verifier requests family_name and given_name of the mdoc PID.
    // 2. The claims are selectable, and family_name is overasked — not covered by the relying
    // party's registration entry for the PID attestation.
    //
    // Case 16 Expected Result:
    // Only the family_name row carries the warning "not registered" line and the
    // pending-tinted checkbox; given_name stays untouched, with an untinted checkbox.
    @Test
    fun `Given an overasked claim, When transformToCombinationsUi, Then only its row carries the warning line and checkbox tint`() {
        coroutineRule.runTest {
            // Given
            val familyNamePath = pidPath(dataElement = "family_name")
            val overaskedClaims = listOf(
                OveraskedClaimDomain(
                    path = familyNamePath,
                    attestationTypes = setOf(mockedMdocPidDocType),
                ),
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = listOf(
                    PresentationCombinationDomain(
                        matches = listOf(pidMatch("family_name", "given_name")),
                    )
                ),
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = overaskedClaims,
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val expectedMarkedId = ClaimItemId.Claim(
                docId = mockedPidId,
                queryId = null,
                path = familyNamePath,
            ).encode()
            val leafRows = combinationsUi.single().documents.single()
                .headerUi.nestedItems.collectLeafRows()

            val markedRow = leafRows.single { row -> row.itemId == expectedMarkedId }
            assertEquals(mockedNotRegisteredMark, markedRow.supportingContentData)
            val markedCheckbox =
                markedRow.trailingContentData as ListItemTrailingContentDataUi.Checkbox
            assertEquals(ThemeColorKey.Pending, markedCheckbox.tint)

            val otherRows = leafRows.filterNot { row -> row.itemId == expectedMarkedId }
            assertTrue(otherRows.isNotEmpty())
            assertTrue(otherRows.all { row -> row.supportingContentData == null })
            assertTrue(
                otherRows.all { row ->
                    val checkbox = row.trailingContentData as ListItemTrailingContentDataUi.Checkbox
                    checkbox.tint == null
                }
            )
        }
    }

    // Case 17:
    // 1. The verifier requests family_name and given_name of the mdoc PID.
    // 2. An overasked claim exists for the same path, but its attestation names the mDL doctype.
    //
    // Case 17 Expected Result:
    // No row is marked — overasked claims are keyed by attestation type, and an overask of the
    // mDL says nothing about the PID.
    @Test
    fun `Given an overasked claim of another attestation, When transformToCombinationsUi, Then no row carries the warning line`() {
        coroutineRule.runTest {
            // Given
            val overaskedClaims = listOf(
                OveraskedClaimDomain(
                    path = pidPath(dataElement = "family_name"),
                    attestationTypes = setOf(mockedMdocMdlDocType),
                ),
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = listOf(
                    PresentationCombinationDomain(
                        matches = listOf(pidMatch("family_name", "given_name")),
                    )
                ),
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = overaskedClaims,
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val leafRows = combinationsUi.single().documents.single()
                .headerUi.nestedItems.collectLeafRows()
            assertTrue(leafRows.all { row -> row.supportingContentData == null })
        }
    }

    // Case 18:
    // 1. The two-nationalities PID stores BOTH array elements ("GR", "SE"); the verifier
    // requests the whole array via the trailing wildcard.
    // 2. The wildcard path itself is overasked, for the PID's vct.
    //
    // Case 18 Expected Result:
    // Every element row carries the warning line — the wildcard marks all its elements.
    @Test
    fun `Given an overasked wildcard claim, When transformToCombinationsUi, Then every element row carries the warning line`() {
        coroutineRule.runTest {
            // Given
            val wildcardPath = sdJwtPath(
                ClaimPathSegment.Key("nationalities"), ClaimPathSegment.AllElements
            )
            val match = twoNationalitiesPidMatch(wildcardPath)
            val overaskedClaims = listOf(
                OveraskedClaimDomain(
                    path = wildcardPath,
                    attestationTypes = setOf(mockedSdJwtPidVct),
                ),
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(mockedTwoNationalitiesSdJwtPid()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = listOf(
                    PresentationCombinationDomain(matches = listOf(match)),
                ),
                claimsAreSelectable = mockedNonSelectableClaims,
                overaskedClaims = overaskedClaims,
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val leafRows = combinationsUi.single().documents.single()
                .headerUi.nestedItems.collectLeafRows()
            assertEquals(2, leafRows.size)
            assertTrue(
                leafRows.all { row ->
                    row.supportingContentData == mockedNotRegisteredMark
                }
            )
        }
    }

    // Case 19:
    // 1. The same two-nationalities request as Case 18 — the verifier asks for the whole array.
    // 2. The overasked path arrives key-only ("nationalities"), the form it takes whenever the
    // request names the array itself rather than a wildcard or an index.
    //
    // Case 19 Expected Result:
    // Every element row carries the warning line — the key-only ancestor covers its elements.
    @Test
    fun `Given a key-only overasked array claim, When transformToCombinationsUi, Then every element row carries the warning line`() {
        coroutineRule.runTest {
            // Given
            val wildcardPath = sdJwtPath(
                ClaimPathSegment.Key("nationalities"), ClaimPathSegment.AllElements
            )
            val match = twoNationalitiesPidMatch(wildcardPath)
            val overaskedClaims = listOf(
                OveraskedClaimDomain(
                    path = sdJwtPath(ClaimPathSegment.Key("nationalities")),
                    attestationTypes = setOf(mockedSdJwtPidVct),
                ),
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(mockedTwoNationalitiesSdJwtPid()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = listOf(
                    PresentationCombinationDomain(matches = listOf(match)),
                ),
                claimsAreSelectable = mockedNonSelectableClaims,
                overaskedClaims = overaskedClaims,
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val leafRows = combinationsUi.single().documents.single()
                .headerUi.nestedItems.collectLeafRows()
            assertEquals(2, leafRows.size)
            assertTrue(
                leafRows.all { row ->
                    row.supportingContentData == mockedNotRegisteredMark
                }
            )
        }
    }

    // Case 20:
    // 1. The same two-nationalities request as Case 18.
    // 2. The overasked claim's attestation names a different vct.
    //
    // Case 20 Expected Result:
    // No row is marked — the overask belongs to another SD-JWT credential type.
    @Test
    fun `Given an overasked claim of another vct, When transformToCombinationsUi, Then no row carries the warning line`() {
        coroutineRule.runTest {
            // Given
            val mockedOtherVct = "urn:eudi:other:1"
            val wildcardPath = sdJwtPath(
                ClaimPathSegment.Key("nationalities"), ClaimPathSegment.AllElements
            )
            val match = twoNationalitiesPidMatch(wildcardPath)
            val overaskedClaims = listOf(
                OveraskedClaimDomain(
                    path = sdJwtPath(ClaimPathSegment.Key("nationalities")),
                    attestationTypes = setOf(mockedOtherVct),
                ),
            )

            // When
            val combinationsUi = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(mockedTwoNationalitiesSdJwtPid()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = listOf(
                    PresentationCombinationDomain(matches = listOf(match)),
                ),
                claimsAreSelectable = mockedNonSelectableClaims,
                overaskedClaims = overaskedClaims,
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()

            // Then
            val leafRows = combinationsUi.single().documents.single()
                .headerUi.nestedItems.collectLeafRows()
            assertTrue(leafRows.all { row -> row.supportingContentData == null })
        }
    }

    // Case 21:
    // 1. Alternative combinations contain the same credential/query but different signing documents.
    //
    // Case 21 Expected Result:
    // Each combination has only its own expanded section and distinct IDs.
    @Test
    fun `Given Case 21, When transformToCombinationsUi is called, Then Case 21 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockTransactionSectionDependencies()
            val firstMatch = mockedValidPidWithBasicFieldsRequestMatch.copy(
                queryId = mockedTransactionQueryId,
                transactionData = listOf(mockedTransactionDataApproval),
            )
            val secondApproval = mockedTransactionDataApproval.copy(
                documentDigests = listOf(
                    mockedTransactionDataApproval.documentDigests.single()
                        .copy(label = "Second.pdf"),
                ),
            )

            // When
            val combinations = transform(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                combinationsDomain = listOf(
                    PresentationCombinationDomain(matches = listOf(firstMatch)),
                    PresentationCombinationDomain(
                        matches = listOf(firstMatch.copy(transactionData = listOf(secondApproval))),
                    ),
                ),
                claimsAreSelectable = mockedNonSelectableClaims,
            )

            // Then
            assertEquals(
                listOf("file-sample_150kB.pdf"),
                combinations[0].transactionValues("Document")
            )
            assertEquals(listOf("Second.pdf"), combinations[1].transactionValues("Document"))
            val sections = combinations.map { combination -> combination.transactionData!! }
            assertTrue(sections.all { section -> section.details.isExpanded })
            assertEquals(2, sections.map { section -> section.details.header.itemId }.toSet().size)
            assertTrue(sections.all { section ->
                section.details.header.itemId.startsWith("transaction-data:")
            })
            assertEquals(
                listOf(mockedTransactionQueryId),
                combinations[0].transactionValues("Requested credentials"),
            )
        }

    // Case 22:
    // 1. A valid match shares its identity with matches that have empty or unavailable claims.
    // 2. A further match references a missing stored document.
    //
    // Case 22 Expected Result:
    // Only the actual represented match contributes metadata, even when document/query identities are equal.
    @Test
    fun `Given Case 22, When transformToCombinationsUi is called, Then Case 22 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockTransactionSectionDependencies()
            val valid = mockedValidPidWithBasicFieldsRequestMatch.copy(
                transactionData = listOf(mockedTransactionDataApproval),
            )
            val unrepresented = valid.copy(
                transactionData = listOf(PresentationTransactionDataDomain.Unavailable),
            )
            val matches = listOf(
                unrepresented.copy(documentId = "missing-document"),
                unrepresented.copy(requestedClaims = emptyList()),
                valid,
                unrepresented.copy(requestedClaims = listOf(pidPath("not_stored"))),
            )

            // When
            val combination = transform(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                combinationsDomain = listOf(PresentationCombinationDomain(matches = matches)),
                claimsAreSelectable = mockedSelectableClaims,
            ).single()

            // Then
            assertEquals(1, combination.documents.size)
            assertEquals(matches, combination.matches)
            assertEquals(listOf("file-sample_150kB.pdf"), combination.transactionValues("Document"))
            assertTrue(combination.transactionData!!.details.nestedItems.none { item ->
                (item.header.mainContentData as ListItemMainContentDataUi.Text).text ==
                        "Details for this transaction are unavailable."
            })
        }

    // Case 23:
    // 1. Multiple represented matches contain repeated approvals and an unsupported entry.
    // 2. Credential rows include an overasked-claim mark.
    //
    // Case 23 Expected Result:
    // One section preserves occurrence order; metadata has no claim marks/checkboxes and selections are unchanged.
    @Test
    fun `Given Case 23, When transformToCombinationsUi is called, Then Case 23 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockTransactionSectionDependencies()
            val pid = mockedValidPidWithBasicFieldsRequestMatch.copy(
                transactionData = listOf(
                    mockedTransactionDataApproval,
                    mockedTransactionDataApproval
                ),
            )
            val mdl = mockedValidMdlWithBasicFieldsRequestMatch.copy(
                transactionData = listOf(PresentationTransactionDataDomain.Unavailable),
            )
            val documents = listOf(getMockedPidWithBasicFields(), getMockedMdlWithBasicFields())

            // When
            val combination = RequestTransformer.transformToCombinationsUi(
                storageDocuments = documents,
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = listOf(
                    PresentationCombinationDomain(
                        matches = listOf(
                            pid,
                            mdl
                        )
                    )
                ),
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = listOf(
                    OveraskedClaimDomain(
                        path = pidPath("family_name"),
                        attestationTypes = setOf(mockedMdocPidDocType)
                    ),
                ),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow().single()

            // Then
            val section = combination.transactionData!!
            assertEquals(listOf("eIDAS"), combination.transactionValues("Trust framework"))
            assertEquals(listOf("1", "1"), combination.transactionValues("Number of signatures"))
            assertTrue(section.details.nestedItems.all { item ->
                item.header.supportingContentData == null && item.header.trailingContentData == null
            })
            assertEquals(
                listOf(
                    "Transaction 1",
                    "Transaction 2",
                    "Transaction 3",
                    "Details for this transaction are unavailable."
                ),
                section.details.nestedItems.filter { item -> item.header.overlineText == null }
                    .map { item -> (item.header.mainContentData as ListItemMainContentDataUi.Text).text },
            )
            val baselineDocuments = render(storageDocuments = documents, matches = listOf(pid, mdl))
            assertEquals(
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = baselineDocuments,
                    matchesDomain = listOf(pid, mdl),
                    claimsAreSelectable = mockedSelectableClaims,
                ),
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = combination.documents,
                    matchesDomain = combination.matches,
                    claimsAreSelectable = mockedSelectableClaims,
                ),
            )
        }

    // Case 24:
    // 1. Every match has transaction data but no claims that can be displayed.
    //
    // Case 24 Expected Result:
    // No transaction section rescues an empty combination or changes the existing NoData eligibility.
    @Test
    fun `Given Case 24, When transformToCombinationsUi is called, Then Case 24 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val match = mockedValidPidWithBasicFieldsRequestMatch.copy(
                requestedClaims = emptyList(),
                transactionData = listOf(mockedTransactionDataApproval),
            )

            // When
            val combination = transform(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
                claimsAreSelectable = mockedSelectableClaims,
            ).single()

            // Then
            assertTrue(combination.documents.isEmpty())
            assertNull(combination.transactionData)
        }

    /**
     * Read-only claims, as in a remote request. One match names only the type of the document, the
     * other asks for a claim the document does not have: the first is offered without details, the
     * second is left out.
     */
    @Test
    fun `Given read-only claims, When a match asks for no claims, Then its document is kept without details`() =
        coroutineRule.runTest {
            // Given
            val matchWithoutClaims = mockedValidPidWithBasicFieldsRequestMatch.copy(
                queryId = "query_0",
                requestedClaims = emptyList(),
            )
            val matchWithUnknownClaim = mockedValidPidWithBasicFieldsRequestMatch.copy(
                queryId = "query_1",
                requestedClaims = listOf(pidPath("not_stored")),
            )
            val matches = listOf(matchWithoutClaims, matchWithUnknownClaim)

            // When
            val combination = transform(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                combinationsDomain = listOf(PresentationCombinationDomain(matches = matches)),
                claimsAreSelectable = mockedNonSelectableClaims,
            ).single()

            // Then
            val document = combination.documents.single()
            assertEquals("query_0", document.domainPayload.queryId)
            assertEquals(
                ListItemSupportingContentDataUi.Text(text = mockedRequestNoClaimsSupportingText),
                document.headerUi.header.supportingContentData,
            )
            assertNull(document.headerUi.header.trailingContentData)
            assertTrue(document.headerUi.nestedItems.isEmpty())
        }

    /**
     * Two documents answer one `multiple: true` query that names only their type: the user chooses
     * between them, and the chosen one is selected without claims.
     */
    @Test
    fun `Given a multiple query without claims, When a document is chosen, Then it alone is selected without claims`() =
        coroutineRule.runTest {
            // Given
            val pidMatch = mockedValidPidWithBasicFieldsRequestMatch.copy(
                queryId = "query_0",
                allowsMultiple = true,
                requestedClaims = emptyList(),
            )
            val mdlMatch = mockedValidMdlWithBasicFieldsRequestMatch.copy(
                queryId = "query_0",
                allowsMultiple = true,
                requestedClaims = emptyList(),
            )
            val combination = transform(
                storageDocuments = listOf(
                    getMockedPidWithBasicFields(),
                    getMockedMdlWithBasicFields(),
                ),
                combinationsDomain = listOf(
                    PresentationCombinationDomain(matches = listOf(pidMatch, mdlMatch))
                ),
                claimsAreSelectable = mockedNonSelectableClaims,
            ).single()

            // When
            val selections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = combination.documents.toggleChoice(
                    itemId = combination.documents.last().headerUi.header.itemId
                ),
                matchesDomain = combination.matches,
                claimsAreSelectable = mockedNonSelectableClaims,
            )

            // Then
            assertEquals(listOf(false, false), combination.documents.map { it.isChosen })
            assertEquals(
                listOf(mdlMatch.documentId to emptySet<ClaimPathDomain>()),
                selections.map { it.documentId to it.selectedClaims },
            )
        }

    /** A change of language keeps the card of a document without claims as it is. */
    @Test
    fun `Given a document without claims, When the language changes, Then its card still has no details`() =
        coroutineRule.runTest {
            // Given
            val match =
                mockedValidPidWithBasicFieldsRequestMatch.copy(requestedClaims = emptyList())
            val combinations = transform(
                storageDocuments = listOf(getMockedPidWithLocalizedMetadata()),
                combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
                claimsAreSelectable = mockedNonSelectableClaims,
            )

            // When
            val redrawn = RequestDataUi.of(combinations).redraw(
                languageTags = "el-GR",
                claimsAreSelectable = mockedNonSelectableClaims,
            )

            // Then
            val document = redrawn.selectedDocuments.single()
            assertEquals(
                combinations.single().documents.single().headerUi.header.copy(
                    mainContentData = ListItemMainContentDataUi.Text(text = "Ταυτότητα"),
                ),
                document.headerUi.header,
            )
            assertTrue(document.headerUi.nestedItems.isEmpty())
        }

    // Case 25:
    // 1. A request matches a PID whose Greek title is its second display entry.
    //
    // Case 25 Expected Result:
    // The initial card shows both the document name and the claim name in Greek.
    @Test
    fun `Given a multilingual PID, When a request is shown in Greek, Then its header uses the Greek title`() {
        coroutineRule.runTest {
            // Given
            val document = getMockedPidWithLocalizedMetadata()
            whenever(resourceProvider.getLocale()).thenReturn(
                Locale.forLanguageTag("el-GR"),
                Locale.ENGLISH
            )

            // When
            val combinations = transform(
                storageDocuments = listOf(document),
                combinationsDomain = listOf(
                    PresentationCombinationDomain(
                        matches = listOf(
                            pidMatch(
                                "given_name"
                            )
                        )
                    )
                ),
                claimsAreSelectable = mockedSelectableClaims,
            )

            // Then
            val card = combinations.single().documents.single()
            assertEquals(document.id, card.domainPayload.docId)
            assertEquals(
                ListItemMainContentDataUi.Text("Ταυτότητα"),
                card.headerUi.header.mainContentData
            )
            assertEquals("Όνομα", card.headerUi.nestedItems.single().header.overlineText)
        }
    }

    /**
     * Case 26:
     * 1. A Learning Credential contains three outcomes, two with identical text.
     * 2. The verifier requests the entire array.
     *
     * Case 26 Expected Result:
     * All three rows retain their original indices and the selection keeps the requested parent.
     */
    @Test
    fun `Given repeated learning outcomes, When the array is requested, Then each string keeps its own index`() {
        // Given
        val outcomes = listOf("Design", "Test", "Design")
        val claim = mockedSdJwtVcClaim(
            pathElement = ClaimPathElement.Claim("learning_outcomes"),
            children = outcomes.mapIndexed { index, outcome ->
                mockedSdJwtVcClaim(
                    pathElement = ClaimPathElement.ArrayElement(index),
                    value = outcome
                )
            },
        )
        val document = mockedSdJwtDocument("urn:eu.europa.ec.eudi:learning:credential:1", claim)
        val parent = sdJwtKeyPath("learning_outcomes")
        val match = document.requesting(parent)

        // When
        val combination = transform(
            storageDocuments = listOf(document),
            combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
            claimsAreSelectable = mockedNonSelectableClaims,
        ).single()
        val selections = RequestTransformer.createSelectionsDomain(
            documentItemsUi = combination.documents,
            matchesDomain = combination.matches,
            claimsAreSelectable = mockedNonSelectableClaims,
        )

        // Then
        val rows = combination.documents.single().headerUi.nestedItems.collectLeafRows()
        assertEquals(outcomes.size, rows.size)
        outcomes.forEachIndexed { index, outcome ->
            val id = parent.child(ClaimPathSegment.Index(index)).itemId(document.id, match.queryId)
            val row = rows.single { item -> item.itemId == id }
            assertEquals(ListItemMainContentDataUi.Text(outcome), row.mainContentData)
        }
        assertEquals(setOf(parent), selections.single().selectedClaims)
    }

    //endregion

    //region transformToUiItems

    // Case 1:
    // Two sibling groups have the same key and share a single mdoc disclosure.
    // Rebuilding the domain tree in Greek reverses the order of the top-level groups.
    //
    // Case 1 Expected Result:
    // Only the second codes group stays open, with its matching arrow and original value.
    @Test
    fun `Given repeated codes, When claims are rebuilt in another language, Then expansion follows the same entry`() =
        coroutineRule.runTest {
            // Given
            val documents = listOf(mockedMdlWithDrivingPrivileges())
            val matches = listOf(mdlMatch("address", "driving_privileges"))
            val english = render(documents, matches).single().headerUi
            val privileges = english.nestedItems.last() as ExpandableListItemUi.NestedListItem
            val entry = privileges.nestedItems.first() as ExpandableListItemUi.NestedListItem
            val codes = entry.nestedItems.filterIsInstance<ExpandableListItemUi.NestedListItem>()
            val expanded = english.copy(
                header = english.header.withExpansionIcon(isExpanded = true),
                isExpanded = true,
                nestedItems = english.nestedItems
                    .toggleExpansionState(privileges.header.itemId)
                    .toggleExpansionState(entry.header.itemId)
                    .toggleExpansionState(codes.last().header.itemId),
            )

            // When
            mockLocale(Locale.forLanguageTag("el-GR"))
            val greek = render(documents, matches).single().headerUi
            val restored =
                listOf(greek).withExpansionStateFrom(currentItems = listOf(expanded)).single()

            // Then
            assertTrue(restored.isExpanded)
            val translated = restored.nestedItems.first() as ExpandableListItemUi.NestedListItem
            assertEquals(
                ListItemMainContentDataUi.Text("Κατηγορίες"),
                translated.header.mainContentData
            )
            assertEquals(privileges.header.itemId, translated.header.itemId)
            assertTrue(translated.isExpanded)
            val entries =
                translated.nestedItems.filterIsInstance<ExpandableListItemUi.NestedListItem>()
            assertEquals(listOf(true, false), entries.map { group -> group.isExpanded })
            val siblings =
                entries.first().nestedItems.filterIsInstance<ExpandableListItemUi.NestedListItem>()
            assertEquals(listOf(false, true), siblings.map { group -> group.isExpanded })
            assertEquals(
                ListItemTrailingContentDataUi.Icon(iconData = AppIcons.KeyboardArrowDown),
                siblings.first().header.trailingContentData,
            )
            assertEquals(
                ListItemTrailingContentDataUi.Icon(iconData = AppIcons.KeyboardArrowUp),
                siblings.last().header.trailingContentData,
            )
            assertEquals(
                ListItemMainContentDataUi.Text("S02"),
                siblings.last().nestedItems.single().header.mainContentData,
            )
        }

    // Case 2:
    // The driving privileges contain multiple groups but only one selectable data element.
    //
    // Case 2 Expected Result:
    // Every leaf shares the original checkbox ID. Unchecking it leaves only the address selected.
    @Test
    fun `Given nested mdoc groups, When a shared leaf is unchecked, Then only its disclosure is removed`() =
        coroutineRule.runTest {
            // Given
            val match = mdlMatch("address", "driving_privileges")
            val documents = render(listOf(mockedMdlWithDrivingPrivileges()), listOf(match))
            val card = documents.single()
            val privileges = card.headerUi.nestedItems.last() as ExpandableListItemUi.NestedListItem
            val leaves = privileges.nestedItems.collectLeafRows()
            val leafId = leaves.first().itemId

            // When
            val selected = RequestTransformer.createSelectionsDomain(
                documentItemsUi = documents,
                matchesDomain = listOf(match),
                claimsAreSelectable = mockedSelectableClaims,
            )
            val unchecked =
                card.headerUi.nestedItems.map { item -> item.toggleCheckboxState(leafId) }
            val remaining = RequestTransformer.createSelectionsDomain(
                documentItemsUi = listOf(card.copy(headerUi = card.headerUi.copy(nestedItems = unchecked))),
                matchesDomain = listOf(match),
                claimsAreSelectable = mockedSelectableClaims,
            )

            // Then
            assertEquals(match.requestedClaims.toSet(), selected.single().selectedClaims)
            assertEquals(setOf(match.requestedClaims.first()), remaining.single().selectedClaims)
            assertEquals(
                match.requestedClaims.last().itemId(match.documentId, match.queryId),
                leafId
            )
            assertEquals(setOf(leafId), leaves.map { row -> row.itemId }.toSet())
            assertNotEquals(leafId, privileges.header.itemId)
        }

    /**
     * Case 3:
     * 1. Two Seafarer capacities contain the same two codes with different remarks.
     * 2. The user expands the second code in the second capacity.
     *
     * Case 3 Expected Result:
     * The expanded code stays with its capacity. Both belong to one mdoc disclosure.
     */
    @Test
    fun `Given repeated Seafarer codes, When rebuilding the rows, Then expansion stays with the same capacity`() {
        // Given
        val namespace = "eu.europa.ec.eudi.seafarer.1"
        val capacities = listOf("Master", "Officer").map { role ->
            mapOf(
                "capacity_code" to role,
                "codes" to listOf(
                    mapOf("code" to "01", "remarks" to "$role on deck"),
                    mapOf("code" to "02", "remarks" to "$role on watch"),
                ),
            )
        }
        val document = mockedMdocDocument(namespace, "capacities" to capacities)
        val disclosure =
            ClaimPathDomain.ofPlainKeys(listOf("capacities"), ClaimType.MsoMdoc(namespace))
        val match = document.requesting(disclosure)
        val card = render(listOf(document), listOf(match)).single().headerUi
        val codePath = disclosure.child(ClaimPathSegment.Index(1))
            .child(ClaimPathSegment.Key("codes"))
            .child(ClaimPathSegment.Index(1))
        val codeId = ClaimItemId.Group(document.id, match.queryId, codePath).encode()
        val expanded = card.copy(nestedItems = card.nestedItems.toggleExpansionState(codeId))

        // When
        val rebuilt = render(listOf(document), listOf(match)).single().headerUi
        val restored = listOf(rebuilt).withExpansionStateFrom(listOf(expanded)).single()

        // Then
        val group = restored.nestedItems.single() as ExpandableListItemUi.NestedListItem
        val codes = group.nestedItems.flatMap { entry ->
            (entry as ExpandableListItemUi.NestedListItem).nestedItems
                .filterIsInstance<ExpandableListItemUi.NestedListItem>()
        }
        assertEquals(4, codes.size)
        assertEquals(4, codes.map { code -> code.header.itemId }.distinct().size)
        val openCode = codes.single { code -> code.isExpanded }
        assertEquals(codeId, openCode.header.itemId)
        val remarks = openCode.nestedItems.single { item -> item.header.overlineText == "remarks" }
        assertEquals(
            ListItemMainContentDataUi.Text("Officer on watch"),
            remarks.header.mainContentData
        )
        assertEquals(
            setOf(disclosure.itemId(document.id, match.queryId)),
            group.nestedItems.collectLeafRows().map { row -> row.itemId }.toSet(),
        )
    }

    //endregion

    //region document choice

    /**
     * 1. A query that accepts several documents is answered by two.
     * 2. A query that accepts one is answered by a third.
     *
     * Expected result: the user chooses between the first two, and neither is ticked. The third
     * is always shared.
     */
    @Test
    fun `Given a query that accepts several documents, When transformToCombinationsUi, Then the user chooses among them`() =
        coroutineRule.runTest {
            // Given
            val matches = mockedChoiceMatches() + mdlMatch("family_name").copy(queryId = "query_1")

            // When
            val documents = combinationOf(matches).documents

            // Then
            assertEquals(listOf(false, false, null), documents.map { it.isChosen })
        }

    /**
     * Expected result: the only document of a query that accepts several is always shared, because
     * there is nothing to choose.
     */
    @Test
    fun `Given one document for a query that accepts several, When transformToCombinationsUi, Then it is always shared`() =
        coroutineRule.runTest {
            // Given
            val matches = mockedChoiceMatches().take(1)

            // When
            val documents = combinationOf(matches).documents

            // Then
            assertEquals(listOf<Boolean?>(null), documents.map { it.isChosen })
        }

    /**
     * 1. An in-person reader, whose request has no queries, asks for two documents.
     * 2. A query that accepts one document has two, which Wallet Core does not offer.
     *
     * Expected result: there is nothing to choose, and every document is always shared.
     */
    @Test
    fun `Given documents without a query that accepts several, When transformToCombinationsUi, Then all are always shared`() =
        coroutineRule.runTest {
            // Given
            val single = mockedChoiceMatches().map { it.copy(allowsMultiple = false) }
            val inPerson = single.map { it.copy(queryId = null) }

            // When
            val documents = combinationOf(single).documents + combinationOf(inPerson).documents

            // Then
            assertEquals(List<Boolean?>(4) { null }, documents.map { it.isChosen })
        }

    /** Expected result: documents that all carry the same transaction can be chosen. */
    @Test
    fun `Given the same transaction on every document of a query, When transformToCombinationsUi, Then the user chooses among them`() =
        coroutineRule.runTest {
            // Given
            mockTransactionSectionDependencies()
            val matches = mockedChoiceMatches()
                .map { it.copy(transactionData = listOf(mockedTransactionDataApproval)) }

            // When
            val documents = combinationOf(matches).documents

            // Then
            assertEquals(listOf(false, false), documents.map { it.isChosen })
        }

    /**
     * Expected result: the only document that carries the transaction is always shared, and the
     * other can be chosen.
     */
    @Test
    fun `Given a transaction on one document of a query, When transformToCombinationsUi, Then that document is always shared`() =
        coroutineRule.runTest {
            // Given
            mockTransactionSectionDependencies()
            val (first, second) = mockedChoiceMatches()
            val signing = second.copy(transactionData = listOf(mockedTransactionDataApproval))

            // When
            val documents = combinationOf(listOf(first, signing)).documents

            // Then
            assertEquals(listOf(false, null), documents.map { it.isChosen })
        }

    /** Expected result: only the ticked document and the one always shared are disclosed. */
    @Test
    fun `Given one ticked document, When createSelectionsDomain, Then the unticked one is not disclosed`() =
        coroutineRule.runTest {
            // Given
            val matches = mockedChoiceMatches() + pidMatch("family_name").copy(queryId = "query_1")
            val documents = combinationOf(matches).documents
            val ticked = documents.toggleChoice(itemId = documents[1].headerUi.header.itemId)

            // When
            val selections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = ticked,
                matchesDomain = matches,
                claimsAreSelectable = mockedNonSelectableClaims,
            )

            // Then
            assertEquals(listOf(mockedSecondMdlId, mockedPidId), selections.map { it.documentId })
        }

    /** Expected result: a ticked document stays ticked when the names change language. */
    @Test
    fun `Given one ticked document, When the language changes, Then it stays ticked`() =
        coroutineRule.runTest {
            // Given
            val combination = combinationOf(mockedChoiceMatches())
            val documents = combination.documents
            val ticked = documents.toggleChoice(itemId = documents[1].headerUi.header.itemId)
            val request = RequestDataUi.Single(combination.copy(documents = ticked))

            // When
            val greek = request.redraw("el-GR", mockedNonSelectableClaims)

            // Then
            assertEquals(listOf(false, true), greek.selectedDocuments.map { it.isChosen })
        }

    private fun mockedChoiceMatches(): List<PresentationMatchDomain> =
        listOf(mockedMdlId, mockedSecondMdlId).map { documentId ->
            mdlMatch("family_name").copy(
                documentId = documentId,
                credentialId = "$documentId-cred",
                queryId = "query_0",
                allowsMultiple = true,
            )
        }

    private suspend fun combinationOf(
        matches: List<PresentationMatchDomain>,
    ): RequestCombinationUi {
        val mdl = getMockedMdlWithBasicFields()
        val secondMdl = getMockedMdlWithBasicFields().copy(id = mockedSecondMdlId)
        return RequestTransformer.transformToCombinationsUi(
            storageDocuments = listOf(mdl, secondMdl, getMockedPidWithBasicFields()),
            resourceProvider = resourceProvider,
            uuidProvider = uuidProvider,
            combinationsDomain = listOf(PresentationCombinationDomain(matches = matches)),
            claimsAreSelectable = mockedNonSelectableClaims,
            overaskedClaims = emptyList(),
            userImageClaimKeys = mockedUserImageClaimKeys,
        ).getOrThrow().single()
    }

    //endregion

    //region updateLocalizedNames

    // Case 1:
    // 1. The same PID and query are offered in two combinations.
    // 2. The user expands the second PID, unchecks given name and toggles the transaction details.
    //
    // Case 1 Expected Result:
    // Both cards switch language and retain their own selections and expansion states.
    // The untranslated claim falls back to English. Returning to English restores the edited request.
    @Test
    fun `Given a PID in two combinations, When the language changes, Then each card keeps its selection`() =
        coroutineRule.runTest {
            // Given
            val pid = getMockedPidWithLocalizedMetadata()
            val mdl = getMockedMdlWithBasicFields()
            val first =
                pidMatch("given_name", "family_name").copy(queryId = mockedTransactionQueryId)
            val second = first.copy(transactionData = listOf(mockedTransactionDataApproval))
            mockTransactionSectionDependencies()
            val combinations = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(pid, mdl),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = listOf(
                    PresentationCombinationDomain(matches = listOf(first, mdlMatch("family_name"))),
                    PresentationCombinationDomain(matches = listOf(second)),
                ),
                claimsAreSelectable = mockedSelectableClaims,
                overaskedClaims = listOf(
                    OveraskedClaimDomain(
                        path = pidPath("given_name"),
                        attestationTypes = emptySet()
                    ),
                ),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow()
            val selected = RequestDataUi.Multiple(combinations, selectedIndex = 1)
            val card = selected.selectedDocuments.single()
            val rowId = pidPath("given_name").itemId(pid.id, second.queryId)
            val expanded = card.headerUi.copy(
                isExpanded = true,
                header = card.headerUi.header.withExpansionIcon(isExpanded = true),
                nestedItems = card.headerUi.nestedItems.map { row -> row.toggleCheckboxState(rowId) },
            )
            val initialDetails = selected.selectedCombination!!.transactionData!!.details
            val sectionId = initialDetails.header.itemId
            val edited = selected.withSelectedDocuments(listOf(card.copy(headerUi = expanded)))
                .toggleTransactionDataExpansion(sectionId = sectionId, itemId = sectionId)

            // When
            val greek =
                edited.redraw("el-GR,en-US", mockedSelectableClaims) as RequestDataUi.Multiple

            // Then
            val firstPid = greek.combinations.first().documents.first()
            val secondPid = greek.selectedDocuments.single()
            listOf(firstPid, secondPid).forEach { document ->
                assertEquals(
                    ListItemMainContentDataUi.Text("Ταυτότητα"),
                    document.headerUi.header.mainContentData
                )
                assertEquals(
                    listOf("Family name", "Όνομα"),
                    document.headerUi.nestedItems.map { row -> row.header.overlineText },
                )
            }
            assertEquals(1, greek.selectedIndex)
            val localizedTransaction = greek.selectedCombination!!.transactionData!!
            assertEquals(!initialDetails.isExpanded, localizedTransaction.details.isExpanded)
            assertEquals(edited.selectedCombination!!.transactionData, localizedTransaction)
            val firstGivenName =
                firstPid.headerUi.nestedItems.single { row -> row.header.itemId == rowId }.header
            val secondGivenName =
                secondPid.headerUi.nestedItems.single { row -> row.header.itemId == rowId }.header
            val firstCheckbox =
                firstGivenName.trailingContentData as ListItemTrailingContentDataUi.Checkbox
            val secondCheckbox =
                secondGivenName.trailingContentData as ListItemTrailingContentDataUi.Checkbox
            assertTrue(firstCheckbox.checkboxData.isChecked)
            assertFalse(secondCheckbox.checkboxData.isChecked)
            assertEquals(
                combinations.first().documents.last(),
                greek.combinations.first().documents.last()
            )
            assertEquals(
                expanded.nestedItems.single { row -> row.header.itemId == rowId }.header.copy(
                    overlineText = "Όνομα"
                ),
                secondGivenName,
            )
            assertEquals(
                RequestTransformer.createSelectionsDomain(
                    edited.selectedDocuments,
                    listOf(second),
                    mockedSelectableClaims
                ),
                RequestTransformer.createSelectionsDomain(
                    greek.selectedDocuments,
                    listOf(second),
                    mockedSelectableClaims
                ),
            )
            assertEquals(edited, greek.redraw("en", mockedSelectableClaims))
            assertEquals(edited, greek.redraw("de", mockedSelectableClaims))
        }

    // Case 2:
    // 1. Two nested SD-JWT claims use the same key under different parents.
    // 2. The current UI rows are in the opposite order from the stored claims.
    //
    // Case 2 Expected Result:
    // The read-only rows keep their own translations, values and expansion.
    @Test
    fun `Given read-only claims with the same leaf key, When localized, Then each path shows its own label`() =
        coroutineRule.runTest {
            // Given
            val groups = listOf("home" to "Οικία", "work" to "Εργασία")
            val claims = groups.map { (key, title) ->
                mockedSdJwtVcClaim(
                    pathElement = ClaimPathElement.Claim(key),
                    issuerMetadata = mockedClaimMetadata(listOf(key), key, title),
                    children = listOf(
                        mockedSdJwtVcClaim(
                            pathElement = ClaimPathElement.Claim("city"),
                            issuerMetadata = mockedClaimMetadata(
                                listOf(key, "city"),
                                "City",
                                "Πόλη $title"
                            ),
                            value = "Athens",
                        ),
                    ),
                )
            }
            val data = mock<SdJwtVcData>()
            whenever(data.claims).thenReturn(claims)
            val document = getMockedSdJwtFullPid().copy(data = data)
            val match = sdJwtPidMatch(sdJwtKeyPath("home", "city"), sdJwtKeyPath("work", "city"))
            val request = RequestDataUi.of(
                transform(
                    storageDocuments = listOf(document),
                    combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
                    claimsAreSelectable = mockedNonSelectableClaims,
                ),
            )
            val card = request.selectedDocuments.single()
            val homeId = ClaimItemId.Group(
                docId = document.id,
                queryId = match.queryId,
                path = sdJwtKeyPath("home"),
            ).encode()
            val items = card.headerUi.nestedItems.toggleExpansionState(homeId)
            val expanded = card.copy(headerUi = card.headerUi.copy(nestedItems = items))
            val reversed = card.headerUi.copy(nestedItems = items.reversed())
            val reordered = request.withSelectedDocuments(listOf(card.copy(headerUi = reversed)))

            // When
            val greek = reordered.redraw("el", mockedNonSelectableClaims)

            // Then
            val rows = greek.selectedDocuments.single().headerUi.nestedItems
                .filterIsInstance<ExpandableListItemUi.NestedListItem>()
            assertEquals(
                groups.map { (_, title) -> ListItemMainContentDataUi.Text(title) },
                rows.map { row -> row.header.mainContentData },
            )
            assertEquals(
                listOf("Πόλη Οικία", "Πόλη Εργασία"),
                rows.map { row -> row.nestedItems.single().header.overlineText },
            )
            assertEquals(
                ListItemMainContentDataUi.Text("Athens"),
                rows.first().nestedItems.single().header.mainContentData,
            )
            assertTrue(rows.first().isExpanded)
            assertFalse(rows.last().isExpanded)
            assertFalse(greek.selectedDocuments.hasAnyCheckbox())
            assertEquals(
                request.withSelectedDocuments(listOf(expanded)),
                greek.redraw("en", mockedNonSelectableClaims),
            )
        }

    // Case 3:
    // 1. A later request contains the same document ID with new metadata.
    //
    // Case 3 Expected Result:
    // Each request resolves the names it received when its cards were built.
    @Test
    fun `Given two requests for the same document ID, When localized, Then each uses its own metadata`() =
        coroutineRule.runTest {
            // Given
            val pid = getMockedPidWithLocalizedMetadata()
            val combinations =
                listOf(PresentationCombinationDomain(matches = listOf(pidMatch("given_name"))))
            val first = RequestDataUi.of(transform(listOf(pid), combinations, true))
            val replacement = pid.issuerMetadata!!.copy(
                display = listOf(
                    IssuerMetadata.Display(
                        name = "Νέο έγγραφο",
                        locale = Locale.forLanguageTag("el")
                    )
                ),
                claims = listOf(
                    mockedClaimMetadata(
                        listOf(mockedMdocPidNameSpace, "given_name"),
                        "Given name",
                        "Κύριο όνομα"
                    ),
                ),
            )
            pid.copy(
                issuerMetadata = replacement,
                data = (pid.data as MsoMdocData).copy(issuerMetadata = replacement),
            )
            val second = RequestDataUi.of(transform(listOf(pid), combinations, true))

            // When
            val cards = listOf(first, second).map { request ->
                request.redraw("el", mockedSelectableClaims).selectedDocuments.single()
            }

            // Then
            assertEquals(
                listOf("Ταυτότητα", "Νέο έγγραφο").map { title ->
                    ListItemMainContentDataUi.Text(
                        title
                    )
                },
                cards.map { card -> card.headerUi.header.mainContentData },
            )
            assertEquals(
                listOf("Όνομα", "Κύριο όνομα"),
                cards.map { card -> card.headerUi.nestedItems.single().header.overlineText },
            )
        }

    // Case 4:
    // 1. An mdoc array contains a translated scalar and a map with a phone number and a portrait.
    // 2. The fields share one disclosure. Its checkbox is off and the nested group is expanded.
    //
    // Case 4 Expected Result:
    // Each leaf retains its own value and label. The group stays expanded and nothing is disclosed.
    @Test
    fun `Given mixed mdoc fields sharing one ID, When redrawn, Then only the translated names change`() =
        coroutineRule.runTest {
            // Given
            val key = "contacts"
            val email = "user@example.org"
            val phone = "123456789"
            val contacts = mockedMdocClaim(
                dataElementName = key,
                value = listOf(
                    email,
                    mapOf("phone" to phone, "portrait" to mockedUserBase64Portrait)
                ),
                issuerMetadata = mockedClaimMetadata(
                    listOf(mockedMdocPidNameSpace, key),
                    "Contacts",
                    "Επαφές"
                ),
            )
            val data = mock<MsoMdocData>()
            whenever(data.claims).thenReturn(listOf(contacts))
            val pid = getMockedPidWithBasicFields().copy(data = data)
            val match = pidMatch(key)
            val request = RequestDataUi.of(
                transform(
                    storageDocuments = listOf(pid),
                    combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
                    claimsAreSelectable = mockedSelectableClaims,
                ),
            )
            val card = request.selectedDocuments.single()
            val group =
                card.headerUi.nestedItems.filterIsInstance<ExpandableListItemUi.NestedListItem>()
                    .single()
            val disclosureId = pidPath(key).itemId(pid.id, match.queryId)
            val items = card.headerUi.nestedItems.toggleExpansionState(group.header.itemId)
                .map { row -> row.toggleCheckboxState(disclosureId) }
            val updatedCard = card.copy(headerUi = card.headerUi.copy(nestedItems = items))
            val edited = request.withSelectedDocuments(listOf(updatedCard))

            // When
            val greek = edited.redraw("el", mockedSelectableClaims)

            // Then
            val rows = greek.selectedDocuments.single().headerUi.nestedItems
            val expanded = rows.filterIsInstance<ExpandableListItemUi.NestedListItem>().single()
            assertTrue(expanded.isExpanded)
            assertEquals(ListItemMainContentDataUi.Text("Επαφές"), expanded.header.mainContentData)
            val leaves = rows.collectLeafRows()
            assertEquals(setOf(disclosureId), leaves.map { row -> row.itemId }.toSet())
            assertEquals(
                mapOf(email to "Επαφές", phone to "phone", "" to "portrait"),
                leaves.associate { row ->
                    (row.mainContentData as ListItemMainContentDataUi.Text).text to row.overlineText
                },
            )
            val portrait = leaves.single { row -> row.overlineText == "portrait" }
            assertEquals(
                ListItemLeadingContentDataUi.UserImage(userBase64Image = mockedUserBase64Portrait),
                portrait.leadingContentData,
            )
            assertTrue(greek.requestsUserImage)
            assertFalse(greek.sharesUserImage)
            val selections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = greek.selectedDocuments,
                matchesDomain = listOf(match),
                claimsAreSelectable = mockedSelectableClaims,
            )
            assertTrue(selections.isEmpty())
            assertEquals(edited, greek.redraw("en", mockedSelectableClaims))
        }

    /**
     * Case 5:
     * 1. The PDA1 SD-JWT contains three entries with the same country_code key.
     * 2. The verifier requests indices 0 and 2 and the user expands the last entry.
     *
     * Case 5 Expected Result:
     * The two requested entries keep their original indices, expansion and disclosure paths.
     */
    @Test
    fun `Given a filtered PDA1 array, When localized, Then expansion and disclosure keep the source indices`() {
        // Given
        val entries = listOf("PT", "IT", "ES").mapIndexed { index, country ->
            mockedSdJwtVcClaim(
                pathElement = ClaimPathElement.ArrayElement(index),
                children = listOf(
                    mockedSdJwtVcClaim(
                        pathElement = ClaimPathElement.Claim("country_code"),
                        value = country
                    ),
                ),
            )
        }
        val places = mockedSdJwtVcClaim(
            pathElement = ClaimPathElement.Claim("places_of_work"),
            children = listOf(
                mockedSdJwtVcClaim(
                    pathElement = ClaimPathElement.Claim("no_fixed_place"),
                    children = entries
                ),
            ),
        )
        val document = mockedSdJwtDocument("urn:eu.europa.ec.eudi:pda1:1", places)
        val parent = sdJwtKeyPath("places_of_work", "no_fixed_place")
        val countryKey = ClaimPathSegment.Key("country_code")
        val first = parent.child(ClaimPathSegment.Index(0))
        val last = parent.child(ClaimPathSegment.Index(2))
        val match = document.requesting(first.child(countryKey), last.child(countryKey))
        val request = RequestDataUi.of(
            transform(
                storageDocuments = listOf(document),
                combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
                claimsAreSelectable = mockedNonSelectableClaims,
            ),
        )
        val card = request.selectedDocuments.single()
        val lastId = ClaimItemId.Group(document.id, match.queryId, last).encode()
        val items = card.headerUi.nestedItems.toggleExpansionState(lastId)
        val expanded = card.copy(headerUi = card.headerUi.copy(nestedItems = items))
        val edited = request.withSelectedDocuments(listOf(expanded))

        // When
        val localized = edited.redraw("el", mockedNonSelectableClaims)
        val selections = RequestTransformer.createSelectionsDomain(
            documentItemsUi = localized.selectedDocuments,
            matchesDomain = listOf(match),
            claimsAreSelectable = mockedNonSelectableClaims,
        )

        // Then
        val rows = localized.selectedDocuments.single().headerUi.nestedItems
        val root = rows.single() as ExpandableListItemUi.NestedListItem
        val group = root.nestedItems.single() as ExpandableListItemUi.NestedListItem
        val countries =
            group.nestedItems.map { item -> item as ExpandableListItemUi.NestedListItem }
        assertEquals(2, countries.size)
        mapOf(first to "PT", last to "ES").forEach { (path, country) ->
            val id = ClaimItemId.Group(document.id, match.queryId, path).encode()
            val entry = countries.single { row -> row.header.itemId == id }
            assertEquals(path == last, entry.isExpanded)
            val leaf = entry.nestedItems.single().header
            assertEquals(path.child(countryKey).itemId(document.id, match.queryId), leaf.itemId)
            assertEquals(ListItemMainContentDataUi.Text(country), leaf.mainContentData)
        }
        assertEquals(
            setOf(first.child(countryKey), last.child(countryKey)),
            selections.single().selectedClaims
        )
    }

    /**
     * Case 6:
     * 1. Address precedes Driving privileges in English.
     * 2. The Greek titles would sort in the opposite order.
     *
     * Case 6 Expected Result:
     * The titles change to Greek and the request retains the original claim order.
     */
    @Test
    fun `Given titles that sort differently in Greek, When the language changes, Then claims keep their order`() =
        coroutineRule.runTest {
            // Given
            val match = mdlMatch("address", "driving_privileges")
            val request = RequestDataUi.of(
                transform(
                    storageDocuments = listOf(mockedMdlWithDrivingPrivileges()),
                    combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
                    claimsAreSelectable = mockedSelectableClaims,
                ),
            )
            val english = request.selectedDocuments.single().headerUi
            val originalIds = english.collectItemIds()

            // When
            val localized = request.redraw("el-GR", mockedSelectableClaims)

            // Then
            val greek = localized.selectedDocuments.single().headerUi
            assertEquals(
                listOf(
                    ListItemMainContentDataUi.Text("Address"),
                    ListItemMainContentDataUi.Text("Driving privileges")
                ),
                english.nestedItems.map { item -> item.header.mainContentData },
            )
            assertEquals(
                listOf(
                    ListItemMainContentDataUi.Text("Τόπος κατοικίας"),
                    ListItemMainContentDataUi.Text("Κατηγορίες")
                ),
                greek.nestedItems.map { item -> item.header.mainContentData },
            )
            assertEquals(originalIds, greek.collectItemIds())
        }

    //endregion

    //region createSelectionsDomain

    // Case 1:
    // The user keeps every (default-checked) claim of a single rendered PID.
    //
    // Case 1 Expected Result:
    // One selection carrying the request, the document identity and all three requested-and-stored
    // claims.
    @Test
    fun `Given all claims checked, When createSelectionsDomain, Then every requested claim is selected`() {
        coroutineRule.runTest {
            // Given
            val match = pidMatch("family_name", "given_name", "age_over_18")
            val items = render(listOf(getMockedPidWithBasicFields()), listOf(match))

            // When
            val selections =
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = items,
                    matchesDomain = listOf(match),
                    claimsAreSelectable = mockedSelectableClaims,
                )

            // Then
            assertEquals(1, selections.size)
            val selection = selections.single()
            assertEquals(mockedRequestId, selection.requestId)
            assertEquals(mockedPidId, selection.documentId)
            assertEquals("$mockedPidId-cred", selection.credentialId)
            assertEquals(null, selection.queryId)
            assertEquals(3, selection.selectedClaims.size)
            assertTrue(pidPath("family_name") in selection.selectedClaims)
            assertTrue(pidPath("given_name") in selection.selectedClaims)
            assertTrue(pidPath("age_over_18") in selection.selectedClaims)
        }
    }

    // Case 2:
    // The user de-selects exactly one claim ("family_name").
    //
    // Case 2 Expected Result:
    // The de-selected claim is absent from the selection; the others remain.
    @Test
    fun `Given one claim unchecked, When createSelectionsDomain, Then only that claim is dropped`() {
        coroutineRule.runTest {
            // Given
            val match = pidMatch("family_name", "given_name", "age_over_18")
            val familyNameItemId =
                pidPath("family_name").itemId(docId = mockedPidId, queryId = null)
            val items = render(listOf(getMockedPidWithBasicFields()), listOf(match))
                .uncheckLeavesWhere { it == familyNameItemId }

            // When
            val selections =
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = items,
                    matchesDomain = listOf(match),
                    claimsAreSelectable = mockedSelectableClaims,
                )

            // Then
            val selection = selections.single()
            assertEquals(2, selection.selectedClaims.size)
            assertFalse(pidPath("family_name") in selection.selectedClaims)
            assertTrue(pidPath("given_name") in selection.selectedClaims)
            assertTrue(pidPath("age_over_18") in selection.selectedClaims)
        }
    }

    // Case 3:
    // The user de-selects every claim of the only rendered document.
    //
    // Case 3 Expected Result:
    // No selection is emitted — an all-empty disclosure is never sent.
    @Test
    fun `Given all claims unchecked, When createSelectionsDomain, Then the document is dropped`() {
        coroutineRule.runTest {
            // Given
            val match = pidMatch("family_name", "given_name", "age_over_18")
            val items = render(listOf(getMockedPidWithBasicFields()), listOf(match))
                .uncheckLeavesWhere { true }

            // When
            val selections =
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = items,
                    matchesDomain = listOf(match),
                    claimsAreSelectable = mockedSelectableClaims,
                )

            // Then
            assertTrue(selections.isEmpty())
        }
    }

    // Case 4:
    // A document is rendered but no match exists for its (documentId, queryId).
    //
    // Case 4 Expected Result:
    // The document is dropped — selections are only produced for documents with a backing
    // match.
    /**
     * Render the PID, but only offer an unrelated mDL match at recovery time.
     */
    @Test
    fun `Given a rendered document with no backing match, When createSelectionsDomain, Then it is dropped`() {
        coroutineRule.runTest {
            // Given
            val pidMatch = pidMatch("family_name", "given_name")
            val items = render(listOf(getMockedPidWithBasicFields()), listOf(pidMatch))
            val unrelatedMdlMatch = mockedMdocPresentationMatch(
                documentId = mockedMdlId,
                credentialId = "$mockedMdlId-cred",
                docType = mockedMdocMdlDocType,
                namespace = mockedMdocMdlNameSpace,
                dataElements = listOf("family_name"),
            )

            // When
            val selections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = items,
                matchesDomain = listOf(unrelatedMdlMatch),
                claimsAreSelectable = mockedSelectableClaims,
            )

            // Then
            assertTrue(selections.isEmpty())
        }
    }

    // Case 5:
    // Two queries target the same document (same documentId and credentialId) but carry
    // different queryIds and request different claims.
    //
    // Case 5 Expected Result:
    // Two independent selections, each keyed by its own queryId and carrying only its own
    // query's claim — proving the (documentId, queryId) addressing keeps the two from
    // colliding (a documentId-only key would silently merge or drop one).
    /**
     * Two document items projected for the same physical document, one per query.
     */
    @Test
    fun `Given two queries on the same document, When createSelectionsDomain, Then each query yields its own selection`() {
        coroutineRule.runTest {
            // Given
            val matchQuery1 = pidMatch("family_name").copy(queryId = "query-1")
            val matchQuery2 = pidMatch("given_name").copy(queryId = "query-2")
            val items = render(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                matches = listOf(matchQuery1, matchQuery2),
            )
            assertEquals(2, items.size)

            // When
            val selections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = items,
                matchesDomain = listOf(matchQuery1, matchQuery2),
                claimsAreSelectable = mockedSelectableClaims,
            )

            // Then
            assertEquals(2, selections.size)

            val selectionQuery1 = selections.single { it.queryId == "query-1" }
            assertEquals(mockedPidId, selectionQuery1.documentId)
            assertEquals(setOf(pidPath("family_name")), selectionQuery1.selectedClaims)

            val selectionQuery2 = selections.single { it.queryId == "query-2" }
            assertEquals(mockedPidId, selectionQuery2.documentId)
            assertEquals(setOf(pidPath("given_name")), selectionQuery2.selectedClaims)
        }
    }

    // Cases 6–12 and 16 pair SD-JWT with a selectable build on purpose: SD-JWT is non-selectable
    // in production, so this pairing can't occur, but it's the only way to exercise the selectable
    // re-encoding of nested/array claim paths. Mechanics tests, kept deliberately.

    // Case 6:
    // An SD-JWT nested-leaf request (["address", "country"]) is rendered and kept checked.
    //
    // Case 6 Expected Result:
    // One selection whose selectedClaims is exactly the requested nested path — the nested
    // storage leaf is re-encoded and matched back correctly.
    @Test
    fun `Given a kept nested SD-JWT claim, When createSelectionsDomain, Then the nested path is selected`() {
        coroutineRule.runTest {
            // Given
            val match = sdJwtPidMatch(sdJwtKeyPath("address", "country"))
            val items = render(listOf(getMockedSdJwtFullPid()), listOf(match))

            // When
            val selections =
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = items,
                    matchesDomain = listOf(match),
                    claimsAreSelectable = mockedSelectableClaims,
                )

            // Then
            val selection = selections.single()
            assertEquals(mockedSdJwtPidId, selection.documentId)
            assertEquals(setOf(sdJwtKeyPath("address", "country")), selection.selectedClaims)
        }
    }

    // Case 7:
    // An SD-JWT array wildcard request (["nationalities", null]) is rendered and the matched
    // array element is kept checked.
    //
    // Case 7 Expected Result:
    // The selection carries the requested wildcard path itself, not the concrete index.
    @Test
    fun `Given a kept SD-JWT array wildcard, When createSelectionsDomain, Then the wildcard claim is selected`() {
        coroutineRule.runTest {
            // Given
            val wildcard =
                sdJwtPath(ClaimPathSegment.Key("nationalities"), ClaimPathSegment.AllElements)
            val match = sdJwtPidMatch(wildcard)
            val items = render(listOf(getMockedSdJwtFullPid()), listOf(match))

            // When
            val selections =
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = items,
                    matchesDomain = listOf(match),
                    claimsAreSelectable = mockedSelectableClaims,
                )

            // Then
            assertEquals(setOf(wildcard), selections.single().selectedClaims)
        }
    }

    // Case 8:
    // An SD-JWT array wildcard request is rendered, then the user de-selects the array element.
    //
    // Case 8 Expected Result:
    // No selection is emitted — with nothing kept under the wildcard, the document is dropped.
    @Test
    fun `Given an unchecked SD-JWT array wildcard, When createSelectionsDomain, Then the document is dropped`() {
        coroutineRule.runTest {
            // Given
            val wildcard =
                sdJwtPath(ClaimPathSegment.Key("nationalities"), ClaimPathSegment.AllElements)
            val match = sdJwtPidMatch(wildcard)
            val items = render(listOf(getMockedSdJwtFullPid()), listOf(match))
                .uncheckLeavesWhere { true }

            // When
            val selections =
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = items,
                    matchesDomain = listOf(match),
                    claimsAreSelectable = mockedSelectableClaims,
                )

            // Then
            assertTrue(selections.isEmpty())
        }
    }

    // Case 9:
    // Two nested SD-JWT leaves under the same parent are requested (["address","country"],
    // ["address","locality"]); the user keeps only "country".
    //
    // Case 9 Expected Result:
    // The selection carries exactly the kept nested path; the de-selected sibling leaf's
    // requested path is correctly NOT returned.
    @Test
    fun `Given one of two nested SD-JWT leaves unchecked, When createSelectionsDomain, Then only the kept nested path is selected`() {
        coroutineRule.runTest {
            // Given
            val match = sdJwtPidMatch(
                sdJwtKeyPath("address", "country"),
                sdJwtKeyPath("address", "locality"),
            )
            val localityItemId = sdJwtKeyPath("address", "locality")
                .itemId(docId = mockedSdJwtPidId, queryId = null)
            val items = render(listOf(getMockedSdJwtFullPid()), listOf(match))
                .uncheckLeavesWhere { it == localityItemId }

            // When
            val selections =
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = items,
                    matchesDomain = listOf(match),
                    claimsAreSelectable = mockedSelectableClaims,
                )

            // Then
            assertEquals(
                setOf(sdJwtKeyPath("address", "country")),
                selections.single().selectedClaims
            )
        }
    }

    // Case 10:
    // An ANCESTOR SD-JWT request (["address"]) renders all six stored leaves; the user
    // keeps only one of them ("country").
    //
    // Case 10 Expected Result:
    // The selection carries the requested ANCESTOR path itself, not the kept leaf.
    @Test
    fun `Given an ancestor SD-JWT request with one kept leaf, When createSelectionsDomain, Then the ancestor path is selected`() {
        coroutineRule.runTest {
            // Given
            val ancestor = sdJwtKeyPath("address")
            val match = sdJwtPidMatch(ancestor)
            val countryItemId = sdJwtKeyPath("address", "country")
                .itemId(docId = mockedSdJwtPidId, queryId = null)
            val items = render(
                storageDocuments = listOf(getMockedSdJwtFullPid()),
                matches = listOf(match)
            ).uncheckLeavesWhere { it != countryItemId }

            // When
            val selections =
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = items,
                    matchesDomain = listOf(match),
                    claimsAreSelectable = mockedSelectableClaims,
                )

            // Then
            assertEquals(setOf(ancestor), selections.single().selectedClaims)
        }
    }

    // Case 11:
    // A concrete SD-JWT array-index request (["nationalities", 0]) is rendered and kept.
    //
    // Case 11 Expected Result:
    // The selection carries the typed Index path itself.
    @Test
    fun `Given a kept SD-JWT array index, When createSelectionsDomain, Then the index path is selected`() {
        coroutineRule.runTest {
            // Given
            val indexPath = sdJwtPath(
                ClaimPathSegment.Key("nationalities"), ClaimPathSegment.Index(0)
            )
            val match = sdJwtPidMatch(indexPath)
            val items = render(
                storageDocuments = listOf(getMockedSdJwtFullPid()),
                matches = listOf(match)
            )

            // When
            val selections =
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = items,
                    matchesDomain = listOf(match),
                    claimsAreSelectable = mockedSelectableClaims,
                )

            // Then
            assertEquals(setOf(indexPath), selections.single().selectedClaims)
        }
    }

    // Case 12:
    // A concrete SD-JWT array-index request is rendered, then the element is de-selected.
    //
    // Case 12 Expected Result:
    // No selection — nothing kept under the only requested path drops the document.
    @Test
    fun `Given an unchecked SD-JWT array index, When createSelectionsDomain, Then the document is dropped`() {
        coroutineRule.runTest {
            // Given
            val indexPath = sdJwtPath(
                ClaimPathSegment.Key("nationalities"), ClaimPathSegment.Index(0)
            )
            val match = sdJwtPidMatch(indexPath)
            val items = render(
                storageDocuments = listOf(getMockedSdJwtFullPid()),
                matches = listOf(match)
            ).uncheckLeavesWhere { true }

            // When
            val selections =
                RequestTransformer.createSelectionsDomain(
                    documentItemsUi = items,
                    matchesDomain = listOf(match),
                    claimsAreSelectable = mockedSelectableClaims,
                )

            // Then
            assertTrue(selections.isEmpty())
        }
    }

    // Case 13:
    // Two documents render (mdoc PID + mdoc mDL); the user de-selects EVERYTHING on the
    // PID card and keeps the mDL untouched.
    //
    // Case 13 Expected Result:
    // Exactly one selection — the mDL's; the fully-unchecked PID contributes nothing.
    @Test
    fun `Given one of two documents fully unchecked, When createSelectionsDomain, Then only the other document is selected`() {
        coroutineRule.runTest {
            // Given
            val pidMatch = pidMatch("family_name", "given_name")
            val mdlMatch = mdlMatch("family_name", "given_name")
            val items = render(
                storageDocuments = listOf(
                    getMockedPidWithBasicFields(),
                    getMockedMdlWithBasicFields()
                ),
                matches = listOf(pidMatch, mdlMatch),
            ).uncheckLeavesWhere { itemId ->
                itemId == pidPath("family_name").itemId(
                    docId = mockedPidId,
                    queryId = null
                ) || itemId == pidPath("given_name").itemId(
                    docId = mockedPidId,
                    queryId = null
                )
            }

            // When
            val selections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = items,
                matchesDomain = listOf(pidMatch, mdlMatch),
                claimsAreSelectable = mockedSelectableClaims,
            )

            // Then
            val selection = selections.single()
            assertEquals(mockedMdlId, selection.documentId)
        }
    }

    // Case 14:
    // One query is satisfied by two different stored documents — both matches share the
    // queryId but carry different document ids.
    //
    // Case 14 Expected Result:
    // Two cards with distinct header ids, and two independent selections sharing the
    // queryId — the (documentId, queryId) key stays unique on the documentId axis.
    @Test
    fun `Given one query bundling two documents, When createSelectionsDomain, Then each document yields its own selection under the shared queryId`() {
        coroutineRule.runTest {
            // Given
            val secondMdl = getMockedMdlWithBasicFields()
                .copy(id = mockedSecondMdlId)
            val matches = listOf(
                mdlMatch("family_name", "given_name")
                    .copy(queryId = "mdl"),
                mdlMatch("family_name", "given_name")
                    .copy(
                        documentId = mockedSecondMdlId,
                        credentialId = "$mockedSecondMdlId-cred",
                        queryId = "mdl",
                    ),
            )
            val items = render(
                storageDocuments = listOf(getMockedMdlWithBasicFields(), secondMdl),
                matches = matches
            )
            assertEquals(2, items.map { it.headerUi.header.itemId }.toSet().size)

            // When
            val selections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = items,
                matchesDomain = matches,
                claimsAreSelectable = mockedSelectableClaims,
            )

            // Then
            assertEquals(2, selections.size)
            assertEquals(setOf("mdl"), selections.map { it.queryId }.toSet())
            assertEquals(
                setOf(mockedMdlId, mockedSecondMdlId),
                selections.map { it.documentId }.toSet(),
            )
        }
    }

    // Case 15:
    // Two queries over the SAME document; the user de-selects EVERYTHING on one query's
    // card. The item ids are queryId-scoped, so the unchecks cannot leak onto the twin
    // card's identical-looking rows.
    //
    // Case 15 Expected Result:
    // Only the untouched query's selection survives.
    @Test
    fun `Given one of two same-document query cards fully unchecked, When createSelectionsDomain, Then only the untouched query survives`() {
        coroutineRule.runTest {
            // Given
            val nameQuery = pidMatch("family_name", "given_name")
                .copy(queryId = "pid_name")
            val numberQuery = pidMatch("expiry_date")
                .copy(queryId = "pid_doc_number")
            val matches = listOf(nameQuery, numberQuery)
            val nameItemIds = setOf(
                pidPath("family_name").itemId(docId = mockedPidId, queryId = "pid_name"),
                pidPath("given_name").itemId(docId = mockedPidId, queryId = "pid_name"),
            )
            val items = render(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                matches = matches
            ).uncheckLeavesWhere { it in nameItemIds }

            // When
            val selections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = items,
                matchesDomain = matches,
                claimsAreSelectable = mockedSelectableClaims,
            )

            // Then
            assertEquals("pid_doc_number", selections.single().queryId)
        }
    }

    // Case 16:
    // Two queries over the SAME SD-JWT document both request the same NESTED claim
    // (place_of_birth.locality) plus one distinguishing leaf each.
    //
    // Case 16 Expected Result:
    // Every rendered item id — headers, nested groups and leaves — is pairwise distinct
    // across the two cards, and each query's selection carries its own claim set (the
    // shared nested path appears in BOTH).
    /**
     * Every id across both card trees is unique (headers, groups, leaves).
     */
    @Test
    fun `Given two queries sharing a nested claim, When createSelectionsDomain, Then ids and selections stay per-query`() {
        coroutineRule.runTest {
            // Given
            val familyQuery = sdJwtPidMatch(
                sdJwtKeyPath("place_of_birth", "locality"),
                sdJwtKeyPath("address", "country"),
            ).copy(queryId = "pid_family")
            val givenQuery = sdJwtPidMatch(
                sdJwtKeyPath("place_of_birth", "locality"),
                sdJwtKeyPath("address", "locality"),
            ).copy(queryId = "pid_given")
            val matches = listOf(familyQuery, givenQuery)

            // When
            val items = render(
                storageDocuments = listOf(getMockedSdJwtFullPid()),
                matches = matches
            )

            // Then
            val allItemIds = items.flatMap { item ->
                listOf(item.headerUi.header.itemId) +
                        item.headerUi.nestedItems.flatMap { it.collectItemIds() }
            }
            assertEquals(allItemIds.size, allItemIds.toSet().size)

            // When
            val selections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = items,
                matchesDomain = matches,
                claimsAreSelectable = mockedSelectableClaims,
            )

            // Then
            assertEquals(2, selections.size)
            assertEquals(
                setOf(
                    sdJwtKeyPath("place_of_birth", "locality"),
                    sdJwtKeyPath("address", "country")
                ),
                selections.single { it.queryId == "pid_family" }.selectedClaims,
            )
            assertEquals(
                setOf(
                    sdJwtKeyPath("place_of_birth", "locality"),
                    sdJwtKeyPath("address", "locality")
                ),
                selections.single { it.queryId == "pid_given" }.selectedClaims,
            )
        }
    }

    // Case 17:
    // Two matches arrive with the SAME (documentId, queryId) identity but different
    // claims — possible only if the controller's identity guard upstream were bypassed
    // (it errors on conflicting duplicates before the transformer ever runs).
    //
    // Case 17 Expected Result:
    // The lookup is last-wins: the LAST match's claims drive the selection. This pins the
    // documented boundary behavior — the upstream guard, not this function, is the defense.
    /**
     * Two matches with an identical (documentId, queryId) identity.
     */
    @Test
    fun `Given two matches sharing one identity, When createSelectionsDomain, Then the lookup is last-wins behind the upstream guard`() {
        coroutineRule.runTest {
            // Given
            val first = pidMatch("family_name")
                .copy(queryId = "pid")
            val second = pidMatch("given_name")
                .copy(queryId = "pid")
            val items = render(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                matches = listOf(second)
            )

            // When
            val selections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = items,
                matchesDomain = listOf(first, second),
                claimsAreSelectable = mockedSelectableClaims,
            )

            // Then
            assertEquals(setOf(pidPath("given_name")), selections.single().selectedClaims)
        }
    }

    // Case 18:
    // 1. A PID is rendered selectable and the user de-selects EVERY claim.
    // 2. createSelectionsDomain is invoked with claimsAreSelectable = false (OpenID4VP).
    //
    // Uncheck-all is the deliberate discriminator: under the selectable branch empty rows drop the
    // document, so asserting the full set is STILL disclosed proves the non-selectable branch
    // ignores row state.
    //
    // Case 18 Expected Result:
    // The verifier's full requested set is disclosed regardless of the (de)selected rows.
    @Test
    fun `Given claimsAreSelectable is false, When createSelectionsDomain, Then the full requested set is disclosed regardless of row state`() {
        coroutineRule.runTest {
            // Given
            val match = pidMatch("family_name", "given_name", "age_over_18")
            val items = render(listOf(getMockedPidWithBasicFields()), listOf(match))
                .uncheckLeavesWhere { true }

            // When
            val selections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = items,
                matchesDomain = listOf(match),
                claimsAreSelectable = mockedNonSelectableClaims,
            )

            // Then
            val selection = selections.single()
            assertEquals(mockedRequestId, selection.requestId)
            assertEquals(mockedPidId, selection.documentId)
            assertEquals("$mockedPidId-cred", selection.credentialId)
            assertEquals(
                setOf(
                    pidPath("family_name"),
                    pidPath("given_name"),
                    pidPath("age_over_18"),
                ),
                selection.selectedClaims,
            )
        }
    }

    /**
     * Case 19:
     * 1. Both the EHIC holder and subject have a family name and a given name.
     * 2. The user deselects the holder's details.
     *
     * Case 19 Expected Result:
     * The two sets of fields have distinct disclosure IDs. Only the subject remains selected.
     */
    @Test
    fun `Given EHIC fields with shared keys, When the holder is unchecked, Then only the subject is disclosed`() {
        // Given
        val namespace = "eu.europa.ec.eudi.ehic.1"
        val holderNames = mapOf("family_name" to "Smith", "given_name" to "Alex")
        val subjectNames = mapOf("family_name" to "Smith", "given_name" to "Chris")
        val document = mockedMdocDocument(
            namespace,
            "credential_holder" to holderNames,
            "subject" to subjectNames,
        )
        val type = ClaimType.MsoMdoc(namespace)
        val holder = ClaimPathDomain.ofPlainKeys(listOf("credential_holder"), type)
        val subject = ClaimPathDomain.ofPlainKeys(listOf("subject"), type)
        val match = document.requesting(holder, subject)
        val holderId = holder.itemId(document.id, match.queryId)
        val subjectId = subject.itemId(document.id, match.queryId)
        val documents = render(listOf(document), listOf(match))
        val unchecked = documents.uncheckLeavesWhere { id -> id == holderId }

        // When
        val selections = RequestTransformer.createSelectionsDomain(
            documentItemsUi = unchecked,
            matchesDomain = listOf(match),
            claimsAreSelectable = mockedSelectableClaims,
        )

        // Then
        val fields = documents.single().headerUi.nestedItems.collectLeafRows()
        assertEquals(4, fields.size)
        val names = fields.groupBy { field -> field.itemId }.mapValues { (_, rows) ->
            rows.associate { row -> row.overlineText to (row.mainContentData as ListItemMainContentDataUi.Text).text }
        }
        assertEquals(mapOf(holderId to holderNames, subjectId to subjectNames), names)
        assertEquals(setOf(subject), selections.single().selectedClaims)
    }

    //endregion

    //region helpers

    private fun mockLocale(locale: Locale) {
        whenever(resourceProvider.getLocale()).thenReturn(locale)
    }

    private fun mockedMdocDocument(
        namespace: String,
        vararg elements: Pair<String, Any>
    ): IssuedDocument {
        val claims = elements.map { (key, value) ->
            mockedMdocClaim(dataElementName = key, nameSpace = namespace, value = value)
        }
        val data = mock<MsoMdocData>()
        whenever(data.claims).thenReturn(claims)
        val document = mock<IssuedDocument>()
        whenever(document.id).thenReturn("$namespace-id")
        whenever(document.name).thenReturn(namespace)
        whenever(document.format).thenReturn(MsoMdocFormat(namespace))
        whenever(document.data).thenReturn(data)
        return document
    }

    private fun mockedSdJwtDocument(vct: String, claim: SdJwtVcClaim): IssuedDocument {
        val data = mock<SdJwtVcData>()
        whenever(data.claims).thenReturn(listOf(claim))
        val document = mock<IssuedDocument>()
        whenever(document.id).thenReturn("$vct-id")
        whenever(document.name).thenReturn(vct)
        whenever(document.format).thenReturn(SdJwtVcFormat(vct))
        whenever(document.data).thenReturn(data)
        return document
    }

    private fun IssuedDocument.requesting(vararg paths: ClaimPathDomain) = PresentationMatchDomain(
        requestId = mockedRequestId,
        documentId = id,
        credentialId = "$id-cred",
        queryId = null,
        allowsMultiple = false,
        requestedClaims = paths.toList(),
        transactionData = emptyList(),
    )

    private fun RequestDataUi.redraw(
        languageTags: String,
        claimsAreSelectable: Boolean
    ): RequestDataUi =
        RequestTransformer.updateLocalizedNames(
            request = this,
            languageTags = languageTags,
            claimsAreSelectable = claimsAreSelectable,
            userImageClaimKeys = mockedUserImageClaimKeys,
        )

    private fun mockTransactionSectionDependencies() {
        mockTransactionDataStrings(resourceProvider = resourceProvider)
        whenever(uuidProvider.provideUuid()).thenReturn(mockedUuid)
    }

    private fun RequestCombinationUi.transactionValues(label: String): List<String> =
        transactionData!!.details.nestedItems.filter { item -> item.header.overlineText == label }
            .map { item -> (item.header.mainContentData as ListItemMainContentDataUi.Text).text }

    /** The warning line an overasked claim row carries. */
    private val mockedNotRegisteredSupportingText = "Not registered data"
    private val mockedNotRegisteredMark = ListItemSupportingContentDataUi.Text(
        text = mockedNotRegisteredSupportingText,
        textColorKey = ThemeColorKey.Pending,
    )

    /**
     * Builds the real UI rows the request screen would render for [matches] against
     * [storageDocuments], by running the genuine
     * [RequestTransformer.transformToDomainItems] + [RequestTransformer.transformToUiItems]
     * pipeline (the same path [RequestTransformer.transformToCombinationsUi] uses per combination).
     */
    private fun render(
        storageDocuments: List<IssuedDocument>,
        matches: List<PresentationMatchDomain>,
    ): List<RequestDocumentItemUi> {
        val locale = resourceProvider.getLocale()
        val domainItems = RequestTransformer.transformToDomainItems(
            storageDocuments = storageDocuments,
            resourceProvider = resourceProvider,
            requestMatchesDomain = matches,
            locale = locale,
        ).getOrThrow()
        return RequestTransformer.transformToUiItems(
            documentsDomain = domainItems,
            resourceProvider = resourceProvider,
            claimsAreSelectable = mockedSelectableClaims,
            userImageClaimKeys = mockedUserImageClaimKeys,
            locale = locale,
        )
    }

    /** Second-document id for the one-query-two-credentials case. */
    private val mockedSecondMdlId = "second-mdl-id"

    /** The document id of the claims-mocked two-nationalities SD-JWT PID. */
    private val mockedTwoNationalitiesSdJwtPidId = "two-nationalities-sd-jwt-pid-id"

    /** Shorthand: transformToCombinationsUi against [storageDocuments], unwrapped, no overasked claims. */
    private fun transform(
        storageDocuments: List<IssuedDocument>,
        combinationsDomain: List<PresentationCombinationDomain>,
        claimsAreSelectable: Boolean,
    ): List<RequestCombinationUi> = RequestTransformer.transformToCombinationsUi(
        storageDocuments = storageDocuments,
        resourceProvider = resourceProvider,
        uuidProvider = uuidProvider,
        combinationsDomain = combinationsDomain,
        claimsAreSelectable = claimsAreSelectable,
        overaskedClaims = emptyList(),
        userImageClaimKeys = mockedUserImageClaimKeys,
    ).getOrThrow()

    /** A PID mso_mdoc match requesting the given data elements (queryId = null). */
    private fun pidMatch(vararg dataElements: String): PresentationMatchDomain =
        mockedMdocPresentationMatch(
            documentId = mockedPidId,
            credentialId = "$mockedPidId-cred",
            docType = mockedMdocPidDocType,
            namespace = mockedMdocPidNameSpace,
            dataElements = dataElements.toList(),
        )

    /** An mDL mso_mdoc match requesting the given data elements (queryId = null). */
    private fun mdlMatch(vararg dataElements: String): PresentationMatchDomain =
        mockedMdocPresentationMatch(
            documentId = mockedMdlId,
            credentialId = "$mockedMdlId-cred",
            docType = mockedMdocMdlDocType,
            namespace = mockedMdocMdlNameSpace,
            dataElements = dataElements.toList(),
        )

    /** A match against the claims-mocked two-nationalities SD-JWT PID (queryId = null). */
    private fun twoNationalitiesPidMatch(vararg requestedClaims: ClaimPathDomain): PresentationMatchDomain =
        PresentationMatchDomain(
            requestId = mockedRequestId,
            documentId = mockedTwoNationalitiesSdJwtPidId,
            credentialId = "$mockedTwoNationalitiesSdJwtPidId-cred",
            queryId = null,
            allowsMultiple = false,
            requestedClaims = requestedClaims.toList(),
            transactionData = emptyList(),
        )

    private fun mockedTwoNationalitiesSdJwtPid(): IssuedDocument {
        val claims = listOf(
            mockedSdJwtVcClaim(
                pathElement = ClaimPathElement.Claim(name = "family_name"),
                value = "Smith"
            ),
            mockedSdJwtVcClaim(
                pathElement = ClaimPathElement.Claim(name = "nationalities"),
                children = listOf(
                    mockedSdJwtVcClaim(
                        pathElement = ClaimPathElement.ArrayElement(
                            index = 0
                        ),
                        value = "GR"
                    ),
                    mockedSdJwtVcClaim(
                        pathElement = ClaimPathElement.ArrayElement(
                            index = 1
                        ),
                        value = "SE"
                    ),
                ),
            ),
            mockedSdJwtVcClaim(
                pathElement = ClaimPathElement.Claim(name = "place_of_birth"),
                children = listOf(
                    mockedSdJwtVcClaim(
                        pathElement = ClaimPathElement.Claim(
                            name = "country"
                        ),
                        value = "Greece"
                    ),
                ),
            ),
        )

        val data = mock<SdJwtVcData>()
        whenever(data.claims).thenReturn(claims)

        val document = mock<IssuedDocument>()
        whenever(document.id).thenReturn(mockedTwoNationalitiesSdJwtPidId)
        whenever(document.name).thenReturn("Two-nationalities SD-JWT PID")
        whenever(document.format).thenReturn(SdJwtVcFormat(vct = mockedSdJwtPidVct))
        whenever(document.data).thenReturn(data)
        return document
    }

    /** Collects the item id of [this] and of every item nested under it, depth-first. */
    private fun ExpandableListItemUi.collectItemIds(): List<String> = when (this) {
        is ExpandableListItemUi.SingleListItem -> listOf(header.itemId)

        is ExpandableListItemUi.NestedListItem ->
            listOf(header.itemId) + nestedItems.flatMap { it.collectItemIds() }
    }

    /** The typed storage/disclosure path of a single PID mso_mdoc data element. */
    private fun pidPath(dataElement: String): ClaimPathDomain =
        listOf<ClaimPathSegment>(ClaimPathSegment.Key(dataElement))
            .toClaimPathDomain(ClaimType.MsoMdoc(namespace = mockedMdocPidNameSpace))

    /** The row id [ClaimItemId.Claim] produces for this claim path. */
    private fun ClaimPathDomain.itemId(docId: String, queryId: String?): String =
        ClaimItemId.Claim(docId = docId, queryId = queryId, path = this).encode()

    /** An SD-JWT VC match for the SD-JWT PID requesting the given claim paths (queryId = null). */
    private fun sdJwtPidMatch(vararg requestedClaims: ClaimPathDomain): PresentationMatchDomain =
        PresentationMatchDomain(
            requestId = mockedRequestId,
            documentId = mockedSdJwtPidId,
            credentialId = "$mockedSdJwtPidId-cred",
            queryId = null,
            allowsMultiple = false,
            requestedClaims = requestedClaims.toList(),
            transactionData = emptyList(),
        )

    /** A typed SD-JWT VC path of plain object keys, e.g. `["address", "country"]`. */
    private fun sdJwtKeyPath(vararg keys: String): ClaimPathDomain =
        ClaimPathDomain.ofPlainKeys(names = keys.toList(), type = ClaimType.SdJwtVc)

    /** A typed SD-JWT VC path of arbitrary segments (keys, array indices, the wildcard). */
    private fun sdJwtPath(vararg segments: ClaimPathSegment): ClaimPathDomain =
        segments.toList().toClaimPathDomain(ClaimType.SdJwtVc)

    /** Finds the [ClaimDomain.Group] with the given [key] among these claims. */
    private fun List<ClaimDomain>.group(key: String): ClaimDomain.Group =
        filterIsInstance<ClaimDomain.Group>().first { it.key == key }

    /** Recursively counts the selectable (Primitive) leaves of a claim tree. */
    private fun List<ClaimDomain>.countLeaves(): Int = sumOf {
        when (it) {
            is ClaimDomain.Primitive -> 1
            is ClaimDomain.Group -> it.items.countLeaves()
        }
    }

    /** Recursively collects the keys of the selectable (Primitive) leaves of a claim tree. */
    private fun List<ClaimDomain>.leafKeys(): List<String> = flatMap {
        when (it) {
            is ClaimDomain.Primitive -> listOf(it.key)
            is ClaimDomain.Group -> it.items.leafKeys()
        }
    }

    /** True if any rendered leaf row across these documents carries a checkbox. */
    private fun List<RequestDocumentItemUi>.hasAnyCheckbox(): Boolean = any { document ->
        document.headerUi.nestedItems.any { it.hasAnyCheckbox() }
    }

    private fun ExpandableListItemUi.hasAnyCheckbox(): Boolean = when (this) {
        is ExpandableListItemUi.SingleListItem ->
            header.trailingContentData is ListItemTrailingContentDataUi.Checkbox

        is ExpandableListItemUi.NestedListItem ->
            nestedItems.any { it.hasAnyCheckbox() }
    }

    /** Depth-first headers of the rendered leaf rows. */
    private fun List<ExpandableListItemUi>.collectLeafRows(): List<ListItemDataUi> = flatMap {
        when (it) {
            is ExpandableListItemUi.SingleListItem -> listOf(it.header)
            is ExpandableListItemUi.NestedListItem -> it.nestedItems.collectLeafRows()
        }
    }

    /**
     * Returns a copy of these rendered items with every leaf checkbox whose item id matches
     * [shouldUncheck] set to unchecked — emulating the user de-selecting those rows.
     */
    private fun List<RequestDocumentItemUi>.uncheckLeavesWhere(
        shouldUncheck: (itemId: String) -> Boolean,
    ): List<RequestDocumentItemUi> {
        fun ExpandableListItemUi.rewrite(): ExpandableListItemUi = when (this) {
            is ExpandableListItemUi.SingleListItem -> {
                val trailing = header.trailingContentData
                if (trailing is ListItemTrailingContentDataUi.Checkbox && shouldUncheck(header.itemId)) {
                    copy(
                        header = header.copy(
                            trailingContentData = trailing.copy(
                                checkboxData = trailing.checkboxData.copy(isChecked = false)
                            )
                        )
                    )
                } else {
                    this
                }
            }

            is ExpandableListItemUi.NestedListItem -> copy(nestedItems = nestedItems.map { it.rewrite() })
        }

        return map { item ->
            item.copy(
                headerUi = item.headerUi.copy(
                    nestedItems = item.headerUi.nestedItems.map { it.rewrite() }
                )
            )
        }
    }

    //endregion
}