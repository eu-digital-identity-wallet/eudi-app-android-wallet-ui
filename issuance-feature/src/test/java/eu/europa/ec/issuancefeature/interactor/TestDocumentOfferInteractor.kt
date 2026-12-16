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

package eu.europa.ec.issuancefeature.interactor

import android.content.Context
import eu.europa.ec.authenticationlogic.controller.authentication.BiometricsAvailability
import eu.europa.ec.authenticationlogic.controller.authentication.DeviceAuthenticationResult
import eu.europa.ec.authenticationlogic.model.BiometricCrypto
import eu.europa.ec.businesslogic.config.ConfigLogic
import eu.europa.ec.commonfeature.config.SuccessUIConfig
import eu.europa.ec.commonfeature.interactor.DeviceAuthenticationInteractor
import eu.europa.ec.corelogic.controller.IssueDocumentsPartialState
import eu.europa.ec.corelogic.controller.ResolveDocumentOfferPartialState
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.model.FormatType
import eu.europa.ec.corelogic.model.UntrustedIssuerReasonDomain
import eu.europa.ec.eudi.openid4vci.CredentialConfiguration
import eu.europa.ec.eudi.openid4vci.CredentialConfigurationIdentifier
import eu.europa.ec.eudi.openid4vci.CredentialIssuerEndpoint
import eu.europa.ec.eudi.openid4vci.CredentialIssuerId
import eu.europa.ec.eudi.openid4vci.CredentialIssuerMetadata
import eu.europa.ec.eudi.openid4vci.CredentialMetadata
import eu.europa.ec.eudi.openid4vci.Display
import eu.europa.ec.eudi.openid4vci.MsoMdocCredential
import eu.europa.ec.eudi.openid4vci.SdJwtVcCredential
import eu.europa.ec.eudi.openid4vci.TxCode
import eu.europa.ec.eudi.openid4vci.TxCodeInputMode
import eu.europa.ec.eudi.wallet.document.DocumentId
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.eudi.wallet.document.format.MsoMdocFormat
import eu.europa.ec.eudi.wallet.issue.openid4vci.Offer
import eu.europa.ec.issuancefeature.ui.offer.model.DocumentOfferUi
import eu.europa.ec.issuancefeature.util.mockedConfigNavigationTypePop
import eu.europa.ec.issuancefeature.util.mockedInvalidCodeFormatMessage
import eu.europa.ec.issuancefeature.util.mockedIssuanceErrorMessage
import eu.europa.ec.issuancefeature.util.mockedOfferTxCodeFourDigits
import eu.europa.ec.issuancefeature.util.mockedOfferedDocumentDocType
import eu.europa.ec.issuancefeature.util.mockedOfferedDocumentName
import eu.europa.ec.issuancefeature.util.mockedPrimaryButtonText
import eu.europa.ec.issuancefeature.util.mockedRouteArguments
import eu.europa.ec.issuancefeature.util.mockedSuccessDescription
import eu.europa.ec.issuancefeature.util.mockedSuccessText
import eu.europa.ec.issuancefeature.util.mockedTxCode
import eu.europa.ec.issuancefeature.util.mockedTxCodeFourDigits
import eu.europa.ec.issuancefeature.util.mockedWalletActivationErrorMessage
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.getMockedMainPid
import eu.europa.ec.testfeature.util.mockedDefaultLocale
import eu.europa.ec.testfeature.util.mockedExceptionWithMessage
import eu.europa.ec.testfeature.util.mockedExceptionWithNoMessage
import eu.europa.ec.testfeature.util.mockedGenericErrorMessage
import eu.europa.ec.testfeature.util.mockedIssuerLogo
import eu.europa.ec.testfeature.util.mockedIssuerName
import eu.europa.ec.testfeature.util.mockedMdlDocName
import eu.europa.ec.testfeature.util.mockedMdlId
import eu.europa.ec.testfeature.util.mockedMdocMdlDocType
import eu.europa.ec.testfeature.util.mockedMdocPidDocType
import eu.europa.ec.testfeature.util.mockedNotifyOnAuthenticationFailure
import eu.europa.ec.testfeature.util.mockedPidDocName
import eu.europa.ec.testfeature.util.mockedPidId
import eu.europa.ec.testfeature.util.mockedPlainFailureMessage
import eu.europa.ec.testfeature.util.mockedSdJwtPidVct
import eu.europa.ec.testfeature.util.mockedUriPath1
import eu.europa.ec.testfeature.util.mockedUriPath2
import eu.europa.ec.testfeature.util.mockedVerifiedIssuerRegistration
import eu.europa.ec.testfeature.util.securePin
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.extension.toFlow
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ThemeColorKey
import eu.europa.ec.uilogic.component.utils.PERCENTAGE_25
import eu.europa.ec.uilogic.serializer.UiSerializer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.Mockito.mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import java.net.URI
import java.net.URL
import java.util.Locale

class TestDocumentOfferInteractor {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var walletCoreDocumentsController: WalletCoreDocumentsController

    @Mock
    private lateinit var deviceAuthenticationInteractor: DeviceAuthenticationInteractor

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var uiSerializer: UiSerializer

    @Mock
    private lateinit var configLogic: ConfigLogic

    @Mock
    private lateinit var resultHandler: DeviceAuthenticationResult

    @Mock
    private lateinit var context: Context

    private lateinit var interactor: DocumentOfferInteractor

    private lateinit var closeable: AutoCloseable

    private lateinit var biometricCrypto: BiometricCrypto


    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)

        interactor = DocumentOfferInteractorImpl(
            walletCoreDocumentsController = walletCoreDocumentsController,
            deviceAuthenticationInteractor = deviceAuthenticationInteractor,
            resourceProvider = resourceProvider,
            uiSerializer = uiSerializer,
            configLogic = configLogic,
            dispatcher = coroutineRule.testDispatcher,
        )
        biometricCrypto = BiometricCrypto(cryptoObject = null)

        whenever(resourceProvider.genericErrorMessage()).thenReturn(mockedGenericErrorMessage)
        whenever(resourceProvider.getLocale()).thenReturn(mockedDefaultLocale)
        whenever(configLogic.forcePidActivation).thenReturn(true)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region resolveDocumentOffer

    // Case 1:
    // 1. walletCoreDocumentsController.resolveDocumentOffer() returns ResolveDocumentOfferPartialState.Success with:
    // - empty response.offer.offeredDocuments

    // Case 1 Expected Result:
    // ResolveDocumentOfferInteractorPartialState.NoDocument state with:
    // - the issuer name
    @Test
    fun `Given Case 1, When resolveDocumentOffer is called, Then Case 1 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName
            )
            val mockedMainPid = getMockedMainPid()
            mockGetMainPidDocumentCall(
                mainPid = mockedMainPid
            )
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = mockedOffer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                val expectedResult = ResolveDocumentOfferInteractorPartialState.NoDocument(
                    offer = DocumentOfferUi(
                        issuerName = mockedIssuerName,
                        issuerLogo = null,
                        documents = emptyList(),
                    ),
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    @Test
    fun `Given a registration-refused issuer, When resolveDocumentOffer is called, Then IssuerNotTrusted with that reason is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.IssuerNotTrusted(
                    reason = UntrustedIssuerReasonDomain.REGISTRATION_CERTIFICATE,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                // Then
                assertEquals(
                    ResolveDocumentOfferInteractorPartialState.IssuerNotTrusted(
                        reason = UntrustedIssuerReasonDomain.REGISTRATION_CERTIFICATE,
                    ),
                    awaitItem(),
                )
            }
        }

    // Case 2:
    // 1. walletCoreDocumentsController.resolveDocumentOffer() returns ResolveDocumentOfferPartialState.Success with:
    // - valid response.offer.txCodeSpec?.inputMode (TxCodeSpec.InputMode.NUMERIC),
    // - invalid response.offer.txCodeSpec?.length (2), and
    // - response.offer.offeredDocuments has only one Offer.OfferedDocument item.

    // Case 2 Expected Result:
    // ResolveDocumentOfferInteractorPartialState.Failure state, with:
    // - an invalid code format error message
    @Test
    fun `Given Case 2, When resolveDocumentOffer is called, Then Case 2 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedTxCodeSpecLength = 2
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName,
                offeredDocuments = mockedOfferedDocumentsList,
                txCodeSpec = mockOfferTxCodeSpec(
                    inputMode = TxCodeInputMode.NUMERIC,
                    length = mockedTxCodeSpecLength
                )
            )

            val codeMinLength = 4
            val codeMaxLength = 6
            whenever(
                resourceProvider.getQuantityString(
                    R.plurals.issuance_document_offer_error_invalid_txcode_format,
                    codeMaxLength,
                    codeMinLength,
                    codeMaxLength
                )
            ).thenReturn(mockedInvalidCodeFormatMessage)

            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = mockedOffer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                val expectedResult = ResolveDocumentOfferInteractorPartialState.Failure(
                    errorMessage = mockedInvalidCodeFormatMessage
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    /**
     * A transaction code whose length the offer does not give is refused before the code screen,
     * as on iOS: the screen could not size its input, and the issuance would fail at the issuer.
     */
    @Test
    fun `Given an offer whose transaction code has no length, When resolveDocumentOffer is called, Then the code format failure is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName,
                offeredDocuments = mockedOfferedDocumentsList,
                txCodeSpec = mockOfferTxCodeSpec(
                    inputMode = TxCodeInputMode.NUMERIC,
                    length = null
                )
            )
            whenever(
                resourceProvider.getQuantityString(
                    R.plurals.issuance_document_offer_error_invalid_txcode_format,
                    6,
                    4,
                    6
                )
            ).thenReturn(mockedInvalidCodeFormatMessage)
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = mockedOffer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                // Then
                assertEquals(
                    ResolveDocumentOfferInteractorPartialState.Failure(
                        errorMessage = mockedInvalidCodeFormatMessage
                    ),
                    awaitItem()
                )
            }
        }

    // Case 3:
    // 1. walletCoreDocumentsController.resolveDocumentOffer() returns ResolveDocumentOfferPartialState.Success with:
    // - invalid response.offer.txCodeSpec?.inputMode (TxCodeSpec.InputMode.TEXT),
    // - valid response.offer.txCodeSpec?.length (4), and
    // - response.offer.offeredDocuments has only one Offer.OfferedDocument item.

    // Case 3 Expected Result:
    // ResolveDocumentOfferInteractorPartialState.Failure state, with:
    // - an invalid code format error message
    @Test
    fun `Given Case 3, When resolveDocumentOffer is called, Then Case 3 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedTxCodeSpecLength = 4
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName,
                offeredDocuments = mockedOfferedDocumentsList,
                txCodeSpec = mockOfferTxCodeSpec(
                    inputMode = TxCodeInputMode.TEXT,
                    length = mockedTxCodeSpecLength
                )
            )

            val codeMinLength = 4
            val codeMaxLength = 6
            whenever(
                resourceProvider.getQuantityString(
                    R.plurals.issuance_document_offer_error_invalid_txcode_format,
                    codeMaxLength,
                    codeMinLength,
                    codeMaxLength
                )
            ).thenReturn(mockedInvalidCodeFormatMessage)

            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = mockedOffer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                val expectedResult = ResolveDocumentOfferInteractorPartialState.Failure(
                    errorMessage = mockedInvalidCodeFormatMessage
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 4:
    // 1. walletCoreDocumentsController.resolveDocumentOffer() returns ResolveDocumentOfferPartialState.Success with:
    // - valid response.offer.txCodeSpec?.inputMode (TxCodeSpec.InputMode.NUMERIC),
    // - valid response.offer.txCodeSpec?.length (4), and
    // - response.offer.offeredDocuments has only one Offer.OfferedDocument item.
    // 2. walletCoreDocumentsController.getMainPidDocument() returns not null (i.e. hasMainPid == true).
    // 3. no PID in Offer (i.e hasPidInOffer == false).
    // 4. System Locale is not supported by Metadata.

    // Case 4 Expected Result:
    // ResolveDocumentOfferInteractorPartialState.Success state, with:
    // - The first published document name when the current language is unavailable.
    // - issuer name
    // - and txCodeLength
    @Test
    fun `Given Case 4, When resolveDocumentOffer is called, Then Case 4 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName,
                offeredDocuments = listOf(
                    mockOfferedDocument(
                        display = listOf(
                            Display(
                                name = mockedOfferedDocumentName,
                                locale = Locale.forLanguageTag("es")
                            )
                        )
                    )
                ),
                txCodeSpec = mockedOfferTxCodeFourDigits
            )

            val mockedMainPid = getMockedMainPid()
            mockGetMainPidDocumentCall(
                mainPid = mockedMainPid
            )
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = mockedOffer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                val expectedResult = ResolveDocumentOfferInteractorPartialState.Success(
                    offer = DocumentOfferUi(
                        issuerName = mockedIssuerName,
                        issuerLogo = null,
                        documents = listOf(getMockedDocumentRow("0", mockedOfferedDocumentName)),
                    ),
                    txCodeLength = mockedTxCodeFourDigits,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 5:
    // 1. walletCoreDocumentsController.resolveDocumentOffer() returns ResolveDocumentOfferPartialState.Success with:
    // - valid response.offer.txCodeSpec?.inputMode (TxCodeSpec.InputMode.NUMERIC),
    // - valid response.offer.txCodeSpec?.length (4), and
    // - response.offer.offeredDocuments has only one Offer.OfferedDocument item.
    // 2. walletCoreDocumentsController.getMainPidDocument() returns null (i.e. hasMainPid == false).
    // 3. a PID in Offer (i.e hasPidInOffer == true).
    // 4. System Locale is supported by Metadata.

    // Case 5 Expected Result:
    // ResolveDocumentOfferInteractorPartialState.Success state, with:
    // - DocumentUiItem list, with remote document names
    // - issuer name
    // - and txCodeLength
    @Test
    fun `Given Case 5, When resolveDocumentOffer is called, Then Case 5 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName,
                offeredDocuments = listOf(
                    mockOfferedDocument(
                        name = mockedOfferedDocumentName,
                        docType = mockedMdocPidDocType
                    )
                ),
                txCodeSpec = mockedOfferTxCodeFourDigits
            )
            mockGetMainPidDocumentCall(
                mainPid = null
            )

            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = mockedOffer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                val expectedResult = ResolveDocumentOfferInteractorPartialState.Success(
                    offer = DocumentOfferUi(
                        issuerName = mockedIssuerName,
                        issuerLogo = null,
                        documents = listOf(getMockedDocumentRow("0", mockedOfferedDocumentName)),
                    ),
                    txCodeLength = mockedOffer.txCodeSpec?.length,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 6:
    // 1. walletCoreDocumentsController.resolveDocumentOffer() returns ResolveDocumentOfferPartialState.Success with:
    // - valid response.offer.txCodeSpec?.inputMode (TxCodeSpec.InputMode.NUMERIC),
    // - valid response.offer.txCodeSpec?.length (4), and
    // - response.offer.offeredDocuments has only one Offer.OfferedDocument item.
    // 2. walletCoreDocumentsController.getMainPidDocument() returns null (i.e. hasMainPid == false).
    // 3. no PID in Offer (i.e hasPidInOffer == false).
    // 4. System Locale is supported by Metadata.

    // Case 6 Expected Result:
    // ResolveDocumentOfferInteractorPartialState.Failure state, with:
    // - an invalid wallet activation error message
    @Test
    fun `Given Case 6, When resolveDocumentOffer is called, Then Case 6 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName,
                offeredDocuments = mockedOfferedDocumentsList,
                txCodeSpec = mockedOfferTxCodeFourDigits
            )
            mockGetMainPidDocumentCall(
                mainPid = null
            )

            whenever(resourceProvider.getString(R.string.issuance_document_offer_error_missing_pid_text))
                .thenReturn(mockedWalletActivationErrorMessage)
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = mockedOffer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                val expectedResult = ResolveDocumentOfferInteractorPartialState.Failure(
                    errorMessage = mockedWalletActivationErrorMessage
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 7:
    // 1. walletCoreDocumentsController.resolveDocumentOffer() returns
    // ResolveDocumentOfferPartialState.Failure with:
    // a plain failure message

    // Case 7 Expected Result:
    // ResolveDocumentOfferInteractorPartialState.Failure state, with:
    // - the same failure message
    @Test
    fun `Given Case 7, When resolveDocumentOffer is called, Then Case 7 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Failure(mockedPlainFailureMessage)
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                val expectedResult = ResolveDocumentOfferInteractorPartialState.Failure(
                    errorMessage = mockedPlainFailureMessage
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 8:
    // 1. walletCoreDocumentsController.resolveDocumentOffer() throws:
    // a RuntimeException with a message

    // Case 8 Expected Result:
    // ResolveDocumentOfferInteractorPartialState.Failure state, with:
    // - the exception's localized message
    @Test
    fun `Given Case 8, When resolveDocumentOffer is called, Then Case 8 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(walletCoreDocumentsController.resolveDocumentOffer(mockedUriPath1))
                .thenThrow(mockedExceptionWithMessage)

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                // Then
                val expectedResult = ResolveDocumentOfferInteractorPartialState.Failure(
                    errorMessage = mockedExceptionWithMessage.localizedMessage!!
                )
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 9:
    // 1. walletCoreDocumentsController.resolveDocumentOffer() throws:
    // a RuntimeException without message

    // Case 9 Expected Result:
    // ResolveDocumentOfferInteractorPartialState.Failure state, with:
    // - the generic error message
    @Test
    fun `Given Case 9, When resolveDocumentOffer is called, Then Case 9 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(walletCoreDocumentsController.resolveDocumentOffer(mockedUriPath1))
                .thenThrow(mockedExceptionWithNoMessage)

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                // Then
                val expectedResult = ResolveDocumentOfferInteractorPartialState.Failure(
                    errorMessage = mockedGenericErrorMessage
                )
                assertEquals(expectedResult, awaitItem())
            }
        }
    // Case 11:
    // Offer with txCodeSpec = null. The `safeLet` over `response.offer.txCodeSpec?.inputMode`
    // and `?.length` returns null → both inner branches are skipped via the safe-call
    // null path. Combined with hasMainPid = true, the rest of the flow continues to Success.
    @Test
    fun `Given Case 11, When resolveDocumentOffer is called with a null txCodeSpec, Then Success is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName,
                offeredDocuments = mockedOfferedDocumentsList,
                txCodeSpec = null,
            )
            mockGetMainPidDocumentCall(mainPid = getMockedMainPid())
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = mockedOffer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                // Then
                val state = awaitItem()
                org.junit.Assert.assertTrue(
                    state is ResolveDocumentOfferInteractorPartialState.Success
                )
            }
        }

    // Case 12:
    // Offer with txCodeSpec.inputMode = TEXT → the `inputMode == TxCodeInputMode.TEXT` arm of
    // the `||` returns true → Failure with invalid-txcode-format message.
    @Test
    fun `Given Case 12, When resolveDocumentOffer is called with TEXT inputMode, Then Failure with invalid-format message is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName,
                offeredDocuments = mockedOfferedDocumentsList,
                txCodeSpec = mockOfferTxCodeSpec(
                    inputMode = TxCodeInputMode.TEXT,
                    length = 4,
                ),
            )
            mockGetMainPidDocumentCall(mainPid = getMockedMainPid())
            whenever(
                resourceProvider.getQuantityString(
                    R.plurals.issuance_document_offer_error_invalid_txcode_format,
                    6,
                    4,
                    6,
                )
            ).thenReturn(mockedInvalidCodeFormatMessage)
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = mockedOffer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                // Then
                assertEquals(
                    ResolveDocumentOfferInteractorPartialState.Failure(
                        errorMessage = mockedInvalidCodeFormatMessage
                    ),
                    awaitItem()
                )
            }
        }

    // Case 13:
    // Offer with txCodeSpec.length out of [4..6] → the `length !in codeMinLength..codeMaxLength`
    // arm returns true → Failure.
    @Test
    fun `Given Case 13, When resolveDocumentOffer is called with txCode length out of range, Then Failure is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName,
                offeredDocuments = mockedOfferedDocumentsList,
                txCodeSpec = mockOfferTxCodeSpec(
                    inputMode = TxCodeInputMode.NUMERIC,
                    length = 8,
                ),
            )
            mockGetMainPidDocumentCall(mainPid = getMockedMainPid())
            whenever(
                resourceProvider.getQuantityString(
                    R.plurals.issuance_document_offer_error_invalid_txcode_format,
                    6,
                    4,
                    6,
                )
            ).thenReturn(mockedInvalidCodeFormatMessage)
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = mockedOffer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                // Then
                assertEquals(
                    ResolveDocumentOfferInteractorPartialState.Failure(
                        errorMessage = mockedInvalidCodeFormatMessage
                    ),
                    awaitItem()
                )
            }
        }

    // Case 14:
    // 1. walletCoreDocumentsController.resolveDocumentOffer emits
    // ResolveDocumentOfferPartialState.IssuerNotTrusted refused by the access certificate.

    // Case 14 Expected Result:
    // ResolveDocumentOfferInteractorPartialState.IssuerNotTrusted carrying that reason
    @Test
    fun `Given Case 14, When resolveDocumentOffer is called, Then Case 14 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.IssuerNotTrusted(
                    reason = UntrustedIssuerReasonDomain.ACCESS_CERTIFICATE,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                // Then
                assertEquals(
                    ResolveDocumentOfferInteractorPartialState.IssuerNotTrusted(
                        reason = UntrustedIssuerReasonDomain.ACCESS_CERTIFICATE,
                    ),
                    awaitItem()
                )
            }
        }

    //endregion

    //region getLocalizedOffer

    /**
     * Case 1:
     * 1. The resolved offer contains an SD-JWT PID followed by an mdoc driving licence.
     * 2. The language changes from English to Greek and back.
     *
     * Case 1 Expected Result:
     * The issuer name, approved logo and titles follow the language. The document order and
     * row IDs stay the same without resolving the offer or checking the PID again.
     */
    @Test
    fun `Given a resolved offer, When the language changes, Then the issuer and documents update in offer order`() =
        coroutineRule.runTest {
            // Given
            val offer = mockBilingualOffer(
                SdJwtVcCredential(
                    type = mockedSdJwtPidVct,
                    credentialMetadata = CredentialMetadata(
                        display = bilingualDisplay(mockedPidDocName, mockedGreekPidName)
                    ),
                ),
                MsoMdocCredential(
                    docType = mockedMdocMdlDocType,
                    credentialMetadata = CredentialMetadata(
                        display = bilingualDisplay(mockedMdlDocName, mockedGreekMdlName)
                    ),
                ),
            )
            val greekLogo = URI.create(mockedIssuerLogo)
            whenever(walletCoreDocumentsController.getIssuerLogo(offer, mockedGreekLocale))
                .thenReturn(greekLogo)
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = offer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                val initial = awaitItem() as ResolveDocumentOfferInteractorPartialState.Success
                val greek = interactor.getLocalizedOffer(mockedUriPath1, "el-GR,en-US")
                val english = interactor.getLocalizedOffer(mockedUriPath1, "en-GB")

                // Then
                assertEquals(
                    DocumentOfferUi(
                        issuerName = mockedIssuerName,
                        issuerLogo = null,
                        documents = listOf(
                            getMockedDocumentRow("0", mockedPidDocName),
                            getMockedDocumentRow("1", mockedMdlDocName),
                        ),
                    ),
                    initial.offer,
                )
                assertEquals(
                    DocumentOfferUi(
                        issuerName = mockedGreekIssuerName,
                        issuerLogo = greekLogo,
                        documents = listOf(
                            getMockedDocumentRow("0", mockedGreekPidName),
                            getMockedDocumentRow("1", mockedGreekMdlName),
                        ),
                    ),
                    greek,
                )
                assertEquals(initial.offer, english)
                verify(walletCoreDocumentsController, times(1)).resolveDocumentOffer(mockedUriPath1)
                verify(walletCoreDocumentsController, times(1)).getMainPidDocument()
            }
        }

    /**
     * Case 2:
     * 1. One offer translates only the issuer and has no credential metadata.
     * 2. Another offer translates only one of its two documents.
     *
     * Case 2 Expected Result:
     * Each URI selects its own offer. Missing names fall back independently to the first
     * available name or to the mdoc document type and SD-JWT VCT.
     */
    @Test
    fun `Given two offers with partial translations, When localizing each URI, Then each field uses its own fallback`() =
        coroutineRule.runTest {
            // Given
            interactor.credentialOffers[mockedUriPath1] = mockBilingualOffer(
                MsoMdocCredential(docType = mockedMdocMdlDocType, credentialMetadata = null),
                SdJwtVcCredential(type = mockedSdJwtPidVct, credentialMetadata = null),
            )
            interactor.credentialOffers[mockedUriPath2] = mockOffer(
                issuerName = mockedIssuerName,
                offeredDocuments = listOf(
                    mockOfferedDocument(display = bilingualDisplay(mockedMdlDocName, mockedGreekMdlName)),
                    mockOfferedDocument(name = mockedPidDocName),
                ),
            )

            // When
            val first = interactor.getLocalizedOffer(mockedUriPath1, mockedGreekLocale.toLanguageTag())
            val second = interactor.getLocalizedOffer(mockedUriPath2, mockedGreekLocale.toLanguageTag())

            // Then
            assertEquals(mockedGreekIssuerName, first?.issuerName)
            assertEquals(
                listOf(
                    getMockedDocumentRow("0", mockedMdocMdlDocType),
                    getMockedDocumentRow("1", mockedSdJwtPidVct),
                ),
                first?.documents,
            )
            assertEquals(mockedIssuerName, second?.issuerName)
            assertEquals(
                listOf(
                    getMockedDocumentRow("0", mockedGreekMdlName),
                    getMockedDocumentRow("1", mockedPidDocName),
                ),
                second?.documents,
            )
        }

    /**
     * Case 3:
     * 1. The issuer provides translations but the resolved offer has no documents.
     *
     * Case 3 Expected Result:
     * The issuer can still be localized without another resolve.
     */
    @Test
    fun `Given an empty offer, When the language changes, Then the issuer updates and the list stays empty`() =
        coroutineRule.runTest {
            // Given
            val offer = mockBilingualOffer()
            mockWalletDocumentsControllerResolveOfferEventEmission(
                event = ResolveDocumentOfferPartialState.Success(
                    offer = offer,
                    issuerRegistration = mockedVerifiedIssuerRegistration,
                )
            )

            // When
            interactor.resolveDocumentOffer(mockedUriPath1).runFlowTest {
                val initial = awaitItem() as ResolveDocumentOfferInteractorPartialState.NoDocument
                val greek = interactor.getLocalizedOffer(mockedUriPath1, mockedGreekLocale.toLanguageTag())

                // Then
                assertEquals(mockedIssuerName, initial.offer.issuerName)
                assertEquals(initial.offer.copy(issuerName = mockedGreekIssuerName), greek)
                verify(walletCoreDocumentsController, times(1)).resolveDocumentOffer(mockedUriPath1)
                verify(walletCoreDocumentsController, never()).getMainPidDocument()
            }
        }

    /**
     * Case 4:
     * 1. Only a different offer URI has been resolved.
     *
     * Case 4 Expected Result:
     * No replacement data is returned and no resolve starts.
     */
    @Test
    fun `Given an unknown URI, When localizing the offer, Then no replacement is returned`() =
        coroutineRule.runTest {
            // Given
            interactor.credentialOffers[mockedUriPath1] = mockBilingualOffer()

            // When
            val result = interactor.getLocalizedOffer(mockedUriPath2, mockedGreekLocale.toLanguageTag())

            // Then
            assertNull(result)
            verify(walletCoreDocumentsController, never()).resolveDocumentOffer(mockedUriPath2)
        }

    /**
     * Case 5:
     * 1. Selecting the issuer logo fails while preparing the localized offer.
     *
     * Case 5 Expected Result:
     * No partial update is returned and the same offer remains available for a later update.
     */
    @Test
    fun `Given a failed language update, When localizing again, Then the cached offer is still available`() =
        coroutineRule.runTest {
            // Given
            val offer = mockBilingualOffer()
            interactor.credentialOffers[mockedUriPath1] = offer
            whenever(walletCoreDocumentsController.getIssuerLogo(offer, mockedGreekLocale))
                .thenThrow(mockedExceptionWithMessage)

            // When
            val failed = interactor.getLocalizedOffer(mockedUriPath1, mockedGreekLocale.toLanguageTag())
            val english = interactor.getLocalizedOffer(mockedUriPath1, mockedDefaultLocale.toLanguageTag())

            // Then
            assertNull(failed)
            assertEquals(mockedIssuerName, english?.issuerName)
        }

    //endregion

    //region getLocalizedIssuerName

    /**
     * Case 1:
     * 1. The cached offer has English and Greek issuer names.
     * 2. The language changes from English to Greek and back.
     *
     * Case 1 Expected Result:
     * The name follows the first language tag without resolving the offer, reading its
     * documents or requesting the issuer logo.
     */
    @Test
    fun `Given a cached offer, When the language changes, Then only the issuer name is selected`() =
        coroutineRule.runTest {
            // Given
            val offer = mockBilingualOffer()
            interactor.credentialOffers[mockedUriPath1] = offer

            // When
            val initial = interactor.getLocalizedIssuerName(mockedUriPath1, "en-US")
            val greek = interactor.getLocalizedIssuerName(mockedUriPath1, "el-GR,en-US")
            val english = interactor.getLocalizedIssuerName(mockedUriPath1, "en-GB")

            // Then
            assertEquals(mockedIssuerName, initial)
            assertEquals(mockedGreekIssuerName, greek)
            assertEquals(initial, english)
            verify(offer, never()).offeredDocuments
            verifyNoInteractions(walletCoreDocumentsController)
        }

    /**
     * Case 2:
     * 1. Two offers are cached and only the first issuer has a Greek name.
     *
     * Case 2 Expected Result:
     * The second URI uses its own first published name when Greek is unavailable.
     */
    @Test
    fun `Given two offers, When only one issuer has a translation, Then each URI uses its own name`() =
        coroutineRule.runTest {
            // Given
            val secondIssuerName = "Second issuer"
            interactor.credentialOffers[mockedUriPath1] = mockBilingualOffer()
            interactor.credentialOffers[mockedUriPath2] = mockOffer(issuerName = secondIssuerName)

            // When
            val first = interactor.getLocalizedIssuerName(mockedUriPath1, mockedGreekLocale.toLanguageTag())
            val second = interactor.getLocalizedIssuerName(mockedUriPath2, mockedGreekLocale.toLanguageTag())

            // Then
            assertEquals(mockedGreekIssuerName, first)
            assertEquals(secondIssuerName, second)
        }

    /**
     * Case 3:
     * 1. The issuer publishes no display entries.
     *
     * Case 3 Expected Result:
     * The name falls back to the issuer host, as on the offer screen.
     */
    @Test
    fun `Given no issuer display entries, When localizing the issuer name, Then the issuer host is returned`() =
        coroutineRule.runTest {
            // Given
            val offer = mock<Offer>()
            whenever(offer.issuerMetadata).thenReturn(
                mockCredentialIssuerMetadata(display = emptyList(), docType = mockedOfferedDocumentDocType)
            )
            interactor.credentialOffers[mockedUriPath1] = offer

            // When
            val name = interactor.getLocalizedIssuerName(mockedUriPath1, mockedGreekLocale.toLanguageTag())

            // Then
            assertEquals(URI.create(mockHttpUrl).host, name)
        }

    /**
     * Case 4:
     * 1. Only a different offer URI has been resolved.
     *
     * Case 4 Expected Result:
     * No replacement name is returned and no resolve starts.
     */
    @Test
    fun `Given an unknown offer URI, When localizing the issuer name, Then null is returned`() =
        coroutineRule.runTest {
            // Given
            interactor.credentialOffers[mockedUriPath1] = mockBilingualOffer()

            // When
            val name = interactor.getLocalizedIssuerName(mockedUriPath2, mockedGreekLocale.toLanguageTag())

            // Then
            assertNull(name)
            verifyNoInteractions(walletCoreDocumentsController)
        }

    /**
     * Case 5:
     * 1. Reading issuer metadata from the cached offer fails.
     *
     * Case 5 Expected Result:
     * No replacement name is returned.
     */
    @Test
    fun `Given unavailable issuer metadata, When localizing the issuer name, Then null is returned`() =
        coroutineRule.runTest {
            // Given
            val offer = mock<Offer>()
            whenever(offer.issuerMetadata).thenThrow(mockedExceptionWithMessage)
            interactor.credentialOffers[mockedUriPath1] = offer

            // When
            val name = interactor.getLocalizedIssuerName(mockedUriPath1, mockedGreekLocale.toLanguageTag())

            // Then
            assertNull(name)
        }

    //endregion

    //region issueDocuments

    // Case 1:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer emits
    // IssueDocumentsPartialState.Failure with:
    // mockedPlainFailureMessage as the error message

    // Case 1 Expected Result:
    // IssueDocumentsInteractorPartialState.Failure state, with:
    // - errorMessage equal to mockedPlainFailureMessage
    @Test
    fun `Given Case 1, When issueDocuments is called, Then Case 1 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletDocumentsControllerIssueByUriEventEmission(
                offerUri = mockedUriPath1,
                event = IssueDocumentsPartialState.Failure(
                    errorMessage = mockedPlainFailureMessage
                )
            )

            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                // Then
                val expectedResult = IssueDocumentsInteractorPartialState.Failure(
                    errorMessage = mockedPlainFailureMessage
                )
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 2:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer emits
    // IssueDocumentsPartialState.Failure with:
    // mockedPlainFailureMessage as the error message
    // 2. The controller issueDocumentsByOffer is called with a mocked offerUri and null txCode

    // Case 2 Expected Result:
    // IssueDocumentsInteractorPartialState.Failure state, with:
    // - errorMessage equal to mockedPlainFailureMessage.
    @Test
    fun `Given Case 2, When issueDocuments is called, Then Case 2 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val failureResponse = IssueDocumentsPartialState.Failure(
                errorMessage = mockedPlainFailureMessage
            )
            mockWalletDocumentsControllerIssueByUriEventEmission(
                offerUri = mockedUriPath1,
                event = failureResponse,
                txCode = null
            )

            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop
            ).runFlowTest {
                val expectedResult = IssueDocumentsInteractorPartialState.Failure(
                    errorMessage = mockedPlainFailureMessage
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 3:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer emits
    // IssueDocumentsPartialState.UserAuthRequired with:
    // biometricCrypto object and resultHandler as DeviceAuthenticationResult
    // 2. required arguments are mocked

    // Case 3 Expected Result:
    // IssueDocumentsInteractorPartialState.UserAuthRequired state, with parameters of:
    // - biometricCrypto object and resultHandler as DeviceAuthenticationResult
    @Test
    fun `Given Case 3, When issueDocuments is called, Then Case 3 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(resourceProvider.getString(R.string.issuance_generic_error))
                .thenReturn(mockedIssuanceErrorMessage)

            mockWalletDocumentsControllerIssueByUriEventEmission(
                offerUri = mockedUriPath1,
                event = IssueDocumentsPartialState.UserAuthRequired(
                    crypto = biometricCrypto,
                    resultHandler = resultHandler
                )
            )

            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                // Then
                val expectedResult = IssueDocumentsInteractorPartialState.UserAuthRequired(
                    crypto = biometricCrypto,
                    resultHandler = resultHandler
                )

                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 4:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer emits
    // IssueDocumentsPartialState.Success with:
    // 1. some documentIds.

    // Case 4 Expected Result:
    // IssueDocumentsInteractorPartialState.Success state, with:
    // - the same documentIds.
    @Test
    fun `Given Case 4, When issueDocuments is called, Then Case 4 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletDocumentsControllerIssueByUriEventEmission(
                offerUri = mockedUriPath1,
                event = IssueDocumentsPartialState.Success(
                    documentIds = listOf(mockedPidId)
                )
            )

            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                val expectedResult = IssueDocumentsInteractorPartialState.Success(
                    documentIds = listOf(mockedPidId)
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 5:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer emits
    // IssueDocumentsPartialState.DeferredSuccess with:
    // mocked deferred documents
    // 2. required strings are mocked
    // 3. triple object with pending text color and primary image tint
    // 4. uiSerializer.toBase64() serializes the deferred-success config into mockedRouteArguments

    // Case 5 Expected Result:
    // IssueDocumentsInteractorPartialState.DeferredSuccess state, with:
    // - successRoute equal to "SUCCESS?successConfig=mockedArguments"
    @Test
    fun `Given Case 5, When issueDocuments is called, Then Case 5 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(
                resourceProvider.getString(
                    R.string.issuance_document_offer_deferred_success_description,
                    mockedIssuerName
                )
            ).thenReturn(mockedSuccessDescription)

            mockIssuanceDocumentOfferDeferredSuccessStrings()
            mockWalletDocumentsControllerIssueByUriEventEmission(
                offerUri = mockedUriPath1,
                event = IssueDocumentsPartialState.DeferredSuccess(
                    deferredDocuments = mockDeferredDocumentsMap()
                )
            )

            val mockedTripleObject = Triple(
                first = SuccessUIConfig.TextElementsConfig(
                    text = mockedSuccessText,
                    description = mockedSuccessDescription,
                    color = ThemeColorKey.Pending
                ),
                second = SuccessUIConfig.ImageConfig(
                    type = SuccessUIConfig.ImageConfig.Type.Drawable(icon = AppIcons.InProgress),
                    tint = ThemeColorKey.Primary,
                    screenPercentageSize = PERCENTAGE_25,
                ),
                third = resourceProvider.getString(R.string.issuance_document_offer_deferred_success_primary_button_text)
            )

            val config = SuccessUIConfig(
                textElementsConfig = mockedTripleObject.first,
                imageConfig = mockedTripleObject.second,
                buttonConfig = listOf(
                    SuccessUIConfig.ButtonConfig(
                        text = mockedTripleObject.third,
                        style = SuccessUIConfig.ButtonConfig.Style.PRIMARY,
                        navigation = mockedConfigNavigationTypePop
                    )
                ),
                onBackScreenToNavigate = mockedConfigNavigationTypePop
            )

            whenever(
                uiSerializer.toBase64(
                    model = config,
                    parser = SuccessUIConfig.Parser
                )
            ).thenReturn(mockedRouteArguments)

            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                val expectedResult = IssueDocumentsInteractorPartialState.DeferredSuccess(
                    successRoute = "SUCCESS?successConfig=$mockedRouteArguments"
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 6:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer emits
    //    IssueDocumentsPartialState.PartialSuccess with:
    //    - successfully issued documentIds.
    //    - nonIssuedDocuments map containing mockDeferredPendingDocId1 to mockDeferredPendingType1
    //      and mockDeferredPendingDocId2 to mockDeferredPendingType2.
    // 2. nonIssuedDocsNames is formed by combining the document types of non-issued documents:
    //    "eu.europa.ec.eudi.pid.1, org.iso.18013.5.1.mDL"
    // 3. mocked string resources
    // 7. uiSerializer.toBase64() serializes the SuccessUIConfig object into mockedArguments.

    // Case 6 Expected Result:
    // IssueDocumentsInteractorPartialState.Success state, with:
    // - successRoute equal to "SUCCESS?successConfig=mockedArguments"
    @Test
    fun `Given Case 6, When issueDocuments is called, Then Case 6 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val mockSuccessfullyIssuedDocId = "0000"

            val mockDeferredPendingDocId1 = mockedPidId
            val mockDeferredPendingType1 = mockedMdocPidDocType

            val mockDeferredPendingDocId2 = mockedMdlId
            val mockDeferredPendingType2 = mockedMdocMdlDocType

            val nonIssuedDeferredDocuments: Map<DocumentId, FormatType> = mapOf(
                mockDeferredPendingDocId1 to mockDeferredPendingType1,
                mockDeferredPendingDocId2 to mockDeferredPendingType2
            )

            mockWalletDocumentsControllerIssueByUriEventEmission(
                offerUri = mockedUriPath1,
                event = IssueDocumentsPartialState.PartialSuccess(
                    documentIds = listOf(mockSuccessfullyIssuedDocId),
                    nonIssuedDocuments = nonIssuedDeferredDocuments
                )
            )

            val config = SuccessUIConfig(
                textElementsConfig = mockedTripleObject.first,
                imageConfig = mockedTripleObject.second,
                buttonConfig = listOf(
                    SuccessUIConfig.ButtonConfig(
                        text = mockedTripleObject.third,
                        style = SuccessUIConfig.ButtonConfig.Style.PRIMARY,
                        navigation = mockedConfigNavigationTypePop
                    )
                ),
                onBackScreenToNavigate = mockedConfigNavigationTypePop
            )

            whenever(
                uiSerializer.toBase64(
                    model = config,
                    parser = SuccessUIConfig.Parser
                )
            ).thenReturn(mockedRouteArguments)

            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                val expectedResult = IssueDocumentsInteractorPartialState.Success(
                    documentIds = listOf(mockSuccessfullyIssuedDocId),
                    notIssuedDocuments = nonIssuedDeferredDocuments.values.toList(),
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 7:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer emits IssueDocumentsPartialState.PartialSuccess
    // 2. The interactor is called with the given offerUri, issuerName, navigation and txCode.

    // Case 7 Expected Result:
    // IssueDocumentsInteractorPartialState.Success state, with:
    // - successRoute equal to "SUCCESS?successConfig=mockedArguments".
    @Test
    fun `Given Case 7, When issueDocuments is called, Then Case 7 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val mockSuccessfullyIssuedDocId = "0000"
            val mockDeferredPendingDocName = mockedMdlDocName
            val mockDeferredPendingType1 = mockedMdocMdlDocType
            val nonIssuedDeferredDocuments: Map<FormatType, DocumentId> = mapOf(
                mockDeferredPendingType1 to mockDeferredPendingDocName
            )

            mockWalletDocumentsControllerIssueByUriEventEmission(
                offerUri = mockedUriPath1,
                event = IssueDocumentsPartialState.PartialSuccess(
                    documentIds = listOf(mockSuccessfullyIssuedDocId),
                    nonIssuedDocuments = nonIssuedDeferredDocuments
                )
            )

            whenever(
                uiSerializer.toBase64(
                    model = mockedSuccessUiConfig,
                    parser = SuccessUIConfig.Parser
                )
            ).thenReturn(mockedRouteArguments)

            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                val expectedResult = IssueDocumentsInteractorPartialState.Success(
                    documentIds = listOf(mockSuccessfullyIssuedDocId),
                    notIssuedDocuments = nonIssuedDeferredDocuments.values.toList(),
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 8:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer throws an exception with a message.

    // Case 8 Expected Result:
    // IssueDocumentsInteractorPartialState.Failure state, with:
    // - errorMessage equal to exception's localized message.
    @Test
    fun `Given Case 8, When issueDocuments is called, Then Case 8 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName
            )
            whenever(
                walletCoreDocumentsController.issueDocumentsByOffer(
                    offer = mockedOffer,
                    txCode = mockedTxCode
                )
            ).thenThrow(mockedExceptionWithMessage)

            // When
            interactor.credentialOffers[mockedUriPath1] = mockedOffer
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                val expectedResult = IssueDocumentsInteractorPartialState.Failure(
                    errorMessage = mockedExceptionWithMessage.localizedMessage!!
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 9:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer() throws an exception with no message.

    // Case 9 Expected Result:
    // IssueDocumentsInteractorPartialState.Failure state, with:
    // - the generic error message.
    @Test
    fun `Given Case 9, When issueDocuments is called, Then Case 9 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedOffer = mockOffer(
                issuerName = mockedIssuerName
            )
            whenever(
                walletCoreDocumentsController.issueDocumentsByOffer(
                    offer = mockedOffer,
                    txCode = mockedTxCode
                )
            ).thenThrow(mockedExceptionWithNoMessage)

            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                val expectedResult = IssueDocumentsInteractorPartialState.Failure(
                    errorMessage = mockedGenericErrorMessage
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 10:
    // 1. Interactor's credential offer cache is empty.

    // Case 10 Expected Result:
    // IssueDocumentsInteractorPartialState.Failure state, with:
    // - the generic error message.
    @Test
    fun `Given Case 10, When issueDocuments is called, Then Case 8 Expected Result is returned`() =
        coroutineRule.runTest {
            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                val expectedResult = IssueDocumentsInteractorPartialState.Failure(
                    errorMessage = mockedGenericErrorMessage
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 11:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer emits
    // IssueDocumentsPartialState.IssuerNotTrusted refused by the access certificate.

    // Case 11 Expected Result:
    // IssueDocumentsInteractorPartialState.IssuerNotTrusted carrying that reason
    @Test
    fun `Given Case 11, When issueDocuments is called, Then Case 11 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletDocumentsControllerIssueByUriEventEmission(
                offerUri = mockedUriPath1,
                event = IssueDocumentsPartialState.IssuerNotTrusted(
                    reason = UntrustedIssuerReasonDomain.ACCESS_CERTIFICATE
                )
            )

            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                // Then
                assertEquals(
                    IssueDocumentsInteractorPartialState.IssuerNotTrusted(
                        reason = UntrustedIssuerReasonDomain.ACCESS_CERTIFICATE
                    ),
                    awaitItem()
                )
            }
        }

    // Case 12:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer emits
    // IssueDocumentsPartialState.PartialSuccessWithUntrustedIssuer with:
    // - an issued (mDL) documentId, and
    // - an untrusted, trust-blocked document (a PID).

    // Case 12 Expected Result:
    // IssueDocumentsInteractorPartialState.PartialSuccessWithUntrustedIssuer with:
    // - the same issued documentIds (the trust-blocked document is dropped).
    @Test
    fun `Given Case 12, When issueDocuments is called, Then Case 12 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletDocumentsControllerIssueByUriEventEmission(
                offerUri = mockedUriPath1,
                event = IssueDocumentsPartialState.PartialSuccessWithUntrustedIssuer(
                    issuedDocumentIds = listOf(mockedMdlId),
                    untrustedDocuments = mapOf(mockedMdocPidDocType to mockedOfferedDocumentName),
                    nonIssuedDocuments = mapOf("org.iso.18013.5.1.mDL" to "mDL"),
                )
            )

            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                // Then
                assertEquals(
                    IssueDocumentsInteractorPartialState.PartialSuccessWithUntrustedIssuer(
                        issuedDocumentIds = listOf(mockedMdlId),
                        notIssuedDocuments = listOf(mockedOfferedDocumentName, "mDL"),
                    ),
                    awaitItem()
                )
            }
        }

    // Case 13:
    // 1. walletCoreDocumentsController.issueDocumentsByOffer emits
    //    IssueDocumentsPartialState.IssuerNotTrusted refused by the registration certificate.
    //    The resolve-time gate refuses first; the offer flow never re-checks, so this
    //    covers Wallet Core raising the refusal during issuance instead.

    // Case 13 Expected Result:
    // IssueDocumentsInteractorPartialState.IssuerNotTrusted carrying the registration reason.
    @Test
    fun `Given Case 13, When issueDocuments is called, Then Case 13 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletDocumentsControllerIssueByUriEventEmission(
                offerUri = mockedUriPath1,
                event = IssueDocumentsPartialState.IssuerNotTrusted(
                    reason = UntrustedIssuerReasonDomain.REGISTRATION_CERTIFICATE
                )
            )

            // When
            interactor.issueDocuments(
                offerUri = mockedUriPath1,
                issuerName = mockedIssuerName,
                navigation = mockedConfigNavigationTypePop,
                txCode = securePin(mockedTxCode)
            ).runFlowTest {
                // Then
                assertEquals(
                    IssueDocumentsInteractorPartialState.IssuerNotTrusted(
                        reason = UntrustedIssuerReasonDomain.REGISTRATION_CERTIFICATE
                    ),
                    awaitItem()
                )
            }
        }
    //endregion

    //region handleUserAuthentication
    //
    // Case 1:
    // 1. deviceAuthenticationInteractor.getBiometricsAvailability returns:
    // BiometricsAvailability.CanAuthenticate

    // Case 1 Expected Result:
    // deviceAuthenticationInteractor.authenticateWithBiometrics called once.
    @Test
    fun `Given Case 1, When handleUserAuthentication is called, Then Case 1 expected result is returned`() {
        // Given
        mockBiometricsAvailabilityResponse(
            response = BiometricsAvailability.CanAuthenticate
        )

        // When
        interactor.handleUserAuthentication(
            context = context,
            crypto = biometricCrypto,
            notifyOnAuthenticationFailure = mockedNotifyOnAuthenticationFailure,
            resultHandler = resultHandler
        )

        // Then
        verify(deviceAuthenticationInteractor, times(1))
            .authenticateWithBiometrics(
                context = context,
                crypto = biometricCrypto,
                notifyOnAuthenticationFailure = mockedNotifyOnAuthenticationFailure,
                resultHandler = resultHandler
            )
    }

    // Case 2:
    // 1. deviceAuthenticationInteractor.getBiometricsAvailability returns:
    // BiometricsAvailability.NonEnrolled

    // Case 2 Expected Result:
    // End the pending request before opening enrollment so the user can retry afterwards.
    @Test
    fun `Given Case 2, When handleUserAuthentication is called, Then Case 2 expected result is returned`() {
        // Given
        mockBiometricsAvailabilityResponse(
            response = BiometricsAvailability.NonEnrolled
        )
        val onError = mock<() -> Unit>()
        val resultHandler = DeviceAuthenticationResult(onAuthenticationError = onError)

        // When
        interactor.handleUserAuthentication(
            context = context,
            crypto = biometricCrypto,
            notifyOnAuthenticationFailure = mockedNotifyOnAuthenticationFailure,
            resultHandler = resultHandler
        )

        // Then
        inOrder(onError, deviceAuthenticationInteractor) {
            verify(onError).invoke()
            verify(deviceAuthenticationInteractor).launchBiometricSystemScreen(biometricCrypto)
            verifyNoMoreInteractions()
        }
    }

    // Case 3:
    // 1. deviceAuthenticationInteractor.getBiometricsAvailability returns:
    // BiometricsAvailability.Failure

    // Case 3 Expected Result:
    // resultHandler.onAuthenticationError called once, even when the scan-failure callback is omitted.
    @Test
    fun `Given Case 3, When handleUserAuthentication is called, Then Case 3 expected result is returned`() {
        // Given
        val onError = mock<() -> Unit>()
        val resultHandler = DeviceAuthenticationResult(
            onAuthenticationError = onError
        )

        mockBiometricsAvailabilityResponse(
            response = BiometricsAvailability.Failure(
                errorMessage = mockedPlainFailureMessage
            )
        )

        // When
        interactor.handleUserAuthentication(
            context = context,
            crypto = biometricCrypto,
            notifyOnAuthenticationFailure = mockedNotifyOnAuthenticationFailure,
            resultHandler = resultHandler
        )

        // Then
        verify(onError).invoke()
    }

    //endregion

    //region resumeOpenId4VciWithAuthorization
    @Test
    fun `Given an authorization uri, When resumeOpenId4VciWithAuthorization is called on the interactor, Then it is invoked on the controller`() {
        // When
        interactor.resumeOpenId4VciWithAuthorization(mockedUriPath1)

        // Then
        verify(walletCoreDocumentsController, times(1))
            .resumeOpenId4VciWithAuthorization(mockedUriPath1)
    }
    //endregion

    //region helper functions
    private fun mockGetMainPidDocumentCall(mainPid: IssuedDocument?) {
        whenever(walletCoreDocumentsController.getMainPidDocument())
            .thenReturn(mainPid)
    }

    private fun mockWalletDocumentsControllerResolveOfferEventEmission(event: ResolveDocumentOfferPartialState) {
        whenever(walletCoreDocumentsController.resolveDocumentOffer(mockedUriPath1))
            .thenReturn(event.toFlow())
    }

    private fun mockWalletDocumentsControllerIssueByUriEventEmission(
        offerUri: String,
        event: IssueDocumentsPartialState,
        txCode: String? = mockedTxCode
    ) {
        val mockedOffer = mockOffer(
            issuerName = mockedIssuerName
        )
        interactor.credentialOffers[offerUri] = mockedOffer
        whenever(
            walletCoreDocumentsController.issueDocumentsByOffer(
                offer = mockedOffer,
                txCode = txCode
            )
        ).thenReturn(event.toFlow())
    }

    private fun mockBiometricsAvailabilityResponse(response: BiometricsAvailability) {
        whenever(deviceAuthenticationInteractor.getBiometricsAvailability(biometricCrypto)).thenReturn(
            response
        )
    }

    private fun mockDeferredDocumentsMap(): Map<String, String> {
        val mockDeferredPendingDocId1 = mockedPidId
        val mockDeferredPendingType1 = mockedMdocPidDocType

        val mockDeferredPendingDocId2 = mockedMdlId
        val mockDeferredPendingType2 = mockedMdocMdlDocType

        return mapOf(
            mockDeferredPendingDocId1 to mockDeferredPendingType1,
            mockDeferredPendingDocId2 to mockDeferredPendingType2
        )
    }

    private fun mockIssuanceDocumentOfferDeferredSuccessStrings() {
        whenever(resourceProvider.getString(R.string.issuance_document_offer_deferred_success_text))
            .thenReturn(mockedSuccessText)
        whenever(resourceProvider.getString(R.string.issuance_document_offer_deferred_success_primary_button_text))
            .thenReturn(mockedPrimaryButtonText)
    }

    private fun getMockedDocumentRow(itemId: String, title: String): ListItemDataUi = ListItemDataUi(
        itemId = itemId,
        mainContentData = ListItemMainContentDataUi.Text(text = title),
    )

    private fun bilingualDisplay(english: String, greek: String): List<Display> = listOf(
        Display(name = english, locale = mockedDefaultLocale),
        Display(name = greek, locale = Locale.forLanguageTag("el")),
    )

    private fun mockBilingualOffer(vararg configurations: CredentialConfiguration): Offer {
        val offer = mock<Offer>()
        val documents = configurations.mapIndexed { index, configuration ->
            Offer.OfferedDocument(
                offer = offer,
                configurationIdentifier = CredentialConfigurationIdentifier("config-$index"),
                configuration = configuration,
            )
        }
        whenever(offer.offeredDocuments).thenReturn(documents)
        whenever(offer.issuerMetadata).thenReturn(
            mockCredentialIssuerMetadata(
                display = bilingualDisplay(mockedIssuerName, mockedGreekIssuerName),
                docType = mockedOfferedDocumentDocType,
            )
        )
        return offer
    }

    private fun mockOffer(
        issuerName: String,
        offeredDocuments: List<Offer.OfferedDocument> = listOf(),
        txCodeSpec: TxCode? = mockOfferTxCodeSpec(),
        docType: String = mockedOfferedDocumentDocType,
    ): Offer {
        return mock(Offer::class.java).apply {
            whenever(this.offeredDocuments).thenReturn(offeredDocuments)
            whenever(this.txCodeSpec).thenReturn(txCodeSpec)
            whenever(this.issuerMetadata).thenReturn(
                mockCredentialIssuerMetadata(
                    display = listOf(Display(name = issuerName, locale = mockedDefaultLocale)),
                    docType = docType,
                )
            )
        }
    }

    private fun mockCredentialIssuerMetadata(
        display: List<Display>,
        docType: String
    ): CredentialIssuerMetadata {
        return CredentialIssuerMetadata(
            credentialIssuerIdentifier = CredentialIssuerId.invoke(mockHttpUrl).getOrThrow(),
            credentialEndpoint = CredentialIssuerEndpoint(URL(mockHttpUrl)),
            credentialConfigurationsSupported = mapOf(
                CredentialConfigurationIdentifier("identifier") to MsoMdocCredential(
                    docType = docType,
                    credentialMetadata = null
                )
            ),
            display = display,
        )
    }

    private fun mockOfferedDocument(
        name: String = mockedOfferedDocumentName,
        docType: String = mockedOfferedDocumentDocType,
        display: List<Display> = listOf(
            Display(
                name = name,
                locale = mockedDefaultLocale
            )
        )
    ): Offer.OfferedDocument {
        return mock(Offer.OfferedDocument::class.java).apply {
            whenever(this.documentFormat).thenReturn(MsoMdocFormat(docType))
            whenever(this.configuration).thenReturn(
                MsoMdocCredential(
                    docType = mockedOfferedDocumentDocType,
                    credentialMetadata = CredentialMetadata(display = display)
                )
            )
        }
    }

    private fun mockOfferTxCodeSpec(
        inputMode: TxCodeInputMode = TxCodeInputMode.NUMERIC,
        length: Int? = mockedTxCodeFourDigits,
        description: String? = null
    ): TxCode {
        return TxCode(inputMode, length, description)
    }
    //endregion

    //region mocked objects
    private val mockedGreekLocale = Locale.forLanguageTag("el-GR")
    private val mockedGreekIssuerName = "Εκδότης"
    private val mockedGreekPidName = "Ταυτότητα"
    private val mockedGreekMdlName = "Άδεια οδήγησης"

    private val mockedOfferedDocumentsList = listOf(
        mockOfferedDocument()
    )

    private val mockHttpUrl = "https://issuer.eudiw.dev"

    private val mockedTripleObject by lazy {
        Triple(
            first = SuccessUIConfig.TextElementsConfig(
                text = mockedSuccessText,
                description = mockedSuccessDescription,
                color = ThemeColorKey.Success
            ),
            second = SuccessUIConfig.ImageConfig(),
            third = mockedPrimaryButtonText
        )
    }

    private val mockedSuccessUiConfig by lazy {
        SuccessUIConfig(
            textElementsConfig = mockedTripleObject.first,
            imageConfig = mockedTripleObject.second,
            buttonConfig = listOf(
                SuccessUIConfig.ButtonConfig(
                    text = mockedTripleObject.third,
                    style = SuccessUIConfig.ButtonConfig.Style.PRIMARY,
                    navigation = mockedConfigNavigationTypePop
                )
            ),
            onBackScreenToNavigate = mockedConfigNavigationTypePop
        )
    }
    //endregion
}