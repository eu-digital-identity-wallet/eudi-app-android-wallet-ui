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

package eu.europa.ec.presentationfeature.ui.loading

import android.content.Context
import eu.europa.ec.commonfeature.ui.loading.Event
import eu.europa.ec.presentationfeature.interactor.PresentationLoadingInteractor
import eu.europa.ec.presentationfeature.interactor.PresentationLoadingObserveResponsePartialState
import eu.europa.ec.presentationfeature.interactor.PresentationLoadingSendRequestedDocumentPartialState
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestPresentationLoadingViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Test
    fun `Given a remote send fails, When Try again is pressed, Then it sends again`() {
        coroutineRule.runTest {
            // Given
            val context: Context = mock()
            val resources: ResourceProvider = mock()
            val interactor: PresentationLoadingInteractor = mock()
            whenever(resources.getString(any())).thenReturn("Sending")
            whenever(interactor.observeResponse()).thenReturn(
                flowOf(PresentationLoadingObserveResponsePartialState.RequestReadyToBeSent)
            )
            whenever(interactor.sendRequestedDocuments()).thenReturn(
                PresentationLoadingSendRequestedDocumentPartialState.Failure("Network unavailable"),
                PresentationLoadingSendRequestedDocumentPartialState.Success,
            )
            val viewModel = PresentationLoadingViewModel(resources, interactor, "session")
            viewModel.setEvent(Event.DoWork(context))
            coroutineRule.testScope.runCurrent()

            // When
            requireNotNull(viewModel.viewState.value.error?.onRetry).invoke()
            coroutineRule.testScope.runCurrent()

            // Then
            verify(interactor, times(2)).sendRequestedDocuments()
        }
    }
}
