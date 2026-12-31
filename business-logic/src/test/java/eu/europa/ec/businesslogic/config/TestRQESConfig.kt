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

package eu.europa.ec.businesslogic.config

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TestRQESConfig {

    @Test
    fun `Given each flavor, When the signing services are read, Then they are those of the flavor`() {
        // Given
        val expected = mapOf(
            AppFlavor.DEV to listOf("https://walletcentric.signer.dev.eudiw.dev/csc/v2"),
            AppFlavor.DEMO to listOf("https://walletcentric.signer.eudiw.dev/csc/v2")
        )

        // When
        val endpoints = AppFlavor.entries.associateWith { appFlavor ->
            RQESConfigImpl(
                context = mock(),
                appFlavor = appFlavor,
                signingLogger = mock()
            ).qtsps.map { it.endpoint.toString() }
        }

        // Then
        assertEquals(expected, endpoints)
    }
}
