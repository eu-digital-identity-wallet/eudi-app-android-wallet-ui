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
import eu.europa.ec.businesslogic.extension.safeAsync
import eu.europa.ec.businesslogic.util.LocaleUtils
import eu.europa.ec.commonfeature.config.IssuanceFlowType
import eu.europa.ec.commonfeature.config.SuccessUIConfig
import eu.europa.ec.commonfeature.interactor.DeviceAuthenticationInteractor
import eu.europa.ec.corelogic.controller.FetchScopedDocumentsPartialState
import eu.europa.ec.corelogic.controller.IssuanceMethod
import eu.europa.ec.corelogic.controller.IssueDocumentsPartialState
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.model.FormatType
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.corelogic.model.ScopedDocumentDomain
import eu.europa.ec.corelogic.model.UntrustedIssuerReasonDomain
import eu.europa.ec.eudi.wallet.document.DocumentId
import eu.europa.ec.issuancefeature.ui.add.model.AddDocumentOptions
import eu.europa.ec.issuancefeature.ui.add.model.AddDocumentUi
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.ThemeColorKey
import eu.europa.ec.uilogic.component.utils.PERCENTAGE_25
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.navigation.CommonScreens
import eu.europa.ec.uilogic.navigation.DashboardScreens
import eu.europa.ec.uilogic.navigation.IssuanceScreens
import eu.europa.ec.uilogic.navigation.helper.generateComposableArguments
import eu.europa.ec.uilogic.navigation.helper.generateComposableNavigationLink
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.util.Locale

sealed class AddDocumentInteractorIssueDocumentsPartialState {
    /**
     * The documents in [documentIds] were issued. [notIssuedDocuments] names those of the request
     * that the issuer did not issue, when there are any.
     */
    data class Success(
        val documentIds: List<DocumentId>,
        val notIssuedDocuments: List<LocalizedLabel> = emptyList(),
    ) : AddDocumentInteractorIssueDocumentsPartialState()

    data object DeferredSuccess : AddDocumentInteractorIssueDocumentsPartialState()

    data class Failure(val errorMessage: String) : AddDocumentInteractorIssueDocumentsPartialState()

    data class IssuerNotTrusted(
        val reason: UntrustedIssuerReasonDomain,
    ) : AddDocumentInteractorIssueDocumentsPartialState()

    data class UserAuthRequired(
        val crypto: BiometricCrypto,
        val resultHandler: DeviceAuthenticationResult,
    ) : AddDocumentInteractorIssueDocumentsPartialState()
}

sealed class AddDocumentInteractorScopedPartialState {
    data class Success(val options: AddDocumentOptions) : AddDocumentInteractorScopedPartialState()
    data class NoOptions(val errorMsg: String) : AddDocumentInteractorScopedPartialState()
    data class Failure(val error: String) : AddDocumentInteractorScopedPartialState()

    data object NoTrustedIssuers : AddDocumentInteractorScopedPartialState()
}

interface AddDocumentInteractor {
    fun getAddDocumentOption(
        flowType: IssuanceFlowType,
    ): Flow<AddDocumentInteractorScopedPartialState>

    suspend fun updateLocalizedNames(
        currentOptions: AddDocumentOptions,
        languageTags: String,
    ): AddDocumentOptions

    fun issueDocuments(
        issuanceMethod: IssuanceMethod,
        configIds: List<String>,
        issuerId: String,
    ): Flow<AddDocumentInteractorIssueDocumentsPartialState>

    fun handleUserAuth(
        context: Context,
        crypto: BiometricCrypto,
        notifyOnAuthenticationFailure: Boolean,
        resultHandler: DeviceAuthenticationResult
    )

    fun buildGenericSuccessRouteForDeferred(flowType: IssuanceFlowType): String

    fun resumeOpenId4VciWithAuthorization(uri: String): Boolean
}

class AddDocumentInteractorImpl(
    private val walletCoreDocumentsController: WalletCoreDocumentsController,
    private val deviceAuthenticationInteractor: DeviceAuthenticationInteractor,
    private val resourceProvider: ResourceProvider,
    private val uiSerializer: UiSerializer,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AddDocumentInteractor {

    private val genericErrorMsg
        get() = resourceProvider.genericErrorMessage()

    override fun getAddDocumentOption(
        flowType: IssuanceFlowType,
    ): Flow<AddDocumentInteractorScopedPartialState> =
        flow {
            when (val state = walletCoreDocumentsController.getScopedDocuments()) {
                is FetchScopedDocumentsPartialState.Failure -> emit(
                    AddDocumentInteractorScopedPartialState.Failure(
                        error = state.errorMessage
                    )
                )

                is FetchScopedDocumentsPartialState.NoTrustedIssuers -> emit(
                    AddDocumentInteractorScopedPartialState.NoTrustedIssuers
                )

                is FetchScopedDocumentsPartialState.Success -> {
                    val formatType: FormatType? =
                        (flowType as? IssuanceFlowType.ExtraDocument)?.formatType
                    val documents = state.documents.filter { document ->
                        (formatType == null || document.formatType == formatType) &&
                                (flowType !is IssuanceFlowType.NoDocument || document.isPid)
                    }

                    if (documents.isEmpty()) {
                        emit(
                            AddDocumentInteractorScopedPartialState.NoOptions(
                                errorMsg = resourceProvider.getString(R.string.issuance_add_document_no_options)
                            )
                        )
                    } else {
                        emit(
                            AddDocumentInteractorScopedPartialState.Success(
                                options = buildOptions(documents, resourceProvider.getLocale()),
                            )
                        )
                    }
                }
            }
        }.safeAsync(dispatcher) {
            AddDocumentInteractorScopedPartialState.Failure(
                error = it.localizedMessage ?: genericErrorMsg
            )
        }

    override suspend fun updateLocalizedNames(
        currentOptions: AddDocumentOptions,
        languageTags: String,
    ): AddDocumentOptions = withContext(dispatcher) {
        runCatching {
            val locale =
                LocaleUtils.getLocaleFromSelectedLanguage(languageTags.substringBefore(','))
            currentOptions.map { (issuer, items) ->
                issuer to items.map { option ->
                    val title = ListItemMainContentDataUi.Text(text = option.title.resolve(locale))
                    option.copy(itemData = option.itemData.copy(mainContentData = title))
                }.sortedByTitle()
            }
        }.getOrDefault(currentOptions)
    }

    private fun buildOptions(
        documents: List<ScopedDocumentDomain>,
        locale: Locale,
    ): AddDocumentOptions = documents
        .sortedBy { document -> document.credentialIssuerOrder }
        .groupBy { document -> document.credentialIssuerId }
        .map { (issuer, issuerDocuments) ->
            val (pidDocuments, otherDocuments) = issuerDocuments.partition { document -> document.isPid }
            val items = buildList {
                if (pidDocuments.isNotEmpty()) {
                    val pidIds = pidDocuments.map { document -> document.configurationId }
                    add(
                        createOption(
                            issuer = issuer,
                            configurationIds = pidIds,
                            itemId = "${issuer}_${pidIds.joinToString(",")}",
                            title = LocalizedLabel(
                                resourceProvider.getString(R.string.issuance_add_document_pid_combined)
                            ),
                            locale = locale,
                        )
                    )
                }
                otherDocuments.forEach { document ->
                    add(
                        createOption(
                            issuer = issuer,
                            configurationIds = listOf(document.configurationId),
                            itemId = document.configurationId,
                            title = document.name,
                            locale = locale,
                        )
                    )
                }
            }
            issuer to items.sortedByTitle()
        }

    private fun List<AddDocumentUi>.sortedByTitle(): List<AddDocumentUi> =
        sortedWith(
            compareBy<AddDocumentUi> { option ->
                (option.itemData.mainContentData as ListItemMainContentDataUi.Text).text.lowercase()
            }.thenBy { option -> option.itemData.itemId }
        )

    private fun createOption(
        issuer: String,
        configurationIds: List<String>,
        itemId: String,
        title: LocalizedLabel,
        locale: Locale,
    ): AddDocumentUi = AddDocumentUi(
        credentialIssuerId = issuer,
        configurationIds = configurationIds,
        title = title,
        itemData = ListItemDataUi(
            itemId = itemId,
            mainContentData = ListItemMainContentDataUi.Text(text = title.resolve(locale)),
            trailingContentData = ListItemTrailingContentDataUi.Icon(iconData = AppIcons.Add),
        )
    )

    override fun issueDocuments(
        issuanceMethod: IssuanceMethod,
        configIds: List<String>,
        issuerId: String,
    ): Flow<AddDocumentInteractorIssueDocumentsPartialState> = flow {

        walletCoreDocumentsController.issueDocuments(
            issuanceMethod = issuanceMethod,
            configIds = configIds,
            issuerId = issuerId
        ).collect { state ->

            val successIds: MutableList<String> = mutableListOf()
            val notIssued: MutableList<LocalizedLabel> = mutableListOf()
            var isDeferred = false
            var issuerNotTrustedReason: UntrustedIssuerReasonDomain? = null
            var error: String? = null
            var authenticationData: Pair<BiometricCrypto, DeviceAuthenticationResult>? = null

            when (state) {
                is IssueDocumentsPartialState.DeferredSuccess -> {
                    isDeferred = true
                }

                is IssueDocumentsPartialState.Failure -> {
                    error = state.errorMessage
                }

                is IssueDocumentsPartialState.IssuerNotTrusted -> {
                    issuerNotTrustedReason = state.reason
                }

                is IssueDocumentsPartialState.PartialSuccess -> {
                    successIds.addAll(state.documentIds)
                    notIssued.addAll(state.nonIssuedDocuments.values)
                }

                is IssueDocumentsPartialState.PartialSuccessWithUntrustedIssuer -> {
                    successIds.addAll(state.issuedDocumentIds)
                    notIssued.addAll(state.untrustedDocuments.values)
                    notIssued.addAll(state.nonIssuedDocuments.values)
                }

                is IssueDocumentsPartialState.Success -> {
                    successIds.addAll(state.documentIds)
                }

                is IssueDocumentsPartialState.UserAuthRequired -> {
                    authenticationData = state.crypto to state.resultHandler
                }
            }

            val state = if (issuerNotTrustedReason != null) {
                AddDocumentInteractorIssueDocumentsPartialState.IssuerNotTrusted(
                    reason = issuerNotTrustedReason
                )
            } else if (isDeferred) {
                AddDocumentInteractorIssueDocumentsPartialState.DeferredSuccess
            } else if (successIds.isNotEmpty()) {
                AddDocumentInteractorIssueDocumentsPartialState.Success(
                    documentIds = successIds,
                    notIssuedDocuments = notIssued,
                )
            } else if (error != null) {
                AddDocumentInteractorIssueDocumentsPartialState.Failure(error)
            } else if (authenticationData != null) {
                AddDocumentInteractorIssueDocumentsPartialState.UserAuthRequired(
                    authenticationData.first,
                    authenticationData.second
                )
            } else {
                AddDocumentInteractorIssueDocumentsPartialState.Failure(genericErrorMsg)
            }

            emit(state)
        }
    }.safeAsync {
        AddDocumentInteractorIssueDocumentsPartialState.Failure(
            errorMessage = it.localizedMessage ?: genericErrorMsg
        )
    }

    override fun handleUserAuth(
        context: Context,
        crypto: BiometricCrypto,
        notifyOnAuthenticationFailure: Boolean,
        resultHandler: DeviceAuthenticationResult
    ) {
        when (deviceAuthenticationInteractor.getBiometricsAvailability(crypto)) {
            is BiometricsAvailability.CanAuthenticate -> {
                deviceAuthenticationInteractor.authenticateWithBiometrics(
                    context = context,
                    crypto = crypto,
                    notifyOnAuthenticationFailure = notifyOnAuthenticationFailure,
                    resultHandler = resultHandler
                )
            }

            is BiometricsAvailability.NonEnrolled -> {
                resultHandler.onAuthenticationError()
                deviceAuthenticationInteractor.launchBiometricSystemScreen(crypto)
            }

            is BiometricsAvailability.Failure -> {
                resultHandler.onAuthenticationError()
            }
        }
    }

    override fun buildGenericSuccessRouteForDeferred(flowType: IssuanceFlowType): String {
        val navigation = when (flowType) {
            is IssuanceFlowType.NoDocument -> ConfigNavigation(
                navigationType = NavigationType.PushRoute(
                    route = DashboardScreens.Dashboard.screenRoute,
                    popUpToRoute = IssuanceScreens.AddDocument.screenRoute
                ),
            )

            is IssuanceFlowType.ExtraDocument -> ConfigNavigation(
                navigationType = NavigationType.PopTo(
                    screen = DashboardScreens.Dashboard
                )
            )
        }
        val successScreenArguments = getSuccessScreenArgumentsForDeferred(navigation)
        return generateComposableNavigationLink(
            screen = CommonScreens.Success,
            arguments = successScreenArguments
        )
    }

    override fun resumeOpenId4VciWithAuthorization(uri: String): Boolean {
        return walletCoreDocumentsController.resumeOpenId4VciWithAuthorization(uri)
    }

    private fun getSuccessScreenArgumentsForDeferred(
        navigation: ConfigNavigation
    ): String {
        val (textElementsConfig, imageConfig, buttonText) = Triple(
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

        return generateComposableArguments(
            mapOf(
                SuccessUIConfig.serializedKeyName to uiSerializer.toBase64(
                    SuccessUIConfig(
                        textElementsConfig = textElementsConfig,
                        imageConfig = imageConfig,
                        buttonConfig = listOf(
                            SuccessUIConfig.ButtonConfig(
                                text = buttonText,
                                style = SuccessUIConfig.ButtonConfig.Style.PRIMARY,
                                navigation = navigation
                            )
                        ),
                        onBackScreenToNavigate = navigation,
                    ),
                    SuccessUIConfig.Parser
                ).orEmpty()
            )
        )
    }
}