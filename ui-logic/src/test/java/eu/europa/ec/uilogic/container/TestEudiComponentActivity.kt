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

package eu.europa.ec.uilogic.container

import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.navigation.NavHostController
import eu.europa.ec.authenticationlogic.controller.session.SessionController
import eu.europa.ec.businesslogic.controller.storage.PrefKeys
import eu.europa.ec.businesslogic.provider.UuidProvider
import eu.europa.ec.corelogic.controller.WalletDocumentOperationController
import eu.europa.ec.corelogic.controller.WalletResetStatus
import eu.europa.ec.corelogic.provider.DCAPISettingProvider
import eu.europa.ec.corelogic.util.CoreActions
import eu.europa.ec.uilogic.config.ConfigUILogic
import eu.europa.ec.uilogic.navigation.DashboardScreens
import eu.europa.ec.uilogic.navigation.IssuanceScreens
import eu.europa.ec.uilogic.navigation.RouterHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import java.util.concurrent.TimeUnit

/**
 * What the host activity does with an intent that arrives while it is open. Where each one goes is
 * decided, and tested for every case, in `EudiComponentActivityHelper`.
 */
@RunWith(RobolectricTestRunner::class)
class TestEudiComponentActivity {

    @Mock
    private lateinit var routerHost: RouterHost

    @Mock
    private lateinit var configUILogic: ConfigUILogic

    @Mock
    private lateinit var sessionController: SessionController

    @Mock
    private lateinit var walletDocumentOperationController: WalletDocumentOperationController

    @Mock
    private lateinit var prefKeys: PrefKeys

    @Mock
    private lateinit var dcapiSettingProvider: DCAPISettingProvider

    @Mock
    private lateinit var uuidProvider: UuidProvider

    @Mock
    private lateinit var walletResetStatus: WalletResetStatus

    private val isResetting = MutableStateFlow(false)

    private lateinit var activityViewModel: EudiComponentActivityViewModel

    private lateinit var activity: ActivityController<EudiComponentActivity>

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(uuidProvider.provideUuid()).thenReturn("session")
        whenever(walletResetStatus.isResetting).thenReturn(isResetting)
        whenever(sessionController.isUnlocked).thenReturn(true)
        whenever(routerHost.isNavigationReady()).thenReturn(true)
        val navController: NavHostController = mock {
            on { context } doReturn RuntimeEnvironment.getApplication()
        }
        whenever(routerHost.getNavController()).thenReturn(navController)
        activityViewModel = EudiComponentActivityViewModel(
            prefKeys = prefKeys,
            dcapiSettingProvider = dcapiSettingProvider,
            sessionController = sessionController,
            uuidProvider = uuidProvider,
        )
        startKoin {
            modules(
                module {
                    single { routerHost }
                    single { configUILogic }
                    single { sessionController }
                    single { walletResetStatus }
                    single { walletDocumentOperationController }
                    viewModel { activityViewModel }
                }
            )
        }
        activity = Robolectric.buildActivity(EudiComponentActivity::class.java).create()
    }

    @After
    fun after() {
        activity.destroy()
        stopKoin()
        closeable.close()
    }

    @Test
    fun `Given the dashboard is open, When a presentation link arrives, Then the dashboard opens it`() {
        // Given
        activityViewModel.onFlowStart()
        whenever(routerHost.userIsLoggedInWithDocuments()).thenReturn(true)
        activity.get().intent = mockedLaunchIntent

        // When
        activity.newIntent(mockedPresentationIntent)

        // Then
        assertSame(mockedPresentationIntent, activity.get().getCachedIntent())
        verify(routerHost).popToDashboardScreen()
        assertNull(activity.get().intent.data)
    }

    @Test
    fun `Given a screen that listens for presentation links, When one arrives, Then the screen gets it and stays`() {
        // Given
        activityViewModel.onFlowStart()
        whenever(routerHost.userIsLoggedInWithDocuments()).thenReturn(true)
        val listeningScreens = listOf(
            IssuanceScreens.AddDocument,
            IssuanceScreens.DocumentOffer,
            DashboardScreens.DocumentDetails,
        )

        listeningScreens.forEach { screen ->
            whenever(routerHost.isScreenInForeground(screen)).thenReturn(true)

            // When
            activity.newIntent(mockedPresentationIntent)

            // Then
            assertEquals(CoreActions.VCI_DYNAMIC_PRESENTATION, broadcastActions().last())
            assertNull(activity.get().getCachedIntent())
            whenever(routerHost.isScreenInForeground(screen)).thenReturn(false)
        }
        assertEquals(listeningScreens.size, broadcastActions().size)
        verify(routerHost, never()).popToDashboardScreen()
    }

    @Test
    fun `Given a wallet without documents, When an offer arrives, Then the add-document screen opens it`() {
        // Given
        activityViewModel.onFlowStart()
        whenever(routerHost.userIsLoggedInWithNoDocuments()).thenReturn(true)
        val offer =
            Intent(Intent.ACTION_VIEW, Uri.parse("openid-credential-offer://?credential_offer=1"))

        // When
        activity.newIntent(offer)

        // Then
        assertSame(offer, activity.get().getCachedIntent())
        verify(routerHost).popToIssuanceOnboardingScreen()
    }

    @Test
    fun `Given an issuance that waits for the browser, When its link arrives, Then the issuance goes on`() {
        // Given
        activityViewModel.onFlowStart()

        // When
        activity.newIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse("eu.europa.ec.euidi://authorization?code=1"))
        )

        // Then
        assertEquals(listOf(CoreActions.VCI_RESUME_ACTION), broadcastActions())
        assertNull(activity.get().getCachedIntent())
    }

    @Test
    fun `Given a factory reset, When a link arrives, Then it is dropped`() {
        // Given
        activityViewModel.onFlowStart()
        whenever(routerHost.userIsLoggedInWithDocuments()).thenReturn(true)
        activity.get().intent = mockedLaunchIntent
        isResetting.value = true

        // When
        activity.newIntent(mockedPresentationIntent)

        // Then
        assertNull(activity.get().getCachedIntent())
        assertNull(activity.get().intent.data)
        verify(routerHost, never()).popToDashboardScreen()
    }

    @Test
    fun `Given the Digital Credential API is off, When a request arrives in an open wallet, Then it is dropped and the wallet stays`() {
        // Given
        activityViewModel.onFlowStart()
        runBlocking { whenever(dcapiSettingProvider.isEnabled()).thenReturn(false) }

        // When
        activity.newIntent(mockedCredentialRequest)

        // Then
        assertNull(activity.get().getCachedIntent())
        assertFalse(activity.get().isFinishing)
    }

    /**
     * 1. The Digital Credential API is off, and a request reaches a task that Android restores after
     * it had closed the wallet.
     * 2. The first screen appears.
     *
     * Expected result:
     * The request is declined, and the wallet closes instead of staying in front.
     */
    @Test
    fun `Given a wallet that is being restored, When a declined request brought it up, Then it closes`() {
        // Given
        runBlocking { whenever(dcapiSettingProvider.isEnabled()).thenReturn(false) }
        activity.newIntent(mockedCredentialRequest)
        val isFinishingBeforeTheFirstScreen = activity.get().isFinishing

        // When
        activityViewModel.onFlowStart()
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)

        // Then
        assertFalse(isFinishingBeforeTheFirstScreen)
        assertTrue(activity.get().isFinishing)
        assertNull(activity.get().getCachedIntent())
    }

    @Test
    fun `Given the Digital Credential API is on, When a request arrives, Then it is kept`() {
        // Given
        activityViewModel.onFlowStart()
        runBlocking { whenever(dcapiSettingProvider.isEnabled()).thenReturn(true) }

        // When
        activity.newIntent(mockedCredentialRequest)

        // Then
        assertSame(mockedCredentialRequest, activity.get().getCachedIntent())
        verify(routerHost, never()).popToDashboardScreen()
    }

    private fun broadcastActions(): List<String?> =
        shadowOf(RuntimeEnvironment.getApplication()).broadcastIntents.map { it.action }

    /** The link that opened the activity, which Android gives to it again if it is recreated. */
    private val mockedLaunchIntent =
        Intent(Intent.ACTION_VIEW, Uri.parse("openid4vp://verifier.example?client_id=launch"))

    private val mockedPresentationIntent =
        Intent(Intent.ACTION_VIEW, Uri.parse("openid4vp://verifier.example?client_id=1"))

    private val mockedCredentialRequest =
        Intent("androidx.credentials.registry.provider.action.GET_CREDENTIAL")
}
