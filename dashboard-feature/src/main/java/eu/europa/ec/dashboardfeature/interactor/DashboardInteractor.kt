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
import eu.europa.ec.businesslogic.util.LocaleUtils
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.extension.localizedName
import eu.europa.ec.corelogic.worker.DeferredIssuanceScheduler
import eu.europa.ec.corelogic.worker.WalletWorkScheduler
import eu.europa.ec.dashboardfeature.ui.dashboard.model.SideMenuItemUi
import eu.europa.ec.dashboardfeature.ui.dashboard.model.SideMenuTypeUi
import eu.europa.ec.eudi.wallet.document.DocumentId
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemLeadingContentDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface DashboardInteractor {
    fun getSideMenuOptions(): List<SideMenuItemUi>

    /** Omits unavailable documents so the sheet can keep their last displayed names. */
    suspend fun getLocalizedRevokedDocumentNames(
        documentIds: List<DocumentId>,
        languageTag: String,
    ): Map<DocumentId, String>

    /**
     * Activates checks only from an unlocked Dashboard, including Deferred recovery for this wallet
     * lifecycle. Repeated visits keep existing work and reuse completed startup checks. Periodic
     * WorkManager checks retain their own schedule; new Deferred pings also require
     * foreground/unlock.
     */
    fun scheduleBackgroundWork()
}

class DashboardInteractorImpl(
    private val resourceProvider: ResourceProvider,
    private val walletWorkScheduler: WalletWorkScheduler,
    private val sessionController: SessionController,
    private val deferredIssuanceScheduler: DeferredIssuanceScheduler,
    private val walletCoreDocumentsController: WalletCoreDocumentsController,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : DashboardInteractor {

    override fun getSideMenuOptions(): List<SideMenuItemUi> {
        return buildList {
            add(
                SideMenuItemUi(
                    type = SideMenuTypeUi.CHANGE_PIN,
                    data = ListItemDataUi(
                        itemId = SideMenuTypeUi.CHANGE_PIN.itemId,
                        mainContentData = ListItemMainContentDataUi.Text(
                            text = resourceProvider.getString(R.string.dashboard_side_menu_option_change_pin)
                        ),
                        leadingContentData = ListItemLeadingContentDataUi.Icon(
                            iconData = AppIcons.ChangePin
                        ),
                        trailingContentData = ListItemTrailingContentDataUi.Icon(
                            iconData = AppIcons.KeyboardArrowRight
                        )
                    )
                )
            )

            add(
                SideMenuItemUi(
                    type = SideMenuTypeUi.SETTINGS,
                    data = ListItemDataUi(
                        itemId = SideMenuTypeUi.SETTINGS.itemId,
                        mainContentData = ListItemMainContentDataUi.Text(
                            text = resourceProvider.getString(R.string.dashboard_side_menu_option_settings)
                        ),
                        leadingContentData = ListItemLeadingContentDataUi.Icon(
                            iconData = AppIcons.Settings
                        ),
                        trailingContentData = ListItemTrailingContentDataUi.Icon(
                            iconData = AppIcons.KeyboardArrowRight
                        )
                    )
                )
            )

            add(
                SideMenuItemUi(
                    type = SideMenuTypeUi.ABOUT,
                    data = ListItemDataUi(
                        itemId = SideMenuTypeUi.ABOUT.itemId,
                        mainContentData = ListItemMainContentDataUi.Text(
                            text = resourceProvider.getString(R.string.trust_mark_about_title)
                        ),
                        leadingContentData = ListItemLeadingContentDataUi.Icon(
                            iconData = AppIcons.Info
                        ),
                        trailingContentData = ListItemTrailingContentDataUi.Icon(
                            iconData = AppIcons.KeyboardArrowRight
                        ),
                    ),
                )
            )
        }
    }

    override suspend fun getLocalizedRevokedDocumentNames(
        documentIds: List<DocumentId>,
        languageTag: String,
    ): Map<DocumentId, String> = withContext(dispatcher) {
        val locale = LocaleUtils.getLocaleFromSelectedLanguage(languageTag)
        buildMap {
            documentIds.forEach { documentId ->
                val name = try {
                    walletCoreDocumentsController.getDocumentById(documentId)?.localizedName(locale)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                }
                if (name != null) put(documentId, name)
            }
        }
    }

    override fun scheduleBackgroundWork() {
        if (!sessionController.isUnlocked) return
        walletWorkScheduler.schedule()
        walletWorkScheduler.scheduleStartupCheck()
        deferredIssuanceScheduler.start()
    }
}