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

package eu.europa.ec.businesslogic.config

import eu.europa.ec.businesslogic.BuildConfig

/**
 * The custom schemes on which the wallet accepts OpenID4VP presentation requests.
 *
 * The deep-link router opens the presentation flow for these schemes, and Wallet Core accepts
 * request links only on them. Each one also needs its intent filter in the manifest.
 */
val openId4VpSchemes: List<String> = listOf(
    BuildConfig.OPENID4VP_SCHEME,
    BuildConfig.EUDI_OPENID4VP_SCHEME,
    BuildConfig.MDOC_OPENID4VP_SCHEME,
    BuildConfig.HAIP_OPENID4VP_SCHEME,
    BuildConfig.EU_EAAP_OPENID4VP_SCHEME
)
