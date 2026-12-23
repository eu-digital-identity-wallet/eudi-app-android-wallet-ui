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

package eu.europa.ec.corelogic.service

import android.os.Bundle
import eu.europa.ec.businesslogic.controller.storage.PrefKeys
import eu.europa.ec.corelogic.controller.RemotePresentationStatus
import eu.europa.ec.corelogic.di.WalletCoreScope
import eu.europa.ec.corelogic.di.getOrCreateKoinScope
import eu.europa.ec.eudi.iso18013.transfer.TransferManager
import eu.europa.ec.eudi.wallet.EudiWallet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.android.inject
import org.multipaz.nfc.Nfc
import org.multipaz.nfc.ResponseApdu
import eu.europa.ec.eudi.iso18013.transfer.engagement.NfcEngagementService as BaseService

class NfcEngagementService : BaseService() {

    private val prefKeys: PrefKeys by inject()
    private val remotePresentationStatus: RemotePresentationStatus by inject()

    private val wallet: EudiWallet by lazy {
        val sessionId = runBlocking(Dispatchers.IO) { prefKeys.getSessionId() }
        if (sessionId.isEmpty()) {
            throw RuntimeException("Missing SessionId")
        }
        getOrCreateKoinScope<WalletCoreScope>(sessionId).get<EudiWallet>()
    }

    override val transferManager: TransferManager
        get() = wallet.transferManager

    /**
     * Refuses the reader during a remote presentation, as the library does during a proximity one.
     */
    override fun processCommandApdu(commandApdu: ByteArray, extras: Bundle?): ByteArray =
        if (remotePresentationStatus.isInProgress) {
            ResponseApdu(Nfc.RESPONSE_STATUS_ERROR_FILE_OR_APPLICATION_NOT_FOUND).encode()
        } else {
            super.processCommandApdu(commandApdu, extras)
        }
}
