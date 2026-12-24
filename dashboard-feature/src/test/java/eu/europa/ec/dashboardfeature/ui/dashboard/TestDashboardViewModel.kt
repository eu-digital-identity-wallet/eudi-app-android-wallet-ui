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

package eu.europa.ec.dashboardfeature.ui.dashboard

import android.content.Intent
import androidx.core.net.toUri
import androidx.lifecycle.ViewModelStore
import eu.europa.ec.commonfeature.config.OfferUiConfig
import eu.europa.ec.commonfeature.config.PresentationMode
import eu.europa.ec.commonfeature.config.RequestUriConfig
import eu.europa.ec.corelogic.model.RevokedDocumentDataDomain
import eu.europa.ec.dashboardfeature.interactor.DashboardInteractor
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.navigation.DashboardScreens
import eu.europa.ec.uilogic.navigation.helper.IntentAction
import eu.europa.ec.uilogic.navigation.helper.IntentType
import eu.europa.ec.uilogic.serializer.UiSerializable
import eu.europa.ec.uilogic.serializer.UiSerializableParser
import eu.europa.ec.uilogic.serializer.UiSerializerImpl
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class TestDashboardViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: DashboardInteractor

    @Mock
    private lateinit var resources: ResourceProvider

    private val uiSerializer = UiSerializerImpl()

    private val store = ViewModelStore()

    private lateinit var viewModel: DashboardViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(resources.getString(any())).thenReturn("text")
        viewModel = DashboardViewModel(
            dashboardInteractor = interactor,
            uiSerializer = uiSerializer,
            resourceProvider = resources,
        )
        store.put("dashboard", viewModel)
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
    fun `Given the dashboard, When Init is handled, Then it schedules the background work`() {
        // When
        viewModel.handleEvents(Event.Init(intent = null))

        // Then
        verify(interactor, times(1)).scheduleBackgroundWork()
    }

    @Test
    fun `Given a presentation link, When Init is handled, Then the request opens and returns to the dashboard`() =
        coroutineRule.runTest {
            viewModel.effect.runFlowTest {
                // Given
                val link = "eudi-openid4vp://verifier.example?client_id=1&request_uri=2".toUri()

                // When
                viewModel.handleEvents(Event.Init(intent = Intent(Intent.ACTION_VIEW, link)))

                // Then
                val effect = awaitItem() as Effect.Navigation.OpenDeepLinkAction
                assertEquals(link, effect.deepLinkUri)
                assertEquals(
                    argumentsOf(
                        RequestUriConfig(
                            PresentationMode.OpenId4Vp(
                                uri = link.toString(),
                                initiatorRoute = DashboardScreens.Dashboard.screenRoute,
                            )
                        ),
                        RequestUriConfig.Parser,
                    ),
                    effect.arguments,
                )
                verify(interactor, times(1)).scheduleBackgroundWork()
            }
        }

    @Test
    fun `Given a credential offer link, When Init is handled, Then the offer opens and returns to the dashboard`() =
        coroutineRule.runTest {
            viewModel.effect.runFlowTest {
                // Given
                val link = "openid-credential-offer://?credential_offer=1".toUri()

                // When
                viewModel.handleEvents(Event.Init(intent = Intent(Intent.ACTION_VIEW, link)))

                // Then
                val effect = awaitItem() as Effect.Navigation.OpenDeepLinkAction
                assertEquals(link, effect.deepLinkUri)
                assertEquals(
                    argumentsOf(
                        OfferUiConfig(
                            offerUri = link.toString(),
                            onSuccessNavigation = ConfigNavigation(
                                navigationType = NavigationType.PopTo(
                                    screen = DashboardScreens.Dashboard
                                )
                            ),
                            onCancelNavigation = ConfigNavigation(
                                navigationType = NavigationType.Pop,
                            ),
                        ),
                        OfferUiConfig.Parser,
                    ),
                    effect.arguments,
                )
            }
        }

    @Test
    fun `Given a signing link, When Init is handled, Then it is opened without a configuration`() =
        coroutineRule.runTest {
            viewModel.effect.runFlowTest {
                // Given
                val link = "eudi-rqes://?request_uri=1&client_id=2".toUri()

                // When
                viewModel.handleEvents(Event.Init(intent = Intent(Intent.ACTION_VIEW, link)))

                // Then
                assertEquals(
                    Effect.Navigation.OpenDeepLinkAction(deepLinkUri = link, arguments = null),
                    awaitItem(),
                )
            }
        }

    @Test
    fun `Given a Digital Credential API request, When Init is handled, Then the request opens with its intent`() =
        coroutineRule.runTest {
            viewModel.effect.runFlowTest {
                // Given
                val intent = Intent("androidx.credentials.registry.provider.action.GET_CREDENTIAL")

                // When
                viewModel.handleEvents(Event.Init(intent = intent))

                // Then
                val effect = awaitItem() as Effect.Navigation.OpenIntentAction
                assertEquals(
                    IntentAction(intent = intent, type = IntentType.DC_API),
                    effect.intentAction,
                )
                assertEquals(
                    argumentsOf(
                        RequestUriConfig(
                            PresentationMode.DcApi(
                                initiatorRoute = DashboardScreens.Dashboard.screenRoute
                            )
                        ),
                        RequestUriConfig.Parser,
                    ),
                    effect.arguments,
                )
            }
        }

    @Test
    fun `Given the dashboard, When Pop is handled, Then no background work is scheduled`() {
        // When
        viewModel.handleEvents(Event.Pop)

        // Then
        verify(interactor, never()).scheduleBackgroundWork()
    }

    @Test
    fun `Given the revoked documents sheet, When the language changes, Then the names follow and an unavailable document keeps its own`() =
        coroutineRule.runTest {
            // Given
            mockRevokedDocumentNames(languageTag = "el-GR", names = mapOf("pid" to "Ταυτότητα"))
            showRevokedDocuments(isOpen = true)

            // When
            changeLanguage(languageTags = "el-GR,en-GB")
            changeLanguage(languageTags = "el-GR,en-GB")

            // Then
            assertEquals(listOf("Ταυτότητα", "Deleted card"), revokedDocumentTitles())
            verify(interactor, times(1)).getLocalizedRevokedDocumentNames(any(), any())
        }

    @Test
    fun `Given a closed revoked documents sheet, When the language changes, Then no name is looked up`() =
        coroutineRule.runTest {
            // Given
            showRevokedDocuments(isOpen = false)

            // When
            changeLanguage(languageTags = "el-GR")

            // Then
            assertEquals(listOf("Identity card", "Deleted card"), revokedDocumentTitles())
            verify(interactor, never()).getLocalizedRevokedDocumentNames(any(), any())
        }

    /** The navigation arguments that carry [config] and nothing else. */
    private fun argumentsOf(config: UiSerializable, parser: UiSerializableParser): String {
        val payload = requireNotNull(uiSerializer.toBase64(model = config, parser = parser))
        return "?${parser.serializedKeyName}=$payload"
    }

    private suspend fun mockRevokedDocumentNames(languageTag: String, names: Map<String, String>) {
        whenever(
            interactor.getLocalizedRevokedDocumentNames(
                documentIds = listOf("pid", "deleted"),
                languageTag = languageTag,
            )
        ).thenReturn(names)
    }

    private fun showRevokedDocuments(isOpen: Boolean) {
        whenever(resources.getLocale()).thenReturn(Locale.UK)
        viewModel.handleEvents(
            Event.DocumentRevocationNotificationReceived(
                payload = listOf(
                    RevokedDocumentDataDomain(name = "Identity card", id = "pid"),
                    RevokedDocumentDataDomain(name = "Deleted card", id = "deleted"),
                )
            )
        )
        viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = isOpen))
        coroutineRule.testScope.runCurrent()
    }

    private fun changeLanguage(languageTags: String) {
        viewModel.handleEvents(
            Event.BottomSheet.DocumentRevocation.LanguageTagsChanged(languageTags)
        )
        coroutineRule.testScope.runCurrent()
    }

    private fun revokedDocumentTitles(): List<String> =
        viewModel.viewState.value.revokedDocumentOptions.map { option -> option.title }
}