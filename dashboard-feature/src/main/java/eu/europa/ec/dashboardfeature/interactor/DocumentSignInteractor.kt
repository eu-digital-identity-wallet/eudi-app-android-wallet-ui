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

import android.content.Context
import android.net.Uri
import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.dashboardfeature.ui.document_sign.model.DocumentSignButtonUi
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import eu.europa.ec.eudi.rqesui.infrastructure.DocumentUri
import eu.europa.ec.eudi.rqesui.infrastructure.EudiRQESUi
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi

sealed class DocumentSignInteractorLaunchPartialState {
    data object Success : DocumentSignInteractorLaunchPartialState()
    data class Failure(val errorMessage: String) : DocumentSignInteractorLaunchPartialState()
}

interface DocumentSignInteractor {

    /**
     * Hands the chosen document to the signing SDK, which opens its own screens. The SDK refuses a
     * document without a file name, and the app that offers the document may give none.
     */
    fun launchRqesSdk(context: Context, uri: Uri): DocumentSignInteractorLaunchPartialState
    fun getItemUi(): DocumentSignButtonUi
}

class DocumentSignInteractorImpl(
    private val resourceProvider: ResourceProvider,
    private val logController: LogController,
) : DocumentSignInteractor {

    override fun launchRqesSdk(
        context: Context,
        uri: Uri,
    ): DocumentSignInteractorLaunchPartialState = try {
        EudiRQESUi.initiate(
            context = context,
            documentUri = DocumentUri(uri)
        )
        DocumentSignInteractorLaunchPartialState.Success
    } catch (e: EudiRQESUiError) {
        logController.e(javaClass.simpleName, e)
        DocumentSignInteractorLaunchPartialState.Failure(
            errorMessage = resourceProvider.getString(R.string.document_sign_open_failed)
        )
    }

    override fun getItemUi(): DocumentSignButtonUi {
        return DocumentSignButtonUi(
            data = ListItemDataUi(
                itemId = DOCUMENT_SIGN_BUTTON_ID,
                mainContentData = ListItemMainContentDataUi.Text(
                    text = resourceProvider.getString(R.string.document_sign_select_document)
                ),
                trailingContentData = ListItemTrailingContentDataUi.Icon(
                    iconData = AppIcons.Add
                ),
            )
        )
    }
}

private const val DOCUMENT_SIGN_BUTTON_ID = "documentSignButtonId"