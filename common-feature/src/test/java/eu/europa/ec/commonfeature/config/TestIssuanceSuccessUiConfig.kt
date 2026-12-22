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

package eu.europa.ec.commonfeature.config

import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.testfeature.util.mockedMdlDocName
import eu.europa.ec.testfeature.util.mockedPhotoIdDocName
import eu.europa.ec.testfeature.util.mockedPidId
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.serializer.UiSerializerImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class TestIssuanceSuccessUiConfig {

    //region serialization

    // Case 1:
    // 1. The warning contains a translated mDL and a Photo ID with only a stored name.
    // 2. The issuer also supplies a display entry without a locale and one without text.
    //
    // Case 1 Expected Result:
    // The navigation argument preserves the labels, display order, nullable fields and fallback.
    @Test
    fun `Given a partial success, When the navigation argument is decoded, Then all labels are preserved`() {
        // Given
        val serializer = UiSerializerImpl()
        val mdl = LocalizedLabel(
            fallback = mockedMdlDocName,
            translations = listOf(
                LocalizedLabel.Translation(locale = null, text = "Driving licence"),
                LocalizedLabel.Translation(
                    locale = Locale.forLanguageTag("el-GR"),
                    text = "Άδεια οδήγησης"
                ),
                LocalizedLabel.Translation(locale = Locale.FRENCH, text = null),
            ),
        )
        val config = IssuanceSuccessUiConfig(
            documentIds = listOf(mockedPidId),
            onSuccessNavigation = ConfigNavigation(navigationType = NavigationType.Pop),
            notIssuedDocuments = listOf(mdl, LocalizedLabel(mockedPhotoIdDocName)),
        )

        // When
        val encoded = serializer.toBase64(config, IssuanceSuccessUiConfig.Parser)
        val decoded = serializer.fromBase64(
            encoded, IssuanceSuccessUiConfig::class.java, IssuanceSuccessUiConfig.Parser,
        )

        // Then
        assertNotNull(encoded)
        assertEquals(config, decoded)
    }

    //endregion
}