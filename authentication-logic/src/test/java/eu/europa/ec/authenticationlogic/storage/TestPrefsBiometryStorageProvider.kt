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

import eu.europa.ec.authenticationlogic.model.BiometricAuthentication
import eu.europa.ec.businesslogic.controller.storage.PrefsController
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestPrefsBiometryStorageProvider {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var prefsController: PrefsController

    private lateinit var provider: PrefsBiometryStorageProvider

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        provider = PrefsBiometryStorageProvider(prefsController)
    }

    @After
    fun after() {
        closeable.close()
    }

    /**
     * The stored text is what Gson wrote for this record in earlier versions of the app. Gson
     * escapes the padding of a Base64 value and the characters HTML uses.
     */
    @Test
    fun `Given a record written by Gson, When it is read, Then every value is restored`() =
        coroutineRule.runTest {
            // Given
            mockStoredRecord(
                """{"random":"Ab3\u0026\u003cx\u003e\u0027y",""" +
                        """"encrypted":"q1+/Zw\u003d\u003d\n","iv":"AAECAw\u003d\u003d"}"""
            )

            // When
            val record = provider.getBiometricAuthentication()

            // Then
            assertEquals(mockedRecord, record)
        }

    @Test
    fun `Given a record, When it is stored, Then the names in the stored text stay the same`() =
        coroutineRule.runTest {
            // When
            provider.setBiometricAuthentication(mockedRecord)

            // Then
            verify(prefsController).setString(
                "BiometricAuthentication",
                """{"random":"Ab3&<x>'y","encrypted":"q1+/Zw==\n","iv":"AAECAw=="}"""
            )
        }

    @Test
    fun `Given no record, When it is read, Then null is returned`() =
        coroutineRule.runTest {
            // Given
            mockStoredRecord("")

            // When
            val record = provider.getBiometricAuthentication()

            // Then
            assertNull(record)
        }

    @Test
    fun `Given a text that is not a record, When it is read, Then null is returned`() =
        coroutineRule.runTest {
            // Given
            mockStoredRecord("""{"random":"Ab3"}""")

            // When
            val record = provider.getBiometricAuthentication()

            // Then
            assertNull(record)
        }

    private suspend fun mockStoredRecord(text: String) {
        whenever(prefsController.getString("BiometricAuthentication", "")).thenReturn(text)
    }

    private val mockedRecord = BiometricAuthentication(
        randomString = "Ab3&<x>'y",
        encryptedString = "q1+/Zw==\n",
        ivString = "AAECAw==",
    )
}
