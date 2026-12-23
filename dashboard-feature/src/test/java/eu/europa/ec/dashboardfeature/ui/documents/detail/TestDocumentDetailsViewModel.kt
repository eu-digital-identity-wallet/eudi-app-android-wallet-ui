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

package eu.europa.ec.dashboardfeature.ui.documents.detail

import android.content.Context
import androidx.lifecycle.ViewModelStore
import eu.europa.ec.corelogic.model.DocumentIdentifier
import eu.europa.ec.dashboardfeature.interactor.DocumentDetailsInteractor
import eu.europa.ec.dashboardfeature.interactor.DocumentDetailsInteractorDeleteDocumentPartialState
import eu.europa.ec.dashboardfeature.interactor.DocumentDetailsInteractorIssuancePartialState
import eu.europa.ec.dashboardfeature.interactor.DocumentDetailsInteractorPartialState
import eu.europa.ec.dashboardfeature.ui.documents.detail.model.DocumentDetailsUi
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.IssuerDetailsCardDataUi
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.util.Locale

class TestDocumentDetailsViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: DocumentDetailsInteractor

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var uiSerializer: UiSerializer

    @Mock
    private lateinit var context: Context

    private val store = ViewModelStore()

    private lateinit var viewModel: DocumentDetailsViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(resourceProvider.getLocale()).thenReturn(Locale.ENGLISH)
        viewModel = DocumentDetailsViewModel(
            documentDetailsInteractor = interactor,
            uiSerializer = uiSerializer,
            resourceProvider = resourceProvider,
            documentId = DOCUMENT_ID,
        )
        store.put("details", viewModel)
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
    fun `Given loaded details, When the screen resumes in another language, Then they are loaded again`() =
        coroutineRule.runTest {
            // Given
            resume(success(name = "Identity card"))
            whenever(resourceProvider.getLocale()).thenReturn(greek)

            // When
            resume(success(name = "Ταυτότητα"))
            resume(success(name = "Not asked for"))

            // Then
            assertEquals("Ταυτότητα", viewModel.viewState.value.title)
            verify(interactor, times(2)).getDocumentDetails(DOCUMENT_ID)
        }

    @Test
    fun `Given details that failed to load again, When the screen resumes and they load, Then the error is gone`() =
        coroutineRule.runTest {
            // Given
            resume(success(name = "Identity card"))
            whenever(resourceProvider.getLocale()).thenReturn(greek)
            resume(DocumentDetailsInteractorPartialState.Failure(error = "Cannot load"))
            assertEquals("Cannot load", viewModel.viewState.value.error?.errorSubTitle)

            // When
            resume(success(name = "Ταυτότητα"))

            // Then
            assertNull(viewModel.viewState.value.error)
            assertEquals("Ταυτότητα", viewModel.viewState.value.title)
        }

    @Test
    fun `Given a failed load, When Try again is pressed, Then the details are loaded and shown`() =
        coroutineRule.runTest {
            // Given
            resume(DocumentDetailsInteractorPartialState.Failure(error = "Cannot load"))
            whenever(interactor.getDocumentDetails(DOCUMENT_ID))
                .thenReturn(flowOf(success(name = "Identity card")))

            // When
            requireNotNull(viewModel.viewState.value.error?.onRetry).invoke()
            coroutineRule.testScope.runCurrent()

            // Then
            assertNull(viewModel.viewState.value.error)
            assertFalse(viewModel.viewState.value.isLoading)
            assertEquals("Identity card", viewModel.viewState.value.title)
        }

    @Test
    fun `Given a deletion that runs or failed, When the details load again, Then its progress and its error stay`() =
        coroutineRule.runTest {
            // Given
            val deletion = MutableSharedFlow<DocumentDetailsInteractorDeleteDocumentPartialState>()
            whenever(interactor.deleteDocument(DOCUMENT_ID)).thenReturn(deletion)
            resume(success(name = "Identity card"))
            viewModel.handleEvents(Event.BottomSheet.Delete.PrimaryButtonPressed)
            coroutineRule.testScope.runCurrent()

            // When
            reload(success(name = "Identity card"))
            reload(DocumentDetailsInteractorPartialState.Failure(error = "Cannot load"))
            val stateDuringDeletion = viewModel.viewState.value
            deletion.emit(
                DocumentDetailsInteractorDeleteDocumentPartialState.Failure("Cannot delete")
            )
            coroutineRule.testScope.runCurrent()
            reload(success(name = "Identity card"))
            reload(DocumentDetailsInteractorPartialState.Failure(error = "Cannot load"))

            // Then
            assertTrue(stateDuringDeletion.isLoading)
            assertNull(stateDuringDeletion.error)
            assertEquals("Cannot delete", viewModel.viewState.value.error?.errorSubTitle)
        }

    @Test
    fun `Given a collapsed issuer card, When the details load again, Then only a failure not shown before opens it`() =
        coroutineRule.runTest {
            // Given
            resume(success(hasStatusRefreshFailed = true))
            viewModel.handleEvents(Event.IssuerDetails.OnExpandedStateChanged)

            // When
            reload(success(hasStatusRefreshFailed = true))
            val isExpandedForTheSameFailure = viewModel.viewState.value.issuerDetails?.isExpanded
            reload(success(hasStatusRefreshFailed = true, hasReIssuanceFailed = true))
            val isExpandedForANewFailure = viewModel.viewState.value.issuerDetails?.isExpanded

            // Then
            assertEquals(false, isExpandedForTheSameFailure)
            assertEquals(true, isExpandedForANewFailure)
        }

    @Test
    fun `Given an issuer card the user opened, When the details load again, Then it stays open`() =
        coroutineRule.runTest {
            // Given
            resume(success())
            viewModel.handleEvents(Event.IssuerDetails.OnExpandedStateChanged)

            // When
            reload(success())

            // Then
            assertEquals(true, viewModel.viewState.value.issuerDetails?.isExpanded)
        }

    @Test
    fun `Given a re-issuance that failed, When the error is shown, Then Try again is offered only if it can help`() =
        coroutineRule.runTest {
            // Given
            resume(success())

            // When
            reIssue(DocumentDetailsInteractorIssuancePartialState.Failure("Not available"))
            val retryableError = viewModel.viewState.value.error
            reIssue(
                DocumentDetailsInteractorIssuancePartialState.Failure(
                    errorMessage = "Type changed",
                    isRetryable = false,
                )
            )
            val finalError = viewModel.viewState.value.error

            // Then
            assertEquals("Not available", retryableError?.errorSubTitle)
            assertNotNull(retryableError?.onRetry)
            assertEquals("Type changed", finalError?.errorSubTitle)
            assertNull(finalError?.onRetry)
        }

    private fun reIssue(response: DocumentDetailsInteractorIssuancePartialState) {
        whenever(interactor.reIssueDocument(DOCUMENT_ID, "issuer")).thenReturn(flowOf(response))
        viewModel.handleEvents(Event.IssuerDetails.OnActionButtonClicked(context))
        coroutineRule.testScope.runCurrent()
    }

    private fun resume(response: DocumentDetailsInteractorPartialState) {
        whenever(interactor.getDocumentDetails(DOCUMENT_ID)).thenReturn(flowOf(response))
        viewModel.handleEvents(Event.Init(deepLink = null))
        coroutineRule.testScope.runCurrent()
    }

    private fun reload(response: DocumentDetailsInteractorPartialState) {
        whenever(interactor.getDocumentDetails(DOCUMENT_ID)).thenReturn(flowOf(response))
        viewModel.handleEvents(Event.OnRevocationStatusChanged(revokedIds = emptyList()))
        coroutineRule.testScope.runCurrent()
    }

    private fun success(
        name: String = "Identity card",
        hasStatusRefreshFailed: Boolean = false,
        hasReIssuanceFailed: Boolean = false,
    ) = DocumentDetailsInteractorPartialState.Success(
        issuerDetails = IssuerDetailsCardDataUi(
            issuerName = "Issuer",
            issuerLogo = null,
            documentState = IssuerDetailsCardDataUi.DocumentState.Issued(
                issuanceDate = "22 December 2026",
                expirationDate = null,
            ),
            isExpanded = hasStatusRefreshFailed || hasReIssuanceFailed,
            issuerTrustVerdict = null,
            hasStatusRefreshFailed = hasStatusRefreshFailed,
            hasReIssuanceFailed = hasReIssuanceFailed,
        ),
        documentDetailsUi = DocumentDetailsUi(
            documentId = DOCUMENT_ID,
            issuerId = "issuer",
            documentConfigId = "configuration",
            documentName = name,
            documentIdentifier = DocumentIdentifier.MdocPid,
            documentClaims = emptyList(),
        ),
        documentIsBookmarked = false,
        documentCredentialsInfoUi = null,
    )

    private val greek = Locale.forLanguageTag("el-GR")

    private companion object {
        const val DOCUMENT_ID = "document"
    }
}