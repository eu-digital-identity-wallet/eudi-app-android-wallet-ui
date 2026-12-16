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

import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.eudi.openid4vci.CredentialConfiguration
import eu.europa.ec.eudi.openid4vci.CredentialConfigurationIdentifier
import eu.europa.ec.eudi.openid4vci.CredentialMetadata
import eu.europa.ec.eudi.openid4vci.Display
import eu.europa.ec.eudi.openid4vci.MsoMdocCredential
import eu.europa.ec.eudi.openid4vci.SdJwtVcCredential
import eu.europa.ec.eudi.wallet.issue.openid4vci.Offer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.util.Locale

class TestOfferExtensions {

    //region getFailedDocumentName

    /**
     * Case 1:
     * 1. Two mdoc configurations and an SD-JWT configuration share their first display name.
     * Case 1 Expected Result:
     * The failed document type picks the correct translation.
     */
    @Test
    fun `Given two mdoc types, When getFailedDocumentName is called, Then the matching title is returned`() {
        // Given
        val offer = mockOffer(
            MsoMdocCredential(docType = "student", credentialMetadata = cardMetadata("Φοιτητική κάρτα")),
            MsoMdocCredential(docType = "employee", credentialMetadata = cardMetadata("Κάρτα προσωπικού")),
            SdJwtVcCredential(type = "urn:visitor", credentialMetadata = cardMetadata("Κάρτα επισκέπτη")),
        )

        // When
        val name = offer.getFailedDocumentName("employee", "Card")

        // Then
        assertEquals("Card", name.resolve(Locale.ENGLISH))
        assertEquals("Κάρτα προσωπικού", name.resolve(Locale.forLanguageTag("el-GR")))
    }

    /**
     * Case 2:
     * 1. The SD-JWT failure contains its first display name and no credential type.
     * Case 2 Expected Result:
     * A unique configuration supplies the translation.
     */
    @Test
    fun `Given one matching SD-JWT, When getFailedDocumentName is called, Then its translated name is returned`() {
        // Given
        val offer = mockOffer(
            SdJwtVcCredential(type = "urn:student", credentialMetadata = cardMetadata("Φοιτητική κάρτα")),
        )

        // When
        val name = offer.getFailedDocumentName("Not mso_mdoc format", "Card")

        // Then
        assertEquals("Φοιτητική κάρτα", name.resolve(Locale.forLanguageTag("el")))
        assertEquals("Card", name.resolve(Locale.FRENCH))
    }

    /**
     * Case 3:
     * 1. Two SD-JWT configurations share their first name and have different translations.
     * Case 3 Expected Result:
     * An ambiguous or unrecognized failure keeps the name supplied by Core.
     */
    @Test
    fun `Given an ambiguous or missing match, When getFailedDocumentName is called, Then the stored name is returned`() {
        // Given
        val offer = mockOffer(
            SdJwtVcCredential(type = "urn:student", credentialMetadata = cardMetadata("Φοιτητική κάρτα")),
            SdJwtVcCredential(type = "urn:employee", credentialMetadata = cardMetadata("Κάρτα προσωπικού")),
        )

        // When
        val ambiguousName = offer.getFailedDocumentName("Not mso_mdoc format", "Card")
        val unknownName = offer.getFailedDocumentName("Not mso_mdoc format", "Unknown")

        // Then
        assertEquals(LocalizedLabel("Card"), ambiguousName)
        assertEquals(LocalizedLabel("Unknown"), unknownName)
    }

    //endregion

    //region helper functions

    private fun mockOffer(vararg configurations: CredentialConfiguration): Offer {
        val offer = mock<Offer>()
        val documents = configurations.mapIndexed { index, configuration ->
            Offer.OfferedDocument(
                offer = offer,
                configurationIdentifier = CredentialConfigurationIdentifier("config-$index"),
                configuration = configuration,
            )
        }
        whenever(offer.offeredDocuments).thenReturn(documents)
        return offer
    }

    private fun cardMetadata(greekName: String): CredentialMetadata = CredentialMetadata(
        display = listOf(
            Display(name = "Card", locale = Locale.ENGLISH),
            Display(name = greekName, locale = Locale.forLanguageTag("el")),
        )
    )

    //endregion
}
