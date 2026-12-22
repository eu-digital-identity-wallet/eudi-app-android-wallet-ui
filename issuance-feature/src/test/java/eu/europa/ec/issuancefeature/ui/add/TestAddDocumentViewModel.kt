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

package eu.europa.ec.issuancefeature.ui.add

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.commonfeature.config.IssuanceFlowType
import eu.europa.ec.commonfeature.config.IssuanceUiConfig
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.issuancefeature.interactor.AddDocumentInteractor
import eu.europa.ec.issuancefeature.interactor.AddDocumentInteractorScopedPartialState
import eu.europa.ec.issuancefeature.ui.add.model.AddDocumentOptions
import eu.europa.ec.issuancefeature.ui.add.model.AddDocumentUi
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestAddDocumentViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: AddDocumentInteractor

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var uiSerializer: UiSerializer

    private val store = ViewModelStore()

    private lateinit var viewModel: AddDocumentViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        val flowType = IssuanceFlowType.ExtraDocument(formatType = null)
        whenever(resourceProvider.getString(any())).thenReturn("text")
        whenever(
            uiSerializer.fromBase64(
                "config",
                IssuanceUiConfig::class.java,
                IssuanceUiConfig.Parser
            )
        ).thenReturn(IssuanceUiConfig(flowType = flowType))
        whenever(interactor.getAddDocumentOption(flowType)).thenReturn(
            flowOf(AddDocumentInteractorScopedPartialState.Success(options = englishOptions))
        )

        viewModel = AddDocumentViewModel(
            addDocumentInteractor = interactor,
            resourceProvider = resourceProvider,
            uiSerializer = uiSerializer,
            issuanceConfig = "config",
        )
        store.put("add", viewModel)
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
    fun `Given the list of documents, When the language changes, Then their names follow`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.updateLocalizedNames(englishOptions, "el-GR"))
                .thenReturn(greekOptions)
            load()

            // When
            changeLanguage(languageTags = "el-GR")

            // Then
            assertEquals(greekOptions, viewModel.viewState.value.options)
        }

    @Test
    fun `Given no list yet, When the language changes, Then nothing is updated`() =
        coroutineRule.runTest {
            // When
            changeLanguage(languageTags = "el-GR")

            // Then
            verify(interactor, never()).updateLocalizedNames(any(), any())
        }

    @Test
    fun `Given names being resolved, When the language changes back, Then the late names are dropped`() =
        coroutineRule.runTest {
            // Given
            val lateNames = CompletableDeferred<AddDocumentOptions>()
            whenever(interactor.updateLocalizedNames(englishOptions, "el-GR"))
                .doSuspendableAnswer { lateNames.await() }
            whenever(interactor.updateLocalizedNames(englishOptions, "en-GB"))
                .thenReturn(englishOptions)
            load()
            changeLanguage(languageTags = "el-GR")

            // When
            changeLanguage(languageTags = "en-GB")
            lateNames.complete(greekOptions)
            coroutineRule.testScope.runCurrent()

            // Then
            assertEquals(englishOptions, viewModel.viewState.value.options)
        }

    private fun load() {
        viewModel.handleEvents(Event.Init(deepLink = null))
        coroutineRule.testScope.runCurrent()
    }

    private fun changeLanguage(languageTags: String) {
        viewModel.handleEvents(Event.LanguageTagsChanged(languageTags))
        coroutineRule.testScope.runCurrent()
    }

    private fun options(name: String): AddDocumentOptions = listOf(
        "issuer" to listOf(
            AddDocumentUi(
                credentialIssuerId = "issuer",
                configurationIds = listOf("mdl"),
                title = LocalizedLabel("mdl"),
                itemData = ListItemDataUi(
                    itemId = "mdl",
                    mainContentData = ListItemMainContentDataUi.Text(text = name),
                ),
            )
        )
    )

    private val englishOptions = options(name = "Driving licence")
    private val greekOptions = options(name = "Άδεια οδήγησης")
}