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

package eu.europa.ec.dashboardfeature.ui.document_sign

import android.content.ActivityNotFoundException
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import eu.europa.ec.dashboardfeature.interactor.DocumentSignInteractorImpl
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProviderImpl
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TestDocumentSignScreen {

    @get:Rule
    val composeRule = createComposeRule()

    private val resourceProvider = ResourceProviderImpl(RuntimeEnvironment.getApplication())

    @Test
    fun `Given a device without an app to select a document with, When Select document is tapped, Then the error is shown`() {
        // Given
        showScreen { throw ActivityNotFoundException() }

        // When
        composeRule.onNodeWithText(resourceProvider.getString(R.string.document_sign_select_document))
            .performClick()

        // Then
        composeRule
            .onNodeWithText(resourceProvider.getString(R.string.document_sign_selection_unavailable))
            .assertIsDisplayed()
    }

    /** Shows the screen; [openPicker] runs in place of the file picker of the device. */
    private fun showScreen(openPicker: () -> Unit) {
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) = openPicker()
            }
        }
        val viewModel = DocumentSignViewModel(
            documentSignInteractor = DocumentSignInteractorImpl(
                resourceProvider = resourceProvider,
                logController = mock(),
            ),
            resourceProvider = resourceProvider,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                DocumentSignScreen(navController = mock(), viewModel = viewModel)
            }
        }
    }
}
