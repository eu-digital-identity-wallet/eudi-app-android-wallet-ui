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

package eu.europa.ec.proximityfeature.ui.loading

import android.content.Context
import eu.europa.ec.commonfeature.ui.loading.Effect
import eu.europa.ec.commonfeature.ui.loading.Event
import eu.europa.ec.corelogic.controller.SendRequestedDocumentsPartialState
import eu.europa.ec.corelogic.controller.WalletCorePartialState
import eu.europa.ec.corelogic.controller.WalletCorePresentationController
import eu.europa.ec.proximityfeature.interactor.ProximityLoadingInteractorImpl
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.navigation.DashboardScreens
import eu.europa.ec.uilogic.navigation.ProximityScreens
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestProximityLoadingViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val context: Context = mock()
    private val controller: WalletCorePresentationController = mock()

    private fun viewModel(): ProximityLoadingViewModel {
        val resources: ResourceProvider = mock()
        whenever(resources.getString(any())).thenReturn("Sending")
        val interactor = ProximityLoadingInteractorImpl(
            deviceAuthenticationInteractor = mock(),
            walletCorePresentationController = controller,
        )
        return ProximityLoadingViewModel(resources, interactor, "session")
    }

    @Test
    fun `Given a BLE send throws, When the error closes, Then stop and return to the initiator`() {
        coroutineRule.runTest {
            // Given
            val initiatorRoute = DashboardScreens.Dashboard.screenRoute
            val stopped = CompletableDeferred<Unit>()
            whenever(controller.initiatorRoute).thenReturn(initiatorRoute)
            whenever(controller.stopProximityPresentation()).doSuspendableAnswer { stopped.await() }
            whenever(controller.observeSentDocumentsRequest()).thenReturn(
                flowOf(WalletCorePartialState.RequestIsReadyToBeSent)
            )
            whenever(controller.sendRequestedDocuments()).thenReturn(
                SendRequestedDocumentsPartialState.Failure("Bluetooth failed", true)
            )
            val viewModel = viewModel()
            viewModel.setEvent(Event.DoWork(context))
            coroutineRule.testScope.runCurrent()
            val error = requireNotNull(viewModel.viewState.value.error)

            viewModel.effect.runFlowTest {
                // When
                error.onCancel()
                coroutineRule.testScope.runCurrent()
                val errorBeforeStop = viewModel.viewState.value.error
                error.onCancel()
                coroutineRule.testScope.runCurrent()
                expectNoEvents()
                stopped.complete(Unit)

                // Then
                assertNull(error.onRetry)
                assertEquals(error, errorBeforeStop)
                verify(controller).stopProximityPresentation()
                verify(controller).sendRequestedDocuments()
                assertEquals(Effect.Navigation.PopBackStackUpTo(initiatorRoute, false), awaitItem())
                assertNull(viewModel.viewState.value.error)
            }
        }
    }

    @Test
    fun `Given a failed BLE send, When a later success arrives, Then keep the error`() {
        coroutineRule.runTest {
            // Given
            whenever(controller.observeSentDocumentsRequest()).thenReturn(
                flowOf(
                    WalletCorePartialState.Failure("Bluetooth failed", true),
                    WalletCorePartialState.Success,
                )
            )
            val viewModel = viewModel()

            viewModel.effect.runFlowTest {
                // When
                viewModel.setEvent(Event.DoWork(context))
                coroutineRule.testScope.runCurrent()

                // Then
                val error = requireNotNull(viewModel.viewState.value.error)
                assertEquals("Bluetooth failed", error.errorSubTitle)
                assertNull(error.onRetry)
                expectNoEvents()
            }
        }
    }

    @Test
    fun `Given the reader has left, When the response is ready, Then nothing is sent`() {
        coroutineRule.runTest {
            // Given
            whenever(controller.observeSentDocumentsRequest()).thenReturn(
                flowOf(
                    WalletCorePartialState.Failure("The reader has left", true),
                    WalletCorePartialState.RequestIsReadyToBeSent,
                )
            )
            val viewModel = viewModel()

            // When
            viewModel.setEvent(Event.DoWork(context))
            coroutineRule.testScope.runCurrent()

            // Then
            verify(controller, never()).sendRequestedDocuments()
            assertEquals("The reader has left", viewModel.viewState.value.error?.errorSubTitle)
        }
    }

    @Test
    fun `Given a preparation error, When closed, Then keep Retry and return to consent`() {
        coroutineRule.runTest {
            // Given
            whenever(controller.observeSentDocumentsRequest()).thenReturn(
                flowOf(WalletCorePartialState.Failure("Could not prepare response"))
            )
            val viewModel = viewModel()
            viewModel.setEvent(Event.DoWork(context))
            coroutineRule.testScope.runCurrent()
            val error = requireNotNull(viewModel.viewState.value.error)

            viewModel.effect.runFlowTest {
                // When
                error.onCancel()

                // Then
                assertNotNull(error.onRetry)
                verify(controller, never()).stopProximityPresentation()
                assertEquals(
                    Effect.Navigation.PopBackStackUpTo(ProximityScreens.Request.screenRoute, false),
                    awaitItem(),
                )
            }
        }
    }
}
