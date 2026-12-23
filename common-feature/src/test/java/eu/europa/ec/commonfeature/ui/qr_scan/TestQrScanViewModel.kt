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

package eu.europa.ec.commonfeature.ui.qr_scan

import eu.europa.ec.commonfeature.config.QrScanFlow
import eu.europa.ec.commonfeature.config.QrScanUiConfig
import eu.europa.ec.commonfeature.interactor.QrScanInteractor
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

class TestQrScanViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val interactor: QrScanInteractor = mock()

    private val uiSerializer: UiSerializer = mock {
        on { fromBase64("config", QrScanUiConfig::class.java, QrScanUiConfig.Parser) } doReturn
                QrScanUiConfig(title = "", subTitle = "", qrScanFlow = QrScanFlow.Presentation)
    }

    private val resourceProvider: ResourceProvider = mock {
        on { getString(R.string.qr_scan_informative_text_presentation_flow) } doReturn ""
    }

    @Test
    fun `Given the camera cannot be opened, When CameraFailed is handled, Then the failure is logged and shown`() =
        coroutineRule.runTest {
            // Given
            val error = IllegalStateException("camera")
            val viewModel = buildViewModel()

            // When
            viewModel.setEvent(Event.CameraFailed(error))
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(interactor).logCameraFailure(error)
            assertTrue(viewModel.viewState.value.hasCameraFailed)
        }

    /** The camera reports the same error at each attempt while another app uses it. */
    @Test
    fun `Given a camera that failed, When CameraFailed is handled again, Then the failure is logged once`() =
        coroutineRule.runTest {
            // Given
            val viewModel = buildViewModel()
            viewModel.setEvent(Event.CameraFailed(IllegalStateException("camera")))
            coroutineRule.testScope.advanceUntilIdle()

            // When
            viewModel.setEvent(Event.CameraFailed(IllegalStateException("camera")))
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            verify(interactor).logCameraFailure(any())
            assertTrue(viewModel.viewState.value.hasCameraFailed)
        }

    @Test
    fun `Given a camera that failed, When CameraOpened is handled, Then the failure is no longer shown`() =
        coroutineRule.runTest {
            // Given
            val viewModel = buildViewModel()
            viewModel.setEvent(Event.CameraFailed(IllegalStateException("camera")))
            coroutineRule.testScope.advanceUntilIdle()
            assertTrue(viewModel.viewState.value.hasCameraFailed)

            // When
            viewModel.setEvent(Event.CameraOpened)
            coroutineRule.testScope.advanceUntilIdle()

            // Then
            assertFalse(viewModel.viewState.value.hasCameraFailed)
        }

    private fun buildViewModel() = QrScanViewModel(
        interactor = interactor,
        uiSerializer = uiSerializer,
        resourceProvider = resourceProvider,
        qrScannedConfig = "config",
    )
}
