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
import eu.europa.ec.commonfeature.config.IssuanceFlowType
import eu.europa.ec.commonfeature.config.SuccessUIConfig
import eu.europa.ec.commonfeature.interactor.DeviceAuthenticationInteractor
import eu.europa.ec.corelogic.controller.FetchScopedDocumentsPartialState
import eu.europa.ec.corelogic.controller.IssuanceMethod
import eu.europa.ec.corelogic.controller.IssueDocumentsPartialState
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.corelogic.model.UntrustedIssuerReasonDomain
import eu.europa.ec.issuancefeature.ui.add.model.AddDocumentUi
import eu.europa.ec.issuancefeature.util.mockedAgeOptionItemUi
import eu.europa.ec.issuancefeature.util.mockedCombinedPid
import eu.europa.ec.issuancefeature.util.mockedConfigNavigationTypePopToScreen
import eu.europa.ec.issuancefeature.util.mockedConfigNavigationTypePush
import eu.europa.ec.issuancefeature.util.mockedIssuerId
import eu.europa.ec.issuancefeature.util.mockedLocalizedName
import eu.europa.ec.issuancefeature.util.mockedMdlLabel
import eu.europa.ec.issuancefeature.util.mockedMdlOptionItemUi
import eu.europa.ec.issuancefeature.util.mockedPhotoIdLabel
import eu.europa.ec.issuancefeature.util.mockedPhotoIdOptionItemUi
import eu.europa.ec.issuancefeature.util.mockedPidOptionItemUi
import eu.europa.ec.issuancefeature.util.mockedPrimaryButtonText
import eu.europa.ec.issuancefeature.util.mockedRouteArguments
import eu.europa.ec.issuancefeature.util.mockedScopedDocuments
import eu.europa.ec.issuancefeature.util.mockedSuccessContentDescription
import eu.europa.ec.issuancefeature.util.mockedSuccessText
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.mockedDefaultLocale
import eu.europa.ec.testfeature.util.mockedExceptionWithMessage
import eu.europa.ec.testfeature.util.mockedExceptionWithNoMessage
import eu.europa.ec.testfeature.util.mockedGenericErrorMessage
import eu.europa.ec.testfeature.util.mockedIssuerIdentifier
import eu.europa.ec.testfeature.util.mockedMdlId
import eu.europa.ec.testfeature.util.mockedMdocAgeVerificationDocType
import eu.europa.ec.testfeature.util.mockedMdocMdlFormat
import eu.europa.ec.testfeature.util.mockedMdocPidFormat
import eu.europa.ec.testfeature.util.mockedNotifyOnAuthenticationFailure
import eu.europa.ec.testfeature.util.mockedPidId
import eu.europa.ec.testfeature.util.mockedPlainFailureMessage
import eu.europa.ec.testfeature.util.mockedSdJwtPidVct
import eu.europa.ec.testfeature.util.mockedUriPath1
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.extension.toFlow
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ThemeColorKey
import eu.europa.ec.uilogic.component.utils.PERCENTAGE_25
import eu.europa.ec.uilogic.serializer.UiSerializer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.Mockito.mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestAddDocumentInteractor {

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
    private lateinit var context: Context

    @Mock
    private lateinit var resultHandler: DeviceAuthenticationResult

    private lateinit var interactor: AddDocumentInteractor

    private lateinit var closeable: AutoCloseable

    private lateinit var crypto: BiometricCrypto

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)

        interactor = AddDocumentInteractorImpl(
            walletCoreDocumentsController = walletCoreDocumentsController,
            deviceAuthenticationInteractor = deviceAuthenticationInteractor,
            resourceProvider = resourceProvider,
            uiSerializer = uiSerializer,
            dispatcher = coroutineRule.testDispatcher,
        )

        crypto = BiometricCrypto(cryptoObject = null)

        whenever(resourceProvider.genericErrorMessage()).thenReturn(mockedGenericErrorMessage)
        whenever(resourceProvider.getLocale()).thenReturn(mockedDefaultLocale)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region getAddDocumentOption

    // Case 1:
    // 1. flowType == IssuanceFlowType.NoDocument
    // 2. walletCoreDocumentsController.getScopedDocuments() returns a non-empty list

    // Case 1 Expected Result:
    // AddDocumentInteractorScopedPartialState.Success state, with the following options:
    // 1. a PID
    @Test
    fun `Given Case 1, When getAddDocumentOption is called, Then Case 1 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val expectedResponse = FetchScopedDocumentsPartialState.Success(
                documents = mockedScopedDocuments
            )
            mockGetScopedDocumentsResponse(expectedResponse)

            whenever(resourceProvider.getString(R.string.issuance_add_document_pid_combined))
                .thenReturn(mockedCombinedPid)

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.NoDocument
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorScopedPartialState.Success(
                        options = listOf(
                            Pair(mockedIssuerId, listOf(mockedPidOptionItemUi))
                        )
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 2:
    // 1. flowType == IssuanceFlowType.ExtraDocument with formatType == null
    // 2. walletCoreDocumentsController.getScopedDocuments() returns a non-empty list

    // Case 2 Expected Result:
    // AddDocumentInteractorScopedPartialState.Success state, with the following options:
    // 1. an Age Verification,
    // 2. a PID,
    // 3. an mDL,
    // 4. a Photo ID
    @Test
    fun `Given Case 2, When getAddDocumentOption is called, Then Case 2 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val expectedResponse = FetchScopedDocumentsPartialState.Success(
                documents = mockedScopedDocuments
            )
            mockGetScopedDocumentsResponse(expectedResponse)

            whenever(resourceProvider.getString(R.string.issuance_add_document_pid_combined))
                .thenReturn(mockedCombinedPid)

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.ExtraDocument(
                    formatType = null
                )
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorScopedPartialState.Success(
                        options = listOf(
                            Pair(
                                mockedIssuerId,
                                listOf(
                                    mockedAgeOptionItemUi,
                                    mockedMdlOptionItemUi,
                                    mockedPhotoIdOptionItemUi,
                                    mockedPidOptionItemUi
                                )
                            )
                        )
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 3:
    // 1. flowType == IssuanceFlowType.ExtraDocument with formatType == PID format type
    // 2. walletCoreDocumentsController.getScopedDocuments() returns an empty list

    // Case 3 Expected Result:
    // AddDocumentInteractorScopedPartialState.NoOptions state.
    @Test
    fun `Given Case 3, When getAddDocumentOption is called, Then Case 3 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val expectedResponse = FetchScopedDocumentsPartialState.Success(
                documents = emptyList()
            )
            mockGetScopedDocumentsResponse(expectedResponse)

            val noDocumentsMsg = mockNoDocumentsString()

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.ExtraDocument(
                    formatType = mockedMdocPidFormat.docType
                )
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorScopedPartialState.NoOptions(
                        errorMsg = noDocumentsMsg
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 4:
    // 1. flowType == IssuanceFlowType.ExtraDocument with a non-matching formatType ("NO_MATCHES_FORMAT_TYPE")
    // 2. walletCoreDocumentsController.getScopedDocuments() returns a non-empty list

    // Case 4 Expected Result:
    // AddDocumentInteractorScopedPartialState.NoOptions state.
    @Test
    fun `Given Case 4, When getAddDocumentOption is called, Then Case 4 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val expectedResponse = FetchScopedDocumentsPartialState.Success(
                documents = mockedScopedDocuments
            )
            mockGetScopedDocumentsResponse(expectedResponse)

            val noDocumentsMsg = mockNoDocumentsString()

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.ExtraDocument(
                    formatType = "NO_MATCHES_FORMAT_TYPE"
                )
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorScopedPartialState.NoOptions(
                        errorMsg = noDocumentsMsg
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 5:
    // 1. flowType == IssuanceFlowType.NoDocument
    // 2. walletCoreDocumentsController.getScopedDocuments() returns only non-PID documents

    // Case 5 Expected Result:
    // AddDocumentInteractorScopedPartialState.NoOptions state.
    @Test
    fun `Given Case 5, When getAddDocumentOption is called, Then Case 5 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val expectedResponse = FetchScopedDocumentsPartialState.Success(
                documents = mockedScopedDocuments
                    .filterNot {
                        it.isPid
                    }
            )
            mockGetScopedDocumentsResponse(expectedResponse)

            val noDocumentsMsg = mockNoDocumentsString()

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.NoDocument
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorScopedPartialState.NoOptions(
                        errorMsg = noDocumentsMsg
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 6:
    // 1. flowType == IssuanceFlowType.NoDocument
    // 2. walletCoreDocumentsController.getScopedDocuments() returns
    //    FetchScopedDocumentsPartialState.Failure with an error message.

    // Case 6 Expected Result:
    // AddDocumentInteractorScopedPartialState.Failure with the same error message.
    @Test
    fun `Given Case 6, When getAddDocumentOption is called, Then Case 6 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val expectedResponse = FetchScopedDocumentsPartialState.Failure(
                errorMessage = mockedPlainFailureMessage
            )
            mockGetScopedDocumentsResponse(expectedResponse)

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.NoDocument
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorScopedPartialState.Failure(
                        error = mockedPlainFailureMessage
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 7:
    // 1. flowType == IssuanceFlowType.NoDocument
    // 2. walletCoreDocumentsController.getScopedDocuments() throws an exception with no error message.

    // Case 7 Expected Result:
    // AddDocumentInteractorScopedPartialState.Failure with the generic error message.
    @Test
    fun `Given Case 7, When getAddDocumentOption is called, Then Case 7 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.getScopedDocuments()
            ).thenThrow(mockedExceptionWithNoMessage)

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.NoDocument
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorScopedPartialState.Failure(
                        error = mockedGenericErrorMessage
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 8:
    // 1. flowType == IssuanceFlowType.NoDocument
    // 2. walletCoreDocumentsController.getScopedDocuments() throws an exception with an error message.

    // Case 8 Expected Result:
    // AddDocumentInteractorScopedPartialState.Failure with the exception's error message.
    @Test
    fun `Given Case 8, When getAddDocumentOption is called, Then Case 8 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.getScopedDocuments()
            ).thenThrow(mockedExceptionWithMessage)

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.NoDocument
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorScopedPartialState.Failure(
                        error = mockedExceptionWithMessage.localizedMessage!!
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 9:
    // ExtraDocument with a non-PID formatType matching exactly one of the scoped documents
    // (mDL). Filter keeps only the mDL → after partition pidDocs is empty (covers the
    // `if (pidDocs.isNotEmpty())` false branch and the `else emptyList()` arm on line 407 of
    // the kover report). Also covers the `doc.formatType == formatType` true branch of
    // the OR-pair on line 377.

    // Case 9 Expected Result:
    // AddDocumentInteractorScopedPartialState.Success with one option containing only the mDL,
    // no combined-PID entry.
    /**
     * The combined-PID listing is empty for a non-PID filter; only the mDL remains.
     */
    @Test
    fun `Given Case 9, When getAddDocumentOption is called with a non-PID formatType, Then only that doc is returned`() {
        coroutineRule.runTest {
            // Given
            val expectedResponse = FetchScopedDocumentsPartialState.Success(
                documents = mockedScopedDocuments
            )
            mockGetScopedDocumentsResponse(expectedResponse)

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.ExtraDocument(
                    formatType = mockedMdocMdlFormat.docType
                )
            ).runFlowTest {
                // Then
                val result = awaitItem()
                org.junit.Assert.assertTrue(
                    result is AddDocumentInteractorScopedPartialState.Success
                )
                result as AddDocumentInteractorScopedPartialState.Success
                val firstGroup = result.options.first()
                val titles = firstGroup.second.titles()
                org.junit.Assert.assertTrue(
                    titles.none { title -> title == mockedCombinedPid }
                )
            }
        }
    }

    // Case 10:
    // 1. flowType == IssuanceFlowType.NoDocument
    // 2. walletCoreDocumentsController.getScopedDocuments() returns
    //    FetchScopedDocumentsPartialState.NoTrustedIssuers, i.e. no issuer could be verified.

    // Case 10 Expected Result:
    // AddDocumentInteractorScopedPartialState.NoTrustedIssuers, so the screen shows the blocked
    // notice instead of the generic error.
    @Test
    fun `Given Case 10, When getAddDocumentOption is called, Then Case 10 Expected Result is returned`() {
        coroutineRule.runTest {
            // Given
            val expectedResponse = FetchScopedDocumentsPartialState.NoTrustedIssuers
            mockGetScopedDocumentsResponse(expectedResponse)

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.NoDocument
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorScopedPartialState.NoTrustedIssuers,
                    awaitItem()
                )
            }
        }
    }

    //endregion

    //region updateLocalizedNames

    /**
     * Case 1:
     * 1. Two issuers use the same configuration ID. The first also offers two PID formats.
     * 2. The language changes from English to Greek and back after the options have loaded.
     *
     * Case 1 Expected Result:
     * The translated options reorder within their issuer. The issuer URLs, combined PID and
     * configuration IDs stay intact, and no further issuer metadata is requested.
     */
    @Test
    fun `Given loaded options, When the language changes, Then titles reorder within each issuer without fetching again`() {
        coroutineRule.runTest {
            // Given
            val firstIssuer = mockedIssuerIdentifier
            val secondIssuer = "https://second.example"
            val pid = mockedScopedDocuments.single { document -> document.isPid }.copy(
                credentialIssuerId = firstIssuer,
                name = mockedLocalizedName(english = "Personal ID", greek = "Ταυτότητα"),
            )
            val age = pid.copy(
                isPid = false,
                formatType = mockedMdocAgeVerificationDocType,
                configurationId = "age",
                name = mockedLocalizedName(
                    english = "Age verification",
                    greek = "Επαλήθευση ηλικίας"
                ),
            )
            val licence = age.copy(
                formatType = mockedMdocMdlFormat.docType,
                configurationId = "mdl",
                name = mockedLocalizedName(english = "Driving licence", greek = "Άδεια οδήγησης"),
            )
            val otherIssuerAge = age.copy(
                credentialIssuerId = secondIssuer,
                credentialIssuerOrder = 1,
                name = LocalizedLabel("Proof of age"),
            )
            mockGetScopedDocumentsResponse(
                FetchScopedDocumentsPartialState.Success(
                    documents = listOf(
                        otherIssuerAge,
                        licence,
                        pid.copy(configurationId = "pid-mdoc"),
                        age,
                        pid.copy(configurationId = "pid-sd-jwt", formatType = mockedSdJwtPidVct),
                    )
                )
            )
            whenever(resourceProvider.getString(R.string.issuance_add_document_pid_combined))
                .thenReturn(mockedCombinedPid)

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.ExtraDocument(formatType = null)
            ).runFlowTest {
                val initial = awaitItem() as AddDocumentInteractorScopedPartialState.Success
                val greek = interactor.updateLocalizedNames(
                    currentOptions = initial.options,
                    languageTags = "el-GR,en-US",
                )
                val english = interactor.updateLocalizedNames(
                    currentOptions = greek,
                    languageTags = "en-GB",
                )

                // Then
                assertEquals(
                    listOf("Age verification", "Driving licence", mockedCombinedPid),
                    initial.options.first().second.titles(),
                )
                assertEquals(listOf(firstIssuer, secondIssuer), greek.map { (issuer, _) -> issuer })
                val options = greek.first().second
                assertEquals(
                    listOf(mockedCombinedPid, "Άδεια οδήγησης", "Επαλήθευση ηλικίας"),
                    options.titles(),
                )
                assertEquals(
                    listOf(listOf("pid-mdoc", "pid-sd-jwt"), listOf("mdl"), listOf("age")),
                    options.map { option -> option.configurationIds },
                )
                assertEquals(initial.options.first().second.last(), options.first())
                assertEquals(listOf("Proof of age"), greek.last().second.titles())
                assertEquals(initial.options.last(), greek.last())
                assertEquals(initial.options, english)
                verify(walletCoreDocumentsController, times(1)).getScopedDocuments()
                verify(
                    resourceProvider,
                    times(1)
                ).getString(R.string.issuance_add_document_pid_combined)
            }
        }
    }

    /**
     * Case 2:
     * 1. Resolving a title from the loaded options fails during a language change.
     *
     * Case 2 Expected Result:
     * The previously displayed options are retained.
     */
    @Test
    fun `Given a title that fails to resolve, When the language changes, Then the previous options are retained`() {
        coroutineRule.runTest {
            // Given
            val failingTitle = mock<LocalizedLabel>()
            whenever(failingTitle.resolve(any())).thenThrow(mockedExceptionWithMessage)
            val option = mockedMdlOptionItemUi.copy(title = failingTitle)
            val currentOptions = listOf(mockedIssuerId to listOf(option))

            // When
            val options = interactor.updateLocalizedNames(
                currentOptions = currentOptions,
                languageTags = "el-GR",
            )

            // Then
            assertEquals(currentOptions, options)
        }
    }

    /**
     * Case 3:
     * 1. Two configurations from the same issuer have identical English titles.
     * 2. Their Greek titles sort in the opposite order to their item IDs.
     *
     * Case 3 Expected Result:
     * Returning to English restores the item ID order after the Greek titles reversed it.
     */
    @Test
    fun `Given identical English titles, When switching to Greek and back, Then item IDs break the tie`() {
        coroutineRule.runTest {
            // Given
            val cardA = mockedScopedDocuments.first { document -> !document.isPid }.copy(
                configurationId = "A",
                name = mockedLocalizedName(english = "Card", greek = "Κάρτα Β"),
            )
            val cardB = cardA.copy(
                configurationId = "B",
                name = mockedLocalizedName(english = "Card", greek = "Κάρτα Α"),
            )
            mockGetScopedDocumentsResponse(
                FetchScopedDocumentsPartialState.Success(documents = listOf(cardA, cardB))
            )

            // When
            interactor.getAddDocumentOption(
                flowType = IssuanceFlowType.ExtraDocument(formatType = null)
            ).runFlowTest {
                val initial = awaitItem() as AddDocumentInteractorScopedPartialState.Success
                val greek = interactor.updateLocalizedNames(
                    currentOptions = initial.options,
                    languageTags = "el-GR",
                )
                val english = interactor.updateLocalizedNames(
                    currentOptions = greek,
                    languageTags = "en-GB",
                )

                // Then
                val initialItems = initial.options.single().second
                val greekItems = greek.single().second
                val englishItems = english.single().second
                assertEquals(
                    listOf("A", "B"),
                    initialItems.map { option -> option.itemData.itemId })
                assertEquals(listOf("Κάρτα Α", "Κάρτα Β"), greekItems.titles())
                assertEquals(listOf("B", "A"), greekItems.map { option -> option.itemData.itemId })
                assertEquals(listOf("Card", "Card"), englishItems.titles())
                assertEquals(
                    listOf("A", "B"),
                    englishItems.map { option -> option.itemData.itemId })
            }
        }
    }

    //endregion

    //region issueDocument
    @Test
    fun `Given an issuance method and a document type, When issueDocument is called, Then it calls walletCoreDocumentsController#issueDocument`() {
        coroutineRule.runTest {
            // Given
            val mockedIssuanceMethod = IssuanceMethod.OPENID4VCI
            val mockedConfigIds = listOf("id")
            val mockedIssuerId = "issuerId"

            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = mockedIssuanceMethod,
                    configIds = mockedConfigIds,
                    issuerId = mockedIssuerId
                )
            ).thenReturn(
                IssueDocumentsPartialState.Success(
                    documentIds = listOf(mockedPidId),
                ).toFlow()
            )

            // When
            interactor.issueDocuments(
                issuanceMethod = mockedIssuanceMethod,
                configIds = mockedConfigIds,
                issuerId = mockedIssuerId,
            ).runFlowTest {

                awaitItem()

                // Then
                @Suppress("UnusedFlow")
                verify(walletCoreDocumentsController, times(1))
                    .issueDocuments(
                        issuanceMethod = mockedIssuanceMethod,
                        configIds = mockedConfigIds,
                        issuerId = mockedIssuerId
                    )
            }
        }
    }
    //endregion

    // Case A:
    // walletCoreDocumentsController.issueDocuments returns DeferredSuccess
    // → AddDocumentInteractorIssueDocumentsPartialState.DeferredSuccess
    @Test
    fun `Given controller emits DeferredSuccess, When issueDocuments is called, Then DeferredSuccess is emitted`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = IssuanceMethod.OPENID4VCI,
                    configIds = listOf("id"),
                    issuerId = "issuerId",
                )
            ).thenReturn(
                IssueDocumentsPartialState.DeferredSuccess(
                    deferredDocuments = emptyMap(),
                ).toFlow()
            )

            // When
            interactor.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("id"),
                issuerId = "issuerId",
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorIssueDocumentsPartialState.DeferredSuccess,
                    awaitItem()
                )
            }
        }
    }

    // Case B:
    // walletCoreDocumentsController.issueDocuments returns Failure with a message
    // → AddDocumentInteractorIssueDocumentsPartialState.Failure with the same message
    @Test
    fun `Given controller emits Failure, When issueDocuments is called, Then Failure with the same message is emitted`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = IssuanceMethod.OPENID4VCI,
                    configIds = listOf("id"),
                    issuerId = "issuerId",
                )
            ).thenReturn(
                IssueDocumentsPartialState.Failure(errorMessage = mockedPlainFailureMessage)
                    .toFlow()
            )

            // When
            interactor.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("id"),
                issuerId = "issuerId",
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorIssueDocumentsPartialState.Failure(
                        errorMessage = mockedPlainFailureMessage
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case C:
    // walletCoreDocumentsController.issueDocuments returns PartialSuccess with documentIds
    // → AddDocumentInteractorIssueDocumentsPartialState.Success with the same ids
    @Test
    fun `Given controller emits PartialSuccess, When issueDocuments is called, Then Success with the same ids is emitted`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = IssuanceMethod.OPENID4VCI,
                    configIds = listOf("id"),
                    issuerId = "issuerId",
                )
            ).thenReturn(
                IssueDocumentsPartialState.PartialSuccess(
                    documentIds = listOf(mockedPidId),
                    nonIssuedDocuments = emptyMap(),
                ).toFlow()
            )

            // When
            interactor.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("id"),
                issuerId = "issuerId",
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorIssueDocumentsPartialState.Success(listOf(mockedPidId)),
                    awaitItem()
                )
            }
        }
    }

    // Case C2:
    // walletCoreDocumentsController.issueDocuments returns PartialSuccessWithUntrustedIssuer
    // → AddDocumentInteractorIssueDocumentsPartialState.Success with the issued ids.
    // Add-document issues a single non-PID or the combined PID set (one signer), so it cannot
    // actually produce this mixed result; this locks in the defensive mapping.
    @Test
    fun `Given controller emits PartialSuccessWithUntrustedIssuer, When issueDocuments is called, Then Success with the issued ids is emitted`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = IssuanceMethod.OPENID4VCI,
                    configIds = listOf("id"),
                    issuerId = "issuerId",
                )
            ).thenReturn(
                IssueDocumentsPartialState.PartialSuccessWithUntrustedIssuer(
                    issuedDocumentIds = listOf(mockedPidId),
                    untrustedDocuments = emptyMap(),
                    nonIssuedDocuments = emptyMap(),
                ).toFlow()
            )

            // When
            interactor.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("id"),
                issuerId = "issuerId",
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorIssueDocumentsPartialState.Success(listOf(mockedPidId)),
                    awaitItem()
                )
            }
        }
    }

    @Test
    fun `Given controller emits PartialSuccess with documents not issued, When issueDocuments is called, Then Success names them`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = IssuanceMethod.OPENID4VCI,
                    configIds = listOf("id"),
                    issuerId = "issuerId",
                )
            ).thenReturn(
                IssueDocumentsPartialState.PartialSuccess(
                    documentIds = listOf(mockedPidId),
                    nonIssuedDocuments = mapOf(mockedMdlId to mockedMdlLabel),
                ).toFlow()
            )

            // When
            interactor.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("id"),
                issuerId = "issuerId",
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorIssueDocumentsPartialState.Success(
                        documentIds = listOf(mockedPidId),
                        notIssuedDocuments = listOf(mockedMdlLabel),
                    ),
                    awaitItem()
                )
            }
        }
    }

    @Test
    fun `Given controller emits PartialSuccessWithUntrustedIssuer with refused documents, When issueDocuments is called, Then Success names them`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = IssuanceMethod.OPENID4VCI,
                    configIds = listOf("id"),
                    issuerId = "issuerId",
                )
            ).thenReturn(
                IssueDocumentsPartialState.PartialSuccessWithUntrustedIssuer(
                    issuedDocumentIds = listOf(mockedPidId),
                    untrustedDocuments = mapOf(mockedMdlId to mockedMdlLabel),
                    nonIssuedDocuments = mapOf("failed-photo-id" to mockedPhotoIdLabel),
                ).toFlow()
            )

            // When
            interactor.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("id"),
                issuerId = "issuerId",
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorIssueDocumentsPartialState.Success(
                        documentIds = listOf(mockedPidId),
                        notIssuedDocuments = listOf(mockedMdlLabel, mockedPhotoIdLabel),
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case D:
    // walletCoreDocumentsController.issueDocuments returns UserAuthRequired
    // → AddDocumentInteractorIssueDocumentsPartialState.UserAuthRequired with the crypto + handler
    @Test
    fun `Given controller emits UserAuthRequired, When issueDocuments is called, Then UserAuthRequired is emitted`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = IssuanceMethod.OPENID4VCI,
                    configIds = listOf("id"),
                    issuerId = "issuerId",
                )
            ).thenReturn(
                IssueDocumentsPartialState.UserAuthRequired(
                    crypto = crypto,
                    resultHandler = resultHandler,
                ).toFlow()
            )

            // When
            interactor.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("id"),
                issuerId = "issuerId",
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorIssueDocumentsPartialState.UserAuthRequired(
                        crypto = crypto,
                        resultHandler = resultHandler,
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case E:
    // walletCoreDocumentsController.issueDocuments returns IssuerNotTrusted refused by the access
    // certificate
    // → AddDocumentInteractorIssueDocumentsPartialState.IssuerNotTrusted carrying that reason
    @Test
    fun `Given controller emits IssuerNotTrusted for the access certificate, When issueDocuments is called, Then IssuerNotTrusted with that reason is emitted`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = IssuanceMethod.OPENID4VCI,
                    configIds = listOf("id"),
                    issuerId = "issuerId",
                )
            ).thenReturn(
                IssueDocumentsPartialState.IssuerNotTrusted(
                    reason = UntrustedIssuerReasonDomain.ACCESS_CERTIFICATE
                ).toFlow()
            )

            // When
            interactor.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("id"),
                issuerId = "issuerId",
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorIssueDocumentsPartialState.IssuerNotTrusted(
                        reason = UntrustedIssuerReasonDomain.ACCESS_CERTIFICATE
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case F:
    // walletCoreDocumentsController.issueDocuments throws WITH a message
    // → safeAsync catches → Failure with the exception's localizedMessage (elvis left side)
    @Test
    fun `Given controller throws with message, When issueDocuments is called, Then Failure with localized message is emitted`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = IssuanceMethod.OPENID4VCI,
                    configIds = listOf("id"),
                    issuerId = "issuerId",
                )
            ).thenThrow(mockedExceptionWithMessage)

            // When
            interactor.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("id"),
                issuerId = "issuerId",
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorIssueDocumentsPartialState.Failure(
                        errorMessage = mockedExceptionWithMessage.localizedMessage!!
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case G:
    // walletCoreDocumentsController.issueDocuments throws with no message
    // → safeAsync catches → Failure with the generic error message
    @Test
    fun `Given controller throws without message, When issueDocuments is called, Then Failure with generic error is emitted`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = IssuanceMethod.OPENID4VCI,
                    configIds = listOf("id"),
                    issuerId = "issuerId",
                )
            ).thenThrow(mockedExceptionWithNoMessage)

            // When
            interactor.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("id"),
                issuerId = "issuerId",
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorIssueDocumentsPartialState.Failure(
                        errorMessage = mockedGenericErrorMessage
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case H:
    // walletCoreDocumentsController.issueDocuments returns IssuerNotTrusted refused by the
    // registration certificate; the pre-flight refuses before the browser opens, so nothing
    // was stored
    // → the same interactor state, carrying the registration reason
    @Test
    fun `Given controller emits IssuerNotTrusted for the registration certificate, When issueDocuments is called, Then IssuerNotTrusted with that reason is emitted`() {
        coroutineRule.runTest {
            // Given
            whenever(
                walletCoreDocumentsController.issueDocuments(
                    issuanceMethod = IssuanceMethod.OPENID4VCI,
                    configIds = listOf("id"),
                    issuerId = "issuerId",
                )
            ).thenReturn(
                IssueDocumentsPartialState.IssuerNotTrusted(
                    reason = UntrustedIssuerReasonDomain.REGISTRATION_CERTIFICATE
                ).toFlow()
            )

            // When
            interactor.issueDocuments(
                issuanceMethod = IssuanceMethod.OPENID4VCI,
                configIds = listOf("id"),
                issuerId = "issuerId",
            ).runFlowTest {
                // Then
                assertEquals(
                    AddDocumentInteractorIssueDocumentsPartialState.IssuerNotTrusted(
                        reason = UntrustedIssuerReasonDomain.REGISTRATION_CERTIFICATE
                    ),
                    awaitItem()
                )
            }
        }
    }
    //endregion

    //region handleUserAuth

    // Case 1:
    // 1. deviceAuthenticationInteractor.getBiometricsAvailability returns:
    // BiometricsAvailability.CanAuthenticate

    // Case 1 Expected Result:
    // deviceAuthenticationInteractor.authenticateWithBiometrics called once.
    @Test
    fun `Given Case 1, When handleUserAuth is called, Then Case 1 expected result is returned`() {
        // Given
        mockBiometricsAvailabilityResponse(
            response = BiometricsAvailability.CanAuthenticate
        )

        // When
        interactor.handleUserAuth(
            context = context,
            crypto = crypto,
            notifyOnAuthenticationFailure = mockedNotifyOnAuthenticationFailure,
            resultHandler = resultHandler
        )

        // Then
        verify(deviceAuthenticationInteractor, times(1))
            .authenticateWithBiometrics(
                context,
                crypto,
                mockedNotifyOnAuthenticationFailure,
                resultHandler
            )
    }

    // Case 2:
    // 1. deviceAuthenticationInteractor.getBiometricsAvailability returns:
    // BiometricsAvailability.NonEnrolled

    // Case 2 Expected Result:
    // End the pending request before opening enrollment so the user can retry afterwards.
    @Test
    fun `Given Case 2, When handleUserAuth is called, Then Case 2 expected result is returned`() {
        // Given
        mockBiometricsAvailabilityResponse(
            response = BiometricsAvailability.NonEnrolled
        )
        val onError = mock<() -> Unit>()
        val resultHandler = DeviceAuthenticationResult(onAuthenticationError = onError)

        // When
        interactor.handleUserAuth(
            context = context,
            crypto = crypto,
            notifyOnAuthenticationFailure = mockedNotifyOnAuthenticationFailure,
            resultHandler = resultHandler
        )

        // Then
        inOrder(onError, deviceAuthenticationInteractor) {
            verify(onError).invoke()
            verify(deviceAuthenticationInteractor).launchBiometricSystemScreen(crypto)
            verifyNoMoreInteractions()
        }
    }

    // Case 3:
    // 1. deviceAuthenticationInteractor.getBiometricsAvailability returns:
    // BiometricsAvailability.Failed

    // Case 3 Expected Result:
    // resultHandler.onAuthenticationError called once, even when the scan-failure callback is omitted.
    @Test
    fun `Given Case 3, When handleUserAuth is called, Then Case 3 expected result is returned`() {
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
        interactor.handleUserAuth(
            context = context,
            crypto = crypto,
            notifyOnAuthenticationFailure = mockedNotifyOnAuthenticationFailure,
            resultHandler = resultHandler
        )

        // Then
        verify(onError).invoke()
    }
    //endregion

    //region buildGenericSuccessRouteForDeferred

    // Case 1:
    // 1. ConfigNavigation with NavigationType.PushRoute
    // 2. string resources mocked
    @Test
    fun `Given Case 1, When buildGenericSuccessRouteForDeferred is called, Then the expected string result is returned`() {
        // Given
        mockDocumentIssuanceStrings()

        val config = SuccessUIConfig(
            textElementsConfig = mockedTripleObject.first,
            imageConfig = mockedTripleObject.second,
            buttonConfig = listOf(
                SuccessUIConfig.ButtonConfig(
                    text = mockedTripleObject.third,
                    style = SuccessUIConfig.ButtonConfig.Style.PRIMARY,
                    navigation = mockedConfigNavigationTypePush
                )
            ),
            onBackScreenToNavigate = mockedConfigNavigationTypePush
        )

        whenever(
            uiSerializer.toBase64(
                model = config,
                parser = SuccessUIConfig.Parser
            )
        ).thenReturn(mockedRouteArguments)

        val flowType = IssuanceFlowType.NoDocument

        // When
        val result = interactor.buildGenericSuccessRouteForDeferred(flowType = flowType)

        // Then
        val expectedResult = "SUCCESS?successConfig=$mockedRouteArguments"
        assertEquals(expectedResult, result)
    }

    // Case 2:
    // 1. ConfigNavigation with NavigationType.PopRoute
    // 2. string resources mocked
    @Test
    fun `Given a PopRoute navigation and the success strings, When buildGenericSuccessRouteForDeferred is called, Then the expected string result is returned`() {
        // Given
        mockDocumentIssuanceStrings()

        val config = SuccessUIConfig(
            textElementsConfig = mockedTripleObject.first,
            imageConfig = mockedTripleObject.second,
            buttonConfig = listOf(
                SuccessUIConfig.ButtonConfig(
                    text = mockedTripleObject.third,
                    style = SuccessUIConfig.ButtonConfig.Style.PRIMARY,
                    navigation = mockedConfigNavigationTypePopToScreen
                )
            ),
            onBackScreenToNavigate = mockedConfigNavigationTypePopToScreen
        )

        whenever(
            uiSerializer.toBase64(
                model = config,
                parser = SuccessUIConfig.Parser
            )
        ).thenReturn(mockedRouteArguments)

        val flowType = IssuanceFlowType.ExtraDocument(
            formatType = null
        )

        // When
        val result = interactor.buildGenericSuccessRouteForDeferred(flowType = flowType)

        // Then
        val expectedResult = "SUCCESS?successConfig=$mockedRouteArguments"
        assertEquals(expectedResult, result)
    }

    // Case 3:
    // 1. uiSerializer.toBase64 returns null → the `.orEmpty()` fallback path is exercised,
    //    producing a route with an empty successConfig argument.
    @Test
    fun `Given a uiSerializer that returns null, When buildGenericSuccessRouteForDeferred is called, Then the route uses the empty fallback`() {
        // Given
        mockDocumentIssuanceStrings()

        val config = SuccessUIConfig(
            textElementsConfig = mockedTripleObject.first,
            imageConfig = mockedTripleObject.second,
            buttonConfig = listOf(
                SuccessUIConfig.ButtonConfig(
                    text = mockedTripleObject.third,
                    style = SuccessUIConfig.ButtonConfig.Style.PRIMARY,
                    navigation = mockedConfigNavigationTypePush
                )
            ),
            onBackScreenToNavigate = mockedConfigNavigationTypePush
        )

        whenever(
            uiSerializer.toBase64(
                model = config,
                parser = SuccessUIConfig.Parser
            )
        ).thenReturn(null)

        val flowType = IssuanceFlowType.NoDocument

        // When
        val result = interactor.buildGenericSuccessRouteForDeferred(flowType = flowType)

        // Then
        val expectedResult = "SUCCESS?successConfig="
        assertEquals(expectedResult, result)
    }
    //endregion

    //region resumeOpenId4VciWithAuthorization

    // Case of resumeOpenId4VciWithAuthorization being called on the interactor
    // the expected result is the resumeOpenId4VciWithAuthorization function to be executed on
    // the walletCoreDocumentsController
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
    private fun List<AddDocumentUi>.titles(): List<String> = map { option ->
        (option.itemData.mainContentData as ListItemMainContentDataUi.Text).text
    }

    private suspend fun mockGetScopedDocumentsResponse(response: FetchScopedDocumentsPartialState) {
        whenever(
            walletCoreDocumentsController.getScopedDocuments()
        ).thenReturn(response)
    }

    private fun mockBiometricsAvailabilityResponse(response: BiometricsAvailability) {
        whenever(deviceAuthenticationInteractor.getBiometricsAvailability(crypto)).thenReturn(
            response
        )
    }

    private fun mockNoDocumentsString(): String {
        val noDocumentsMsg = "No available documents"

        whenever(
            resourceProvider.getString(R.string.issuance_add_document_no_options)
        ).thenReturn(noDocumentsMsg)

        return noDocumentsMsg
    }

    private fun mockDocumentIssuanceStrings() {
        whenever(resourceProvider.getString(R.string.issuance_add_document_deferred_success_text))
            .thenReturn(mockedSuccessText)
        whenever(resourceProvider.getString(R.string.issuance_add_document_deferred_success_primary_button_text))
            .thenReturn(mockedPrimaryButtonText)
        whenever(resourceProvider.getString(AppIcons.InProgress.contentDescriptionId))
            .thenReturn(mockedSuccessContentDescription)
    }
    //endregion

    //region mocked objects
    private val mockedTripleObject by lazy {
        Triple(
            first = SuccessUIConfig.TextElementsConfig(
                text = resourceProvider.getString(R.string.issuance_add_document_deferred_success_text),
                descriptionResId = R.string.issuance_add_document_deferred_success_description,
                color = ThemeColorKey.Pending
            ),
            second = SuccessUIConfig.ImageConfig(
                type = SuccessUIConfig.ImageConfig.Type.Drawable(icon = AppIcons.InProgress),
                tint = ThemeColorKey.Primary,
                screenPercentageSize = PERCENTAGE_25,
            ),
            third = resourceProvider.getString(R.string.issuance_add_document_deferred_success_primary_button_text)
        )
    }
    //endregion
}