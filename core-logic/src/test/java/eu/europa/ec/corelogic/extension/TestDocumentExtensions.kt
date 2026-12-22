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

package eu.europa.ec.corelogic.extension

import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.eudi.wallet.document.metadata.IssuerMetadata
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.multipaz.credential.SecureAreaBoundCredential
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toJavaInstant

class TestDocumentExtensions {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    //region localizedName

    /**
     * Case 1:
     * 1. The stored document has English first and Greek second.
     * Case 1 Expected Result:
     * The same document follows the current language, including a regional Greek locale.
     */
    @Test
    fun `Given a bilingual document, When the language changes, Then its title follows the language`() {
        // Given
        val document = mockDocumentWithDisplay(
            listOf(
                IssuerMetadata.Display(name = "Identity card", locale = Locale.ENGLISH),
                IssuerMetadata.Display(name = "Ταυτότητα", locale = Locale.forLanguageTag("el")),
            )
        )

        // When
        val greekTitle = document.localizedName(Locale.forLanguageTag("el-GR"))
        val englishTitle = document.localizedName(Locale.ENGLISH)

        // Then
        assertEquals("Ταυτότητα", greekTitle)
        assertEquals("Identity card", englishTitle)
    }

    /**
     * Case 2:
     * 1. Neither published name is in the user's language.
     * Case 2 Expected Result:
     * The issuer's first name is shown.
     */
    @Test
    fun `Given no matching language, When localizedName is called, Then the first name is returned`() {
        // Given
        val document = mockDocumentWithDisplay(
            listOf(
                IssuerMetadata.Display(name = "Identité", locale = Locale.FRENCH),
                IssuerMetadata.Display(name = "Identity card", locale = Locale.ENGLISH),
            )
        )

        // When
        val title = document.localizedName(Locale.GERMAN)

        // Then
        assertEquals("Identité", title)
    }

    /**
     * Case 3:
     * 1. One document has no issuer metadata and another has no display entries.
     * Case 3 Expected Result:
     * Both use their stored name.
     */
    @Test
    fun `Given no display entries, When localizedName is called, Then the stored name is returned`() {
        // Given
        val legacyDocument = mockDocumentWithDisplay(null)
        val emptyDisplayDocument = mockDocumentWithDisplay(emptyList())

        // When
        val legacyTitle = legacyDocument.localizedName(Locale.GERMAN)
        val emptyDisplayTitle = emptyDisplayDocument.localizedName(Locale.GERMAN)

        // Then
        assertEquals("Stored PID", legacyTitle)
        assertEquals("Stored PID", emptyDisplayTitle)
    }

    /**
     * Case 4:
     * 1. One document has a blank Greek name and an English one, another has only blank names.
     * Case 4 Expected Result:
     * The first shows its English name in Greek, the second its stored name.
     */
    @Test
    fun `Given blank names, When localizedName is called, Then the next usable name is returned`() {
        // Given
        val partlyTranslated = mockDocumentWithDisplay(
            listOf(
                IssuerMetadata.Display(name = "Identity card", locale = Locale.ENGLISH),
                IssuerMetadata.Display(name = " ", locale = Locale.forLanguageTag("el")),
            )
        )
        val unnamed = mockDocumentWithDisplay(
            listOf(IssuerMetadata.Display(name = "", locale = Locale.ENGLISH))
        )

        // When
        val partlyTranslatedTitle =
            partlyTranslated.localizedName(Locale.forLanguageTag("el-GR"))
        val unnamedTitle = unnamed.localizedName(Locale.ENGLISH)

        // Then
        assertEquals("Identity card", partlyTranslatedTitle)
        assertEquals("Stored PID", unnamedTitle)
    }

    //endregion

    //region localizedIssuerName

    /**
     * Case 1:
     * 1. The issuer has an English and a Greek name and a blank German one.
     * Case 1 Expected Result:
     * The name follows the language. The first name replaces the blank one.
     */
    @Test
    fun `Given issuer names, When localizedIssuerName is called, Then a name with text is returned`() {
        // Given
        val document = mockDocumentWithIssuerDisplay(
            listOf(
                IssuerMetadata.IssuerDisplay(name = "Ministry", locale = Locale.ENGLISH),
                IssuerMetadata.IssuerDisplay(
                    name = "Υπουργείο",
                    locale = Locale.forLanguageTag("el")
                ),
                IssuerMetadata.IssuerDisplay(name = " ", locale = Locale.GERMAN),
            )
        )

        // When
        val greekName = document.localizedIssuerName(Locale.forLanguageTag("el-GR"))
        val germanName = document.localizedIssuerName(Locale.GERMAN)

        // Then
        assertEquals("Υπουργείο", greekName)
        assertEquals("Ministry", germanName)
    }

    /**
     * Case 2:
     * 1. One document has no issuer display and another only a blank issuer name.
     * Case 2 Expected Result:
     * Neither has an issuer name.
     */
    @Test
    fun `Given no issuer name with text, When localizedIssuerName is called, Then null is returned`() {
        // Given
        val withoutDisplay = mockDocumentWithIssuerDisplay(null)
        val withBlankName = mockDocumentWithIssuerDisplay(
            listOf(IssuerMetadata.IssuerDisplay(name = "", locale = Locale.ENGLISH))
        )

        // When
        val missingName = withoutDisplay.localizedIssuerName(Locale.ENGLISH)
        val blankName = withBlankName.localizedIssuerName(Locale.ENGLISH)

        // Then
        assertNull(missingName)
        assertNull(blankName)
    }

    //endregion

    //region getExpiryDate

    /**
     * Given the batch's credentials expire on different dates.
     *
     * Then the document's expiry is the latest credential's validUntil.
     */
    @Test
    fun `Given several credentials, When getExpiryDate is called, Then the latest validUntil is returned`() {
        coroutineRule.runTest {
            // Given
            val earlier = Instant.parse("2030-01-01T00:00:00Z")
            val latest = Instant.parse("2035-01-01T00:00:00Z")
            val document = mockDocumentWithCredentials(earlier, latest)

            // When
            val result = document.getExpiryDate()

            // Then
            assertEquals(latest.toJavaInstant(), result)
        }
    }

    @Test
    fun `Given no credentials, When getExpiryDate is called, Then null is returned`() {
        coroutineRule.runTest {
            // Given
            val document = mockDocumentWithCredentials()

            // When
            val expiryDate = document.getExpiryDate()

            // Then
            assertNull(expiryDate)
        }
    }

    //endregion

    //region isExpired

    @Test
    fun `Given the latest credential is in the past, When isExpired is called, Then true is returned`() {
        coroutineRule.runTest {
            // Given
            val document = mockDocumentWithCredentials(Instant.parse("2020-01-01T00:00:00Z"))

            // When
            val expired = document.isExpired()

            // Then
            assertTrue(expired)
        }
    }

    @Test
    fun `Given the latest credential is in the future, When isExpired is called, Then false is returned`() {
        coroutineRule.runTest {
            // Given
            val document = mockDocumentWithCredentials(Instant.parse("2100-01-01T00:00:00Z"))

            // When
            val expired = document.isExpired()

            // Then
            assertFalse(expired)
        }
    }

    @Test
    fun `Given no credentials, When isExpired is called, Then false is returned`() {
        coroutineRule.runTest {
            // Given
            val document = mockDocumentWithCredentials()

            // When
            val expired = document.isExpired()

            // Then
            assertFalse(expired)
        }
    }

    //endregion

    //region helper functions

    private fun mockDocumentWithDisplay(display: List<IssuerMetadata.Display>?): IssuedDocument {
        val document = mock<IssuedDocument>()
        whenever(document.name).thenReturn("Stored PID")
        val metadata = display?.let { names ->
            IssuerMetadata(
                documentConfigurationIdentifier = "pid",
                display = names,
                claims = null,
                credentialIssuerIdentifier = "issuer",
                issuerDisplay = null,
            )
        }
        whenever(document.issuerMetadata).thenReturn(metadata)
        return document
    }

    private fun mockDocumentWithIssuerDisplay(
        issuerDisplay: List<IssuerMetadata.IssuerDisplay>?
    ): IssuedDocument {
        val document = mock<IssuedDocument>()
        whenever(document.issuerMetadata).thenReturn(
            IssuerMetadata(
                documentConfigurationIdentifier = "pid",
                display = emptyList(),
                claims = null,
                credentialIssuerIdentifier = "issuer",
                issuerDisplay = issuerDisplay,
            )
        )
        return document
    }

    private suspend fun mockDocumentWithCredentials(vararg validUntil: Instant): IssuedDocument {
        val credentials = validUntil.map { instant ->
            val credential = mock<SecureAreaBoundCredential>()
            whenever(credential.validUntil).thenReturn(instant)
            credential
        }
        val document = mock<IssuedDocument>()
        whenever(document.getCredentials()).thenReturn(credentials)
        return document
    }

    //endregion
}