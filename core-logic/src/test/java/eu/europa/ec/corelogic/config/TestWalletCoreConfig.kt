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

package eu.europa.ec.corelogic.config

import eu.europa.ec.corelogic.BuildConfig
import eu.europa.ec.corelogic.model.DocumentCategory
import eu.europa.ec.corelogic.model.DocumentIdentifier
import eu.europa.ec.corelogic.model.toDocumentCategory
import eu.europa.ec.corelogic.provider.RegistrationCheckProvider
import eu.europa.ec.eudi.wallet.dcapi.DCAPIRegisteredData
import eu.europa.ec.resourceslogic.provider.ResourceProviderImpl
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TestWalletCoreConfig {

    private val config: WalletCoreConfig = mock(defaultAnswer = Mockito.CALLS_REAL_METHODS)

    /** The issuers issue the EHIC as an SD-JWT VC with this vct. */
    @Test
    fun `Given the EHIC SD-JWT VC, When its category is looked up, Then it is Health`() {
        // Given
        val ehic = DocumentIdentifier.OTHER(formatType = "urn:eudi:ehic:1")

        // When
        val category = ehic.toDocumentCategory(allCategories = config.documentCategories)

        // Then
        assertEquals(DocumentCategory.Health, category)
    }

    /** Wallet Core refuses a presentation link whose scheme its OpenID4VP configuration lacks. */
    @Test
    fun `Given the presentation schemes the wallet registers, When the Wallet Core configuration is built, Then OpenID4VP accepts exactly those schemes`() {
        // Given
        val registered = setOf(
            BuildConfig.OPENID4VP_SCHEME,
            BuildConfig.EUDI_OPENID4VP_SCHEME,
            BuildConfig.MDOC_OPENID4VP_SCHEME,
            BuildConfig.HAIP_OPENID4VP_SCHEME,
            BuildConfig.EU_EAAP_OPENID4VP_SCHEME
        )
        val walletCoreConfig = buildWalletCoreConfig()

        // When
        val accepted = walletCoreConfig.config.openId4VpConfig?.schemes.orEmpty().toSet()

        // Then
        assertEquals(registered, accepted)
    }

    /** Android is told the types of the documents, never what is in them. */
    @Test
    fun `Given the reference configuration, When documents are registered for the Digital Credential API, Then only their types are given to Android`() {
        // Given
        val walletCoreConfig = buildWalletCoreConfig()

        // When
        val registeredData = walletCoreConfig.config.dcapiConfig?.registeredData

        // Then
        assertEquals(DCAPIRegisteredData.TYPES_ONLY, registeredData)
    }

    private fun buildWalletCoreConfig(): WalletCoreConfig {
        val registrationCheckProvider: RegistrationCheckProvider = mock {
            on { isEnabled() } doReturn false
        }
        return WalletCoreConfigImpl(
            registrationCheckProvider = registrationCheckProvider,
            resourceProvider = ResourceProviderImpl(RuntimeEnvironment.getApplication())
        )
    }
}
