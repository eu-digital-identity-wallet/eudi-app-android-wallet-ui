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

package eu.europa.ec.dashboardfeature.ui.home

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.commonfeature.config.PresentationMode
import eu.europa.ec.commonfeature.config.QrScanFlow
import eu.europa.ec.commonfeature.config.QrScanUiConfig
import eu.europa.ec.commonfeature.config.RequestUriConfig
import eu.europa.ec.dashboardfeature.interactor.HomeInteractor
import eu.europa.ec.dashboardfeature.interactor.HomeInteractorGetUserNameViaMainPidDocumentPartialState
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.extension.toFlow
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.navigation.DashboardScreens
import eu.europa.ec.uilogic.serializer.UiSerializable
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.whenever

class TestHomeViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: HomeInteractor

    @Mock
    private lateinit var uiSerializer: UiSerializer

    @Mock
    private lateinit var resources: ResourceProvider

    private val store = ViewModelStore()

    private val serializedConfig = argumentCaptor<UiSerializable>()

    private val effects = mutableListOf<Effect>()

    private lateinit var viewModel: HomeViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(resources.getString(any())).thenReturn("Text")
        whenever(resources.getString(R.string.home_screen_welcome)).thenReturn(WELCOME)
        whenever(resources.getString(R.string.home_screen_welcome_user_message, FIRST_NAME))
            .thenReturn(WELCOME_USER)
        whenever(uiSerializer.toBase64(serializedConfig.capture(), any()))
            .thenReturn(SERIALIZED_CONFIG)
        viewModel = HomeViewModel(
            homeInteractor = interactor,
            uiSerializer = uiSerializer,
            resourceProvider = resources,
        )
        store.put("home", viewModel)
        coroutineRule.testScope.backgroundScope.launch { viewModel.effect.toList(effects) }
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
    fun `Given a main PID, When the screen resumes twice, Then it greets the user and shows loading only at first`() =
        coroutineRule.runTest {
            // Given
            val userName =
                MutableSharedFlow<HomeInteractorGetUserNameViaMainPidDocumentPartialState>()
            whenever(interactor.getUserNameViaMainPidDocument()).thenReturn(userName)

            // When
            handle(Event.OnResume)
            val isLoadingAtFirst = viewModel.viewState.value.isLoading
            userName.emit(
                HomeInteractorGetUserNameViaMainPidDocumentPartialState.Success(FIRST_NAME)
            )
            runCurrent()
            handle(Event.OnResume)

            // Then
            assertTrue(isLoadingAtFirst)
            assertFalse(viewModel.viewState.value.isLoading)
            assertEquals(WELCOME_USER, viewModel.viewState.value.welcomeUserMessage)
        }

    @Test
    fun `Given no name to show, When the screen resumes, Then the general greeting stays`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getUserNameViaMainPidDocument()).thenReturn(
                HomeInteractorGetUserNameViaMainPidDocumentPartialState.Success("").toFlow(),
                HomeInteractorGetUserNameViaMainPidDocumentPartialState.Failure("Error").toFlow(),
            )

            repeat(2) {
                // When
                handle(Event.OnResume)

                // Then
                assertEquals(WELCOME, viewModel.viewState.value.welcomeUserMessage)
                assertFalse(viewModel.viewState.value.isLoading)
            }
        }

    @Test
    fun `Given Bluetooth on, When the user authenticates in person, Then the permissions are asked for`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.isBleAvailable()).thenReturn(true)

            // When
            handle(Event.BottomSheet.Authenticate.OpenAuthenticateInPerson)

            // Then
            assertEquals(BleAvailability.NO_PERMISSION, viewModel.viewState.value.bleAvailability)
            assertTrue(effects.isEmpty())
        }

    /**
     * 1. The user opens the sheet and chooses "in person". Bluetooth is off.
     * 2. The open sheet closes.
     *
     * Expected result:
     * A sheet that asks for Bluetooth takes its place, once.
     */
    @Test
    fun `Given Bluetooth off, When the user authenticates in person, Then the Bluetooth sheet follows the open one`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.isBleAvailable()).thenReturn(false)
            handle(Event.AuthenticateCard.AuthenticatePressed)
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = true))
            effects.clear()

            // When
            handle(Event.BottomSheet.Authenticate.OpenAuthenticateInPerson)
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))

            // Then
            assertEquals(listOf<Effect>(Effect.CloseBottomSheet), effects)
            assertEquals(
                HomeScreenBottomSheetContent.Bluetooth(BleAvailability.DISABLED),
                viewModel.viewState.value.sheetContent
            )
            assertTrue(viewModel.viewState.value.isBottomSheetOpen)

            // When
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))

            // Then
            assertFalse(viewModel.viewState.value.isBottomSheetOpen)
        }

    @Test
    fun `Given a sheet that was replaced, When it reports its dismissal, Then the new one stays open`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnShowPermissionsRational)
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = true))

            // When
            handle(Event.BottomSheet.Dismissed(HomeScreenBottomSheetContent.Authenticate))
            val isOpenAfterTheOldOne = viewModel.viewState.value.isBottomSheetOpen
            handle(
                Event.BottomSheet.Dismissed(
                    HomeScreenBottomSheetContent.Bluetooth(BleAvailability.NO_PERMISSION)
                )
            )

            // Then
            assertTrue(isOpenAfterTheOldOne)
            assertFalse(viewModel.viewState.value.isBottomSheetOpen)
        }

    @Test
    fun `Given the Bluetooth sheet, When the user continues, Then the settings for what is missing open`() =
        coroutineRule.runTest {
            // When
            handle(
                Event.BottomSheet.Bluetooth.PrimaryButtonPressed(BleAvailability.NO_PERMISSION)
            )
            handle(Event.BottomSheet.Bluetooth.PrimaryButtonPressed(BleAvailability.DISABLED))

            // Then
            assertEquals(
                listOf(
                    Effect.CloseBottomSheet,
                    Effect.Navigation.OnAppSettings,
                    Effect.CloseBottomSheet,
                    Effect.Navigation.OnSystemSettings,
                ),
                effects
            )
        }

    @Test
    fun `Given the permissions, When the proximity flow starts, Then the QR screen opens for the dashboard`() =
        coroutineRule.runTest {
            // When
            handle(Event.StartProximityFlow)

            // Then
            assertEquals(BleAvailability.AVAILABLE, viewModel.viewState.value.bleAvailability)
            assertEquals(
                DashboardScreens.Dashboard.screenRoute,
                ((serializedConfig.firstValue as RequestUriConfig).mode as PresentationMode.Ble)
                    .initiatorRoute
            )
            assertEquals(
                listOf(
                    Effect.CloseBottomSheet,
                    Effect.Navigation.SwitchScreen(
                        "PROXIMITY_QR?requestUriConfig=$SERIALIZED_CONFIG"
                    ),
                ),
                effects
            )
        }

    @Test
    fun `Given the open sheets, When the user scans a code, Then the scanner opens for the chosen flow`() =
        coroutineRule.runTest {
            listOf(
                Event.BottomSheet.Authenticate.OpenAuthenticateOnLine to QrScanFlow.Presentation,
                Event.BottomSheet.SignDocument.OpenScanQR to QrScanFlow.Signature,
            ).forEach { (event, flow) ->
                // Given
                effects.clear()

                // When
                handle(event)

                // Then
                assertEquals(flow, (serializedConfig.lastValue as QrScanUiConfig).qrScanFlow)
                assertEquals(
                    listOf(
                        Effect.CloseBottomSheet,
                        Effect.Navigation.SwitchScreen("QR_SCAN?qrScanConfig=$SERIALIZED_CONFIG"),
                    ),
                    effects
                )
            }
        }

    @Test
    fun `Given the signing sheet, When the user picks a document of the device, Then the signing screen opens`() =
        coroutineRule.runTest {
            // When
            handle(Event.BottomSheet.SignDocument.OpenFromDevice)

            // Then
            assertEquals(
                listOf(
                    Effect.CloseBottomSheet,
                    Effect.Navigation.SwitchScreen(DashboardScreens.DocumentSign.screenRoute),
                ),
                effects
            )
        }

    private fun handle(event: Event) {
        viewModel.handleEvents(event)
        runCurrent()
    }

    private fun runCurrent() = coroutineRule.testScope.runCurrent()

    private companion object {
        const val WELCOME = "Welcome back"
        const val WELCOME_USER = "Welcome back, Jan"
        const val FIRST_NAME = "Jan"
        const val SERIALIZED_CONFIG = "config"
    }
}
