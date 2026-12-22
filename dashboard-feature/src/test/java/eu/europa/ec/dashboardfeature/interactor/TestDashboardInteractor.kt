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

package eu.europa.ec.dashboardfeature.interactor

import eu.europa.ec.authenticationlogic.controller.session.SessionController
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.worker.DeferredIssuanceScheduler
import eu.europa.ec.corelogic.worker.WalletWorkScheduler
import eu.europa.ec.dashboardfeature.ui.dashboard.model.SideMenuTypeUi
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockResourceProviderStrings
import eu.europa.ec.testfeature.util.getMockedPidWithLocalizedMetadata
import eu.europa.ec.testfeature.util.getMockedSdJwtFullPid
import eu.europa.ec.testfeature.util.mockedDefaultLocale
import eu.europa.ec.testfeature.util.mockedExceptionWithMessage
import eu.europa.ec.testfeature.util.mockedMdlId
import eu.europa.ec.testfeature.util.mockedPidDocName
import eu.europa.ec.testfeature.util.mockedPidId
import eu.europa.ec.testfeature.util.mockedSdJwtPidId
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemLeadingContentDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import kotlinx.coroutines.CancellationException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class TestDashboardInteractor {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var walletCoreDocumentsController: WalletCoreDocumentsController

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var walletWorkScheduler: WalletWorkScheduler

    @Mock
    private lateinit var sessionController: SessionController

    @Mock
    private lateinit var deferredIssuanceScheduler: DeferredIssuanceScheduler

    private lateinit var interactor: DashboardInteractor

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)

        interactor = DashboardInteractorImpl(
            resourceProvider = resourceProvider,
            walletWorkScheduler = walletWorkScheduler,
            sessionController = sessionController,
            deferredIssuanceScheduler = deferredIssuanceScheduler,
            walletCoreDocumentsController = walletCoreDocumentsController,
            dispatcher = coroutineRule.testDispatcher,
        )
    }

    @After
    fun after() {
        closeable.close()
    }

    @Test
    fun `Given an unlocked wallet, When scheduleBackgroundWork is called, Then the periodic checks and the start-up check are scheduled`() {
        // Given
        whenever(sessionController.isUnlocked).thenReturn(true)

        // When
        interactor.scheduleBackgroundWork()

        // Then
        verify(walletWorkScheduler, times(1)).schedule()
        verify(walletWorkScheduler, times(1)).scheduleStartupCheck()
        verify(deferredIssuanceScheduler).start()
    }

    @Test
    fun `Given a locked wallet, When scheduleBackgroundWork is called, Then nothing is scheduled`() {
        // Given
        whenever(sessionController.isUnlocked).thenReturn(false)

        // When
        interactor.scheduleBackgroundWork()

        // Then
        verifyNoInteractions(walletWorkScheduler, deferredIssuanceScheduler)
    }

    /**
     * Case 1:
     * 1. Side-menu labels are available.
     * Case 1 Expected Result:
     * Change PIN and Settings retain their order, followed by About EUDI Wallet.
     *
     * Assertions:
     * 1. First item: CHANGE_PIN
     * 2. Second item: SETTINGS
     * Verify that getString was called exactly once per resource ID
     */
    @Test
    fun `Given Case 1, When getSideMenuOptions is called, Then Case 1 Expected Result is returned`() {
        // Given
        mockStringsNeededForGetSideMenuOptions(resourceProvider)

        // When
        val sideMenuItems = interactor.getSideMenuOptions()

        // Then
        assertEquals(3, sideMenuItems.size)

        val firstItem = sideMenuItems[0]
        assertEquals(SideMenuTypeUi.CHANGE_PIN, firstItem.type)
        assertEquals(SideMenuTypeUi.CHANGE_PIN.itemId, firstItem.data.itemId)
        val mainContent1 = firstItem.data.mainContentData as ListItemMainContentDataUi.Text
        assertEquals(changePinText, mainContent1.text)
        val leadingIcon1 = firstItem.data.leadingContentData as ListItemLeadingContentDataUi.Icon
        assertEquals(AppIcons.ChangePin, leadingIcon1.iconData)
        val trailingIcon1 = firstItem.data.trailingContentData as ListItemTrailingContentDataUi.Icon
        assertEquals(AppIcons.KeyboardArrowRight, trailingIcon1.iconData)

        val secondItem = sideMenuItems[1]
        assertEquals(SideMenuTypeUi.SETTINGS, secondItem.type)
        assertEquals(SideMenuTypeUi.SETTINGS.itemId, secondItem.data.itemId)
        val mainContent2 = secondItem.data.mainContentData as ListItemMainContentDataUi.Text
        assertEquals(settingsText, mainContent2.text)
        val leadingIcon2 = secondItem.data.leadingContentData as ListItemLeadingContentDataUi.Icon
        assertEquals(AppIcons.Settings, leadingIcon2.iconData)
        val trailingIcon2 =
            secondItem.data.trailingContentData as ListItemTrailingContentDataUi.Icon
        assertEquals(AppIcons.KeyboardArrowRight, trailingIcon2.iconData)

        val aboutItem = sideMenuItems[2]
        assertEquals(SideMenuTypeUi.ABOUT, aboutItem.type)
        assertEquals(SideMenuTypeUi.ABOUT.itemId, aboutItem.data.itemId)
        assertEquals(
            mockedAboutText,
            (aboutItem.data.mainContentData as ListItemMainContentDataUi.Text).text,
        )
        assertEquals(
            AppIcons.Info,
            (aboutItem.data.leadingContentData as ListItemLeadingContentDataUi.Icon).iconData,
        )
        assertEquals(
            AppIcons.KeyboardArrowRight,
            (aboutItem.data.trailingContentData as ListItemTrailingContentDataUi.Icon).iconData,
        )

        verify(resourceProvider, times(1))
            .getString(R.string.dashboard_side_menu_option_change_pin)
        verify(resourceProvider, times(1))
            .getString(R.string.dashboard_side_menu_option_settings)
        verify(resourceProvider, times(1)).getString(R.string.trust_mark_about_title)
    }

    //region getLocalizedRevokedDocumentNames

    // Case 1:
    // 1. Two revoked PIDs share an English name. Only the mdoc has a Greek translation.
    //
    // Case 1 Expected Result:
    // Each document keeps its own name by ID when switching to Greek and back to English.
    @Test
    fun `Given two revoked PIDs, When the language changes, Then only the translated name changes`() =
        coroutineRule.runTest {
            // Given
            mockGetDocumentById(getMockedPidWithLocalizedMetadata())
            mockGetDocumentById(getMockedSdJwtFullPid())
            val ids = listOf(mockedSdJwtPidId, mockedPidId)

            // When
            val greek = interactor.getLocalizedRevokedDocumentNames(ids, mockedGreekLanguageTag)
            val english = interactor.getLocalizedRevokedDocumentNames(
                ids,
                mockedDefaultLocale.toLanguageTag()
            )

            // Then
            assertEquals(
                mapOf(
                    mockedSdJwtPidId to mockedPidDocName,
                    mockedPidId to mockedGreekPidName
                ), greek
            )
            assertEquals(
                mapOf(
                    mockedSdJwtPidId to mockedPidDocName,
                    mockedPidId to mockedPidDocName
                ), english
            )
            verifyNoInteractions(walletWorkScheduler, deferredIssuanceScheduler)
        }

    // Case 2:
    // 1. One lookup fails and another document has been deleted since the notification.
    //
    // Case 2 Expected Result:
    // Only the remaining document gets a replacement name.
    @Test
    fun `Given unavailable documents, When refreshing the names, Then other documents still update`() =
        coroutineRule.runTest {
            // Given
            whenever(walletCoreDocumentsController.getDocumentById(mockedMdlId))
                .thenThrow(mockedExceptionWithMessage)
            whenever(walletCoreDocumentsController.getDocumentById(mockedSdJwtPidId)).thenReturn(
                null
            )
            mockGetDocumentById(getMockedPidWithLocalizedMetadata())

            // When
            val names = interactor.getLocalizedRevokedDocumentNames(
                documentIds = listOf(mockedMdlId, mockedSdJwtPidId, mockedPidId),
                languageTag = mockedGreekLanguageTag,
            )

            // Then
            assertEquals(mapOf(mockedPidId to mockedGreekPidName), names)
        }

    // Case 3:
    // 1. The document lookup is cancelled.
    //
    // Case 3 Expected Result:
    // Cancellation propagates to the caller.
    @Test
    fun `Given a cancelled lookup, When refreshing the names, Then cancellation propagates`() =
        coroutineRule.runTest {
            // Given
            whenever(walletCoreDocumentsController.getDocumentById(mockedPidId))
                .thenThrow(CancellationException())

            // When
            val result = runCatching {
                interactor.getLocalizedRevokedDocumentNames(
                    listOf(mockedPidId),
                    mockedGreekLanguageTag
                )
            }

            // Then
            assertTrue(result.exceptionOrNull() is CancellationException)
        }

    //endregion

    //region helper functions
    private fun mockGetDocumentById(document: IssuedDocument) {
        whenever(walletCoreDocumentsController.getDocumentById(document.id)).thenReturn(document)
    }

    private fun mockStringsNeededForGetSideMenuOptions(resourcesProvider: ResourceProvider) {
        mockResourceProviderStrings(
            resourcesProvider,
            listOf(
                R.string.dashboard_side_menu_option_change_pin to changePinText,
                R.string.dashboard_side_menu_option_settings to settingsText,
                R.string.trust_mark_about_title to mockedAboutText,
            )
        )
    }

    //endregion

    private val mockedGreekLanguageTag = "el-GR"
    private val mockedGreekPidName = "Ταυτότητα"
    private val changePinText = "Change PIN"
    private val settingsText = "Settings"
    private val mockedAboutText = "About EUDI Wallet"
}