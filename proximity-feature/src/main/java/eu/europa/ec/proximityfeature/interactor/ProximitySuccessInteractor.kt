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

package eu.europa.ec.proximityfeature.interactor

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

sealed class ProximitySuccessInteractorGetUiItemsPartialState {
    data class Success(
        val documentsUi: List<ExpandableListItemUi.NestedListItem>,
        val headerConfig: ContentHeaderConfig,
        val bannerText: String,
    ) : ProximitySuccessInteractorGetUiItemsPartialState()

    data class Failed(
        val errorMessage: String,
    ) : ProximitySuccessInteractorGetUiItemsPartialState()
}

interface ProximitySuccessInteractor : ScopedPresentationInteractor {
    fun getUiItems(): Flow<ProximitySuccessInteractorGetUiItemsPartialState>
    fun stopPresentation()
}

class ProximitySuccessInteractorImpl(
    private val walletCoreDocumentsController: WalletCoreDocumentsController,
    private val resourceProvider: ResourceProvider,
    private val configUILogic: ConfigUILogic,
    private val logController: LogController,
    walletCorePresentationController: WalletCorePresentationController? = null
) : ProximitySuccessInteractor,
    ScopedPresentationInteractorDelegate(walletCorePresentationController) {

    private val genericErrorMsg
        get() = resourceProvider.genericErrorMessage()

    override fun getUiItems(): Flow<ProximitySuccessInteractorGetUiItemsPartialState> {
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
                ProximitySuccessInteractorGetUiItemsPartialState.Success(
                    documentsUi = documentsUi,
                    headerConfig = headerConfig,
                    bannerText = resourceProvider.getString(R.string.document_success_banner_text),
                )
            )
        }.safeAsync {
            ProximitySuccessInteractorGetUiItemsPartialState.Failed(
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