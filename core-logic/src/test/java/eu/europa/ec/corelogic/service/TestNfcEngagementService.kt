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

import eu.europa.ec.businesslogic.controller.storage.PrefKeys
import eu.europa.ec.corelogic.controller.RemotePresentationStatus
import eu.europa.ec.corelogic.controller.WalletCorePresentationController
import eu.europa.ec.corelogic.di.WalletCoreScope
import eu.europa.ec.eudi.iso18013.transfer.TransferManagerImpl
import eu.europa.ec.eudi.wallet.EudiWallet
import kotlinx.coroutines.runBlocking
import kotlinx.io.bytestring.ByteString
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.multipaz.nfc.CommandApdu
import org.multipaz.nfc.Nfc
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Runs the library's own NFC engagement; only the wallet that holds its transfer manager is a mock. */
@RunWith(RobolectricTestRunner::class)
class TestNfcEngagementService {

    @Mock
    private lateinit var prefKeys: PrefKeys

    @Mock
    private lateinit var eudiWallet: EudiWallet

    private val remotePresentationStatus = RemotePresentationStatus()

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        runBlocking {
            whenever(prefKeys.getSessionId()).thenReturn("session")
        }
        whenever(eudiWallet.transferManager).thenReturn(
            TransferManagerImpl(
                context = RuntimeEnvironment.getApplication(),
                requestProcessor = mock(),
            )
        )
        startKoin {
            modules(
                module {
                    single { prefKeys }
                    single { remotePresentationStatus }
                    scope<WalletCoreScope> {
                        scoped { eudiWallet }
                    }
                }
            )
        }
    }

    @After
    fun after() {
        stopKoin()
        closeable.close()
    }

    @Test
    fun `Given a remote presentation in progress, When a reader taps, Then it is refused`() {
        // Given
        remotePresentationStatus.start(mock())

        // When
        val response = buildService().processCommandApdu(mockedSelectCommand, null)

        // Then
        assertArrayEquals(mockedRefusal, response)
    }

    @Test
    fun `Given no remote presentation, When a reader taps, Then its engagement starts`() {
        // When
        val response = buildService().processCommandApdu(mockedSelectCommand, null)

        // Then
        assertArrayEquals(mockedAcceptance, response)
    }

    @Test
    fun `Given a remote presentation that ended, When a reader taps, Then its engagement starts`() {
        // Given
        val presentation = mock<WalletCorePresentationController>()
        val service = buildService()
        remotePresentationStatus.start(presentation)
        service.processCommandApdu(mockedSelectCommand, null)
        remotePresentationStatus.end(presentation)

        // When
        val response = service.processCommandApdu(mockedSelectCommand, null)

        // Then
        assertArrayEquals(mockedAcceptance, response)
    }

    @Test
    fun `Given a tap in progress, When a remote presentation starts, Then the rest of the tap is refused`() {
        // Given
        val service = buildService()
        service.processCommandApdu(mockedSelectCommand, null)
        remotePresentationStatus.start(mock())

        // When
        val response = service.processCommandApdu(mockedSelectFileCommand, null)

        // Then
        assertArrayEquals(mockedRefusal, response)
    }

    private fun buildService(): NfcEngagementService =
        Robolectric.buildService(NfcEngagementService::class.java).create().get()

    /** Selects the NDEF Type 4 Tag application, the first command of a tap. */
    private val mockedSelectCommand = CommandApdu(
        cla = 0,
        ins = Nfc.INS_SELECT,
        p1 = Nfc.INS_SELECT_P1_APPLICATION,
        p2 = Nfc.INS_SELECT_P2_APPLICATION,
        payload = Nfc.NDEF_APPLICATION_ID,
        le = 0,
    ).encode()

    /** Selects the capability container, the next command of a tap. */
    private val mockedSelectFileCommand = CommandApdu(
        cla = 0,
        ins = Nfc.INS_SELECT,
        p1 = Nfc.INS_SELECT_P1_FILE,
        p2 = Nfc.INS_SELECT_P2_FILE,
        payload = ByteString(0xE1.toByte(), 0x03),
        le = 0,
    ).encode()

    private val mockedAcceptance = byteArrayOf(0x90.toByte(), 0x00)

    private val mockedRefusal = byteArrayOf(0x6A, 0x82.toByte())
}
