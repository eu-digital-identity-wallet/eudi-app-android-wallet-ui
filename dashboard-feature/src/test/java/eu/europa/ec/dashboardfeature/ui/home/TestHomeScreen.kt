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

import android.content.Context
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.app.ActivityOptionsCompat
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import eu.europa.ec.dashboardfeature.interactor.HomeInteractor
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.wrap.ActionCardConfig
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TestHomeScreen {

    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<Event>()

    private var requests = 0

    private val cardConfig = ActionCardConfig(
        title = "",
        icon = AppIcons.WalletActivated,
        primaryButtonText = "",
        secondaryButtonText = "",
    )

    private val state = State(
        welcomeUserMessage = "",
        authenticateCardConfig = cardConfig,
        signCardConfig = cardConfig,
    )

    /**
     * 1. Bluetooth was refused for good, so Android answers without asking the user.
     *
     * Expected result:
     * The message that leads to the app's settings is shown.
     */
    @Test
    fun `Given refused permissions, When they are requested, Then the user is told so`() {
        // When
        askForPermissions { permissions -> permissions.associateWith { false } }

        // Then
        assertEquals(listOf(Event.OnShowPermissionsRational), events)
    }

    /**
     * 1. The user grants every permission but one.
     *
     * Expected result:
     * Sharing does not start, and the message that leads to the app's settings is shown.
     */
    @Test
    fun `Given one refused permission, When they are requested, Then sharing does not start`() {
        // When
        askForPermissions { permissions -> permissions.associateWith { it != permissions.last() } }

        // Then
        assertEquals(listOf(Event.OnShowPermissionsRational), events)
    }

    /**
     * 1. Android cancels the request, and the answer names no permission.
     *
     * Expected result:
     * Sharing does not start, and the message that leads to the app's settings is shown.
     */
    @Test
    fun `Given a cancelled request, When it is answered, Then sharing does not start`() {
        // When
        askForPermissions { emptyMap() }

        // Then
        assertEquals(listOf(Event.OnShowPermissionsRational), events)
    }

    /**
     * 1. The user grants every permission.
     *
     * Expected result:
     * Sharing starts at once.
     */
    @Test
    fun `Given granted permissions, When they are requested, Then sharing starts`() {
        // When
        askForPermissions { permissions -> permissions.associateWith { true } }

        // Then
        assertEquals(listOf(Event.StartProximityFlow), events)
    }

    /**
     * 1. The permission question is open.
     * 2. The screen is built again, for example because the device switches to its dark theme.
     *
     * Expected result:
     * The permissions are not requested a second time, and nothing is shown before the answer.
     */
    @Test
    fun `Given an open request, When the screen is built again, Then it waits for the answer`() {
        // Given
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent { PermissionsRequest(answer = { null }) }

        // When
        restorationTester.emulateSavedInstanceStateRestore()

        // Then
        assertEquals(1, requests)
        assertEquals(emptyList<Event>(), events)
    }

    /**
     * 1. Bluetooth is off, and the user chooses to share in person.
     * 2. The user taps again at once, while the sheet with the choices closes.
     *
     * Expected result:
     * The sheet that asks for Bluetooth is shown.
     */
    @Test
    fun `Given Bluetooth is off, When in person is tapped twice, Then the user is asked to turn it on`() {
        // Given
        val homeInteractor = mock<HomeInteractor> {
            on { isBleAvailable() } doReturn false
            on { getUserNameViaMainPidDocument() } doReturn emptyFlow()
        }
        val viewModel = HomeViewModel(
            homeInteractor = homeInteractor,
            uiSerializer = mock(),
            resourceProvider = mock { on { getString(any()) } doReturn "" },
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        composeRule.setContent {
            HomeScreen(
                navHostController = NavController(context),
                viewModel = viewModel,
                onDashboardEventSent = {},
            )
        }
        composeRule.runOnIdle { viewModel.setEvent(Event.AuthenticateCard.AuthenticatePressed) }
        composeRule.waitForIdle()

        // When
        composeRule.mainClock.autoAdvance = false
        composeRule
            .onNodeWithText(context.getString(R.string.home_screen_authenticate_option_in_person))
            .performClick()
        composeRule.mainClock.advanceTimeBy(TIME_INTO_THE_ANIMATION)
        composeRule.onNode(isDialog()).performTouchInput { click(bottomCenter) }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        // Then
        composeRule
            .onNodeWithText(context.getString(R.string.dashboard_bottom_sheet_bluetooth_title))
            .assertIsDisplayed()
    }

    private fun askForPermissions(answer: (List<String>) -> Map<String, Boolean>) {
        composeRule.setContent { PermissionsRequest(answer = answer) }
        composeRule.waitForIdle()
    }

    /** Answers the request with [answer], or leaves the question open when it gives none. */
    @Composable
    private fun PermissionsRequest(answer: (List<String>) -> Map<String, Boolean>?) {
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    requests++
                    val permissions = (input as Array<*>).filterIsInstance<String>()
                    answer(permissions)?.let { dispatchResult(requestCode, it) }
                }
            }
        }
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
            RequiredPermissionsAsk(state = state, onEventSend = events::add)
        }
    }

    private companion object {
        const val TIME_INTO_THE_ANIMATION = 192L
    }
}
