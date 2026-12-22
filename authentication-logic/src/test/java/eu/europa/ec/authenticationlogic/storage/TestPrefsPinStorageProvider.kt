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

package eu.europa.ec.authenticationlogic.storage

import eu.europa.ec.authenticationlogic.secure.SecurePinImpl
import eu.europa.ec.businesslogic.controller.storage.PrefsController
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TestPrefsPinStorageProvider {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var prefsController: PrefsController

    private lateinit var provider: PrefsPinStorageProvider

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        provider = PrefsPinStorageProvider(prefsController = prefsController)
    }

    @After
    fun after() {
        closeable.close()
    }

    @Test
    fun `Given an empty PIN, When it is stored, Then it is refused, cleared and nothing is written`() =
        coroutineRule.runTest {
            // Given
            val pin = SecurePinImpl("")

            // When
            val error = runCatching { provider.setPin(pin) }.exceptionOrNull()

            // Then
            assertTrue(error is IllegalArgumentException)
            assertTrue(pin.isCleared)
            verifyNoInteractions(prefsController)
        }

    /**
     * 1. A PIN is stored.
     * 2. The right PIN and a wrong one are checked against what was stored.
     *
     * Expected result:
     * The salt, the hash and the iterations are stored together, in one edit, and only the right
     * PIN is accepted.
     */
    @Test
    fun `Given a PIN, When it is stored, Then its record is written in one edit and only that PIN is valid`() =
        coroutineRule.runTest {
            // Given
            val strings = argumentCaptor<Map<String, String>>()
            val ints = argumentCaptor<Map<String, Int>>()

            // When
            provider.setPin(SecurePinImpl("135792"))

            // Then
            verify(prefsController).setAll(strings.capture(), ints.capture())
            verifyNoMoreInteractions(prefsController)

            // When
            strings.firstValue.forEach { (key, value) ->
                whenever(prefsController.getString(key, "")).thenReturn(value)
            }
            ints.firstValue.forEach { (key, value) ->
                whenever(prefsController.getInt(key, 0)).thenReturn(value)
            }

            // Then
            assertTrue(provider.hasPin())
            assertTrue(provider.isPinValid(SecurePinImpl("135792")))
            assertFalse(provider.isPinValid(SecurePinImpl("135793")))
        }
}