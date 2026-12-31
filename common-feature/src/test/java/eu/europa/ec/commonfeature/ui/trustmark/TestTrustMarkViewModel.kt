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

package eu.europa.ec.commonfeature.ui.trustmark

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.commonfeature.config.TrustMarkMode
import eu.europa.ec.commonfeature.config.TrustMarkUiConfig
import eu.europa.ec.commonfeature.interactor.CompleteTrustMarkIntroductionPartialState
import eu.europa.ec.commonfeature.interactor.LoadTrustMarkPartialState
import eu.europa.ec.commonfeature.interactor.TrustMarkInteractor
import eu.europa.ec.commonfeature.ui.trustmark.model.TrustMarkParagraphUi
import eu.europa.ec.commonfeature.ui.trustmark.model.TrustMarkUi
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestTrustMarkViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: TrustMarkInteractor

    @Mock
    private lateinit var uiSerializer: UiSerializer

    private val store = ViewModelStore()

    private val effects = mutableListOf<Effect>()

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
    }

    @After
    fun after() {
        try {
            store.clear()
            runCurrent()
        } finally {
            closeable.close()
        }
    }

    @Test
    fun `Given a missing configuration, When the screen is created, Then it fails`() {
        // Given
        val viewModel = TrustMarkViewModel(
            interactor = interactor,
            uiSerializer = uiSerializer,
            trustMarkConfig = SERIALIZED_CONFIG,
        )

        // When
        val failure = assertThrows(RuntimeException::class.java) { viewModel.viewState }

        // Then
        assertEquals("TrustMarkUiConfig:: is Missing or invalid", failure.message)
    }

    @Test
    fun `Given a trust mark that cannot be read, When the user retries, Then it is read again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getTrustMark()).thenReturn(
                LoadTrustMarkPartialState.Failure("Offline"),
                LoadTrustMarkPartialState.Success(mockedTrustMark),
            )
            val viewModel = viewModel(TrustMarkMode.About)
            viewModel.handle(Event.Init)
            assertEquals("Offline", viewModel.viewState.value.loadError)

            // When
            viewModel.handle(Event.Retry)

            // Then
            assertNull(viewModel.viewState.value.loadError)
            assertEquals(mockedTrustMark, viewModel.viewState.value.trustMark)
            assertFalse(viewModel.viewState.value.isLoading)
        }

    @Test
    fun `Given the trust mark is loading, When it is asked for again, Then it is read once`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getTrustMark())
                .thenReturn(LoadTrustMarkPartialState.Success(mockedTrustMark))
            val viewModel = viewModel(TrustMarkMode.About)

            // When
            viewModel.handleEvents(Event.Init)
            viewModel.handleEvents(Event.Init)
            runCurrent()

            // Then
            verify(interactor).getTrustMark()
        }

    @Test
    fun `Given the welcome screen, When the user continues twice, Then the introduction ends once and the next screen opens once`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.completeIntroduction())
                .thenReturn(CompleteTrustMarkIntroductionPartialState.Success)
            val viewModel = viewModel(TrustMarkMode.Welcome(CONTINUATION_ROUTE))

            // When
            viewModel.handle(Event.Continue)
            viewModel.handle(Event.Continue)

            // Then
            verify(interactor).completeIntroduction()
            assertEquals(
                listOf<Effect>(Effect.Navigation.Continue(CONTINUATION_ROUTE)),
                effects
            )
        }

    @Test
    fun `Given an introduction that is not saved, When the user continues again, Then the next screen opens`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.completeIntroduction()).thenReturn(
                CompleteTrustMarkIntroductionPartialState.Failure("Storage"),
                CompleteTrustMarkIntroductionPartialState.Success,
            )
            val viewModel = viewModel(TrustMarkMode.Welcome(CONTINUATION_ROUTE))
            viewModel.handle(Event.Continue)
            assertEquals("Storage", viewModel.viewState.value.completionError)
            assertTrue(effects.isEmpty())

            // When
            viewModel.handle(Event.Continue)

            // Then
            verify(interactor, times(2)).completeIntroduction()
            assertNull(viewModel.viewState.value.completionError)
            assertEquals(
                listOf<Effect>(Effect.Navigation.Continue(CONTINUATION_ROUTE)),
                effects
            )
        }

    @Test
    fun `Given the screen of the settings, When it is told to continue, Then nothing happens`() =
        coroutineRule.runTest {
            // Given
            val viewModel = viewModel(TrustMarkMode.About)

            // When
            viewModel.handle(Event.Continue)

            // Then
            verify(interactor, never()).completeIntroduction()
            assertTrue(effects.isEmpty())
        }

    @Test
    fun `Given each mode, When the user goes back twice, Then the welcome closes the app and the settings screen closes itself, once`() =
        coroutineRule.runTest {
            listOf(
                TrustMarkMode.Welcome(CONTINUATION_ROUTE) to Effect.Navigation.Finish,
                TrustMarkMode.About to Effect.Navigation.Pop,
            ).forEach { (mode, expected) ->
                // Given
                effects.clear()
                val viewModel = viewModel(mode)

                // When
                viewModel.handle(Event.Back)
                viewModel.handle(Event.Back)

                // Then
                assertEquals(listOf<Effect>(expected), effects)
            }
        }

    @Test
    fun `Given the two links of the trust mark, When links are tapped, Then only these two open`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getTrustMark())
                .thenReturn(LoadTrustMarkPartialState.Success(mockedTrustMark))
            val viewModel = viewModel(TrustMarkMode.About)
            viewModel.handle(Event.OpenLink(CERTIFIED_WALLETS_URL))
            viewModel.handle(Event.Init)

            // When
            viewModel.handle(Event.OpenLink("https://attacker.example"))
            viewModel.handle(Event.OpenLink(CERTIFIED_WALLETS_URL))
            viewModel.handle(Event.OpenLink(WALLET_SOLUTION_URL))

            // Then
            assertEquals(
                listOf<Effect>(
                    Effect.OpenUrl(CERTIFIED_WALLETS_URL),
                    Effect.OpenUrl(WALLET_SOLUTION_URL),
                ),
                effects
            )
        }

    private fun viewModel(mode: TrustMarkMode): TrustMarkViewModel {
        whenever(
            uiSerializer.fromBase64(
                payload = SERIALIZED_CONFIG,
                model = TrustMarkUiConfig::class.java,
                parser = TrustMarkUiConfig.Parser,
            )
        ).thenReturn(TrustMarkUiConfig(mode = mode))
        val viewModel = TrustMarkViewModel(
            interactor = interactor,
            uiSerializer = uiSerializer,
            trustMarkConfig = SERIALIZED_CONFIG,
        )
        store.put(mode.toString(), viewModel)
        coroutineRule.testScope.backgroundScope.launch { viewModel.effect.toList(effects) }
        return viewModel
    }

    private fun TrustMarkViewModel.handle(event: Event) {
        handleEvents(event)
        runCurrent()
    }

    private fun runCurrent() = coroutineRule.testScope.runCurrent()

    private val mockedTrustMark = TrustMarkUi(
        imageUrl = null,
        text = "Trust mark",
        certifiedWalletsUrl = CERTIFIED_WALLETS_URL,
        walletSolutionUrl = WALLET_SOLUTION_URL,
        certificationDescription = TrustMarkParagraphUi(text = "Description", linkRange = null),
        certificationInformationDescription =
            TrustMarkParagraphUi(text = "Information", linkRange = null),
    )

    private companion object {
        const val SERIALIZED_CONFIG = "config"
        const val CONTINUATION_ROUTE = "QUICK_PIN"
        const val CERTIFIED_WALLETS_URL = "https://trust.example/wallets"
        const val WALLET_SOLUTION_URL = "https://trust.example/wallets/1"
    }
}
