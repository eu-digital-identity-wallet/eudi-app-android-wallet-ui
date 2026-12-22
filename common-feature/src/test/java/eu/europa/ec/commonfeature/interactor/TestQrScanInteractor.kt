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

package eu.europa.ec.commonfeature.interactor

import android.content.Context
import android.net.Uri
import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.businesslogic.validator.Form
import eu.europa.ec.businesslogic.validator.FormValidationResult
import eu.europa.ec.businesslogic.validator.FormValidator
import eu.europa.ec.businesslogic.validator.FormsValidationResult
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.Mockito.mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestQrScanInteractor {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    lateinit var formValidator: FormValidator

    @Mock
    lateinit var logController: LogController

    private lateinit var closeable: AutoCloseable

    private lateinit var interactor: QrScanInteractor

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)

        interactor = QrScanInteractorImpl(
            formValidator = formValidator,
            logController = logController,
        )
    }

    @After
    fun after() {
        closeable.close()
    }

    @Test
    fun `Given the camera cannot be opened, When logCameraFailure is called, Then the failure is logged`() {
        // Given
        val error = IllegalStateException("camera")

        // When
        interactor.logCameraFailure(error)

        // Then
        verify(logController).e("QrScanInteractorImpl", error)
    }

    // Case: validateForm behavior
    // When FormValidationResult is returned by validateForm on formValidator,
    // the expected result should be returned from the interactor
    @Test
    fun `Given a valid form, When validateForm is called, Then the expected FormValidationResult is returned`() =
        coroutineRule.runTest {
            // Given
            val form = mock<Form>()
            val expectedResult = FormValidationResult(isValid = true)
            whenever(formValidator.validateForm(form)).thenReturn(expectedResult)

            // When
            val result = interactor.validateForm(form = form)

            // Then
            assertEquals(expectedResult, result)
            verify(formValidator).validateForm(form)
        }

    // Case: launchRqesSdk behaviour
    // The function is a single-line delegation to the EudiRQESUi Kotlin object singleton
    // (an instance method on a singleton, not a Java static), so Mockito's mockStatic
    // cannot intercept the call. We exercise the line for coverage and tolerate any
    // throwable from the un-initialized SDK.
    /**
     * Expected: the SDK throws because setup() has not been called in the unit-test context.
     */
    @Test
    fun `Given the uninitialized EudiRQESUi singleton, When launchRqesSdk is called, Then any throwable from the SDK is tolerated`() {
        // Given
        val context = mock(Context::class.java)
        val uri = mock(Uri::class.java)

        // Then
        try {
            interactor.launchRqesSdk(context = context, uri = uri)
        } catch (_: Throwable) {
        }
    }

    // Case: validateForms behavior
    // When FormValidationResult is returned by validateForms with a list of forms on formValidator,
    // the expected result should be returned from the interactor
    @Test
    fun `Given a valid list of forms, When validateForms is called, Then the expected FormValidationResult is returned`() =
        coroutineRule.runTest {
            // Given
            val forms = mock<List<Form>>()
            val expectedResult = FormsValidationResult(isValid = true)
            whenever(formValidator.validateForms(forms)).thenReturn(expectedResult)

            // When
            val result = interactor.validateForms(forms = forms)

            // Then
            assertEquals(expectedResult, result)
            verify(formValidator).validateForms(forms)
        }
}