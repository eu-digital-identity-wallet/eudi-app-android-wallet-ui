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

package eu.europa.ec.commonfeature.util

import eu.europa.ec.businesslogic.extension.encodeToBase64String
import eu.europa.ec.corelogic.model.ClaimDomain
import eu.europa.ec.corelogic.model.ClaimPathDomain
import eu.europa.ec.corelogic.model.ClaimPathSegment
import eu.europa.ec.corelogic.model.ClaimType
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.eudi.sdjwt.vc.ClaimPathElement
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.eudi.wallet.document.format.MsoMdocClaim
import eu.europa.ec.eudi.wallet.document.format.MsoMdocData
import eu.europa.ec.eudi.wallet.document.metadata.IssuerMetadata
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockCreateKeyValueStrings
import eu.europa.ec.testfeature.util.mockedDefaultLocale
import eu.europa.ec.testfeature.util.mockedMdocClaim
import eu.europa.ec.testfeature.util.mockedMdocMdlNameSpace
import eu.europa.ec.testfeature.util.mockedMdocPidNameSpace
import eu.europa.ec.testfeature.util.mockedSdJwtVcClaim
import eu.europa.ec.testfeature.util.mockedUserImageClaimKeys
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class TestDocumentHelper {

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)

        mockCreateKeyValueStrings(resourceProvider)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region extractValueFromDocumentOrEmpty

    // Case 1:
    // 1. The document holds an mdoc claim whose identifier matches the requested key.
    //
    // Case 1 Expected Result:
    // The claim's value, stringified.
    @Test
    fun `Given Case 1, When extractValueFromDocumentOrEmpty is called, Then Case 1 Expected Result is returned`() {
        // Given
        val document = mockedMdocDocument(
            mockedMdocClaim(dataElementName = "family_name", value = "ANDERSSON"),
        )

        // When
        val result = extractValueFromDocumentOrEmpty(
            document = document,
            key = "family_name",
        )

        // Then
        assertEquals("ANDERSSON", result)
    }

    // Case 2:
    // 1. The document holds no claim matching the requested key.
    //
    // Case 2 Expected Result:
    // The empty string.
    @Test
    fun `Given Case 2, When extractValueFromDocumentOrEmpty is called, Then Case 2 Expected Result is returned`() {
        // Given
        val document = mockedMdocDocument(
            mockedMdocClaim(dataElementName = "family_name", value = "ANDERSSON"),
        )

        // When
        val result = extractValueFromDocumentOrEmpty(
            document = document,
            key = "given_name",
        )

        // Then
        assertEquals("", result)
    }

    //endregion

    //region keyIsUserImage

    @Test
    fun `Given the user-image keys, When keyIsUserImage is called, Then only they classify as user images`() {
        // When
        val portrait =
            keyIsUserImage(key = "portrait", userImageClaimKeys = mockedUserImageClaimKeys)
        val picture =
            keyIsUserImage(key = "picture", userImageClaimKeys = mockedUserImageClaimKeys)
        val familyName =
            keyIsUserImage(key = "family_name", userImageClaimKeys = mockedUserImageClaimKeys)

        // Then
        assertTrue(portrait)
        assertTrue(picture)
        assertFalse(familyName)
    }

    //endregion

    //region keyIsSignature

    @Test
    fun `Given the signature key, When keyIsSignature is called, Then only it classifies as a signature`() {
        // When
        val signature = keyIsSignature(key = "signature_usual_mark")
        val portrait = keyIsSignature(key = "portrait")

        // Then
        assertTrue(signature)
        assertFalse(portrait)

    }

    //endregion

    //region createKeyValue

    // Case 1:
    // 1. item is a plain (non-date) String.
    //
    // Case 1 Expected Result:
    // One primitive uses the group key as its fallback title and retains the path and value.
    @Test
    fun `Given Case 1, When createKeyValue is called, Then Case 1 Expected Result is returned`() {
        // Given
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = "Some value",
            groupKey = "test_claim",
            disclosurePath = mockedMdocPidDisclosurePath,
            groupPath = mockedMdocPidDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Primitive(
                    key = "test_claim",
                    title = LocalizedLabel("test_claim"),
                    path = mockedMdocPidDisclosurePath,
                    isRequired = false,
                    value = "Some value",
                )
            ),
            allItems,
        )
    }

    // Case 2:
    // 1. item is a date String ("1985-03-30").
    //
    // Case 2 Expected Result:
    // One Primitive whose value is the formatted date ("30 Mar 1985").
    @Test
    fun `Given Case 2, When createKeyValue is called, Then Case 2 Expected Result is returned`() {
        // Given
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = "1985-03-30",
            groupKey = "birth_date",
            disclosurePath = mockedMdocPidDisclosurePath,
            groupPath = mockedMdocPidDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        assertEquals("30 Mar 1985", (allItems.single() as ClaimDomain.Primitive).value)
    }

    // Case 3:
    // 1. item is a java.time.LocalDate.
    //
    // Case 3 Expected Result:
    // One Primitive whose value is the formatted date.
    @Test
    fun `Given Case 3, When createKeyValue is called, Then Case 3 Expected Result is returned`() {
        // Given
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = LocalDate.of(1985, 3, 30),
            groupKey = "birth_date",
            disclosurePath = mockedMdocPidDisclosurePath,
            groupPath = mockedMdocPidDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        assertEquals("30 Mar 1985", (allItems.single() as ClaimDomain.Primitive).value)
    }

    // Case 4:
    // 1. item is a Boolean (true, then false on a second invocation).
    //
    // Case 4 Expected Result:
    // The readable boolean strings ("yes" / "no" as stubbed).
    @Test
    fun `Given Case 4, When createKeyValue is called, Then Case 4 Expected Result is returned`() {
        // Given
        val trueItems = mutableListOf<ClaimDomain>()
        val falseItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = true,
            groupKey = "age_over_18",
            disclosurePath = mockedMdocPidDisclosurePath,
            groupPath = mockedMdocPidDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = trueItems,
        )
        createKeyValue(
            item = false,
            groupKey = "age_over_65",
            disclosurePath = mockedMdocPidDisclosurePath,
            groupPath = mockedMdocPidDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = falseItems,
        )

        // Then
        assertEquals("yes", (trueItems.single() as ClaimDomain.Primitive).value)
        assertEquals("no", (falseItems.single() as ClaimDomain.Primitive).value)
    }

    // Case 5:
    // 1. groupKey is a gender key ("sex"); item is a known gender code ("1"), then an
    //    unmapped code ("5") on a second invocation.
    //
    // Case 5 Expected Result:
    // The mapped readable value ("Male") for the known code; the raw code for the unmapped
    // one.
    @Test
    fun `Given Case 5, When createKeyValue is called, Then Case 5 Expected Result is returned`() {
        // Given
        val mappedItems = mutableListOf<ClaimDomain>()
        val unmappedItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = "1",
            groupKey = "sex",
            disclosurePath = mockedMdocPidDisclosurePath,
            groupPath = mockedMdocPidDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = mappedItems,
        )
        createKeyValue(
            item = "5",
            groupKey = "sex",
            disclosurePath = mockedMdocPidDisclosurePath,
            groupPath = mockedMdocPidDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = unmappedItems,
        )

        // Then
        assertEquals("Male", (mappedItems.single() as ClaimDomain.Primitive).value)
        assertEquals("5", (unmappedItems.single() as ClaimDomain.Primitive).value)
    }

    // Case 6:
    // 1. groupKey is the user-pseudonym key; item is a Base64 string.
    //
    // Case 6 Expected Result:
    // The decoded value ("John Doe").
    @Test
    fun `Given Case 6, When createKeyValue is called, Then Case 6 Expected Result is returned`() {
        // Given
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = "Sm9obiBEb2U",
            groupKey = "user_pseudonym",
            disclosurePath = mockedMdocPidDisclosurePath,
            groupPath = mockedMdocPidDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        assertEquals("John Doe", (allItems.single() as ClaimDomain.Primitive).value)
    }

    // Case 7:
    // 1. item is a ByteArray (e.g. a portrait).
    //
    // Case 7 Expected Result:
    // One Primitive whose value is the Base64 form of the bytes.
    @Test
    fun `Given Case 7, When createKeyValue is called, Then Case 7 Expected Result is returned`() {
        // Given
        val bytes = "test".toByteArray()
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = bytes,
            groupKey = "portrait",
            disclosurePath = mockedMdocPidDisclosurePath,
            groupPath = mockedMdocPidDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        assertEquals(
            bytes.encodeToBase64String(),
            (allItems.single() as ClaimDomain.Primitive).value,
        )
    }

    // Case 8:
    // 1. item is a Map whose children are all named primitives (no nested collections),
    //    e.g. place_of_birth { locality, country }.
    //
    // Case 8 Expected Result:
    // ONE Group keyed by groupKey wrapping one Primitive per map entry, each keyed and
    // titled by its own child key.
    @Test
    fun `Given Case 8, When createKeyValue is called, Then Case 8 Expected Result is returned`() {
        // Given
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = mapOf(
                "locality" to "KATRINEHOLM",
                "country" to "SE",
            ),
            groupKey = "place_of_birth",
            disclosurePath = mockedMdocPidDisclosurePath,
            groupPath = mockedMdocPidDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Group(
                    key = "place_of_birth",
                    title = LocalizedLabel("place_of_birth"),
                    path = mockedMdocPidDisclosurePath,
                    items = listOf(
                        ClaimDomain.Primitive(
                            key = "locality",
                            title = LocalizedLabel("locality"),
                            path = mockedMdocPidDisclosurePath,
                            isRequired = false,
                            value = "KATRINEHOLM",
                        ),
                        ClaimDomain.Primitive(
                            key = "country",
                            title = LocalizedLabel("country"),
                            path = mockedMdocPidDisclosurePath,
                            isRequired = false,
                            value = "SE",
                        ),
                    ),
                )
            ),
            allItems,
        )
    }

    // Case 9:
    // 1. item is a Map with one named primitive AND one nested collection ("codes").
    //
    // Case 9 Expected Result:
    // NO wrapper group: the named primitive and the collection's own Group are added flat.
    @Test
    fun `Given Case 9, When createKeyValue is called, Then Case 9 Expected Result is returned`() {
        // Given
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = mapOf(
                "vehicle_category_code" to "A",
                "codes" to listOf("S01"),
            ),
            groupKey = "driving_privileges",
            disclosurePath = mockedMdocMdlDisclosurePath,
            groupPath = mockedMdocMdlDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        assertEquals(
            listOf(
                ClaimDomain.Primitive(
                    key = "vehicle_category_code",
                    title = LocalizedLabel("vehicle_category_code"),
                    path = mockedMdocMdlDisclosurePath,
                    isRequired = false,
                    value = "A",
                ),
                ClaimDomain.Group(
                    key = "codes",
                    title = LocalizedLabel("codes"),
                    path = mdlGroupPath(ClaimPathSegment.Key("codes")),
                    items = listOf(
                        ClaimDomain.Primitive(
                            key = "codes",
                            title = LocalizedLabel("codes"),
                            path = mockedMdocMdlDisclosurePath,
                            isRequired = false,
                            value = "S01",
                        ),
                    ),
                ),
            ),
            allItems,
        )
    }

    // Case 10:
    // 1. item is a record-level Collection of primitives.
    //
    // Case 10 Expected Result:
    // ONE Group keyed by groupKey wrapping one Primitive per element (no numbered
    // sub-groups — each entry produces a single child).
    @Test
    fun `Given Case 10, When createKeyValue is called, Then Case 10 Expected Result is returned`() {
        // Given
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = listOf("SE", "DK"),
            groupKey = "nationality",
            disclosurePath = mockedMdocPidDisclosurePath,
            groupPath = mockedMdocPidDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Group(
                    key = "nationality",
                    title = LocalizedLabel("nationality"),
                    path = mockedMdocPidDisclosurePath,
                    items = listOf(
                        ClaimDomain.Primitive(
                            key = "nationality",
                            title = LocalizedLabel("nationality"),
                            path = mockedMdocPidDisclosurePath,
                            isRequired = false,
                            value = "SE",
                        ),
                        ClaimDomain.Primitive(
                            key = "nationality",
                            title = LocalizedLabel("nationality"),
                            path = mockedMdocPidDisclosurePath,
                            isRequired = false,
                            value = "DK",
                        ),
                    ),
                )
            ),
            allItems,
        )
    }

    // Case 11:
    // 1. item is a record-level Collection of TWO maps, each holding a named primitive plus
    //    a nested collection — the mDL driving_privileges shape.
    //
    // Case 11 Expected Result:
    // One outer Group keyed by groupKey, containing one NUMBERED sub-group per entry
    // ("driving_privileges-1" / "-2", titled "driving_privileges 1" / "… 2"), each holding
    // that entry's flat children (the map-in-list expansion of Case 9).
    @Test
    fun `Given Case 11, When createKeyValue is called, Then Case 11 Expected Result is returned`() {
        // Given
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = listOf(
                mapOf(
                    "vehicle_category_code" to "A",
                    "codes" to listOf("S01"),
                ),
                mapOf(
                    "vehicle_category_code" to "B",
                    "codes" to listOf("S02"),
                ),
            ),
            groupKey = "driving_privileges",
            disclosurePath = mockedMdocMdlDisclosurePath,
            groupPath = mockedMdocMdlDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Group(
                    key = "driving_privileges",
                    title = LocalizedLabel("driving_privileges"),
                    path = mockedMdocMdlDisclosurePath,
                    items = listOf(
                        ClaimDomain.Group(
                            key = "driving_privileges-1",
                            title = LocalizedLabel("driving_privileges 1"),
                            path = mdlGroupPath(ClaimPathSegment.Index(0)),
                            items = listOf(
                                ClaimDomain.Primitive(
                                    key = "vehicle_category_code",
                                    title = LocalizedLabel("vehicle_category_code"),
                                    path = mockedMdocMdlDisclosurePath,
                                    isRequired = false,
                                    value = "A",
                                ),
                                ClaimDomain.Group(
                                    key = "codes",
                                    title = LocalizedLabel("codes"),
                                    path = mdlGroupPath(
                                        ClaimPathSegment.Index(0),
                                        ClaimPathSegment.Key("codes")
                                    ),
                                    items = listOf(
                                        ClaimDomain.Primitive(
                                            key = "codes",
                                            title = LocalizedLabel("codes"),
                                            path = mockedMdocMdlDisclosurePath,
                                            isRequired = false,
                                            value = "S01",
                                        ),
                                    ),
                                ),
                            ),
                        ),
                        ClaimDomain.Group(
                            key = "driving_privileges-2",
                            title = LocalizedLabel("driving_privileges 2"),
                            path = mdlGroupPath(ClaimPathSegment.Index(1)),
                            items = listOf(
                                ClaimDomain.Primitive(
                                    key = "vehicle_category_code",
                                    title = LocalizedLabel("vehicle_category_code"),
                                    path = mockedMdocMdlDisclosurePath,
                                    isRequired = false,
                                    value = "B",
                                ),
                                ClaimDomain.Group(
                                    key = "codes",
                                    title = LocalizedLabel("codes"),
                                    path = mdlGroupPath(
                                        ClaimPathSegment.Index(1),
                                        ClaimPathSegment.Key("codes")
                                    ),
                                    items = listOf(
                                        ClaimDomain.Primitive(
                                            key = "codes",
                                            title = LocalizedLabel("codes"),
                                            path = mockedMdocMdlDisclosurePath,
                                            isRequired = false,
                                            value = "S02",
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
            ),
            allItems,
        )
    }

    // Case 12:
    // 1. The same map-with-collection entry as Case 11, but as a SINGLE-element list.
    //
    // Case 12 Expected Result:
    // No numbered sub-group (numbering requires a multi-element list): one outer Group
    // wrapping the entry's flat children directly.
    @Test
    fun `Given Case 12, When createKeyValue is called, Then Case 12 Expected Result is returned`() {
        // Given
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = listOf(
                mapOf(
                    "vehicle_category_code" to "A",
                    "codes" to listOf("S01"),
                ),
            ),
            groupKey = "driving_privileges",
            disclosurePath = mockedMdocMdlDisclosurePath,
            groupPath = mockedMdocMdlDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        val outerGroup = allItems.single() as ClaimDomain.Group
        assertEquals("driving_privileges", outerGroup.key)
        assertEquals(
            listOf("vehicle_category_code", "codes"),
            outerGroup.items.map { it.key },
        )
    }

    // Case 13:
    // 1. An SD-JWT-typed disclosure path; item is a plain String.
    //
    // Case 13 Expected Result:
    // One Primitive carrying the SD-JWT-typed path unchanged.
    @Test
    fun `Given Case 13, When createKeyValue is called, Then Case 13 Expected Result is returned`() {
        // Given
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = "Some value",
            groupKey = "test_claim",
            disclosurePath = mockedSdJwtDisclosurePath,
            groupPath = mockedSdJwtDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Primitive(
                    key = "test_claim",
                    title = LocalizedLabel("test_claim"),
                    path = mockedSdJwtDisclosurePath,
                    isRequired = false,
                    value = "Some value",
                )
            ),
            allItems,
        )
    }

    // Case 14:
    // 1. An SD-JWT-typed disclosure path; item is a record-level collection of primitives.
    //
    // Case 14 Expected Result:
    // The same wrapper-Group shape as the mdoc Case 10, but every path — including the
    // UI-group path — is SD-JWT-typed.
    @Test
    fun `Given Case 14, When createKeyValue is called, Then Case 14 Expected Result is returned`() {
        // Given
        val allItems = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = listOf("SE", "DK"),
            groupKey = "nationalities",
            disclosurePath = mockedSdJwtDisclosurePath,
            groupPath = mockedSdJwtDisclosurePath,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = allItems,
        )

        // Then
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Group(
                    key = "nationalities",
                    title = LocalizedLabel("nationalities"),
                    path = mockedSdJwtDisclosurePath,
                    items = listOf(
                        ClaimDomain.Primitive(
                            key = "nationalities",
                            title = LocalizedLabel("nationalities"),
                            path = mockedSdJwtDisclosurePath,
                            isRequired = false,
                            value = "SE",
                        ),
                        ClaimDomain.Primitive(
                            key = "nationalities",
                            title = LocalizedLabel("nationalities"),
                            path = mockedSdJwtDisclosurePath,
                            isRequired = false,
                            value = "DK",
                        ),
                    ),
                )
            ),
            allItems,
        )
    }

    // Case 15:
    // An SD-JWT leaf contains nested objects in an array with a missing middle entry.
    //
    // Case 15 Expected Result:
    // UI groups retain their original array positions and object keys. All fields still
    // represent the original leaf, even when intermediate objects are flattened.
    @Test
    fun `Given a structured SD-JWT value, When creating groups, Then paths keep source indices and disclosure`() {
        // Given
        val path = mockedSdJwtDisclosurePath
        val groups = mutableListOf<ClaimDomain>()

        // When
        createKeyValue(
            item = listOf(
                mapOf("contact" to mapOf("city" to "Athens")),
                null,
                mapOf("contact" to mapOf("city" to "Berlin")),
            ),
            groupKey = "test_claim",
            disclosurePath = path,
            groupPath = path,
            resourceProvider = resourceProvider,
            claimMetaData = null,
            allItems = groups,
        )

        // Then
        val expected = listOf(0, 2).map { index ->
            path.copy(
                segments = path.segments + ClaimPathSegment.Index(index) + ClaimPathSegment.Key(
                    "contact"
                )
            )
        }
        assertEquals(expected, groups.map { group -> group.path })
        groups.forEach { group ->
            val leaf = (group as ClaimDomain.Group).items.single() as ClaimDomain.Primitive
            assertEquals(path, leaf.path)
        }
    }

    //endregion

    //region documentHasExpired

    // Case 1:
    // 1. The current date is after the expiration date.
    //
    // Case 1 Expected Result:
    // true.
    @Test
    fun `Given Case 1, When documentHasExpired is called, Then Case 1 Expected Result is returned`() {
        // When
        val result = documentHasExpired(
            documentExpirationDate = Instant.parse("2024-01-01T00:00:00Z"),
            currentDate = LocalDate.of(2024, 1, 2),
            zoneId = ZoneId.of("UTC"),
        )

        // Then
        assertTrue(result)
    }

    // Case 2:
    // 1. The current date is before the expiration date.
    //
    // Case 2 Expected Result:
    // false.
    @Test
    fun `Given Case 2, When documentHasExpired is called, Then Case 2 Expected Result is returned`() {
        // When
        val result = documentHasExpired(
            documentExpirationDate = Instant.parse("2024-01-01T00:00:00Z"),
            currentDate = LocalDate.of(2023, 12, 31),
            zoneId = ZoneId.of("UTC"),
        )

        // Then
        assertFalse(result)
    }

    // Case 3:
    // 1. The current date IS the expiration date.
    //
    // Case 3 Expected Result:
    // false — a document expires strictly after its expiration day, not on it.
    @Test
    fun `Given Case 3, When documentHasExpired is called, Then Case 3 Expected Result is returned`() {
        // When
        val result = documentHasExpired(
            documentExpirationDate = Instant.parse("2024-01-01T12:00:00Z"),
            currentDate = LocalDate.of(2024, 1, 1),
            zoneId = ZoneId.of("UTC"),
        )

        // Then
        assertFalse(result)
    }

    //endregion

    //region transformPathsToDomainClaims

    // Case 1:
    // 1. Two flat mdoc claims, supplied in NON-alphabetical order, both requested by path.
    //
    // Case 1 Expected Result:
    // One Primitive per claim, sorted alphabetically by display title, each carrying its
    // own disclosure path and stringified value.
    @Test
    fun `Given Case 1, When transformPathsToDomainClaims is called, Then Case 1 Expected Result is returned`() {
        // Given
        val givenNamePath = mdocPath(dataElementName = "given_name")
        val familyNamePath = mdocPath(dataElementName = "family_name")

        // When
        val result = transformPathsToDomainClaims(
            paths = listOf(givenNamePath, familyNamePath),
            claims = listOf(
                mockedMdocClaim(dataElementName = "given_name", value = "JAN"),
                mockedMdocClaim(dataElementName = "family_name", value = "ANDERSSON"),
            ),
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        )

        // Then
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Primitive(
                    key = "family_name",
                    title = LocalizedLabel("family_name"),
                    path = familyNamePath,
                    isRequired = false,
                    value = "ANDERSSON",
                ),
                ClaimDomain.Primitive(
                    key = "given_name",
                    title = LocalizedLabel("given_name"),
                    path = givenNamePath,
                    isRequired = false,
                    value = "JAN",
                ),
            ),
            result,
        )
    }

    // Case 2:
    // 1. A nested SD-JWT claim (place_of_birth -> locality), requested by its full path.
    //
    // Case 2 Expected Result:
    // A Group for the parent segment (path = the one-segment prefix) wrapping the leaf
    // Primitive (path = the full disclosure path).
    @Test
    fun `Given Case 2, When transformPathsToDomainClaims is called, Then Case 2 Expected Result is returned`() {
        // Given
        val disclosurePath = ClaimPathDomain.ofPlainKeys(
            names = listOf("place_of_birth", "locality"),
            type = ClaimType.SdJwtVc,
        )
        val placeOfBirth = mockedSdJwtVcClaim(
            pathElement = ClaimPathElement.Claim("place_of_birth"),
            children = listOf(
                mockedSdJwtVcClaim(
                    pathElement = ClaimPathElement.Claim("locality"),
                    value = "KATRINEHOLM",
                ),
            ),
        )

        // When
        val result = transformPathsToDomainClaims(
            paths = listOf(disclosurePath),
            claims = listOf(placeOfBirth),
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        )

        // Then
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Group(
                    key = "place_of_birth",
                    title = LocalizedLabel("place_of_birth"),
                    path = ClaimPathDomain.ofPlainKeys(
                        names = listOf("place_of_birth"),
                        type = ClaimType.SdJwtVc,
                    ),
                    items = listOf(
                        ClaimDomain.Primitive(
                            key = "locality",
                            title = LocalizedLabel("locality"),
                            path = disclosurePath,
                            isRequired = false,
                            value = "KATRINEHOLM",
                        ),
                    ),
                )
            ),
            result,
        )
    }

    // Case 3:
    // 1. A requested path that matches no stored claim.
    //
    // Case 3 Expected Result:
    // An empty list — nothing is invented for an unmatched path.
    @Test
    fun `Given Case 3, When transformPathsToDomainClaims is called, Then Case 3 Expected Result is returned`() {
        // When
        val result = transformPathsToDomainClaims(
            paths = listOf(mdocPath(dataElementName = "given_name")),
            claims = listOf(
                mockedMdocClaim(dataElementName = "family_name", value = "ANDERSSON"),
            ),
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        )

        // Then
        assertEquals(emptyList<ClaimDomain>(), result)
    }

    // Case 4:
    // 1. A matched claim whose stored value is null.
    //
    // Case 4 Expected Result:
    // An empty list — a null value contributes no node.
    @Test
    fun `Given Case 4, When transformPathsToDomainClaims is called, Then Case 4 Expected Result is returned`() {
        // When
        val result = transformPathsToDomainClaims(
            paths = listOf(mdocPath(dataElementName = "family_name")),
            claims = listOf(
                mockedMdocClaim(dataElementName = "family_name", value = null),
            ),
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        )

        // Then
        assertEquals(emptyList<ClaimDomain>(), result)
    }

    // Case 5:
    // 1. A THREE-level nested SD-JWT claim (address -> region -> municipality), requested
    //    by its full path.
    // 2. Every level carries issuer-metadata translations — the "address" level with
    //    MULTIPLE locales (Greek + the user's English, English last).
    //
    // Case 5 Expected Result:
    // Each group keeps its path prefix and all title translations. The leaf keeps its
    // full path, its own translations and its raw value.
    @Test
    fun `Given Case 5, When transformPathsToDomainClaims is called, Then Case 5 Expected Result is returned`() {
        // Given
        val disclosurePath = ClaimPathDomain.ofPlainKeys(
            names = listOf("address", "region", "municipality"),
            type = ClaimType.SdJwtVc,
        )
        val address = mockedSdJwtVcClaim(
            pathElement = ClaimPathElement.Claim("address"),
            issuerMetadata = mockedTranslatedClaimMetaData(
                englishName = "Address",
                "el" to "Διεύθυνση",
            ),
            children = listOf(
                mockedSdJwtVcClaim(
                    pathElement = ClaimPathElement.Claim("region"),
                    issuerMetadata = mockedTranslatedClaimMetaData(englishName = "Region"),
                    children = listOf(
                        mockedSdJwtVcClaim(
                            pathElement = ClaimPathElement.Claim("municipality"),
                            issuerMetadata = mockedTranslatedClaimMetaData(englishName = "Municipality"),
                            value = "KATRINEHOLM",
                        ),
                    ),
                ),
            ),
        )

        // When
        val result = transformPathsToDomainClaims(
            paths = listOf(disclosurePath),
            claims = listOf(address),
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        )

        // Then
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Group(
                    key = "address",
                    title = mockedLabel("address", "el" to "Διεύθυνση", "en" to "Address"),
                    path = ClaimPathDomain.ofPlainKeys(
                        names = listOf("address"),
                        type = ClaimType.SdJwtVc,
                    ),
                    items = listOf(
                        ClaimDomain.Group(
                            key = "region",
                            title = mockedLabel("region", "en" to "Region"),
                            path = ClaimPathDomain.ofPlainKeys(
                                names = listOf("address", "region"),
                                type = ClaimType.SdJwtVc,
                            ),
                            items = listOf(
                                ClaimDomain.Primitive(
                                    key = "municipality",
                                    title = mockedLabel("municipality", "en" to "Municipality"),
                                    path = disclosurePath,
                                    isRequired = false,
                                    value = "KATRINEHOLM",
                                ),
                            ),
                        ),
                    ),
                )
            ),
            result,
        )
    }

    // Case 6:
    // 1. An SD-JWT ARRAY claim (nationalities) whose children carry ArrayElement path
    //    elements, requested per element via typed Index paths.
    // 2. The parent claim carries multi-locale translations; the array-element children
    //    have NULL metadata.
    //
    // Case 6 Expected Result:
    // One group retains the array's translations. Each child uses its index as its key
    // and fallback title and keeps its full path and value.
    @Test
    fun `Given Case 6, When transformPathsToDomainClaims is called, Then Case 6 Expected Result is returned`() {
        // Given
        val firstElementPath = ClaimPathDomain(
            segments = listOf(ClaimPathSegment.Key("nationalities"), ClaimPathSegment.Index(0)),
            type = ClaimType.SdJwtVc,
        )
        val secondElementPath = ClaimPathDomain(
            segments = listOf(ClaimPathSegment.Key("nationalities"), ClaimPathSegment.Index(1)),
            type = ClaimType.SdJwtVc,
        )
        val nationalities = mockedSdJwtVcClaim(
            pathElement = ClaimPathElement.Claim("nationalities"),
            issuerMetadata = mockedTranslatedClaimMetaData(
                englishName = "Nationalities",
                "el" to "Υπηκοότητες",
            ),
            children = listOf(
                mockedSdJwtVcClaim(pathElement = ClaimPathElement.ArrayElement(0), value = "SE"),
                mockedSdJwtVcClaim(pathElement = ClaimPathElement.ArrayElement(1), value = "DK"),
            ),
        )

        // When
        val result = transformPathsToDomainClaims(
            paths = listOf(firstElementPath, secondElementPath),
            claims = listOf(nationalities),
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        )

        // Then
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Group(
                    key = "nationalities",
                    title = mockedLabel(
                        "nationalities",
                        "el" to "Υπηκοότητες",
                        "en" to "Nationalities"
                    ),
                    path = ClaimPathDomain.ofPlainKeys(
                        names = listOf("nationalities"),
                        type = ClaimType.SdJwtVc,
                    ),
                    items = listOf(
                        ClaimDomain.Primitive(
                            key = "0",
                            title = LocalizedLabel("0"),
                            path = firstElementPath,
                            isRequired = false,
                            value = "SE",
                        ),
                        ClaimDomain.Primitive(
                            key = "1",
                            title = LocalizedLabel("1"),
                            path = secondElementPath,
                            isRequired = false,
                            value = "DK",
                        ),
                    ),
                )
            ),
            result,
        )
    }

    // Case 7:
    // 1. An mdoc claim whose stored VALUE is a structured map with all-named children
    //    (place_of_birth { locality, country }).
    // 2. The claim carries multi-locale translations.
    //
    // Case 7 Expected Result:
    // The group retains all translations and the mdoc element path. Its children are sorted alphabetically.
    @Test
    fun `Given Case 7, When transformPathsToDomainClaims is called, Then Case 7 Expected Result is returned`() {
        // Given
        val disclosurePath = mdocPath(dataElementName = "place_of_birth")

        // When
        val result = transformPathsToDomainClaims(
            paths = listOf(disclosurePath),
            claims = listOf(
                mockedMdocClaim(
                    dataElementName = "place_of_birth",
                    value = mapOf(
                        "locality" to "KATRINEHOLM",
                        "country" to "SE",
                    ),
                    issuerMetadata = mockedTranslatedClaimMetaData(
                        englishName = "Place of birth",
                        "el" to "Τόπος γέννησης",
                        "sv" to "Födelseort",
                    ),
                ),
            ),
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        )

        // Then
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Group(
                    key = "place_of_birth",
                    title = mockedLabel(
                        "place_of_birth",
                        "el" to "Τόπος γέννησης",
                        "sv" to "Födelseort",
                        "en" to "Place of birth",
                    ),
                    path = disclosurePath,
                    items = listOf(
                        ClaimDomain.Primitive(
                            key = "country",
                            title = LocalizedLabel("country"),
                            path = disclosurePath,
                            isRequired = false,
                            value = "SE",
                        ),
                        ClaimDomain.Primitive(
                            key = "locality",
                            title = LocalizedLabel("locality"),
                            path = disclosurePath,
                            isRequired = false,
                            value = "KATRINEHOLM",
                        ),
                    ),
                )
            ),
            result,
        )
    }

    // Case 8:
    // 1. An mdoc claim shaped like a real stored mDL `driving_privileges` element: an ARRAY of
    //    two entry maps, each holding a `codes` ARRAY OF MAPS (one + three named fields),
    //    two date strings, and a primitive — array > map > array > map.
    // 2. The claim carries English and Greek displays, including on each numbered group.
    //
    // Case 8 Expected Result:
    // The outer group and its numbered children retain both translations. Each codes
    // element has its own group. Dates are formatted and every level is sorted by title.
    @Test
    fun `Given Case 8, When transformPathsToDomainClaims is called, Then Case 8 Expected Result is returned`() {
        // Given
        val disclosurePath = mockedMdocMdlDisclosurePath

        // When
        val result = transformPathsToDomainClaims(
            paths = listOf(disclosurePath),
            claims = listOf(
                mockedMdocClaim(
                    dataElementName = "driving_privileges",
                    nameSpace = mockedMdocMdlNameSpace,
                    value = listOf(
                        mapOf(
                            "codes" to listOf(
                                mapOf("code" to "78"),
                                mapOf("code" to "S02", "sign" to "<=", "value" to "5"),
                            ),
                            "issue_date" to "2000-01-01",
                            "expiry_date" to "2040-12-31",
                            "vehicle_category_code" to "B",
                        ),
                        mapOf(
                            "codes" to listOf(
                                mapOf("code" to "S03", "sign" to "<=", "value" to "125"),
                            ),
                            "issue_date" to "2000-01-01",
                            "expiry_date" to "2040-12-31",
                            "vehicle_category_code" to "A",
                        ),
                    ),
                    issuerMetadata = mockedTranslatedClaimMetaData(
                        englishName = "Driving Privileges",
                        "el" to "Κατηγορίες οδήγησης",
                    ),
                ),
            ),
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        )

        // Then
        val expectedFirstEntryGroup = ClaimDomain.Group(
            key = "driving_privileges-1",
            title = mockedLabel(
                "driving_privileges 1",
                "el" to "Κατηγορίες οδήγησης 1",
                "en" to "Driving Privileges 1",
            ),
            path = mdlGroupPath(ClaimPathSegment.Index(0)),
            items = listOf(
                ClaimDomain.Group(
                    key = "codes",
                    title = LocalizedLabel("codes"),
                    path = mdlGroupPath(
                        ClaimPathSegment.Index(0),
                        ClaimPathSegment.Key("codes"),
                        ClaimPathSegment.Index(0),
                    ),
                    items = listOf(
                        ClaimDomain.Primitive(
                            key = "code",
                            title = LocalizedLabel("code"),
                            path = disclosurePath,
                            isRequired = false,
                            value = "78",
                        ),
                    ),
                ),
                ClaimDomain.Group(
                    key = "codes",
                    title = LocalizedLabel("codes"),
                    path = mdlGroupPath(
                        ClaimPathSegment.Index(0),
                        ClaimPathSegment.Key("codes"),
                        ClaimPathSegment.Index(1),
                    ),
                    items = listOf(
                        ClaimDomain.Primitive(
                            key = "code",
                            title = LocalizedLabel("code"),
                            path = disclosurePath,
                            isRequired = false,
                            value = "S02",
                        ),
                        ClaimDomain.Primitive(
                            key = "sign",
                            title = LocalizedLabel("sign"),
                            path = disclosurePath,
                            isRequired = false,
                            value = "<=",
                        ),
                        ClaimDomain.Primitive(
                            key = "value",
                            title = LocalizedLabel("value"),
                            path = disclosurePath,
                            isRequired = false,
                            value = "5",
                        ),
                    ),
                ),
                ClaimDomain.Primitive(
                    key = "expiry_date",
                    title = LocalizedLabel("expiry_date"),
                    path = disclosurePath,
                    isRequired = false,
                    value = "31 Dec 2040",
                ),
                ClaimDomain.Primitive(
                    key = "issue_date",
                    title = LocalizedLabel("issue_date"),
                    path = disclosurePath,
                    isRequired = false,
                    value = "1 Jan 2000",
                ),
                ClaimDomain.Primitive(
                    key = "vehicle_category_code",
                    title = LocalizedLabel("vehicle_category_code"),
                    path = disclosurePath,
                    isRequired = false,
                    value = "B",
                ),
            ),
        )
        val expectedSecondEntryGroup = ClaimDomain.Group(
            key = "driving_privileges-2",
            title = mockedLabel(
                "driving_privileges 2",
                "el" to "Κατηγορίες οδήγησης 2",
                "en" to "Driving Privileges 2",
            ),
            path = mdlGroupPath(ClaimPathSegment.Index(1)),
            items = listOf(
                ClaimDomain.Group(
                    key = "codes",
                    title = LocalizedLabel("codes"),
                    path = mdlGroupPath(
                        ClaimPathSegment.Index(1),
                        ClaimPathSegment.Key("codes"),
                        ClaimPathSegment.Index(0),
                    ),
                    items = listOf(
                        ClaimDomain.Primitive(
                            key = "code",
                            title = LocalizedLabel("code"),
                            path = disclosurePath,
                            isRequired = false,
                            value = "S03",
                        ),
                        ClaimDomain.Primitive(
                            key = "sign",
                            title = LocalizedLabel("sign"),
                            path = disclosurePath,
                            isRequired = false,
                            value = "<=",
                        ),
                        ClaimDomain.Primitive(
                            key = "value",
                            title = LocalizedLabel("value"),
                            path = disclosurePath,
                            isRequired = false,
                            value = "125",
                        ),
                    ),
                ),
                ClaimDomain.Primitive(
                    key = "expiry_date",
                    title = LocalizedLabel("expiry_date"),
                    path = disclosurePath,
                    isRequired = false,
                    value = "31 Dec 2040",
                ),
                ClaimDomain.Primitive(
                    key = "issue_date",
                    title = LocalizedLabel("issue_date"),
                    path = disclosurePath,
                    isRequired = false,
                    value = "1 Jan 2000",
                ),
                ClaimDomain.Primitive(
                    key = "vehicle_category_code",
                    title = LocalizedLabel("vehicle_category_code"),
                    path = disclosurePath,
                    isRequired = false,
                    value = "A",
                ),
            ),
        )
        assertEquals(
            listOf<ClaimDomain>(
                ClaimDomain.Group(
                    key = "driving_privileges",
                    title = mockedLabel(
                        "driving_privileges",
                        "el" to "Κατηγορίες οδήγησης",
                        "en" to "Driving Privileges",
                    ),
                    path = disclosurePath,
                    items = listOf(
                        expectedFirstEntryGroup,
                        expectedSecondEntryGroup,
                    ),
                )
            ),
            result,
        )
    }

    // Case 9:
    // 1. The English titles sort in the opposite order from the claim keys and Greek titles.
    // 2. The same paths are mapped in English and Greek.
    //
    // Case 9 Expected Result:
    // Each tree follows the titles in the supplied locale.
    @Test
    fun `Given translated claims, When building the tree, Then the selected language determines the order`() {
        // Given
        val claims = listOf(
            mockedMdocClaim(
                dataElementName = "family_name",
                value = "ANDERSSON",
                issuerMetadata = mockedTranslatedClaimMetaData("Last name", "el" to "Επώνυμο"),
            ),
            mockedMdocClaim(
                dataElementName = "given_name",
                value = "JAN",
                issuerMetadata = mockedTranslatedClaimMetaData("First name", "el" to "Όνομα"),
            ),
        )
        val paths = listOf(mdocPath("family_name"), mdocPath("given_name"))

        // When
        val english = transformPathsToDomainClaims(
            paths = paths,
            claims = claims,
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        )
        val greek = transformPathsToDomainClaims(
            paths = paths,
            claims = claims,
            resourceProvider = resourceProvider,
            locale = Locale.forLanguageTag("el-GR"),
        )

        // Then
        assertEquals(listOf("given_name", "family_name"), english.map { claim -> claim.key })
        assertEquals(listOf("family_name", "given_name"), greek.map { claim -> claim.key })
    }

    /**
     * Case 10:
     * 1. Only the first mDL driving privilege has a restriction.
     *
     * Case 10 Expected Result:
     * Each category keeps its source index. The restriction belongs to the first privilege
     * and all fields share the driving privileges disclosure.
     */
    @Test
    fun `Given privileges with and without codes, When building the tree, Then each keeps its source path`() {
        // Given
        val privileges = mockedMdocClaim(
            dataElementName = "driving_privileges",
            nameSpace = mockedMdocMdlNameSpace,
            value = listOf(
                mapOf("vehicle_category_code" to "B", "codes" to listOf(mapOf("code" to "78"))),
                mapOf("vehicle_category_code" to "A"),
            ),
        )

        // When
        val result = transformPathsToDomainClaims(
            paths = listOf(mockedMdocMdlDisclosurePath),
            claims = listOf(privileges),
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        )

        // Then
        assertEquals(2, result.size)
        val groups = result.filterIsInstance<ClaimDomain.Group>()
        val restricted =
            groups.single { group -> group.path == mdlGroupPath(ClaimPathSegment.Index(0)) }
        val unrestricted =
            groups.single { group -> group.path == mdlGroupPath(ClaimPathSegment.Index(1)) }
        val codes = restricted.items.filterIsInstance<ClaimDomain.Group>().single()
        assertEquals(
            mdlGroupPath(
                ClaimPathSegment.Index(0),
                ClaimPathSegment.Key("codes"),
                ClaimPathSegment.Index(0)
            ),
            codes.path,
        )
        val category = restricted.items.filterIsInstance<ClaimDomain.Primitive>().single()
        val restriction = codes.items.single() as ClaimDomain.Primitive
        val otherCategory = unrestricted.items.single() as ClaimDomain.Primitive
        assertEquals("B", category.value)
        assertEquals("78", restriction.value)
        assertEquals("A", otherCategory.value)
        listOf(category, restriction, otherCategory).forEach { field ->
            assertEquals(mockedMdocMdlDisclosurePath, field.path)
        }
    }

    /**
     * Case 11:
     * 1. A PDA1 mdoc stores two workplaces inside the places_of_work data element.
     *
     * Case 11 Expected Result:
     * Each workplace path includes the enclosing object key and the original array index.
     * Its fields share the enclosing mdoc disclosure.
     */
    @Test
    fun `Given two PDA1 workplaces, When building the tree, Then both paths include the nested array key`() {
        // Given
        val namespace = "eu.europa.ec.eudi.pda1.1"
        val first = mapOf("company" to "Beta", "country_code" to "PT")
        val second = mapOf("company" to "Alpha", "country_code" to "ES")
        val places = mockedMdocClaim(
            dataElementName = "places_of_work",
            nameSpace = namespace,
            value = mapOf("place_of_work" to listOf(first, second)),
        )
        val disclosure = ClaimPathDomain.ofPlainKeys(
            names = listOf("places_of_work"),
            type = ClaimType.MsoMdoc(namespace),
        )

        // When
        val result = transformPathsToDomainClaims(
            paths = listOf(disclosure),
            claims = listOf(places),
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        )

        // Then
        val workplaces = disclosure.child(ClaimPathSegment.Key("place_of_work"))
        assertEquals(2, result.size)
        val fieldsByPath = result.associate { group ->
            val fields =
                (group as ClaimDomain.Group).items.map { item -> item as ClaimDomain.Primitive }
            fields.forEach { field -> assertEquals(disclosure, field.path) }
            group.path to fields.associate { field -> field.key to field.value }
        }
        assertEquals(
            mapOf(
                workplaces.child(ClaimPathSegment.Index(0)) to first,
                workplaces.child(ClaimPathSegment.Index(1)) to second,
            ),
            fieldsByPath,
        )
    }

    /**
     * Case 12:
     * 1. The issuer lists Greek before English for the family name.
     * 2. The given name has only an English translation and the birth place has no metadata.
     *
     * Case 12 Expected Result:
     * Each title resolves to the matching translation, the first published name or the claim key.
     */
    @Test
    fun `Given claims with different translations, When resolving their titles, Then each uses its own fallback`() {
        // Given
        val claims = listOf(
            mockedMdocClaim(
                dataElementName = "family_name",
                value = "ANDERSSON",
                issuerMetadata = mockedTranslatedClaimMetaData("Family name", "el" to "Επώνυμο"),
            ),
            mockedMdocClaim(
                dataElementName = "given_name",
                value = "JAN",
                issuerMetadata = mockedTranslatedClaimMetaData(englishName = "Given name"),
            ),
            mockedMdocClaim(dataElementName = "birth_place", value = "Stockholm"),
        )

        // When
        val titles = transformPathsToDomainClaims(
            paths = claims.map { claim -> mdocPath(claim.dataElementName) },
            claims = claims,
            resourceProvider = resourceProvider,
            locale = mockedDefaultLocale,
        ).associate { claim -> claim.key to claim.title }

        // Then
        assertEquals("Family name", titles.getValue("family_name").resolve(mockedDefaultLocale))
        assertEquals("Επώνυμο", titles.getValue("family_name").resolve(Locale.FRENCH))
        assertEquals("Given name", titles.getValue("given_name").resolve(mockedDefaultLocale))
        assertEquals("birth_place", titles.getValue("birth_place").resolve(mockedDefaultLocale))
    }

    //endregion

    //region helper functions

    private val mockedMdocPidDisclosurePath: ClaimPathDomain = ClaimPathDomain.ofPlainKeys(
        names = listOf("test_claim"),
        type = ClaimType.MsoMdoc(namespace = mockedMdocPidNameSpace),
    )

    private val mockedMdocMdlDisclosurePath: ClaimPathDomain = ClaimPathDomain.ofPlainKeys(
        names = listOf("driving_privileges"),
        type = ClaimType.MsoMdoc(namespace = mockedMdocMdlNameSpace),
    )

    private val mockedSdJwtDisclosurePath: ClaimPathDomain = ClaimPathDomain.ofPlainKeys(
        names = listOf("test_claim"),
        type = ClaimType.SdJwtVc,
    )

    private fun mdlGroupPath(vararg segments: ClaimPathSegment): ClaimPathDomain =
        mockedMdocMdlDisclosurePath.copy(segments = mockedMdocMdlDisclosurePath.segments + segments)

    private fun mdocPath(dataElementName: String): ClaimPathDomain =
        ClaimPathDomain.ofPlainKeys(
            names = listOf(dataElementName),
            type = ClaimType.MsoMdoc(namespace = mockedMdocPidNameSpace),
        )

    private fun mockedMdocDocument(vararg claims: MsoMdocClaim): IssuedDocument {
        val data = mock<MsoMdocData>()
        whenever(data.claims).thenReturn(claims.toList())

        val document = mock<IssuedDocument>()
        whenever(document.data).thenReturn(data)
        return document
    }

    private fun mockedClaimDisplay(name: String, locale: Locale): IssuerMetadata.Claim.Display {
        val display = mock<IssuerMetadata.Claim.Display>()
        whenever(display.name).thenReturn(name)
        whenever(display.locale).thenReturn(locale)
        return display
    }

    private fun mockedLabel(fallback: String, vararg names: Pair<String, String>) = LocalizedLabel(
        fallback = fallback,
        translations = names.map { (languageTag, text) ->
            LocalizedLabel.Translation(locale = Locale.forLanguageTag(languageTag), text = text)
        },
    )

    private fun mockedClaimMetaData(vararg displays: IssuerMetadata.Claim.Display): IssuerMetadata.Claim {
        val claimMetaData = mock<IssuerMetadata.Claim>()
        whenever(claimMetaData.display).thenReturn(displays.toList())
        return claimMetaData
    }

    /**
     * Adds the English name after the supplied translations so tests can distinguish
     * a language match from a fallback to the first display entry.
     */
    private fun mockedTranslatedClaimMetaData(
        englishName: String,
        vararg otherLocaleNames: Pair<String, String>,
    ): IssuerMetadata.Claim {
        val otherDisplays = otherLocaleNames.map { (languageTag, name) ->
            mockedClaimDisplay(name = name, locale = Locale.forLanguageTag(languageTag))
        }
        val displays = otherDisplays + mockedClaimDisplay(
            name = englishName,
            locale = Locale.ENGLISH,
        )
        return mockedClaimMetaData(*displays.toTypedArray())
    }

    //endregion
}