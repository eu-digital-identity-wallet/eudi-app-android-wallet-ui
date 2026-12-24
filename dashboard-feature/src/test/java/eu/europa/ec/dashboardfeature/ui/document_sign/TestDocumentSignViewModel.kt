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

package eu.europa.ec.dashboardfeature.ui.document_sign

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModelStore
import eu.europa.ec.dashboardfeature.interactor.DocumentSignInteractor
import eu.europa.ec.dashboardfeature.interactor.DocumentSignInteractorLaunchPartialState
import eu.europa.ec.dashboardfeature.ui.document_sign.model.DocumentSignButtonUi
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestDocumentSignViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: DocumentSignInteractor

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var context: Context

    @Mock
    private lateinit var uri: Uri

    private val store = ViewModelStore()

    private lateinit var viewModel: DocumentSignViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(resourceProvider.getString(any())).thenReturn("text")
        whenever(interactor.getItemUi()).thenReturn(mockedButtonUi)
        viewModel = DocumentSignViewModel(
            documentSignInteractor = interactor,
            resourceProvider = resourceProvider,
        )
        store.put("documentSign", viewModel)
    }

    @After
    fun after() {
        try {
            store.clear()
            coroutineRule.testScope.runCurrent()
        } finally {
            closeable.close()
        }
    }

    @Test
    fun `Given the screen, When Select document is tapped, Then the picker opens for PDF files`() =
        coroutineRule.runTest {
            viewModel.effect.runFlowTest {
                // When
                viewModel.handleEvents(Event.OnSelectDocument)

                // Then
                assertEquals(mockedPickerEffect, awaitItem())
            }
        }

    @Test
    fun `Given a document the signing SDK takes, When it is picked, Then no error is shown`() =
        coroutineRule.runTest {
            // Given
            mockLaunch(DocumentSignInteractorLaunchPartialState.Success)

            // When
            viewModel.handleEvents(mockedPickedEvent())

            // Then
            verify(interactor).launchRqesSdk(context, uri)
            assertNull(viewModel.viewState.value.error)
        }

    @Test
    fun `Given a document the signing SDK refuses, When it is picked, Then the error is shown`() =
        coroutineRule.runTest {
            // Given
            mockLaunch(mockedFailure)

            // When
            viewModel.handleEvents(mockedPickedEvent())

            // Then
            assertEquals(
                mockedFailure.errorMessage,
                viewModel.viewState.value.error?.errorSubTitle
            )
        }

    @Test
    fun `Given a device without an app to select a document with, When the selection fails, Then the error says so`() =
        coroutineRule.runTest {
            // Given
            whenever(resourceProvider.getString(R.string.document_sign_selection_unavailable))
                .thenReturn("no app")

            // When
            viewModel.handleEvents(Event.DocumentSelectionUnavailable)

            // Then
            assertEquals("no app", viewModel.viewState.value.error?.errorSubTitle)
        }

    @Test
    fun `Given the error of a refused document, When Try again is tapped, Then the error goes and the picker opens`() =
        coroutineRule.runTest {
            // Given
            mockLaunch(mockedFailure)
            viewModel.handleEvents(mockedPickedEvent())

            viewModel.effect.runFlowTest {
                // When
                viewModel.viewState.value.error?.onRetry?.invoke()

                // Then
                assertEquals(mockedPickerEffect, awaitItem())
                assertNull(viewModel.viewState.value.error)
            }
        }

    @Test
    fun `Given the error of a refused document, When it is closed, Then the screen is shown again`() =
        coroutineRule.runTest {
            // Given
            mockLaunch(mockedFailure)
            viewModel.handleEvents(mockedPickedEvent())
            assertNotNull(viewModel.viewState.value.error)

            viewModel.effect.runFlowTest {
                // When
                viewModel.viewState.value.error?.onCancel?.invoke()
                coroutineRule.testScope.runCurrent()

                // Then
                assertNull(viewModel.viewState.value.error)
                expectNoEvents()
            }
        }

    private fun mockLaunch(state: DocumentSignInteractorLaunchPartialState) {
        whenever(interactor.launchRqesSdk(any(), any())).thenReturn(state)
    }

    private fun mockedPickedEvent() = Event.DocumentUriRetrieved(context = context, uri = uri)

    private val mockedFailure = DocumentSignInteractorLaunchPartialState.Failure(
        errorMessage = "The document could not be opened."
    )
    private val mockedPickerEffect = Effect.OpenDocumentSelection(listOf("application/pdf"))
    private val mockedButtonUi = DocumentSignButtonUi(
        data = ListItemDataUi(
            itemId = "documentSignButtonId",
            mainContentData = ListItemMainContentDataUi.Text(text = "Select document"),
        )
    )
}
