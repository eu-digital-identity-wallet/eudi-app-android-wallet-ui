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

import eu.europa.ec.businesslogic.provider.UuidProvider
import eu.europa.ec.commonfeature.config.PresentationMode
import eu.europa.ec.commonfeature.config.RequestUriConfig
import eu.europa.ec.commonfeature.config.toDomainConfig
import eu.europa.ec.commonfeature.ui.request.model.RequestCombinationUi
import eu.europa.ec.commonfeature.ui.request.transformer.RequestTransformer
import eu.europa.ec.corelogic.controller.TransferEventPartialState
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.controller.WalletCorePresentationController
import eu.europa.ec.corelogic.model.ClaimItemId
import eu.europa.ec.corelogic.model.ClaimPathDomain
import eu.europa.ec.corelogic.model.ClaimType
import eu.europa.ec.corelogic.model.PresentationCombinationDomain
import eu.europa.ec.corelogic.model.PresentationSelectionDomain
import eu.europa.ec.corelogic.model.PresentationTransactionDataDomain
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockTransactionDataStrings
import eu.europa.ec.testfeature.util.StringResourceProviderMocker.mockTransformToUiItemsStrings
import eu.europa.ec.testfeature.util.getMockedMdlWithBasicFields
import eu.europa.ec.testfeature.util.getMockedPidWithBasicFields
import eu.europa.ec.testfeature.util.mockedDefaultLocale
import eu.europa.ec.testfeature.util.mockedExceptionWithMessage
import eu.europa.ec.testfeature.util.mockedExceptionWithNoMessage
import eu.europa.ec.testfeature.util.mockedGenericErrorMessage
import eu.europa.ec.testfeature.util.mockedMdocMdlNameSpace
import eu.europa.ec.testfeature.util.mockedNonSelectableClaims
import eu.europa.ec.testfeature.util.mockedPidDocName
import eu.europa.ec.testfeature.util.mockedPlainFailureMessage
import eu.europa.ec.testfeature.util.mockedRelyingPartyDomain
import eu.europa.ec.testfeature.util.mockedRequestCollapsedSupportingText
import eu.europa.ec.testfeature.util.mockedRequestNoClaimsSupportingText
import eu.europa.ec.testfeature.util.mockedSelectableClaims
import eu.europa.ec.testfeature.util.mockedTransactionDataApproval
import eu.europa.ec.testfeature.util.mockedTransactionQueryId
import eu.europa.ec.testfeature.util.mockedUserImageClaimKeys
import eu.europa.ec.testfeature.util.mockedUuid
import eu.europa.ec.testfeature.util.mockedValidMdlWithBasicFieldsRequestMatch
import eu.europa.ec.testfeature.util.mockedValidPidWithBasicFieldsRequestMatch
import eu.europa.ec.testlogic.extension.expectNoEvents
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.extension.toFlow
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.config.ConfigUILogic
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.shareIn
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.net.URI

class TestPresentationRequestInteractor {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var configUILogic: ConfigUILogic

    @Mock
    private lateinit var walletCorePresentationController: WalletCorePresentationController

    @Mock
    private lateinit var walletCoreDocumentsController: WalletCoreDocumentsController

    @Mock
    private lateinit var uuidProvider: UuidProvider

    private lateinit var interactor: PresentationRequestInteractor

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(configUILogic.userImageClaimKeys).thenReturn(mockedUserImageClaimKeys)

        interactor = PresentationRequestInteractorImpl(
            resourceProvider = resourceProvider,
            walletCorePresentationController = walletCorePresentationController,
            walletCoreDocumentsController = walletCoreDocumentsController,
            uuidProvider = uuidProvider,
            configUILogic = configUILogic,
            dispatcher = coroutineRule.testDispatcher,
        )

        whenever(resourceProvider.genericErrorMessage()).thenReturn(mockedGenericErrorMessage)
        mockRequestAllowsClaimSelection(response = mockedSelectableClaims)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region getRequestDocuments

    // Case 1:
    // 1. walletCorePresentationController.events emits:
    // TransferEventPartialState.Disconnected.

    // Case 1 Expected Result:
    // PresentationRequestInteractorPartialState.Disconnect
    @Test
    fun `Given Case 1, When getRequestDocuments is called, Then Case 1 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.Disconnected
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                val expectedResult = PresentationRequestInteractorPartialState.Disconnect

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 2:
    // walletCorePresentationController.events emits:
    // TransferEventPartialState.RequestReceived, with:
    // 1. an empty list of RequestDocument items
    // 2. a relying party

    // Case 2 Expected Result:
    // PresentationRequestInteractorPartialState.NoData, with:
    // 1. the same relying party.
    @Test
    fun `Given Case 2, When getRequestDocuments is called, Then Case 2 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = emptyList(),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                val expectedResult = PresentationRequestInteractorPartialState.NoData(
                    relyingParty = mockedRelyingPartyDomain,
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 3:
    // walletCorePresentationController.events emits:
    // TransferEventPartialState.Error, with:
    // 1. an error message

    // Case 3 Expected Result:
    // PresentationRequestInteractorPartialState.Failure with the same error message
    @Test
    fun `Given Case 3, When getRequestDocuments is called, Then Case 3 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.Error(
                    error = mockedPlainFailureMessage
                )
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                val expectedResult = PresentationRequestInteractorPartialState.Failure(
                    error = mockedPlainFailureMessage
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 4:
    // 1. walletCorePresentationController.events emits:
    // TransferEventPartialState.RequestReceived, with:
    // 1. a list of RequestDocument items
    // 2. a relying party
    // and 2. walletCoreDocumentsController getAllIssuedDocuments throws an exception

    // Case 4 Expected Result:
    // PresentationRequestInteractorPartialState.Failure with the generic error message
    @Test
    fun `Given Case 4, When getRequestDocuments is called, Then Case 4 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(mockedValidMdlWithBasicFieldsRequestMatch)
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )
            whenever(walletCoreDocumentsController.getAllIssuedDocuments())
                .thenThrow(mockedExceptionWithNoMessage)

            // When
            interactor.getRequestDocuments().runFlowTest {
                val expectedResult =
                    PresentationRequestInteractorPartialState.Failure(error = mockedGenericErrorMessage)

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 5:
    // walletCorePresentationController.events emits:
    // TransferEventPartialState.RequestReceived, with:
    // 1. a list of a PID RequestDocument and a mDL RequestDocument
    // 2. a relying party.

    // Case 5 Expected Result:
    // PresentationRequestInteractorPartialState.Success state, with:
    // 1. a list with the transformed basic fields to RequestDocumentsUi items,
    // 2. the same relying party.
    @Test
    fun `Given Case 5, When getRequestDocuments is called, Then Case 5 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedPidWithBasicFields = getMockedPidWithBasicFields()
            val mockedMdlWithBasicFields = getMockedMdlWithBasicFields()
            mockGetAllIssuedDocumentsCall(
                response = listOf(
                    mockedPidWithBasicFields,
                    mockedMdlWithBasicFields
                )
            )
            mockIsDocumentRevoked(isRevoked = false)
            mockTransformToUiItemsStrings(
                resourceProvider = resourceProvider,
            )
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(
                                mockedValidPidWithBasicFieldsRequestMatch,
                                mockedValidMdlWithBasicFieldsRequestMatch
                            )
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments()
                .runFlowTest {
                    val requestDataUi = RequestTransformer.transformToDomainItems(
                        storageDocuments = listOf(
                            mockedPidWithBasicFields,
                            mockedMdlWithBasicFields
                        ),
                        requestMatchesDomain = listOf(
                            mockedValidPidWithBasicFieldsRequestMatch,
                            mockedValidMdlWithBasicFieldsRequestMatch
                        ),
                        resourceProvider = resourceProvider,
                        locale = mockedDefaultLocale,
                    )

                    val expectedResult = PresentationRequestInteractorPartialState.Success(
                        relyingParty = mockedRelyingPartyDomain,
                        combinationsUi = listOf(
                            RequestCombinationUi(
                                transactionData = null,
                                documents = RequestTransformer.transformToUiItems(
                                    documentsDomain = requestDataUi.getOrThrow(),
                                    resourceProvider = resourceProvider,
                                    claimsAreSelectable = mockedSelectableClaims,
                                    userImageClaimKeys = mockedUserImageClaimKeys,
                                    locale = mockedDefaultLocale,
                                ),
                                matches = listOf(
                                    mockedValidPidWithBasicFieldsRequestMatch,
                                    mockedValidMdlWithBasicFieldsRequestMatch,
                                ),
                            )
                        ),
                        claimsAreSelectable = mockedSelectableClaims,
                    )

                    // Then
                    assertEquals(
                        expectedResult,
                        awaitItem()
                    )
                }
        }

    // Case 6:
    // 1. walletCorePresentationController.events emits:
    // TransferEventPartialState.RequestReceived, with:
    // 1. a list of RequestDocument items
    // 2. a relying party
    // and 2. walletCoreDocumentsController getAllIssuedDocuments throws an exception with message

    // Case 6 Expected Result:
    // PresentationRequestInteractorPartialState.Failure with the same exception message
    @Test
    fun `Given Case 6, When getRequestDocuments is called, Then Case 6 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(mockedValidMdlWithBasicFieldsRequestMatch)
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )
            whenever(walletCoreDocumentsController.getAllIssuedDocuments())
                .thenThrow(mockedExceptionWithMessage)

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                val expectedResult = PresentationRequestInteractorPartialState.Failure(
                    error = mockedExceptionWithMessage.localizedMessage!!
                )
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 7:
    // 1. walletCorePresentationController.events emits an event that we do not want to react to, i.e:
    // TransferEventPartialState
    //  .Connected, or
    //  .Connecting, or
    //  .QrEngagementReady, or
    //  .Redirect, or
    //  .ResponseSent

    // Case 7 Expected Result is that no events are emitted
    @Test
    fun `Given Case 7, When getRequestDocuments is called, Then Case 7 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            mockEmissionOfIntentionallyNotHandledEvents()

            // When
            interactor.getRequestDocuments()

                // Then
                .expectNoEvents()
        }
    }

    // Case 8:
    // walletCorePresentationController.events emits:
    // TransferEventPartialState.Connecting

    // Case 8 Expected Result is that no events are emitted
    @Test
    fun `Given Case 8, When getRequestDocuments is called, Then Case 8 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.Connecting
            )

            // Then
            interactor.getRequestDocuments().expectNoEvents()
        }

    // Case 9:
    // RequestReceived with non-empty combinations, but every issued document is revoked, so all
    // combinations end up empty and the interactor falls through to NoData.

    // Case 9 Expected Result:
    // PresentationRequestInteractorPartialState.NoData with the relying party.
    @Test
    fun `Given Case 9, When getRequestDocuments is called and all docs are revoked, Then NoData is returned`() =
        coroutineRule.runTest {
            // Given
            val mockedPidWithBasicFields = getMockedPidWithBasicFields()
            mockGetAllIssuedDocumentsCall(response = listOf(mockedPidWithBasicFields))
            mockIsDocumentRevoked(isRevoked = true)
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(mockedValidPidWithBasicFieldsRequestMatch)
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(
                    PresentationRequestInteractorPartialState.NoData(
                        relyingParty = mockedRelyingPartyDomain,
                    ),
                    awaitItem()
                )
            }
        }

    // Case 10:
    // A Disconnected event (emitted via a shared flow) maps to Disconnect.
    @Test
    fun `Given Case 10, When getRequestDocuments emits Disconnected via shareIn, Then Disconnect is mapped`() {
        coroutineRule.runTest {
            // Given
            whenever(walletCorePresentationController.events).thenReturn(
                kotlinx.coroutines.flow.flow {
                    emit(TransferEventPartialState.Disconnected)
                }.shareIn(coroutineRule.testScope, SharingStarted.Lazily, 1)
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(PresentationRequestInteractorPartialState.Disconnect, awaitItem())
            }
        }
    }

    // Case 11:
    // A not-handled event (Connecting) followed by Disconnected still maps to Disconnect.
    @Test
    fun `Given Case 11, When getRequestDocuments emits a not-handled event then Disconnected, Then Disconnect is mapped after else-null`() {
        coroutineRule.runTest {
            // Given
            whenever(walletCorePresentationController.events).thenReturn(
                kotlinx.coroutines.flow.flow {
                    emit(TransferEventPartialState.Connecting)
                    emit(TransferEventPartialState.Disconnected)
                }.shareIn(coroutineRule.testScope, SharingStarted.Lazily, 2)
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(PresentationRequestInteractorPartialState.Disconnect, awaitItem())
            }
        }
    }

    // Case 12:
    // RequestReceived with one combination holding two matches (PID + mDL); only the PID is
    // revoked, so the revoked match is dropped and the non-revoked one survives.

    // Case 12 Expected Result:
    // PresentationRequestInteractorPartialState.Success with a single combination whose only
    // item is the mDL.
    @Test
    fun `Given Case 12, When getRequestDocuments is called and one of two documents is revoked, Then only the non-revoked document survives`() =
        coroutineRule.runTest {
            // Given
            val mockedPidWithBasicFields = getMockedPidWithBasicFields()
            val mockedMdlWithBasicFields = getMockedMdlWithBasicFields()
            mockGetAllIssuedDocumentsCall(
                response = listOf(
                    mockedPidWithBasicFields,
                    mockedMdlWithBasicFields
                )
            )
            mockIsDocumentRevoked(revokedIds = setOf(mockedPidWithBasicFields.id))
            mockTransformToUiItemsStrings(
                resourceProvider = resourceProvider,
            )
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(
                                mockedValidPidWithBasicFieldsRequestMatch,
                                mockedValidMdlWithBasicFieldsRequestMatch
                            )
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments()
                .runFlowTest {
                    val survivingDomainItems = RequestTransformer.transformToDomainItems(
                        storageDocuments = listOf(
                            mockedPidWithBasicFields,
                            mockedMdlWithBasicFields
                        ),
                        requestMatchesDomain = listOf(mockedValidMdlWithBasicFieldsRequestMatch),
                        resourceProvider = resourceProvider,
                        locale = mockedDefaultLocale,
                    )

                    val expectedResult = PresentationRequestInteractorPartialState.Success(
                        relyingParty = mockedRelyingPartyDomain,
                        combinationsUi = listOf(
                            RequestCombinationUi(
                                transactionData = null,
                                documents = RequestTransformer.transformToUiItems(
                                    documentsDomain = survivingDomainItems.getOrThrow(),
                                    resourceProvider = resourceProvider,
                                    claimsAreSelectable = mockedSelectableClaims,
                                    userImageClaimKeys = mockedUserImageClaimKeys,
                                    locale = mockedDefaultLocale,
                                ),
                                matches = listOf(mockedValidMdlWithBasicFieldsRequestMatch),
                            )
                        ),
                        claimsAreSelectable = mockedSelectableClaims,
                    )

                    // Then
                    assertEquals(
                        expectedResult,
                        awaitItem()
                    )
                }
        }

    /**
     * A DCQL request with two queries in one option (PID for `query_0`, mDL for `query_1`) whose
     * PID is revoked. Dropping it would leave `query_0` with no match, which Wallet Core refuses on
     * Share, so the option is not offered and, being the only one, the request has no data to show.
     */
    @Test
    fun `Given a revoked document that leaves a query with no match, When getRequestDocuments is called, Then that option is not offered`() =
        coroutineRule.runTest {
            // Given
            val pid = getMockedPidWithBasicFields()
            val mdl = getMockedMdlWithBasicFields()
            mockGetAllIssuedDocumentsCall(response = listOf(pid, mdl))
            mockIsDocumentRevoked(revokedIds = setOf(pid.id))
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(
                                mockedValidPidWithBasicFieldsRequestMatch.copy(queryId = "query_0"),
                                mockedValidMdlWithBasicFieldsRequestMatch.copy(queryId = "query_1"),
                            )
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(
                    PresentationRequestInteractorPartialState.NoData(
                        relyingParty = mockedRelyingPartyDomain,
                    ),
                    awaitItem()
                )
            }
        }

    /**
     * The same option as above, next to the option Wallet Core adds when `query_0`'s credential set
     * is optional (the mDL alone). The option that lost `query_0` is not offered; the other one is.
     */
    @Test
    fun `Given a revoked document that leaves a query with no match and another option without that query, When getRequestDocuments is called, Then only the other option is offered`() =
        coroutineRule.runTest {
            // Given
            val pid = getMockedPidWithBasicFields()
            val mdl = getMockedMdlWithBasicFields()
            val mdlMatch = mockedValidMdlWithBasicFieldsRequestMatch.copy(queryId = "query_1")
            mockGetAllIssuedDocumentsCall(response = listOf(pid, mdl))
            mockIsDocumentRevoked(revokedIds = setOf(pid.id))
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(
                                mockedValidPidWithBasicFieldsRequestMatch.copy(queryId = "query_0"),
                                mdlMatch,
                            )
                        ),
                        PresentationCombinationDomain(matches = listOf(mdlMatch)),
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                val domainItems = RequestTransformer.transformToDomainItems(
                    storageDocuments = listOf(pid, mdl),
                    requestMatchesDomain = listOf(mdlMatch),
                    resourceProvider = resourceProvider,
                    locale = mockedDefaultLocale,
                )
                val expectedResult = PresentationRequestInteractorPartialState.Success(
                    relyingParty = mockedRelyingPartyDomain,
                    combinationsUi = listOf(
                        RequestCombinationUi(
                            transactionData = null,
                            documents = RequestTransformer.transformToUiItems(
                                documentsDomain = domainItems.getOrThrow(),
                                resourceProvider = resourceProvider,
                                claimsAreSelectable = mockedSelectableClaims,
                                userImageClaimKeys = mockedUserImageClaimKeys,
                                locale = mockedDefaultLocale,
                            ),
                            matches = listOf(mdlMatch),
                        )
                    ),
                    claimsAreSelectable = mockedSelectableClaims,
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    /**
     * Two candidates of one `multiple: true` query (`query_0`), one of them revoked. The query
     * keeps a match, so the option is offered without the revoked document, as before.
     */
    @Test
    fun `Given a multiple query with one revoked candidate, When getRequestDocuments is called, Then the option is offered without it`() =
        coroutineRule.runTest {
            // Given
            val pid = getMockedPidWithBasicFields()
            val mdl = getMockedMdlWithBasicFields()
            val keptMatch = mockedValidMdlWithBasicFieldsRequestMatch.copy(queryId = "query_0")
            mockGetAllIssuedDocumentsCall(response = listOf(pid, mdl))
            mockIsDocumentRevoked(revokedIds = setOf(pid.id))
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(
                                mockedValidPidWithBasicFieldsRequestMatch.copy(queryId = "query_0"),
                                keptMatch,
                            )
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                val domainItems = RequestTransformer.transformToDomainItems(
                    storageDocuments = listOf(pid, mdl),
                    requestMatchesDomain = listOf(keptMatch),
                    resourceProvider = resourceProvider,
                    locale = mockedDefaultLocale,
                )
                val expectedResult = PresentationRequestInteractorPartialState.Success(
                    relyingParty = mockedRelyingPartyDomain,
                    combinationsUi = listOf(
                        RequestCombinationUi(
                            transactionData = null,
                            documents = RequestTransformer.transformToUiItems(
                                documentsDomain = domainItems.getOrThrow(),
                                resourceProvider = resourceProvider,
                                claimsAreSelectable = mockedSelectableClaims,
                                userImageClaimKeys = mockedUserImageClaimKeys,
                                locale = mockedDefaultLocale,
                            ),
                            matches = listOf(keptMatch),
                        )
                    ),
                    claimsAreSelectable = mockedSelectableClaims,
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    /**
     * A DCQL request that names only the type of a document. The document is offered without data:
     * its card says that no details are requested and does not open.
     */
    @Test
    fun `Given a request without claims, When getRequestDocuments is called, Then the document is offered without details`() =
        coroutineRule.runTest {
            // Given
            mockRequestAllowsClaimSelection(response = mockedNonSelectableClaims)
            mockGetAllIssuedDocumentsCall(response = listOf(getMockedPidWithBasicFields()))
            mockIsDocumentRevoked(isRevoked = false)
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            val match = mockedValidPidWithBasicFieldsRequestMatch.copy(
                queryId = "query_0",
                requestedClaims = emptyList(),
            )
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(matches = listOf(match))
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                val result = awaitItem() as PresentationRequestInteractorPartialState.Success
                val document = result.combinationsUi.single().documents.single()
                assertEquals(
                    ListItemDataUi(
                        itemId = ClaimItemId.DocumentHeader(
                            docId = match.documentId,
                            queryId = "query_0",
                        ).encode(),
                        mainContentData = ListItemMainContentDataUi.Text(text = mockedPidDocName),
                        supportingContentData = ListItemSupportingContentDataUi.Text(
                            text = mockedRequestNoClaimsSupportingText,
                        ),
                    ),
                    document.headerUi.header,
                )
                assertTrue(document.headerUi.nestedItems.isEmpty())
            }
        }

    /**
     * A DCQL request with two queries in one option: the PID's claims for `query_0` and only the
     * type of an mDL for `query_1`. Both documents are offered.
     */
    @Test
    fun `Given one query with claims and one without, When getRequestDocuments is called, Then both documents are offered`() =
        coroutineRule.runTest {
            // Given
            mockRequestAllowsClaimSelection(response = mockedNonSelectableClaims)
            val pid = getMockedPidWithBasicFields()
            val mdl = getMockedMdlWithBasicFields()
            mockGetAllIssuedDocumentsCall(response = listOf(pid, mdl))
            mockIsDocumentRevoked(isRevoked = false)
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(
                                mockedValidPidWithBasicFieldsRequestMatch.copy(queryId = "query_0"),
                                mockedValidMdlWithBasicFieldsRequestMatch.copy(
                                    queryId = "query_1",
                                    requestedClaims = emptyList(),
                                ),
                            )
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                val result = awaitItem() as PresentationRequestInteractorPartialState.Success
                val documents = result.combinationsUi.single().documents
                assertEquals(listOf(pid.id, mdl.id), documents.map { it.domainPayload.docId })
                assertEquals(
                    listOf(
                        mockedRequestCollapsedSupportingText,
                        mockedRequestNoClaimsSupportingText,
                    ),
                    documents.map { it.headerUi.header.supportingContentData }
                        .filterIsInstance<ListItemSupportingContentDataUi.Text>()
                        .map { it.text },
                )
            }
        }

    /**
     * Where the user selects the claims, as on an ISO website request, a document without claims
     * leaves nothing to select, so there is nothing to offer.
     */
    @Test
    fun `Given selectable claims and a request without claims, When getRequestDocuments is called, Then NoData is returned`() =
        coroutineRule.runTest {
            // Given
            mockRequestAllowsClaimSelection(response = mockedSelectableClaims)
            mockGetAllIssuedDocumentsCall(response = listOf(getMockedPidWithBasicFields()))
            mockIsDocumentRevoked(isRevoked = false)
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(
                                mockedValidPidWithBasicFieldsRequestMatch.copy(
                                    requestedClaims = emptyList(),
                                )
                            )
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(
                    PresentationRequestInteractorPartialState.NoData(
                        relyingParty = mockedRelyingPartyDomain,
                    ),
                    awaitItem(),
                )
            }
        }

    /**
     * A revoked document is not offered either when the request names only its type.
     */
    @Test
    fun `Given a request without claims and a revoked document, When getRequestDocuments is called, Then NoData is returned`() =
        coroutineRule.runTest {
            // Given
            mockRequestAllowsClaimSelection(response = mockedNonSelectableClaims)
            mockGetAllIssuedDocumentsCall(response = listOf(getMockedPidWithBasicFields()))
            mockIsDocumentRevoked(isRevoked = true)
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(
                                mockedValidPidWithBasicFieldsRequestMatch.copy(
                                    requestedClaims = emptyList(),
                                )
                            )
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(
                    PresentationRequestInteractorPartialState.NoData(
                        relyingParty = mockedRelyingPartyDomain,
                    ),
                    awaitItem(),
                )
            }
        }

    /**
     * A DCQL request with two queries in one option: the PID's claims for `query_0` and an mDL for
     * `query_1` whose requested claim it does not have. The consent screen cannot show the mDL, so
     * the selection would leave `query_1` out, which Wallet Core refuses on Share; the option is
     * not offered.
     */
    @Test
    fun `Given a query whose only match cannot be shown, When getRequestDocuments is called, Then that option is not offered`() =
        coroutineRule.runTest {
            // Given
            mockRequestAllowsClaimSelection(response = mockedNonSelectableClaims)
            val pid = getMockedPidWithBasicFields()
            val mdl = getMockedMdlWithBasicFields()
            mockGetAllIssuedDocumentsCall(response = listOf(pid, mdl))
            mockIsDocumentRevoked(isRevoked = false)
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(
                                mockedValidPidWithBasicFieldsRequestMatch.copy(queryId = "query_0"),
                                mockedValidMdlWithBasicFieldsRequestMatch.copy(
                                    queryId = "query_1",
                                    requestedClaims = listOf(mockedUnknownClaimPath),
                                ),
                            )
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(
                    PresentationRequestInteractorPartialState.NoData(
                        relyingParty = mockedRelyingPartyDomain,
                    ),
                    awaitItem()
                )
            }
        }

    /**
     * A DCQL request with two queries in one option: a PID for `query_0` that carries transaction
     * data and an mDL for `query_1`. The PID is revoked, so the option loses `query_0` and the
     * transaction data with it. The transaction-data check runs before such an option is dropped,
     * so the request is declined, not reported as having no data.
     */
    @Test
    fun `Given transaction data on a revoked document that leaves its query with no match, When getRequestDocuments is called, Then the request is declined`() =
        coroutineRule.runTest {
            // Given
            val pid = getMockedPidWithBasicFields()
            val mdl = getMockedMdlWithBasicFields()
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockTransactionDataStrings(resourceProvider = resourceProvider)
            mockDeclineString()
            whenever(uuidProvider.provideUuid()).thenReturn(mockedUuid)
            mockGetAllIssuedDocumentsCall(response = listOf(pid, mdl))
            mockIsDocumentRevoked(revokedIds = setOf(pid.id))
            val matches = listOf(
                mockedValidPidWithBasicFieldsRequestMatch.copy(
                    queryId = "query_0",
                    transactionData = listOf(mockedTransactionDataApproval),
                ),
                mockedValidMdlWithBasicFieldsRequestMatch.copy(queryId = "query_1"),
            )
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(PresentationCombinationDomain(matches = matches)),
                    relyingParty = mockedRelyingPartyDomain,
                ),
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(
                    PresentationRequestInteractorPartialState.Declined(
                        relyingParty = mockedRelyingPartyDomain,
                        reason = mockedDeclineMessage,
                    ),
                    awaitItem(),
                )
            }
        }

    // Case 13:
    // 1. walletCorePresentationController.events emits RequestReceived with a single PID, and
    //    the controller derives requestAllowsClaimSelection = false (an OpenID4VP request).

    // Case 13 Expected Result:
    // PresentationRequestInteractorPartialState.Success with claimsAreSelectable = false and a
    // combination whose leaves are read-only, reflecting OpenID4VP's all-or-nothing disclosure.
    @Test
    fun `Given an OpenID4VP request, When getRequestDocuments is called, Then claims are not selectable`() =
        coroutineRule.runTest {
            // Given
            val mockedPidWithBasicFields = getMockedPidWithBasicFields()
            mockGetAllIssuedDocumentsCall(response = listOf(mockedPidWithBasicFields))
            mockIsDocumentRevoked(isRevoked = false)
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(
                            matches = listOf(mockedValidPidWithBasicFieldsRequestMatch)
                        )
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                )
            )
            mockRequestAllowsClaimSelection(response = mockedNonSelectableClaims)

            // When
            interactor.getRequestDocuments().runFlowTest {
                val domainItems = RequestTransformer.transformToDomainItems(
                    storageDocuments = listOf(mockedPidWithBasicFields),
                    requestMatchesDomain = listOf(mockedValidPidWithBasicFieldsRequestMatch),
                    resourceProvider = resourceProvider,
                    locale = mockedDefaultLocale,
                )

                val expectedResult = PresentationRequestInteractorPartialState.Success(
                    relyingParty = mockedRelyingPartyDomain,
                    combinationsUi = listOf(
                        RequestCombinationUi(
                            transactionData = null,
                            documents = RequestTransformer.transformToUiItems(
                                documentsDomain = domainItems.getOrThrow(),
                                resourceProvider = resourceProvider,
                                claimsAreSelectable = mockedNonSelectableClaims,
                                userImageClaimKeys = mockedUserImageClaimKeys,
                                locale = mockedDefaultLocale,
                            ),
                            matches = listOf(mockedValidPidWithBasicFieldsRequestMatch),
                        )
                    ),
                    claimsAreSelectable = mockedNonSelectableClaims,
                )

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 14:
    // 1. walletCorePresentationController.events emits:
    // TransferEventPartialState.VerifierNotTrusted.

    // Case 14 Expected Result:
    // PresentationRequestInteractorPartialState.VerifierNotTrusted
    @Test
    fun `Given Case 14, When getRequestDocuments is called, Then Case 14 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.VerifierNotTrusted
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                val expectedResult = PresentationRequestInteractorPartialState.VerifierNotTrusted

                // Then
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Constructor default
    // the null-controller default: construction must not trigger the lazy Koin lookup
    @Test
    fun `Given no walletCorePresentationController, When the interactor is constructed, Then the default presentation scope id is used`() {
        // When
        val newInteractor = PresentationRequestInteractorImpl(
            resourceProvider = resourceProvider,
            uuidProvider = uuidProvider,
            walletCoreDocumentsController = walletCoreDocumentsController,
            configUILogic = configUILogic,
            dispatcher = coroutineRule.testDispatcher,
        )

        // Then
        assertEquals("DefaultPresentationScopeId", newInteractor.presentationScopeId)
    }

    /**
     * Case 15: a revoked PID without transaction data, and a valid mDL that carries it, both
     * candidates of the same query, so the option is still offered without the PID. Only the mDL
     * contributes transaction rows, in an expanded section, without RP origin or identifier.
     */
    @Test
    fun `Given Case 15, When getRequestDocuments is called, Then Case 15 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            val pid = getMockedPidWithBasicFields()
            val mdl = getMockedMdlWithBasicFields()
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockTransactionDataStrings(resourceProvider = resourceProvider)
            whenever(uuidProvider.provideUuid()).thenReturn(mockedUuid)
            mockGetAllIssuedDocumentsCall(response = listOf(pid, mdl))
            mockIsDocumentRevoked(revokedIds = setOf(pid.id))
            val matches = listOf(
                mockedValidPidWithBasicFieldsRequestMatch.copy(queryId = mockedTransactionQueryId),
                mockedValidMdlWithBasicFieldsRequestMatch.copy(
                    queryId = mockedTransactionQueryId,
                    transactionData = listOf(mockedTransactionDataApproval),
                ),
            )
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(PresentationCombinationDomain(matches = matches)),
                    relyingParty = mockedRelyingPartyDomain,
                ),
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                val result = awaitItem() as PresentationRequestInteractorPartialState.Success
                val combination = result.combinationsUi.single()
                assertEquals(
                    listOf(mdl.id),
                    combination.documents.map { document -> document.domainPayload.docId })
                val section = combination.transactionData!!
                val rows = section.details.nestedItems.map { item -> item.header }
                assertEquals(true, section.details.isExpanded)
                assertEquals(
                    listOf("1"),
                    rows.filter { row -> row.overlineText == "Number of signatures" }
                        .map { row -> (row.mainContentData as ListItemMainContentDataUi.Text).text },
                )
                assertEquals(
                    emptyList<String>(),
                    rows.filter { row -> row.overlineText == "RP origin" }
                        .map { row -> (row.mainContentData as ListItemMainContentDataUi.Text).text },
                )
                assertEquals(
                    emptyList<String>(),
                    rows.filter { row -> row.overlineText == "RP identifier" }
                        .map { row -> (row.mainContentData as ListItemMainContentDataUi.Text).text },
                )
                assertEquals(
                    listOf(mockedTransactionQueryId),
                    rows.filter { row -> row.overlineText == "Requested credentials" }
                        .map { row -> (row.mainContentData as ListItemMainContentDataUi.Text).text },
                )
            }
        }

    /**
     * The revoked PID is left off the screen, and its transaction data with it, so the user would
     * sign without seeing it; the request is declined instead, as on iOS.
     */
    @Test
    fun `Given transaction data bound to a revoked document, When getRequestDocuments is called, Then the request is declined`() =
        coroutineRule.runTest {
            // Given
            val pid = getMockedPidWithBasicFields()
            val mdl = getMockedMdlWithBasicFields()
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockTransactionDataStrings(resourceProvider = resourceProvider)
            mockDeclineString()
            whenever(uuidProvider.provideUuid()).thenReturn(mockedUuid)
            mockGetAllIssuedDocumentsCall(response = listOf(pid, mdl))
            mockIsDocumentRevoked(revokedIds = setOf(pid.id))
            val matches = listOf(
                mockedValidPidWithBasicFieldsRequestMatch.copy(
                    transactionData = listOf(mockedTransactionDataApproval),
                ),
                mockedValidMdlWithBasicFieldsRequestMatch.copy(
                    queryId = mockedTransactionQueryId,
                    transactionData = listOf(mockedTransactionDataApproval),
                ),
            )
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(PresentationCombinationDomain(matches = matches)),
                    relyingParty = mockedRelyingPartyDomain,
                ),
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(
                    PresentationRequestInteractorPartialState.Declined(
                        relyingParty = mockedRelyingPartyDomain,
                        reason = mockedDeclineMessage,
                    ),
                    awaitItem(),
                )
            }
        }

    /**
     * Two documents of a query that accepts several, and only the revoked one carries transaction
     * data. Nothing on the screen would show it, so the request is declined.
     */
    @Test
    fun `Given transaction data only on the revoked document of a query, When getRequestDocuments is called, Then the request is declined`() =
        coroutineRule.runTest {
            // Given
            val pid = getMockedPidWithBasicFields()
            val mdl = getMockedMdlWithBasicFields()
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockDeclineString()
            mockGetAllIssuedDocumentsCall(response = listOf(pid, mdl))
            mockIsDocumentRevoked(revokedIds = setOf(pid.id))
            val matches = listOf(
                mockedValidPidWithBasicFieldsRequestMatch.copy(
                    transactionData = listOf(mockedTransactionDataApproval),
                ),
                mockedValidMdlWithBasicFieldsRequestMatch,
            ).map { it.copy(queryId = mockedTransactionQueryId, allowsMultiple = true) }
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(PresentationCombinationDomain(matches = matches)),
                    relyingParty = mockedRelyingPartyDomain,
                ),
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(
                    PresentationRequestInteractorPartialState.Declined(
                        relyingParty = mockedRelyingPartyDomain,
                        reason = mockedDeclineMessage,
                    ),
                    awaitItem(),
                )
            }
        }

    /**
     * Two documents of a query that accepts several carry the same transaction data, and one of
     * them is revoked. The other shows and authorizes it, so the request is offered without the
     * revoked document.
     */
    @Test
    fun `Given transaction data on a revoked and a valid document of one query, When getRequestDocuments is called, Then the valid one is offered`() =
        coroutineRule.runTest {
            // Given
            val pid = getMockedPidWithBasicFields()
            val mdl = getMockedMdlWithBasicFields()
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockTransactionDataStrings(resourceProvider = resourceProvider)
            mockDeclineString()
            whenever(uuidProvider.provideUuid()).thenReturn(mockedUuid)
            mockGetAllIssuedDocumentsCall(response = listOf(pid, mdl))
            mockIsDocumentRevoked(revokedIds = setOf(pid.id))
            val matches = listOf(
                mockedValidPidWithBasicFieldsRequestMatch,
                mockedValidMdlWithBasicFieldsRequestMatch,
            ).map { match ->
                match.copy(
                    queryId = mockedTransactionQueryId,
                    allowsMultiple = true,
                    transactionData = listOf(mockedTransactionDataApproval),
                )
            }
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(PresentationCombinationDomain(matches = matches)),
                    relyingParty = mockedRelyingPartyDomain,
                ),
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                val result = awaitItem() as PresentationRequestInteractorPartialState.Success
                val shown = result.combinationsUi.single()
                assertEquals(listOf(mdl.id), shown.documents.map { it.domainPayload.docId })
                assertNotNull(shown.transactionData)
            }
        }

    /**
     * The PID matches two queries; the one that asks for a claim it does not have is not shown, so
     * the transaction data it carries would not be displayed. The check is per match, as the
     * selection is.
     */
    @Test
    fun `Given transaction data on a match that is not shown, When getRequestDocuments is called, Then the request is declined`() =
        coroutineRule.runTest {
            // Given
            mockRequestAllowsClaimSelection(response = mockedNonSelectableClaims)
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockTransactionDataStrings(resourceProvider = resourceProvider)
            mockDeclineString()
            whenever(uuidProvider.provideUuid()).thenReturn(mockedUuid)
            mockGetAllIssuedDocumentsCall(response = listOf(getMockedPidWithBasicFields()))
            mockIsDocumentRevoked(isRevoked = false)
            val matches = listOf(
                mockedValidPidWithBasicFieldsRequestMatch,
                mockedValidPidWithBasicFieldsRequestMatch.copy(
                    queryId = mockedTransactionQueryId,
                    requestedClaims = listOf(mockedUnknownClaimPath),
                    transactionData = listOf(mockedTransactionDataApproval),
                ),
            )
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(PresentationCombinationDomain(matches = matches)),
                    relyingParty = mockedRelyingPartyDomain,
                ),
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(
                    PresentationRequestInteractorPartialState.Declined(
                        relyingParty = mockedRelyingPartyDomain,
                        reason = mockedDeclineMessage,
                    ),
                    awaitItem(),
                )
            }
        }

    /**
     * Wallet Core passes a transaction-data type the app does not know through unparsed, so the
     * screen could only say that its details are unavailable; the request is declined instead.
     */
    @Test
    fun `Given transaction data that cannot be read, When getRequestDocuments is called, Then the request is declined`() =
        coroutineRule.runTest {
            // Given
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockTransactionDataStrings(resourceProvider = resourceProvider)
            mockDeclineString()
            whenever(uuidProvider.provideUuid()).thenReturn(mockedUuid)
            mockGetAllIssuedDocumentsCall(response = listOf(getMockedPidWithBasicFields()))
            mockIsDocumentRevoked(isRevoked = false)
            val match = mockedValidPidWithBasicFieldsRequestMatch.copy(
                transactionData = listOf(PresentationTransactionDataDomain.Unavailable),
            )
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(
                        PresentationCombinationDomain(matches = listOf(match))
                    ),
                    relyingParty = mockedRelyingPartyDomain,
                ),
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(
                    PresentationRequestInteractorPartialState.Declined(
                        relyingParty = mockedRelyingPartyDomain,
                        reason = mockedDeclineMessage,
                    ),
                    awaitItem(),
                )
            }
        }

    // Case 16:
    // 1. A match has transaction data but no requested claims.
    //
    // Case 16 Expected Result:
    // The document is offered without details, together with its transaction data.
    @Test
    fun `Given Case 16, When getRequestDocuments is called, Then Case 16 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockRequestAllowsClaimSelection(response = mockedNonSelectableClaims)
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockTransactionDataStrings(resourceProvider = resourceProvider)
            whenever(uuidProvider.provideUuid()).thenReturn(mockedUuid)
            mockGetAllIssuedDocumentsCall(response = listOf(getMockedPidWithBasicFields()))
            mockIsDocumentRevoked(isRevoked = false)
            val match = mockedValidPidWithBasicFieldsRequestMatch.copy(
                requestedClaims = emptyList(),
                transactionData = listOf(mockedTransactionDataApproval),
            )
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
                    relyingParty = mockedRelyingPartyDomain,
                ),
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                val result = awaitItem() as PresentationRequestInteractorPartialState.Success
                val shown = result.combinationsUi.single()
                assertEquals(
                    listOf(match.documentId),
                    shown.documents.map { it.domainPayload.docId },
                )
                assertNotNull(shown.transactionData)
            }
        }

    // Case 17:
    // 1. Resolving a transaction field label throws.
    //
    // Case 17 Expected Result:
    // The interactor's existing safeAsync boundary returns Failure with the exception's message.
    @Test
    fun `Given Case 17, When getRequestDocuments is called, Then Case 17 Expected Result is returned`() =
        coroutineRule.runTest {
            // Given
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            mockTransactionDataStrings(resourceProvider = resourceProvider)
            whenever(uuidProvider.provideUuid()).thenReturn(mockedUuid)
            whenever(resourceProvider.getString(R.string.request_transaction_type))
                .thenThrow(mockedExceptionWithMessage)
            mockGetAllIssuedDocumentsCall(response = listOf(getMockedPidWithBasicFields()))
            mockIsDocumentRevoked(isRevoked = false)
            val match = mockedValidPidWithBasicFieldsRequestMatch.copy(
                transactionData = listOf(mockedTransactionDataApproval),
            )
            mockWalletCorePresentationControllerEventEmission(
                event = TransferEventPartialState.RequestReceived(
                    combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
                    relyingParty = mockedRelyingPartyDomain,
                ),
            )

            // When
            interactor.getRequestDocuments().runFlowTest {
                // Then
                assertEquals(
                    PresentationRequestInteractorPartialState.Failure(
                        error = mockedExceptionWithMessage.localizedMessage!!,
                    ),
                    awaitItem(),
                )
            }
        }

    //endregion

    //region updateRequestedDocuments

    // Case 1:
    // updateRequestedDocuments is called with no selected combination (null).

    // Case 1 Expected Result:
    // The controller's updateRequestedDocuments is called with an empty selection list.
    @Test
    fun `Given Case 1, When updateRequestedDocuments is called, Then Case 1 expected result is returned`() {
        // When
        interactor.updateRequestedDocuments(selectedCombination = null)

        // Then
        verify(walletCorePresentationController, times(1))
            .updateRequestedDocuments(
                disclosedDocuments = emptyList()
            )
    }

    // Case 2:
    // updateRequestedDocuments is called with a selected combination (a single mDL match), for
    // a request whose claims are not selectable (the controller derives
    // requestAllowsClaimSelection = false, as for OpenID4VP).

    // Case 2 Expected Result:
    // The controller's updateRequestedDocuments is called with the selection built from that
    // combination's matches.
    @Test
    fun `Given Case 2, When updateRequestedDocuments is called with a combination, Then it discloses that combination's own document`() =
        coroutineRule.runTest {
            // Given
            mockRequestAllowsClaimSelection(response = mockedNonSelectableClaims)
            val mockedMdlWithBasicFields = getMockedMdlWithBasicFields()
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            val domainItems = RequestTransformer.transformToDomainItems(
                storageDocuments = listOf(mockedMdlWithBasicFields),
                requestMatchesDomain = listOf(mockedValidMdlWithBasicFieldsRequestMatch),
                resourceProvider = resourceProvider,
                locale = mockedDefaultLocale,
            ).getOrThrow()
            val selectedCombination = RequestCombinationUi(
                transactionData = null,
                documents = RequestTransformer.transformToUiItems(
                    documentsDomain = domainItems,
                    resourceProvider = resourceProvider,
                    claimsAreSelectable = mockedNonSelectableClaims,
                    userImageClaimKeys = mockedUserImageClaimKeys,
                    locale = mockedDefaultLocale,
                ),
                matches = listOf(mockedValidMdlWithBasicFieldsRequestMatch),
            )

            // When
            interactor.updateRequestedDocuments(selectedCombination = selectedCombination)

            // Then
            val expectedSelections = RequestTransformer.createSelectionsDomain(
                documentItemsUi = selectedCombination.documents,
                matchesDomain = selectedCombination.matches,
                claimsAreSelectable = mockedNonSelectableClaims,
            )
            verify(walletCorePresentationController, times(1))
                .updateRequestedDocuments(disclosedDocuments = expectedSelections)
        }

    /**
     * A document offered without details is part of the selection, with no claims to disclose.
     */
    @Test
    fun `Given a combination without claims, When updateRequestedDocuments is called, Then the document is selected without claims`() =
        coroutineRule.runTest {
            // Given
            mockRequestAllowsClaimSelection(response = mockedNonSelectableClaims)
            mockTransformToUiItemsStrings(resourceProvider = resourceProvider)
            val match =
                mockedValidPidWithBasicFieldsRequestMatch.copy(requestedClaims = emptyList())
            val combination = RequestTransformer.transformToCombinationsUi(
                storageDocuments = listOf(getMockedPidWithBasicFields()),
                resourceProvider = resourceProvider,
                uuidProvider = uuidProvider,
                combinationsDomain = listOf(PresentationCombinationDomain(matches = listOf(match))),
                claimsAreSelectable = mockedNonSelectableClaims,
                overaskedClaims = emptyList(),
                userImageClaimKeys = mockedUserImageClaimKeys,
            ).getOrThrow().single()

            // When
            interactor.updateRequestedDocuments(selectedCombination = combination)

            // Then
            verify(walletCorePresentationController, times(1)).updateRequestedDocuments(
                disclosedDocuments = listOf(
                    PresentationSelectionDomain(
                        requestId = match.requestId,
                        documentId = match.documentId,
                        credentialId = match.credentialId,
                        queryId = match.queryId,
                        selectedClaims = emptySet(),
                    )
                )
            )
        }
    //endregion

    //region setConfig
    // Case 1:
    // setConfig is called with a request configuration provided as parameter

    // Case 1 Expected Result
    // setConfig is called with a PresentationControllerConfig argument
    // derived from RequestUriConfig
    @Test
    fun `Given Case 1, When setConfig is called, Then Case 1 expected result is returned`() {
        // Given
        val requestConfig = RequestUriConfig(
            PresentationMode.Ble(initiatorRoute = mockedInitiatorRoute, sessionId = "session-1")
        )

        // When
        interactor.setConfig(config = requestConfig, intentAction = null)

        // Then
        verify(walletCorePresentationController, times(1))
            .setConfig(config = requestConfig.toDomainConfig(intentAction = null))

        assertEquals("ble_presentation_scope_id_session-1", interactor.presentationScopeId)
    }
    //endregion

    //region stopPresentation
    @Test
    fun `Given a presentation controller, When stopPresentation on the interactor is called, Then stopPresentation should be executed on the controller`() {
        // When
        interactor.stopPresentation()

        // Then
        verify(walletCorePresentationController, times(1))
            .stopPresentation()
    }
    //endregion

    //region declineRequest
    @Test
    fun `Given a presentation controller, When declineRequest is called, Then declineRequest should be executed on the controller`() {
        // When
        interactor.declineRequest()

        // Then
        verify(walletCorePresentationController, times(1))
            .declineRequest()
    }
    //endregion

    //region helper functions
    private fun mockWalletCorePresentationControllerEventEmission(event: TransferEventPartialState) {
        whenever(walletCorePresentationController.events)
            .thenReturn(event.toFlow())
    }

    private fun mockEmissionOfIntentionallyNotHandledEvents() {
        whenever(walletCorePresentationController.events)
            .thenReturn(
                flow {
                    emit(TransferEventPartialState.Connected)
                    emit(TransferEventPartialState.Connecting)
                    emit(TransferEventPartialState.QrEngagementReady(""))
                    emit(TransferEventPartialState.Redirect(uri = URI("")))
                    emit(TransferEventPartialState.ResponseSent)
                }.shareIn(coroutineRule.testScope, SharingStarted.Lazily, 2)
            )
    }

    private fun mockGetAllIssuedDocumentsCall(response: List<IssuedDocument>) {
        whenever(walletCoreDocumentsController.getAllIssuedDocuments())
            .thenReturn(response)
    }

    private suspend fun mockIsDocumentRevoked(isRevoked: Boolean) {
        whenever(walletCoreDocumentsController.isDocumentRevoked(any())).thenReturn(isRevoked)
    }

    private suspend fun mockIsDocumentRevoked(revokedIds: Set<String>) {
        whenever(walletCoreDocumentsController.isDocumentRevoked(any())).thenAnswer {
            (it.arguments.first() as String) in revokedIds
        }
    }

    private fun mockRequestAllowsClaimSelection(response: Boolean) {
        whenever(walletCorePresentationController.requestAllowsClaimSelection)
            .thenReturn(response)
    }

    private fun mockDeclineString() {
        whenever(resourceProvider.getString(R.string.request_transaction_data_not_shown_error))
            .thenReturn(mockedDeclineMessage)
    }
    //endregion

    //region mocked objects
    private val mockedInitiatorRoute = "mockedInitiatorRoute"
    private val mockedDeclineMessage = "declined"
    private val mockedUnknownClaimPath = ClaimPathDomain.ofPlainKeys(
        names = listOf("not_stored"),
        type = ClaimType.MsoMdoc(namespace = mockedMdocMdlNameSpace),
    )
    //endregion
}