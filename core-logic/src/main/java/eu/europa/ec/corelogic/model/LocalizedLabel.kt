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

package eu.europa.ec.corelogic.model

import eu.europa.ec.businesslogic.extension.getLocalizedString
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import java.util.Locale

/**
 * An issuer, document or claim name that can be resolved again when the user's language changes.
 *
 * @property fallback Name to use when [resolve] cannot find text in [translations].
 * @property translations Names in the order supplied by the issuer.
 */
@Serializable
data class LocalizedLabel(
    val fallback: String,
    val translations: List<Translation>,
) {
    /** Uses [text] for every locale. */
    constructor(text: String) : this(
        fallback = text,
        translations = emptyList(),
    )

    @Serializable
    data class Translation(
        @Contextual val locale: Locale?,
        val text: String?,
    )

    /**
     * Returns the text of the first translation matching the language of [locale], ignoring region.
     * If there is no match or its text is null, tries the first entry in [translations], then [fallback].
     * Blank strings are preserved.
     */
    fun resolve(locale: Locale): String = translations.getLocalizedString(
        userLocale = locale,
        localeExtractor = { translation -> translation.locale },
        stringExtractor = { translation -> translation.text },
        fallback = fallback,
    )
}