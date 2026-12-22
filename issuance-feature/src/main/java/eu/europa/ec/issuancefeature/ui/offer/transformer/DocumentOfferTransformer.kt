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

package eu.europa.ec.issuancefeature.ui.offer.transformer

import eu.europa.ec.corelogic.extension.getName
import eu.europa.ec.eudi.wallet.issue.openid4vci.Offer
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import java.util.Locale

internal object DocumentOfferTransformer {
    fun List<Offer.OfferedDocument>.toListItemDataUiList(locale: Locale): List<ListItemDataUi> =
        mapIndexed { index, document ->
            ListItemDataUi(
                itemId = index.toString(),
                mainContentData = ListItemMainContentDataUi.Text(
                    text = document.getName(locale).orEmpty()
                )
            )
        }
}