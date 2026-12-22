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
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.eudi.openid4vci.CredentialMetadata
import eu.europa.ec.eudi.wallet.document.metadata.IssuerMetadata
import java.util.Locale

/** Keeps the issuer's display names in the order used for language fallback. */
internal fun CredentialMetadata?.toLocalizedLabel(fallback: String): LocalizedLabel =
    LocalizedLabel(
        fallback = fallback,
        translations = this?.display.orEmpty().map { display ->
            LocalizedLabel.Translation(
                locale = display.locale,
                text = display.name
            )
        }
    )

/** Keeps the document names in issuer order, with [fallback] as the stored name. */
fun IssuerMetadata.toLocalizedLabel(fallback: String): LocalizedLabel =
    LocalizedLabel(
        fallback = fallback,
        translations = display.map { entry ->
            LocalizedLabel.Translation(
                locale = entry.locale,
                text = entry.name
            )
        }
    )

/**
 * Retrieves the localized display name of a document based on the user's locale.
 *
 * Selects the first name in [IssuerMetadata.display] in the user's language, then the first
 * published name. Uses [fallback] when neither provides a name. A blank name counts as missing.
 *
 * @param userLocale The user's locale, used to find a matching localized name.
 * @param fallback The stored document name to use when the metadata supplies no name.
 *
 * @see getLocalizedString
 */
fun IssuerMetadata?.getLocalizedDocumentName(
    userLocale: Locale,
    fallback: String,
): String {
    return this?.display.getLocalizedString(
        userLocale = userLocale,
        localeExtractor = { it.locale },
        stringExtractor = { it.name },
        fallback = fallback,
    )
}