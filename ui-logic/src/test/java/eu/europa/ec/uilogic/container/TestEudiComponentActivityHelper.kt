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
import android.os.Bundle
import eu.europa.ec.uilogic.navigation.helper.DeepLinkType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock

class TestEudiComponentActivityHelper {

    private val saved: Bundle = mock()

    @Test
    fun `Given a process that has not started its navigation, When the activity is recreated, Then no screens are restored`() {
        // When
        val state = getStateToRestore(saved, navigationStartedInProcess = false)

        // Then
        assertNull(state)
    }

    @Test
    fun `Given a configuration change, When the activity is recreated, Then its screens are restored`() {
        // When
        val state = getStateToRestore(saved, navigationStartedInProcess = true)

        // Then
        assertSame(saved, state)
    }

    @Test
    fun `Given a recreated activity, When it starts, Then its launch intent is not opened again`() {
        // When
        val withSavedState = shouldOpenLaunchIntent(saved)
        val withoutSavedState = shouldOpenLaunchIntent(null)

        // Then
        assertFalse(withSavedState)
        assertTrue(withoutSavedState)
    }

    @Test
    fun `Given the link that started this task, When Android restarts the task with it, Then it is a replay`() {
        // Given
        val recorded = createLaunchLinkRecord(taskId = 132, link = LINK)

        // When
        val updateRestart = replayed(
            UPDATE_RESTART_FLAGS,
            SYSTEM_UI_PACKAGE,
            taskId = 132,
            recorded = recorded
        )
        val recentsRestart = replayed(
            RECENTS_RESTART_FLAGS,
            SYSTEM_UI_PACKAGE,
            taskId = 132,
            recorded = recorded
        )
        val fromHistory = replayed(
            FROM_HISTORY_FLAGS,
            LAUNCHER_PACKAGE,
            taskId = 132,
            recorded = recorded
        )

        // Then
        assertTrue(updateRestart)
        assertTrue(recentsRestart)
        assertTrue(fromHistory)
    }

    @Test
    fun `Given a link the user opens, When Chrome or adb sends it, Then it is never a replay`() {
        // Given
        val recorded = createLaunchLinkRecord(taskId = 132, link = LINK)

        // When
        val chromeTap = replayed(
            CHROME_TAP_FLAGS,
            CHROME_PACKAGE,
            taskId = 132,
            recorded = recorded
        )
        val shellStart = replayed(
            Intent.FLAG_ACTIVITY_NEW_TASK,
            SHELL_PACKAGE,
            taskId = 132,
            recorded = recorded
        )

        // Then
        assertFalse(chromeTap)
        assertFalse(shellStart)
    }

    @Test
    fun `Given an app that sends the same link with CLEAR_TASK, When it arrives in the task, Then it is not a replay`() {
        // Given
        val recorded = createLaunchLinkRecord(taskId = 132, link = LINK)

        // When
        val otherApp = replayed(
            RECENTS_RESTART_FLAGS,
            OTHER_APP_PACKAGE,
            taskId = 132,
            recorded = recorded
        )
        val unknownLauncher = replayed(
            UPDATE_RESTART_FLAGS,
            launchedBy = null,
            taskId = 132,
            recorded = recorded
        )

        // Then
        assertFalse(otherApp)
        assertFalse(unknownLauncher)
    }

    @Test
    fun `Given the system UI starts the activity without a restart flag, When the link matches, Then it is not a replay`() {
        // Given
        val recorded = createLaunchLinkRecord(taskId = 132, link = LINK)

        // When
        val result = replayed(
            Intent.FLAG_ACTIVITY_NEW_TASK,
            SYSTEM_UI_PACKAGE,
            taskId = 132,
            recorded = recorded
        )

        // Then
        assertFalse(result)
    }

    @Test
    fun `Given a restart, When the task or the link differs from the record, Then it is not a replay`() {
        // Given
        val recorded = createLaunchLinkRecord(taskId = 132, link = LINK)

        // When
        val otherTask = replayed(
            RECENTS_RESTART_FLAGS,
            SYSTEM_UI_PACKAGE,
            taskId = 140,
            recorded = recorded
        )
        val otherLink = replayed(
            RECENTS_RESTART_FLAGS,
            SYSTEM_UI_PACKAGE,
            taskId = 132,
            link = "$LINK&x=1",
            recorded = recorded
        )
        val noRecord = replayed(
            RECENTS_RESTART_FLAGS,
            SYSTEM_UI_PACKAGE,
            taskId = 132,
            recorded = ""
        )

        // Then
        assertFalse(otherTask)
        assertFalse(otherLink)
        assertFalse(noRecord)
    }

    private fun replayed(
        launchFlags: Int,
        launchedBy: String?,
        taskId: Int,
        link: String = LINK,
        recorded: String,
    ): Boolean = isReplayedLaunchLink(launchFlags, launchedBy, taskId, link, recorded)

    @Test
    fun `Given a launch link, When its record is built, Then it names the task and holds no part of the link`() {
        // When
        val record = createLaunchLinkRecord(taskId = 132, link = LINK)

        // Then
        assertTrue(record.matches(Regex("132:[0-9a-f]{64}")))
        assertFalse(record.contains("request_uri"))
        assertEquals(record, createLaunchLinkRecord(taskId = 132, link = LINK))
    }

    @Test
    fun `Given links of every type, When the wallet is not past login, Then those that start a flow are kept`() {
        // When
        val actions = linkActions()

        // Then
        assertEquals(
            mapOf(
                DeepLinkType.OPENID4VP to IncomingIntentAction.KEEP,
                DeepLinkType.CREDENTIAL_OFFER to IncomingIntentAction.KEEP,
                DeepLinkType.ISSUANCE to IncomingIntentAction.RESUME_ISSUANCE,
                DeepLinkType.EXTERNAL to IncomingIntentAction.DROP,
                DeepLinkType.RQES to IncomingIntentAction.KEEP,
                DeepLinkType.RQES_DOC_RETRIEVAL to IncomingIntentAction.KEEP,
            ),
            actions,
        )
    }

    @Test
    fun `Given links of every type, When the dashboard is open, Then it opens those that start a flow`() {
        // When
        val actions = linkActions(isLoggedInWithDocuments = true)

        // Then
        assertEquals(
            mapOf(
                DeepLinkType.OPENID4VP to IncomingIntentAction.OPEN_ON_DASHBOARD,
                DeepLinkType.CREDENTIAL_OFFER to IncomingIntentAction.OPEN_ON_DASHBOARD,
                DeepLinkType.ISSUANCE to IncomingIntentAction.RESUME_ISSUANCE,
                DeepLinkType.EXTERNAL to IncomingIntentAction.DROP,
                DeepLinkType.RQES to IncomingIntentAction.OPEN_ON_DASHBOARD,
                DeepLinkType.RQES_DOC_RETRIEVAL to IncomingIntentAction.OPEN_ON_DASHBOARD,
            ),
            actions,
        )
    }

    @Test
    fun `Given a screen that listens for presentation links, When it is in front, Then only those links go to it`() {
        // When
        val actions = linkActions(
            isLoggedInWithDocuments = true,
            isPresentationScreenInFront = true,
        )

        // Then
        assertEquals(
            mapOf(
                DeepLinkType.OPENID4VP to IncomingIntentAction.HAND_TO_SCREEN_IN_FRONT,
                DeepLinkType.CREDENTIAL_OFFER to IncomingIntentAction.OPEN_ON_DASHBOARD,
                DeepLinkType.ISSUANCE to IncomingIntentAction.RESUME_ISSUANCE,
                DeepLinkType.EXTERNAL to IncomingIntentAction.DROP,
                DeepLinkType.RQES to IncomingIntentAction.OPEN_ON_DASHBOARD,
                DeepLinkType.RQES_DOC_RETRIEVAL to IncomingIntentAction.OPEN_ON_DASHBOARD,
            ),
            actions,
        )
    }

    @Test
    fun `Given a wallet without documents, When an offer arrives, Then the add-document screen opens it`() {
        // When
        val actions = linkActions(isLoggedInWithNoDocuments = true)
        val withDocuments = linkActions(
            isLoggedInWithDocuments = true,
            isLoggedInWithNoDocuments = true,
        )

        // Then
        assertEquals(
            mapOf(
                DeepLinkType.OPENID4VP to IncomingIntentAction.KEEP,
                DeepLinkType.CREDENTIAL_OFFER to IncomingIntentAction.OPEN_ON_ADD_DOCUMENT,
                DeepLinkType.ISSUANCE to IncomingIntentAction.RESUME_ISSUANCE,
                DeepLinkType.EXTERNAL to IncomingIntentAction.DROP,
                DeepLinkType.RQES to IncomingIntentAction.KEEP,
                DeepLinkType.RQES_DOC_RETRIEVAL to IncomingIntentAction.KEEP,
            ),
            actions,
        )
        assertEquals(
            IncomingIntentAction.OPEN_ON_DASHBOARD,
            withDocuments[DeepLinkType.CREDENTIAL_OFFER],
        )
    }

    @Test
    fun `Given a link that started the wallet, When it ends a sign-in, Then it is dropped and the others stay`() {
        // When
        val actions = linkActions(coldBoot = true)

        // Then
        assertEquals(
            linkActions() + (DeepLinkType.ISSUANCE to IncomingIntentAction.DROP),
            actions,
        )
    }

    @Test
    fun `Given the Digital Credential API is off, When a request arrives, Then the activity it brought up finishes`() {
        // When
        val coldBoot = requestAction(isDCAPIEnabled = false, coldBoot = true)
        val notShown = requestAction(isDCAPIEnabled = false, walletWasShown = false)
        val warmShown = requestAction(isDCAPIEnabled = false, isLoggedInWithDocuments = true)

        // Then
        assertEquals(IncomingIntentAction.FINISH, coldBoot)
        assertEquals(IncomingIntentAction.FINISH, notShown)
        assertEquals(IncomingIntentAction.DROP, warmShown)
    }

    @Test
    fun `Given the Digital Credential API is on, When a request arrives, Then it is kept until the dashboard opens it`() {
        // When
        val coldBoot = requestAction(coldBoot = true)
        val notShown = requestAction(walletWasShown = false)
        val withDocuments = requestAction(isLoggedInWithDocuments = true)

        // Then
        assertEquals(IncomingIntentAction.KEEP, coldBoot)
        assertEquals(IncomingIntentAction.KEEP, notShown)
        assertEquals(IncomingIntentAction.OPEN_ON_DASHBOARD, withDocuments)
    }

    /** What happens to a link of each type an incoming link can have. */
    private fun linkActions(
        coldBoot: Boolean = false,
        isLoggedInWithDocuments: Boolean = false,
        isLoggedInWithNoDocuments: Boolean = false,
        isPresentationScreenInFront: Boolean = false,
    ): Map<DeepLinkType, IncomingIntentAction> = DeepLinkType.entries
        .minus(DeepLinkType.DYNAMIC_PRESENTATION)
        .associateWith { type ->
            getIncomingLinkAction(
                type = type,
                coldBoot = coldBoot,
                isLoggedInWithDocuments = isLoggedInWithDocuments,
                isLoggedInWithNoDocuments = isLoggedInWithNoDocuments,
                isPresentationScreenInFront = isPresentationScreenInFront,
            )
        }

    private fun requestAction(
        isDCAPIEnabled: Boolean = true,
        coldBoot: Boolean = false,
        walletWasShown: Boolean = true,
        isLoggedInWithDocuments: Boolean = false,
    ): IncomingIntentAction = getIncomingRequestAction(
        isDCAPIEnabled = isDCAPIEnabled,
        coldBoot = coldBoot,
        walletWasShown = walletWasShown,
        isLoggedInWithDocuments = isLoggedInWithDocuments,
    )

    private companion object {
        const val LINK =
            "haip-vp://?client_id=x509_hash%3Aabc&request_uri=https%3A%2F%2Fverifier.example%2Fr%2F1"

        /** The flags of an intent Chrome sends when the user taps a wallet link, as seen on the emulator. */
        const val CHROME_TAP_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP

        /** The flags of the task's first intent when Android restarts it after an app update. */
        const val UPDATE_RESTART_FLAGS = Intent.FLAG_ACTIVITY_CLEAR_TASK

        /** The flags of the task's first intent when Recents restarts it without saved state. */
        const val RECENTS_RESTART_FLAGS =
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK

        /** The flags AOSP adds when a launcher restarts a task through the Recents path. */
        const val FROM_HISTORY_FLAGS =
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY

        const val CHROME_PACKAGE = "com.android.chrome"
        const val SHELL_PACKAGE = "com.android.shell"
        const val LAUNCHER_PACKAGE = "com.google.android.apps.nexuslauncher"
        const val OTHER_APP_PACKAGE = "com.example.relyingparty"
    }
}