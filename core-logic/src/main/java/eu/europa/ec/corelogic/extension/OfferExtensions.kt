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

import eu.europa.ec.businesslogic.extension.getLocalizedString
import eu.europa.ec.businesslogic.extension.getLocalizedStringOrNull
import eu.europa.ec.businesslogic.extension.getLocalizedValue
import eu.europa.ec.corelogic.model.DocumentIdentifier
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.corelogic.model.toDocumentIdentifier
import eu.europa.ec.eudi.wallet.document.format.MsoMdocFormat
import eu.europa.ec.eudi.wallet.document.format.SdJwtVcFormat
import eu.europa.ec.eudi.wallet.issue.openid4vci.Offer
import java.net.URI
import java.util.Locale

fun Offer.getIssuerName(locale: Locale): String {
    return issuerMetadata.display.getLocalizedString(
        userLocale = locale,
        localeExtractor = { it.locale },
        stringExtractor = { it.name },
        fallback = issuerMetadata.credentialIssuerIdentifier.value.value.host
    )
}

/** Retains the displayed issuer name when the offer has a blank name or unreadable metadata. */
fun Offer.getIssuerNameLabel(fallback: String): LocalizedLabel = runCatching {
    val metadata = issuerMetadata
    LocalizedLabel(
        fallback = metadata.credentialIssuerIdentifier.value.value.host,
        translations = metadata.display.map { display ->
            LocalizedLabel.Translation(
                locale = display.locale,
                text = display.name.ifBlank { fallback }
            )
        }
    )
}.getOrElse { LocalizedLabel(fallback) }

fun Offer.getIssuerLogo(locale: Locale): URI? {
    return issuerMetadata.display.getLocalizedValue(
        userLocale = locale,
        localeExtractor = { it.locale },
        valueExtractor = { it.logo?.uri },
        fallback = null
    )
}

val Offer.OfferedDocument.documentIdentifier: DocumentIdentifier?
    get() = when (val format = documentFormat) {
        is MsoMdocFormat -> format.docType.toDocumentIdentifier()
        is SdJwtVcFormat -> format.vct.toDocumentIdentifier()
        null -> null
    }

fun Offer.OfferedDocument.getName(locale: Locale): String? {
    return configuration.credentialMetadata?.display.getLocalizedStringOrNull(
        userLocale = locale,
        localeExtractor = { it.locale },
        stringExtractor = { it.name },
    ) ?: when (val format = documentFormat) {
        is MsoMdocFormat -> format.docType
        is SdJwtVcFormat -> format.vct
        null -> null
    }
}

/**
 * Core reports a failed document's stored name and mdoc type. Several configurations can
 * share that name, especially for SD-JWT where the failure carries no credential type.
 * Keep translations only when one configuration matches the failure.
 */
internal fun Offer?.getFailedDocumentName(docType: String, storedName: String): LocalizedLabel {
    val documents = this?.offeredDocuments ?: return LocalizedLabel(storedName)
    val hasMatchingMdoc = documents.any { offered ->
        (offered.documentFormat as? MsoMdocFormat)?.docType == docType
    }
    val offeredDocument = documents.singleOrNull { offered ->
        val formatName = when (val format = offered.documentFormat) {
            is MsoMdocFormat -> format.docType.takeIf { type -> type == docType }
            is SdJwtVcFormat -> if (hasMatchingMdoc) null else format.vct
            null -> null
        } ?: return@singleOrNull false

        val firstName = offered.configuration.credentialMetadata?.display?.firstOrNull()?.name
        (firstName ?: formatName) == storedName
    }
    return offeredDocument?.configuration?.credentialMetadata.toLocalizedLabel(fallback = storedName)
}