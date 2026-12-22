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

package eu.europa.ec.presentationfeature.interactor

import android.content.Intent
import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.businesslogic.extension.safeAsync
import eu.europa.ec.commonfeature.interactor.ScopedPresentationInteractor
import eu.europa.ec.commonfeature.interactor.ScopedPresentationInteractorDelegate
import eu.europa.ec.commonfeature.ui.document_success.transformer.DocumentSuccessTransformer
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.controller.WalletCorePresentationController
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.content.ContentHeaderConfig
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import eu.europa.ec.uilogic.config.ConfigUILogic
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.net.URI

sealed class PresentationSuccessInteractorGetUiItemsPartialState {
    data class Success(
        val documentsUi: List<ExpandableListItemUi.NestedListItem>,
        val headerConfig: ContentHeaderConfig,
        val bannerText: String,
    ) : PresentationSuccessInteractorGetUiItemsPartialState()

    data class Failed(
        val errorMessage: String
    ) : PresentationSuccessInteractorGetUiItemsPartialState()
}

interface PresentationSuccessInteractor : ScopedPresentationInteractor {
    val initiatorRoute: String
    val redirectUri: URI?
    fun getPendingIntent(): Intent?
    fun getUiItems(): Flow<PresentationSuccessInteractorGetUiItemsPartialState>
    fun stopPresentation()
}

class PresentationSuccessInteractorImpl(
    private val walletCoreDocumentsController: WalletCoreDocumentsController,
    private val resourceProvider: ResourceProvider,
    private val configUILogic: ConfigUILogic,
    private val logController: LogController,
    walletCorePresentationController: WalletCorePresentationController? = null
) : PresentationSuccessInteractor,
    ScopedPresentationInteractorDelegate(walletCorePresentationController) {

    private val genericErrorMsg
        get() = resourceProvider.genericErrorMessage()

    override val initiatorRoute: String
        get() = walletCorePresentationController.initiatorRoute

    override val redirectUri: URI?
        get() = walletCorePresentationController.redirectUri

    override fun getPendingIntent(): Intent? {
        return walletCorePresentationController.pendingIntent
    }

    override fun getUiItems(): Flow<PresentationSuccessInteractorGetUiItemsPartialState> {
        return flow {
            val verifierName = walletCorePresentationController.verifierName
            val isVerified = walletCorePresentationController.verifierIsFullyVerified == true
            val userLocale = resourceProvider.getLocale()

            val documentsUi = walletCorePresentationController.disclosedDocuments.orEmpty()
                .mapNotNull { selection ->
                    try {
                        val document = walletCoreDocumentsController
                            .getDocumentById(documentId = selection.documentId) as IssuedDocument

                        DocumentSuccessTransformer.transformToDocumentUi(
                            document = document,
                            selection = selection,
                            resourceProvider = resourceProvider,
                            userImageClaimKeys = configUILogic.userImageClaimKeys,
                            locale = userLocale,
                        )
                    } catch (e: Exception) {
                        logFailure(e)
                        null
                    }
                }

            val headerConfig = DocumentSuccessTransformer.transformToHeaderConfig(
                documentsUi = documentsUi,
                relyingPartyName = verifierName,
                relyingPartyIsVerified = isVerified,
                resourceProvider = resourceProvider,
            )

            emit(
                PresentationSuccessInteractorGetUiItemsPartialState.Success(
                    documentsUi = documentsUi,
                    headerConfig = headerConfig,
                    bannerText = resourceProvider.getString(R.string.document_success_banner_text),
                )
            )
        }.safeAsync {
            PresentationSuccessInteractorGetUiItemsPartialState.Failed(
                errorMessage = it.localizedMessage ?: genericErrorMsg
            )
        }
    }

    override fun stopPresentation() {
        walletCorePresentationController.stopPresentation()
    }

    private fun logFailure(error: Throwable) {
        logController.e(javaClass.simpleName, error)
    }
}