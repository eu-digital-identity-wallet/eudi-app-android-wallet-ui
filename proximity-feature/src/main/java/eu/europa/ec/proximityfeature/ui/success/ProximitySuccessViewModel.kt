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

package eu.europa.ec.proximityfeature.ui.success

import android.content.Intent
import androidx.lifecycle.viewModelScope
import eu.europa.ec.commonfeature.ui.document_success.DocumentSuccessViewModel
import eu.europa.ec.corelogic.di.getOrNullKoinScope
import eu.europa.ec.proximityfeature.interactor.ProximitySuccessInteractor
import eu.europa.ec.proximityfeature.interactor.ProximitySuccessInteractorGetUiItemsPartialState
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.extension.withExpansionStateFrom
import eu.europa.ec.uilogic.navigation.DashboardScreens
import kotlinx.coroutines.launch

class ProximitySuccessViewModel(
    private val interactor: ProximitySuccessInteractor,
    private val presentationScopeId: String
) : DocumentSuccessViewModel() {

    override fun getNextScreenConfigNavigation(): ConfigNavigation {
        val popToDashboard = ConfigNavigation(
            navigationType = NavigationType.PopTo(DashboardScreens.Dashboard),
        )

        return popToDashboard
    }

    override fun doWork() {
        setState {
            copy(isLoading = true)
        }

        loadItemsJob = viewModelScope.launch {

            interactor.setScopeId(presentationScopeId)

            interactor.getUiItems().collect { response ->
                when (response) {
                    is ProximitySuccessInteractorGetUiItemsPartialState.Failed -> {
                        setState {
                            copy(
                                isLoading = false,
                            )
                        }
                    }

                    is ProximitySuccessInteractorGetUiItemsPartialState.Success -> {
                        setState {
                            copy(
                                headerConfig = response.headerConfig,
                                bannerText = response.bannerText,
                                items = response.documentsUi.withExpansionStateFrom(
                                    currentItems = items,
                                ),
                                isLoading = false,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun getPendingIntent(): Intent? {
        return null
    }

    override fun onCleared() {
        interactor.stopPresentation()
        getOrNullKoinScope(presentationScopeId)?.close()
    }
}