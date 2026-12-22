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

package eu.europa.ec.startupfeature.ui.splash

import eu.europa.ec.startupfeature.interactor.SplashInteractor
import eu.europa.ec.startupfeature.interactor.SplashRoutePartialState
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.time.Duration.Companion.milliseconds

class TestSplashViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val interactor: SplashInteractor = mock()

    /**
     * 1. The logo is shown for two seconds.
     * 2. The next screen is known at once.
     *
     * Expected result:
     * The next screen is worked out while the logo is shown and opened when the logo has finished.
     */
    @Test
    fun `Given the app starts, When the logo is shown, Then the next screen is already worked out`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getAfterSplashRoute())
                .thenReturn(SplashRoutePartialState.Success(route = "next"))
            val viewModel = SplashViewModel(interactor = interactor)

            viewModel.effect.runFlowTest {
                // When
                viewModel.setEvent(Event.Initialize)
                coroutineRule.testScope.runCurrent()

                // Then
                verify(interactor).getAfterSplashRoute()

                // When
                coroutineRule.testScope.advanceTimeBy(1_999.milliseconds)
                coroutineRule.testScope.runCurrent()

                // Then
                expectNoEvents()

                // When
                coroutineRule.testScope.advanceTimeBy(1.milliseconds)
                coroutineRule.testScope.runCurrent()

                // Then
                assertEquals(Effect.Navigation.SwitchScreen(route = "next"), awaitItem())
            }
        }

    @Test
    fun `Given the next screen cannot be worked out, When the user retries, Then it is worked out again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getAfterSplashRoute())
                .thenReturn(SplashRoutePartialState.Failure(error = "error"))
            val viewModel = SplashViewModel(interactor = interactor)
            viewModel.setEvent(Event.Initialize)
            coroutineRule.testScope.advanceTimeBy(2_001.milliseconds)
            assertEquals("error", viewModel.viewState.value.error)

            // When
            whenever(interactor.getAfterSplashRoute())
                .thenReturn(SplashRoutePartialState.Success(route = "next"))

            viewModel.effect.runFlowTest {
                viewModel.setEvent(Event.Retry)

                // Then
                assertEquals(Effect.Navigation.SwitchScreen(route = "next"), awaitItem())
            }
        }
}
