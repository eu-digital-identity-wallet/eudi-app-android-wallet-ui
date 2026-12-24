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

import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import eu.europa.ec.authenticationlogic.controller.session.SessionController
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TestSessionLockHelper {

    private val sessionController: SessionController = mock()

    @Test
    fun `Given the observers are registered, When another activity of the app comes to the front, Then the wallet counts as covered`() {
        // Given
        registerSessionLockObservers(RuntimeEnvironment.getApplication(), sessionController)

        // When
        Robolectric.buildActivity(ComponentActivity::class.java).setup()

        // Then
        verify(sessionController).onCoveredByOtherScreen()
    }

    /** No activity of the wallet takes part, because Android may have destroyed it by then. */
    @Test
    fun `Given the observers are registered, When the app goes to the background and returns, Then the session is told both times`() {
        // Given
        registerSessionLockObservers(RuntimeEnvironment.getApplication(), sessionController)
        val appLifecycle = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry
        appLifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        clearInvocations(sessionController)

        // When
        appLifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        appLifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)

        // Then
        inOrder(sessionController) {
            verify(sessionController).onBackground()
            verify(sessionController).onForeground()
        }
        appLifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    }
}