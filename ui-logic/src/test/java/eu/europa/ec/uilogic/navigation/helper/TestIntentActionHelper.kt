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

package eu.europa.ec.uilogic.navigation.helper

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TestIntentActionHelper {

    @Test
    fun `Given a Digital Credential API request, When its intent is read, Then it is recognised whatever its case`() {
        // Given
        val intents = listOf(
            Intent("androidx.identitycredentials.action.GET_CREDENTIALS"),
            Intent("androidx.credentials.registry.provider.action.GET_CREDENTIAL"),
            Intent("androidx.credentials.registry.provider.action.get_credential"),
        )

        // When
        val actions = intents.map { intent -> hasIntentAction(intent) }

        // Then
        assertEquals(
            intents.map { intent -> IntentAction(intent = intent, type = IntentType.DC_API) },
            actions,
        )
    }

    @Test
    fun `Given an intent of another kind, When it is read, Then it starts nothing`() {
        // Then
        assertNull(hasIntentAction(Intent(Intent.ACTION_MAIN)))
        assertNull(hasIntentAction(Intent()))
        assertNull(hasIntentAction(null))
    }
}
