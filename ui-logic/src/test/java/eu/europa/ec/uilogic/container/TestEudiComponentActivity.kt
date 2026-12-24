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
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.navigation.NavHostController
import eu.europa.ec.authenticationlogic.controller.session.SessionController
import eu.europa.ec.businesslogic.controller.storage.PrefKeys
import eu.europa.ec.businesslogic.provider.UuidProvider
import eu.europa.ec.corelogic.controller.WalletDocumentOperationController
import eu.europa.ec.corelogic.controller.WalletResetStatus
import eu.europa.ec.corelogic.provider.DCAPISettingProvider
import eu.europa.ec.corelogic.util.CoreActions
import eu.europa.ec.eudi.rqesui.infrastructure.EudiRQESUi
import eu.europa.ec.eudi.rqesui.infrastructure.RemoteUri
import eu.europa.ec.uilogic.config.ConfigUILogic
import eu.europa.ec.uilogic.extension.cacheUri
import eu.europa.ec.uilogic.extension.getPendingIntent
import eu.europa.ec.uilogic.extension.getPendingUri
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
import org.mockito.kotlin.atLeastOnce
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
        whenever(configUILogic.issuanceScreenIdentifier).thenReturn(IssuanceScreens.AddDocument)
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
        EudiRQESUi.reset()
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

        // When
        activity.newIntent(mockedOffer)

        // Then
        assertSame(mockedOffer, activity.get().getCachedIntent())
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
     * 1. The Digital Credential API is off, and a request reaches a task that Android restores
     * after it had closed the wallet.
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

    /**
     * 1. A request is open, and Android recreates the activity in the background, for example
     * because the device changes to dark mode.
     * 2. A new presentation link brings the wallet to the front, before its first screen appears.
     *
     * Expected result:
     * The new request opens, not the older one that is on the restored screen.
     */
    @Test
    fun `Given a recreated activity, When a link arrives before its first screen, Then the dashboard opens it`() {
        // Given
        recreateActivity()

        // When
        activity.newIntent(mockedPresentationIntent)
        showRestoredScreen()
        activity.get().onFlowStarted(mockedLaunchIntent)

        // Then
        verify(routerHost).popToDashboardScreen()
        assertSame(mockedPresentationIntent, activity.get().getCachedIntent())
    }

    /**
     * 1. The dashboard is open, and Android recreates the activity in the background.
     * 2. A link arrives before the first screen, and the dashboard opens it when it resumes.
     *
     * Expected result:
     * The link opens once.
     */
    @Test
    fun `Given a recreated activity on the dashboard, When the dashboard has opened the link, Then it does not open again`() {
        // Given
        recreateActivity()
        activity.newIntent(mockedPresentationIntent)
        showRestoredScreen()

        // When
        val dashboardIntent = activity.get().getPendingIntent()
        activity.get().onFlowStarted(mockedLaunchIntent)

        // Then
        assertSame(mockedPresentationIntent, dashboardIntent)
        assertNull(activity.get().getCachedIntent())
        verify(routerHost, never()).popToDashboardScreen()
    }

    /**
     * 1. Document details, an offer or "Add document" is open, and Android recreates the activity
     * in the background.
     * 2. A presentation link arrives, and the restored screen resumes and asks for a kept link. It
     * opens only a few kinds, and forgets the others.
     *
     * Expected result:
     * The screen does not get the link when it resumes, but right after, as in an open wallet.
     */
    @Test
    fun `Given a recreated activity on a listening screen, When a link arrives before it appears, Then the screen gets it once`() {
        // Given
        whenever(routerHost.isScreenInForeground(IssuanceScreens.AddDocument)).thenReturn(true)
        recreateActivity()

        // When
        activity.newIntent(mockedPresentationIntent)
        showRestoredScreen()
        val screenUri = activity.get().getPendingUri()
        activity.get().onFlowStarted(mockedLaunchIntent)

        // Then
        assertNull(screenUri)
        assertEquals(listOf(CoreActions.VCI_DYNAMIC_PRESENTATION), broadcastActions())
        assertNull(activity.get().getCachedIntent())
    }

    @Test
    fun `Given a recreated activity on a listening screen, When a website asks before it appears, Then the dashboard opens it`() {
        // Given
        runBlocking { whenever(dcapiSettingProvider.isEnabled()).thenReturn(true) }
        whenever(routerHost.isScreenInForeground(DashboardScreens.DocumentDetails)).thenReturn(true)
        recreateActivity()

        // When
        activity.newIntent(mockedCredentialRequest)
        showRestoredScreen()
        val screenUri = activity.get().getPendingUri()
        activity.get().onFlowStarted(mockedLaunchIntent)

        // Then
        assertNull(screenUri)
        verify(routerHost).popToDashboardScreen()
        assertSame(mockedCredentialRequest, activity.get().getCachedIntent())
    }

    @Test
    fun `Given a recreated activity on add document, When an offer arrives before it appears, Then add document gets it once`() {
        // Given
        recreateActivity()
        activity.newIntent(mockedOffer)
        showRestoredScreenWithoutDocuments()
        whenever(routerHost.isScreenInForeground(IssuanceScreens.AddDocument)).thenReturn(true)

        // When
        val screenUri = activity.get().getPendingUri()
        activity.get().onFlowStarted(mockedLaunchIntent)

        // Then
        assertEquals(mockedOffer.data, screenUri)
        assertNull(activity.get().getCachedIntent())
        verify(routerHost, never()).popToIssuanceOnboardingScreen()
    }

    /**
     * 1. The wallet has no documents, an offer is open, and Android recreates the activity in the
     * background.
     * 2. A second offer arrives, and the restored offer resumes and asks for a kept link.
     *
     * Expected result:
     * The first offer does not take the second one. "Add document" comes back and opens it.
     */
    @Test
    fun `Given a recreated activity on an offer without documents, When another offer arrives before it appears, Then add document opens it`() {
        // Given
        recreateActivity()
        activity.newIntent(mockedOffer)
        showRestoredScreenWithoutDocuments()
        whenever(routerHost.isScreenInForeground(IssuanceScreens.DocumentOffer)).thenReturn(true)

        // When
        val offerScreenUri = activity.get().getPendingUri()
        activity.get().onFlowStarted(mockedLaunchIntent)

        // Then
        assertNull(offerScreenUri)
        verify(routerHost).popToIssuanceOnboardingScreen()
        assertEquals(mockedOffer.data, activity.get().getPendingUri())
    }

    /**
     * 1. Android recreates the activity, and the wallet has locked in the meantime.
     * 2. A link arrives before the first screen, and the restored screens ask for a kept link.
     *
     * Expected result:
     * The wallet goes to login first. The link opens only after that.
     */
    @Test
    fun `Given a recreated and locked activity, When a link arrives before its first screen, Then it is kept until after login`() {
        // Given
        whenever(sessionController.isUnlocked).thenReturn(false)
        recreateActivity()
        activity.newIntent(mockedPresentationIntent)
        whenever(routerHost.isNavigationReady()).thenReturn(true)

        // When
        val linksWhileLocked =
            listOf(activity.get().getPendingUri(), activity.get().getPendingIntent())
        activity.get().onFlowStarted(mockedLaunchIntent)

        // Then
        assertEquals(listOf(null, null), linksWhileLocked)
        verify(routerHost).requireLoginIfLocked()
        verify(routerHost, never()).popToDashboardScreen()
        whenever(sessionController.isUnlocked).thenReturn(true)
        assertSame(mockedPresentationIntent, activity.get().getPendingIntent())
    }

    @Test
    fun `Given a link that waits for the first screen, When a newer one arrives, Then only the newer one opens`() {
        // Given
        recreateActivity()
        activity.newIntent(mockedLaunchIntent)

        // When
        activity.newIntent(mockedPresentationIntent)
        showRestoredScreen()
        activity.get().onFlowStarted(mockedLaunchIntent)

        // Then
        verify(routerHost).popToDashboardScreen()
        assertSame(mockedPresentationIntent, activity.get().getCachedIntent())
    }

    @Test
    fun `Given a link that waits for the first screen, When Android recreates the activity again, Then the link still opens`() {
        // Given
        recreateActivity()
        activity.newIntent(mockedPresentationIntent)

        // When
        recreateActivity()
        showRestoredScreen()
        activity.get().onFlowStarted(mockedLaunchIntent)

        // Then
        verify(routerHost).popToDashboardScreen()
        assertSame(mockedPresentationIntent, activity.get().getCachedIntent())
    }

    @Test
    fun `Given a link that a screen kept for the next one, When that screen asks for it, Then it gets it once`() {
        // Given
        activityViewModel.onFlowStart()
        whenever(routerHost.userIsLoggedInWithDocuments()).thenReturn(true)
        activity.newIntent(mockedPresentationIntent)
        activity.get().cacheUri(mockedRedirect)

        // When
        val uris = List(2) { activity.get().getPendingUri() }

        // Then
        assertEquals(listOf(mockedRedirect, null), uris)
    }

    @Test
    fun `Given a recreated activity that has opened its link, When a screen keeps one for the next, Then that screen gets it`() {
        // Given
        recreateActivity()
        activity.newIntent(mockedPresentationIntent)
        showRestoredScreen()
        activity.get().onFlowStarted(mockedLaunchIntent)

        // When
        activity.get().cacheUri(mockedRedirect)

        // Then
        assertEquals(mockedRedirect, activity.get().getPendingUri())
    }

    @Test
    fun `Given a recreated activity, When no link arrived, Then its screen stays`() {
        // Given
        recreateActivity()
        showRestoredScreen()

        // When
        activity.get().onFlowStarted(mockedLaunchIntent)

        // Then
        verify(routerHost).requireLoginIfLocked()
        verify(routerHost, never()).popToDashboardScreen()
        assertNull(activity.get().getCachedIntent())
    }

    @Test
    fun `Given a wallet that a link started, When its first screen appears, Then the link is kept for after login`() {
        // When
        activity.get().onFlowStarted(mockedLaunchIntent)

        // Then
        assertSame(mockedLaunchIntent, activity.get().getCachedIntent())
        verify(routerHost).requireLoginIfLocked()
    }

    @Test
    fun `Given a signing in front of the wallet, When the launcher icon is tapped, Then the signing is shown again`() {
        // Given
        activityViewModel.onFlowStart()
        openSigning()

        // When
        activity.newIntent(mockedLauncherIntent)

        // Then
        assertEquals(
            mockedSigningScreen,
            shadowOf(activity.get()).nextStartedActivity?.component?.className
        )
    }

    /** As on iOS, where the lock closes the signing and the user starts from the dashboard. */
    @Test
    fun `Given a signing in front of the wallet, When the wallet locks before the launcher icon is tapped, Then the signing stays closed`() {
        // Given
        activityViewModel.onFlowStart()
        openSigning()
        whenever(sessionController.onForeground()).thenAnswer {
            whenever(sessionController.isUnlocked).thenReturn(false)
            true
        }

        // When
        activity.newIntent(mockedLauncherIntent)

        // Then
        assertNull(shadowOf(activity.get()).nextStartedActivity)
        verify(routerHost).requireLoginIfLocked()
    }

    @Test
    fun `Given a signing in front for too long, When the launcher icon is tapped, Then the wallet locks and the signing stays closed`() {
        // Given
        activityViewModel.onFlowStart()
        openSigning(locksOnReturn = true)

        // When
        activity.newIntent(mockedLauncherIntent)

        // Then
        assertNull(shadowOf(activity.get()).nextStartedActivity)
        verify(routerHost, atLeastOnce()).requireLoginIfLocked()
    }

    @Test
    fun `Given a signing in front of the wallet, When a link arrives, Then only the link opens`() {
        // Given
        activityViewModel.onFlowStart()
        whenever(routerHost.userIsLoggedInWithDocuments()).thenReturn(true)
        openSigning()

        // When
        activity.newIntent(mockedPresentationIntent)

        // Then
        assertNull(shadowOf(activity.get()).nextStartedActivity)
        verify(routerHost).popToDashboardScreen()
    }

    @Test
    fun `Given an open signing that is no longer in front, When the launcher icon is tapped, Then the wallet's screen stays`() {
        // Given
        activityViewModel.onFlowStart()
        openSigning()
        whenever(sessionController.isCoveredByOtherScreen).thenReturn(false)

        // When
        activity.newIntent(mockedLauncherIntent)

        // Then
        assertNull(shadowOf(activity.get()).nextStartedActivity)
    }

    /**
     * Starts a session of the signing SDK from an activity of its own, whose screen covers the
     * wallet until the wallet is shown again. With [locksOnReturn] the wallet locks then. The SDK's
     * screen is taken off the list of started activities, which Robolectric keeps for the whole
     * app.
     */
    private fun openSigning(locksOnReturn: Boolean = false) {
        EudiRQESUi.initiate(
            context = Robolectric.buildActivity(ComponentActivity::class.java).create().get(),
            remoteUri = RemoteUri(Uri.parse("https://signer.example/document"))
        )
        shadowOf(RuntimeEnvironment.getApplication()).clearNextStartedActivities()
        whenever(sessionController.isCoveredByOtherScreen).thenReturn(true)
        whenever(sessionController.onWalletScreenShown()).thenAnswer {
            whenever(sessionController.isCoveredByOtherScreen).thenReturn(false)
            if (locksOnReturn) {
                whenever(sessionController.isUnlocked).thenReturn(false)
            }
            locksOnReturn
        }
    }

    /**
     * An activity that Android created again after its first screen had appeared. It has no
     * navigation until [showRestoredScreen].
     */
    private fun recreateActivity() {
        activityViewModel.onFlowStart()
        activity.destroy()
        whenever(routerHost.isNavigationReady()).thenReturn(false)
        whenever(routerHost.userIsLoggedInWithDocuments()).thenReturn(false)
        activity = Robolectric.buildActivity(EudiComponentActivity::class.java).create(Bundle())
    }

    private fun showRestoredScreen() {
        whenever(routerHost.isNavigationReady()).thenReturn(true)
        whenever(routerHost.userIsLoggedInWithDocuments()).thenReturn(true)
    }

    private fun showRestoredScreenWithoutDocuments() {
        whenever(routerHost.isNavigationReady()).thenReturn(true)
        whenever(routerHost.userIsLoggedInWithNoDocuments()).thenReturn(true)
    }

    private fun broadcastActions(): List<String?> =
        shadowOf(RuntimeEnvironment.getApplication()).broadcastIntents.map { it.action }

    /** The link that opened the activity, which Android gives to it again if it is recreated. */
    private val mockedLaunchIntent =
        Intent(Intent.ACTION_VIEW, Uri.parse("openid4vp://verifier.example?client_id=launch"))

    private val mockedPresentationIntent =
        Intent(Intent.ACTION_VIEW, Uri.parse("openid4vp://verifier.example?client_id=1"))

    private val mockedSigningScreen =
        "eu.europa.ec.eudi.rqesui.presentation.ui.container.EudiRQESContainer"

    private val mockedLauncherIntent =
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    private val mockedOffer =
        Intent(Intent.ACTION_VIEW, Uri.parse("openid-credential-offer://?credential_offer=1"))

    private val mockedRedirect = Uri.parse("https://verifier.example/done")

    private val mockedCredentialRequest =
        Intent("androidx.credentials.registry.provider.action.GET_CREDENTIAL")
}
