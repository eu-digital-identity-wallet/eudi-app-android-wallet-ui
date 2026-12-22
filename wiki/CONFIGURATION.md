# How to configure the application

## Table of contents

* [General configuration](#general-configuration)
* [Transaction data configuration](#transaction-data-configuration)
* [Trust Mark configuration](#trust-mark-configuration)
* [Production configuration reference](#production-configuration-reference)
* [Deep link scheme configuration](#deep-link-scheme-configuration)
* [Scoped Issuance Document Configuration](#scoped-issuance-document-configuration)
* [How to work with self-signed certificates](#how-to-work-with-self-signed-certificates)
* [Theme configuration](#theme-configuration)
* [Pin Storage configuration](#pin-storage-configuration)
* [PIN throttle configuration](#pin-throttle-configuration)
* [Analytics configuration](#analytics-configuration)
* [Deferred Issuance configuration](#deferred-issuance-configuration)

## General configuration

Wallet Core settings are exposed through the `WalletCoreConfig` interface inside the
**core-logic** module. `logicCoreModule` constructs and injects SDK dependencies using this
configuration:

```kotlin
interface WalletCoreConfig {
    // 1. Wallet Core SDK configuration, including trust, OpenID4VP, DCAPI, and key settings.
    val config: EudiWalletConfig

    // 2. Issuing APIs.
    val issuersConfig: List<VciConfig>

    // 3. Document category grouping used by the UI.
    val documentCategories: DocumentCategories

    // 4. Revocation/status check interval.
    val revocationInterval: Duration

    // 5. Credential issuance and re-issuance policy.
    val documentIssuanceConfig: DocumentIssuanceConfig

    // 6. Wallet Provider Host.
    val walletProviderHost: String

    // 7. Trust Mark source.
    val trustMarkSource: TrustMarkSource

    // 8. Registration-certificate checking, read once per process from the Settings switch.
    val isRegistrationCheckEnabled: Boolean

    // 9. Reader authentication enforcement, passed to Wallet Core and used by the app's
    //    pre-consent reader gate.
    val readerAuthenticationEnforcement: ReaderAuthenticationEnforcement

    // 10. How long a factory reset waits for background work and document operations;
    //     default 30.seconds.
    val workerStopTimeout: Duration

    // 11. Deferred Issuance polling and retry settings, shared by every deferred document.
    val deferredIssuanceConfig: DeferredIssuanceConfig

}
```

Configure environment-specific values **per flavor** by providing a `WalletCoreConfigImpl` for
each build variant:

* `core-logic/src/demo/java/eu/europa/ec/corelogic/config/WalletCoreConfigImpl.kt`
* `core-logic/src/dev/java/eu/europa/ec/corelogic/config/WalletCoreConfigImpl.kt`

Each flavor can use different issuer configs, wallet provider hosts, and trust stores.
Shared defaults are defined on `WalletCoreConfig` and can be
overridden by a flavor when needed.

1. Issuing API

   The Issuing API is configured via the `issuersConfig` property:

    ```kotlin
    override val issuersConfig: List<VciConfig>
        get() = listOf(
            VciConfig(
                issuerUrl = "https://ec.dev.issuer.eudiw.dev",
                config = OpenId4VciManager.Config.Builder()
                    .withClientAuthenticationType(
                        OpenId4VciManager.ClientAuthenticationType.AttestationBased(
                            clientId = "eudiw-abca"
                        )
                    )
                    .withAuthFlowRedirectionURI(BuildConfig.ISSUE_AUTHORIZATION_DEEPLINK)
                    .withParUsage(OpenId4VciManager.Config.ParUsage.IF_SUPPORTED)
                    .withDPopConfig(DPopConfig.Default)
                    .withSupportedCredentialReusePolicies(
                        CredentialReusePolicies.Supported(
                            policyTypes = setOf(
                                EudiReusePolicyType.RotatingBatch,
                                EudiReusePolicyType.OnceOnly,
                                EudiReusePolicyType.LimitedTime
                            )
                        )
                    )
                    .build(),
                order = 0
            ),
            VciConfig(
                issuerUrl = "https://dev.issuer-backend.eudiw.dev",
                logoOrigins = listOf("https://eudiw.dev"),
                config = OpenId4VciManager.Config.Builder()
                    .withClientAuthenticationType(
                        OpenId4VciManager.ClientAuthenticationType.AttestationBased(
                            clientId = "eudiw-abca"
                        )
                    )
                    .withAuthFlowRedirectionURI(BuildConfig.ISSUE_AUTHORIZATION_DEEPLINK)
                    .withParUsage(OpenId4VciManager.Config.ParUsage.IF_SUPPORTED)
                    .withDPopConfig(DPopConfig.Default)
                    .withSupportedCredentialReusePolicies(
                        CredentialReusePolicies.Supported(
                            policyTypes = setOf(
                                EudiReusePolicyType.RotatingBatch,
                                EudiReusePolicyType.OnceOnly,
                                EudiReusePolicyType.LimitedTime
                            )
                        )
                    )
                    .build(),
                order = 1
            )
        )
    ```

   The URLs above are the `dev` flavor's values, shown as an example; the `demo` flavor uses
   `https://issuer.eudiw.dev` and `https://issuer-backend.eudiw.dev`. Adjust the configuration per
   flavor in the corresponding `WalletCoreConfigImpl`. The `order` property controls how issuers are
   displayed in the add-document flow.

   With the default ETSI proof profile, an issuer configuration that uses key attestation needs
   a Nonce Endpoint that returns a `c_nonce`.

2. Wallet Provider Host

   The Wallet Provider Host is configured via the `walletProviderHost` property:

    ```kotlin
    override val walletProviderHost: String
        get() = "https://dev.wallet-provider.eudiw.dev"
    ```

   Again, set a different value per flavor in the corresponding `WalletCoreConfigImpl`. This host is
   used by wallet attestation flows and must point to the wallet provider service for the selected
   environment.

3. Trusted certificates and trusted lists

   Trust is configured via the `config` property. Both reference flavors (`dev` and `demo`) use
   the same trust model:

   **ETSI trusted lists — LoTE.** Trust anchors are downloaded at runtime from ETSI TS 119 602
   Lists of Trusted Entities (LoTE), and one shared trust source feeds issuer trust, status-list
   signer trust, reader/verifier authentication, and registration-certificate trust:

    ```kotlin
    _config = EudiWalletConfig {
        configureEtsiTrust {
            loteLocations(
                SupportedLists(
                    pidProviders = Uri("https://trustedlist.../PIDProviders.jwt"),
                    wrpacProviders = Uri("https://trustedlist.../WRPACProviders.jwt"),
                    wrprcProviders = Uri("https://trustedlist.../WRPRCProviders.jwt"),
                    pubEaaProviders = Uri("https://trustedlist.../PubEAAProviders.jwt")
                )
            )
            classifications(
                AttestationClassifications(
                    pids = AttestationIdentifierPredicate.any(
                        identifiers = setOf(
                            AttestationIdentifier.MDoc(docType = DocumentIdentifier.MdocPid.formatType),
                            AttestationIdentifier.SDJwtVc(vct = DocumentIdentifier.SdJwtPid.formatType)
                        )
                    )
                )
            )
            // the certificate that signs the lists, or a CA that issues only list-signing certificates
            loteSignerTrustAnchors(resourceProvider.getX509CertificateFromRaw(R.raw.pidissuerca02_eu))
            // dev/demo only — remove for production:
            relaxCertificateProfiles()
            pkixRevocationPolicy(PkixRevocationPolicy.Disabled)
        }
        // issuer trust, status-list trust and reader auth inherit the LoTE trust source
        configureIssuerTrust {
            // Enforce credential issuer trust for PIDs; other attestations are informational.
            policy {
                default(TrustPolicy.Action.INFORM)
                forContext(VerificationContext.PID, TrustPolicy.Action.ENFORCE)
            }
            requireSignedMetadata()
            // the issuer half of the registration check; driven by the Settings switch,
            // so Disabled unless the user turns it on
            configureIssuerRegistrationPolicy(
                if (isRegistrationCheckEnabled) {
                    IssuerRegistrationPolicy.Enabled
                } else {
                    IssuerRegistrationPolicy.Disabled
                }
            )
        }
        configureDocumentStatusResolver {
            configureTrust {
                // The reference flavors use an informational policy for status-list trust.
                policy { default(TrustPolicy.Action.INFORM) }
            }
        }
        configureReaderAuthentication {
            // Both flavors use ENFORCE_IF_PRESENT. If the reader authenticates, the app requires
            // trust for the whole request before consent.
            setEnforcement(readerAuthenticationEnforcement)
        }
        // the verifier half of the same switch
        configureWrpRegistrationPolicy(
            if (isRegistrationCheckEnabled) {
                WrpRegistrationPolicy.Enabled
            } else {
                WrpRegistrationPolicy.Disabled
            }
        )
    }
    ```

   Each block draws on the shared LoTE trust source — issuer trust, status-list signer trust,
   reader/verifier authentication, and the registration certificates of issuers and verifiers — and
   the trusted/untrusted behavior varies per presentation protocol. Change these values carefully.

   **Signed issuer metadata.** `requireSignedMetadata()` applies whether the registration check is on
   or off: an issuer whose metadata is unsigned, or whose signing chain does not validate against
   `wrpacProviders`, is refused when its offer is resolved, when wallet-initiated issuance starts, and when the app reads
   its metadata. The switch adds the registration-certificate check. See
   [GO_LIVE.md](GO_LIVE.md#etsi-trusted-lists-lote).

   **Credential issuer-trust policy.** Both reference flavors use `ENFORCE` for the configured mdoc
   and SD-JWT PID types and default to `INFORM` for other attestations. The Wallet keeps
   classification limited to those PID types. `ENFORCE` requires verified credential issuer trust
   for PID issuance. For other attestations, `INFORM` allows issuance to continue when that trust
   is unverified or untrusted. Other configured checks still apply.

   **Two trust layers.** An access certificate answers *who is this party*, a registration
   certificate answers *what is it registered to do*. They are checked independently. Issuer
   screens use the stored trust verdict and distinguish trusted, untrusted, not evaluated and
   unavailable results. The registration layer is governed by the setting described below.

   With the registration check **on**, issuance requires a verified issuer registration covering
   the credential being issued. Credential issuer-trust enforcement still follows the per-type
   policy above. On the presentation path, a failed registration evaluation or a request reaching
   beyond the registered scope triggers a warning that the user must acknowledge before sharing.
   The verified badge requires a trusted access certificate and no failed registration result.
   A request that exceeds its verified registration scope keeps the badge and marks the affected
   claims.

   **The registration-certificate setting.** *Check Registration Certificates* in the app's Settings
   drives both `configureIssuerRegistrationPolicy` and `configureWrpRegistrationPolicy` from one
   preference, and it **ships off**. Changes take effect after an app restart, as indicated in
   Settings.

   With the setting off, the app hides registration details and warnings, skips registration-based
   issuance checks, and bases the verified badge on the access certificate alone. **Turn the setting
   on for production** — see [GO_LIVE.md](GO_LIVE.md#registration-certificates-the-second-trust-layer).

   **Static trust anchors (alternative).** To configure reader trust from certificates in raw
   resources:

    ```kotlin
    _config = EudiWalletConfig {
        configureReaderAuthentication {
            trustedCertificates(context, R.raw.your_reader_ca)
            setEnforcement(readerAuthenticationEnforcement)
        }
    }
    ```

   `trustedCertificates` accepts multiple resources; pass the trust anchors your environment requires.
   The reference flavors register no static reader-trust anchors; reader trust comes from the LoTE
   lists. The `pidissuerca02_*` certificates under
   [`resources-logic/src/main/res/raw`](../resources-logic/src/main/res/raw) are **not** reader-trust
   anchors — they are the RQES document-retrieval trust anchors, configured
   separately in `RQESConfigImpl` (see the RQES subsection under
   [General configuration](#general-configuration)). `pidissuerca02_eu` also anchors the signer of the
   development trusted lists (`loteSignerTrustAnchors` above).

   Both reference flavors use the configured ETSI trusted lists for reader authentication. Use
   `trustedCertificates(...)` when your deployment needs explicit reader trust anchors, which take
   precedence over the shared trusted-list configuration for reader authentication, and verify the
   selected trust source with your deployment's readers.

   Both reference flavors show "Presentation blocked" for an mdoc request signed only with
   an untrusted reader certificate. The wallet also shows this sheet if any reader signature
   fails verification, under every reader authentication policy. This applies to proximity
   and ISO mdoc over the Digital Credential API.

   Configure trust for registration certificates separately from reader authentication. Use the
   registration-certificate list in `configureEtsiTrust`, or supply explicit trust through
   `configureWrpRegistrationTrust(...)` and `configureIssuerRegistrationTrust(...)`. Configure these
   trust sources before enabling registration checking: with the check on and nothing vouching for
   registration certificates (for issuers, when signed metadata is required), Wallet Core
   refuses to build `EudiWallet` (`IllegalArgumentException`). With `configureEtsiTrust` but no
   `wrprcProviders` list, the wallet builds, every registration certificate fails as
   `UNTRUSTED_PROVIDER`, and with the check on every issuance is refused.

   Configure `EudiWalletConfig` per flavor inside the appropriate `WalletCoreConfigImpl`. The
   development trusted-list URLs (and any demo/development trust anchors) must be replaced before
   production.

4. Preregistered Client Scheme

   If you plan to use *ClientIdScheme.Preregistered* for the OpenId4VP configuration, add it to the
   existing list: `withClientIdSchemes` replaces the list, it does not add to it. For a verifier that
   signs its requests, also pass its public keys (`jwkSet`) and, if it is not ES256, its algorithm
   (`jwsAlgorithm`).

    ```kotlin
    const val OPENID4VP_VERIFIER_API_URI = "your_verifier_url"
    const val OPENID4VP_VERIFIER_LEGAL_NAME = "your_verifier_legal_name"
    const val OPENID4VP_VERIFIER_CLIENT_ID = "your_verifier_client_id"
    
    configureOpenId4Vp {
        withClientIdSchemes(
            listOf(
                ClientIdScheme.X509SanDns,
                ClientIdScheme.X509Hash,
                ClientIdScheme.Preregistered(
                    listOf(
                        PreregisteredVerifier(
                            clientId = OPENID4VP_VERIFIER_CLIENT_ID,
                            verifierApi = OPENID4VP_VERIFIER_API_URI,
                            legalName = OPENID4VP_VERIFIER_LEGAL_NAME
                        )
                    )
                )
            )
        )
    }
    ```

5. RQES

   Via the *ConfigLogic* interface inside the business-logic module.

    ```kotlin
    interface ConfigLogic {
        /**
         * RQES Config.
         */
        val rqesConfig: EudiRQESUiConfig
    }
    ```

   You can configure the *RQESConfig*, which implements the EudiRQESUiConfig interface from the
   RQESUi SDK, per flavor. Both implementations are inside the business-logic module at
   `business-logic/src/demo/java/eu/europa/ec/businesslogic/config/RQESConfigImpl.kt` and
   `business-logic/src/dev/java/eu/europa/ec/businesslogic/config/RQESConfigImpl.kt`.

    ```kotlin
    class RQESConfigImpl : EudiRQESUiConfig {

        // Optional. Default English translations will be used if not set.
        override val translations: Map<String, Map<LocalizableKey, String>> get()

        // Optional. Default theme will be used if not set.
        override val themeManager: ThemeManager get()

        override val qtsps: List<QtspData> get()

        // Optional. Default is false.
        override val printLogs: Boolean get()

        // Optional. Default is null; the app supplies it for transaction history.
        override val signingLogger: RqesSigningLogger? get()

        override val documentRetrievalConfig: DocumentRetrievalConfig get()
    }
    ```

   Both reference flavors supply `signingLogger` to include signing activity in transaction history.
   Keep it configured independently of `printLogs`, which controls diagnostic output.

   Example:

    ```kotlin
    class RQESConfigImpl(
        private val context: Context,
        override val signingLogger: RqesSigningLogger,
    ) : EudiRQESUiConfig {

        override val qtsps: List<QtspData>
            get() = listOf(
                QtspData(
                    name = "your_name",
                    endpoint = "your_endpoint".toUriOrEmpty(),
                    tsaUrl = "your_tsaUrl",
                    clientId = "your_clientid",
                    clientSecret = "your_secret_or_non_confidential_demo_value",
                    authFlowRedirectionURI = URI.create("your_uri"),
                    hashAlgorithm = HashAlgorithmOID.SHA_256,
                )
            )

        override val printLogs: Boolean get() = BuildConfig.DEBUG

        override val documentRetrievalConfig: DocumentRetrievalConfig
            get() = DocumentRetrievalConfig.X509Certificates(
                context = context,
                certificates = listOf(R.raw.my_certificate),
                shouldLog = should_log_option, // Optional certificate-retrieval diagnostics.
            )
    }
    ```

   The existing `ConfigLogicImpl` supplies the logger to `RQESConfigImpl`. Preserve that wiring
   when adding another flavor. See [Transaction history](GO_LIVE.md#transaction-history) for the
   resulting app behavior.

   Do not hardcode real production OAuth client secrets in the mobile app. Prefer a public-client
   profile, backend mediation, or another pattern approved by the QTSP and security team.

6. Wallet Activation

   You can enable or disable the PID Wallet Activation flow. If you choose to enable this feature, the Wallet will not be operational unless a PID is issued first.
   With this feature disabled, there are no such limitations, and the Wallet can operate without a PID being issued beforehand.

   Via the *ConfigLogic* interface inside the business-logic module.

   ```kotlin
   interface ConfigLogic {

       /**
        * Set if the wallet requires PID Activation.
        */
       val forcePidActivation: Boolean get() = false
   }
   ```

## Transaction data configuration

Both `dev` and `demo` enable QES approval and QES request transaction data in their
`WalletCoreConfigImpl` OpenID4VP configuration:

```kotlin
configureOpenId4Vp {
    withTransactionDataTypes(
        TransactionDataType.QES_APPROVAL,
        TransactionDataType.QES
    )
}
```

Keep this alongside the other OpenID4VP settings in any flavor that supports these requests.
The app also displays recorded signing-request details in transaction history. A type that is not
configured is refused by the OpenID4VP library. Add another type only once the app can display it
and handle it throughout the request flow. The wallet declines a request whose transaction data it
cannot display in full. See
[Transaction history](GO_LIVE.md#transaction-history) for the displayed information.

## Trust Mark configuration

[`WalletCoreConfig.trustMarkSource`](../core-logic/src/main/java/eu/europa/ec/corelogic/config/WalletCoreConfig.kt)
selects how Trust Mark information is supplied. Both reference flavors inherit this shared static
default:

```kotlin
val trustMarkSource: TrustMarkSource
    get() = TrustMarkSource.Static(
        information = TrustMarkInformation(
            trustMarkResourceURL = "https://gist.githubusercontent.com/sraptis-scy/025334375fe26177d9a7bcb60fd8a93f/raw/TrustMarkResource.json",
            listOfCertifiedWalletsURL = "https://eidas.ec.europa.eu/efda/wallet/certified",
            walletSolutionInfoPageURL = "https://eidas.ec.europa.eu/efda/wallet/certified?id=WALLET_SOLUTION_ID",
        )
    )
```

`provideEudiWallet` in
[`LogicCoreModule`](../core-logic/src/main/java/eu/europa/ec/corelogic/di/LogicCoreModule.kt)
passes the configured source to the SDK:

```kotlin
val eudiWallet = EudiWallet(
    context = context,
    config = walletCoreConfig.config,
    walletProvider = walletCoreAttestationProvider,
    trustMarkSource = walletCoreConfig.trustMarkSource,
) {
    withLogger(walletCoreLogController)
    withTransactionLogger(walletCoreTransactionLogController)
    withKtorHttpClientFactory { httpClient }
    withDCAPIRegistration(walletCoreDCAPIRegistrationController)
}
eudiWallet.addTransferEventListener(walletCoreTransactionLogController)
```

To change the Trust Mark settings for a build flavor, override `trustMarkSource` in its
`WalletCoreConfigImpl`. Use `TrustMarkSource.Static` for predefined information, or
`TrustMarkSource.Dynamic` with a `TrustMarkProvider` that supplies the information at runtime.

The SDK fetches JSON from `trustMarkResourceURL` with a plain GET; neither the resource nor its
image is signed. The Trust Mark screen displays the image from the configured resource's
`image.url` above its localized text. The image must be an `https` URL; any other address is not
loaded. Host the resource and image on infrastructure controlled by your organization or the
certification authority.

"EUDI Wallet Provider Trusted List" opens `listOfCertifiedWalletsURL` in the browser.
"Certification information page" opens `walletSolutionInfoPageURL` in the browser.
Both links include an external-link icon and are available in the introduction and About views.

Static configuration does not bundle the resource or make it available offline. The configured
Gist is a development sample and `WALLET_SOLUTION_ID` is a literal placeholder. Displaying the
information does not verify certification, recognition, expiry, revocation or wallet instance
attestation. See [Trust Mark deployment](GO_LIVE.md#trust-mark-deployment) before using a production
configuration.

## Production configuration reference

The following table summarizes the main values an implementer must review before release. For a
complete production process, see [GO_LIVE.md](GO_LIVE.md).

| Configuration                              | Where it is defined                                                                                                                       | What to put in production                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
|--------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| App ID                                     | `app/build.gradle.kts`                                                                                                                    | A reverse-DNS package name owned by the implementer, for example `eu.example.wallet`. Do not change after public release unless publishing a separate app.                                                                                                                                                                                                                                                                                                                                                                           |
| App name suffix                            | `build-logic/convention/src/main/kotlin/project/convention/logic/AppFlavor.kt`                                                            | Empty for production. Keep suffixes only for dev/test builds.                                                                                                                                                                                                                                                                                                                                                                                                                                                                        |
| Build flavor                               | `AppFlavor.kt` and matching source sets                                                                                                   | Add a dedicated production flavor, for example `prod`, instead of reusing `dev` or `demo`.                                                                                                                                                                                                                                                                                                                                                                                                                                           |
| Issuer URLs                                | `core-logic/src/<flavor>/java/.../WalletCoreConfigImpl.kt`                                                                                | HTTPS URLs for approved production OpenID4VCI issuers, each exactly the issuer's `credential_issuer` identifier, including any trailing slash. Offers naming another issuer, or a `credential_offer_uri` not on a configured issuer's `https` origin, are refused.                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| Issuer order                               | `VciConfig(order = ...)`                                                                                                                  | Integer display order in the add-document flow. Use stable ordering for user support and screenshots.                                                                                                                                                                                                                                                                                                                                                                                                                                |
| Wallet Provider host                       | `walletProviderHost` in `WalletCoreConfigImpl.kt`                                                                                         | HTTPS base URL for the production wallet provider/attestation service.                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
| OpenID4VCI redirect URI                    | `BuildConfig.ISSUE_AUTHORIZATION_DEEPLINK` from build-logic placeholders                                                                  | A registered URI accepted by the issuer and handled only by the wallet app.                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| OpenID4VP schemes                          | `AndroidLibraryConventionPlugin.kt`, `openId4VpSchemes` and `EudiWalletConfig.configureOpenId4Vp`                                         | Schemes and client ID schemes approved for the ecosystem. Define each presentation scheme in `AndroidLibraryConventionPlugin` (value, `addConfigField`, manifest placeholders), list it in `openId4VpSchemes` (core-logic, `config` package) and give it a manifest intent filter. Keep `eu-eaap`.                                                                                                                                                                                                                                   |
| Reader/verifier trust anchors              | `configureReaderAuthentication { ... }` and `readerAuthenticationEnforcement` in `WalletCoreConfigImpl.kt`                                | Use the central ETSI trust source or supply approved reader trust anchors. With `ENFORCE_IF_PRESENT`, the app requires trust for the whole mdoc request when reader authentication is present. Requests without reader authentication can reach consent with a warning. `ALWAYS_REQUIRE` also blocks those requests. Verify missing, partial and untrusted reader authentication. See [GO_LIVE.md](GO_LIVE.md#etsi-trusted-lists-lote). |
| ETSI trusted lists (LoTE)                  | `configureEtsiTrust { ... }` in `WalletCoreConfigImpl.kt`                                                                                 | Use production LoTE URLs, including the registration-certificate list (`wrprcProviders`). Remove `relaxCertificateProfiles()` and `pkixRevocationPolicy(PkixRevocationPolicy.Disabled)`; select an explicit production revocation policy, for example `PkixRevocationPolicy.CRLPriority` (CRL first, OCSP as fallback), so that a library default does not change it, and do not use `SoftFail`, which accepts a chain whose CRL cannot be fetched. Provide HTTPS revocation endpoints: every certificate below its list entry must give its CRL distribution points and OCSP address as `https://` URLs, since the wallet refuses cleartext and a certificate that gives only `http://` addresses always fails. Review credential classifications, issuer and status-list trust policies (the reference flavors use `INFORM` for status lists; use `ENFORCE` in production), the list signer (`loteSignerTrustAnchors`: your scheme operator's list-signing certificate, or a CA that issues only list-signing certificates) and cache settings. See [GO_LIVE.md](GO_LIVE.md#etsi-trusted-lists-lote). |
| Registration-certificate checking          | The *Check Registration Certificates* setting, feeding `configureIssuerRegistrationPolicy(...)` and `configureWrpRegistrationPolicy(...)` | **Ships off; turn it on for production.** One setting drives both policies. On, a verified in-scope registration certificate becomes a precondition for storing any document, and verifiers' registrations are shown and warned about — so confirm every production issuer and verifier is on the `wrprcProviders` list before release. Decide too whether the switch should remain user-visible in a production build.                                                                                                              |
| Document key settings                      | `configureDocumentKeyCreation(...)`                                                                                                       | For LoA High PID and other high-assurance EAA/QEAA credentials, require strong user authentication and hardware-backed key protection unless an approved remote high-assurance key protection design replaces local key use. Use `0.seconds` only when one prompt per key use is acceptable; for batch issuing, a short approved window such as `10.seconds` may be needed.                                                                                                                                                          |
| Document key storage                       | `EudiWallet.Builder` in `core-logic/src/main/java/.../LogicCoreModule.kt`                                                                 | Default Wallet Core behavior uses Android Keystore secure areas; review the document key provider configured for your deployment. Integrate an alternative through `withSecureAreas(...)`, `withStorage(...)`, or `withDocumentManager(...)` when required, and verify key protection, deletion and recovery against your requirements. |
| Wallet attestation key storage             | `EudiWallet.Builder.withWalletKeyManager(...)` and Wallet Provider policy                                                                 | Use if wallet attestation/client-attestation keys must be generated, stored, attested, or unlocked by a custom secure area or remote high-assurance key service.                                                                                                                                                                                                                                                                                                                                                                     |
| DPoP key storage                           | `DPopConfig.Default` or `DPopConfig.Custom(...)` in each issuer config                                                                    | Prefer DPoP where supported. Use `DPopConfig.Custom(...)` when issuance proof-of-possession keys require custom secure area, StrongBox, user authentication, or issuer-specific key policy.                                                                                                                                                                                                                                                                                                                                          |
| Remote presentation ephemeral key handling | OpenID4VP/presentation-manager integration                                                                                                | Ephemeral protocol key material must be generated per transaction, not reused across verifiers, and not persisted beyond the protocol flow. Verify these requirements for the selected presentation integration and retain the results in the release evidence. |
| DCAPI                                      | `configureDCAPI { withEnabled(...); withSupportedProtocols(...) }` and the *Allow document requests from apps and websites (DC API)* setting (`DCAPISettingProvider`) | Enable only if the production wallet supports Digital Credential API flows and has tested them. List only approved protocols; at least one is required. The user setting is on by default, is shown only when the build enables the API, and should be kept (see [GO_LIVE.md](GO_LIVE.md#digital-credential-api)).                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| Document issuance rules                    | `documentIssuanceConfig`                                                                                                                  | Credential rotation, one-time-use, quantity, and re-issuance intervals agreed with issuer capacity and privacy policy.                                                                                                                                                                                                                                                                                                                                                                                                               |
| Revocation interval                        | `revocationInterval`                                                                                                                      | A value that balances user experience, battery/network use, and relying-party risk.                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| Deferred Issuance                          | `deferredIssuanceConfig`                                                                                                                  | Delays agreed with the issuers' capacity. `initialPollingDelay` (5 seconds by default) is the wait while the issuer has sent no interval yet; `failureRetryDelay` (30 seconds) is the shortest wait after a failed request, and the wallet waits for the issuer's last interval when it is longer; `maxConcurrentDeferredRequests` (`null`, no global limit) caps the requests sent at once across documents. See [GO_LIVE.md](GO_LIVE.md#deferred-issuance). |
| Worker stop timeout                        | `workerStopTimeout`                                                                                                                       | One total budget for stopping revocation, Reissuance and Deferred Issuance, including Core callbacks and persistence. The default is 30 seconds. The app blocks new checks and waits for active operations to complete. A timeout fails the reset before data deletion. Set it above the network request timeout (`NetworkConfig.requestTimeout`), so that a slow deferred request does not fail a reset. See [GO_LIVE.md](GO_LIVE.md#data-deletion-and-factory-reset). |
| RQES QTSP endpoint                         | `business-logic/src/<flavor>/java/.../RQESConfigImpl.kt`                                                                                  | Production CSC/QTSP endpoint provided by the selected qualified trust service provider.                                                                                                                                                                                                                                                                                                                                                                                                                                              |
| RQES TSA URL                               | `RQESConfigImpl.kt`                                                                                                                       | Production timestamp authority URL required by the QTSP/signature profile.                                                                                                                                                                                                                                                                                                                                                                                                                                                           |
| RQES client ID/secret                      | `RQESConfigImpl.kt`                                                                                                                       | Do not hardcode confidential secrets in the app. Use an approved public-client or backend-mediated design.                                                                                                                                                                                                                                                                                                                                                                                                                           |
| RQES redirect URI                          | `BuildConfig.RQES_DEEPLINK`                                                                                                               | Redirect URI registered with the QTSP and declared in the Android manifest. The wallet resumes a signing only on its host and path (`rqesHost`, `rqesPath`).                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| RQES document retrieval host              | `rqesDocRetrievalHost` in `AndroidLibraryConventionPlugin.kt` | The host of the QTSP's document-retrieval links. The reference `*` accepts any host and is for development only. |
| RQES document retrieval trust              | `DocumentRetrievalConfig`                                                                                                                 | Production certificates or trust material required for retrieving signing documents.                                                                                                                                                                                                                                                                                                                                                                                                                                                 |
| RQES transaction logging                   | `signingLogger` in `RQESConfigImpl`, supplied through `ConfigLogicImpl`                                                                   | Keep the provided logger configured so signing activity appears in transaction history, including with `printLogs = false`.                                                                                                                                                                                                                                                                                                                                                                                                          |
| PIN storage                                | `authentication-logic` and `StorageConfig`                                                                                                | Confirm PBKDF2 parameters, encrypted preferences, and migration behavior meet policy.                                                                                                                                                                                                                                                                                                                                                                                                                                                |
| Session lock                               | `AuthenticationConfig` and `ConfigUILogic` | Confirm `backgroundLockTimeout`, `idleLockTimeout` and `protectedFlowLockTimeout` for the assurance level, and keep `loginScreens` and `protectedFlowScreens` in step with the app's screens. |
| Pictures of the holder                     | `ConfigUILogic.userImageClaimKeys` in `ui-logic` | The claims that hold a picture of the holder, `portrait` and `picture` in the reference configuration. They are shown as images, and a request that includes one raises the biometric-data notice and the confirmation on Share. Add any such claim your credentials use. |
| Screen capture                             | `ConfigUILogic.shouldPreventScreenCapture` in `ui-logic` | False in the reference configuration, so that screens can be captured in development and testing. Set it to true for production: the wallet's window then carries `FLAG_SECURE`, and screenshots, screen recordings and the recent-apps thumbnail show no wallet content. The RQES SDK's screens are not covered. See [GO_LIVE.md](GO_LIVE.md#screenshots-overlays-and-sensitive-ui). |
| Network limits                             | `NetworkConfig` in `network-logic` | The timeouts (`connectTimeout` 15 s, `socketTimeout` 30 s, `requestTimeout` 60 s) and the largest response body (`maxResponseBodySize`, 10 MiB) of the HTTP client the wallet hands to Wallet Core. Change them in `NetworkConfigImpl` (provided by `provideNetworkConfig`). The same client carries the app's wallet-provider requests. A request past a limit fails as a network error. The RQES SDK's requests and the remote-image loader (OkHttp, used for issuer, relying-party and Trust Mark images, with its own 2 MiB limit per image) are not covered. Set the limits for your services and your users' networks. See [GO_LIVE.md](GO_LIVE.md#network-security). |
| PIN rules                                  | `AuthenticationConfig`                                                                                                                    | Extend `commonPins` to match the PIN policy, and set `requireDeviceSecure` to true if the wallet must not be set up or opened on a device without a screen lock (the check runs at setup and at each login).                                                                                                                                                                                                                                                                                                                                                                                   |
| PIN throttle policy                        | `authentication-logic` and `AuthenticationConfig`                                                                                         | Confirm `maxFailedPinAttempts` and `pinLockoutDurations` meet policy. Define what happens once the final lockout tier is reached (e.g. wipe, support flow, step-up).                                                                                                                                                                                                                                                                                                                                                                 |
| Database key/storage                       | `storage-logic` and encrypted `PrefsController`                                                                                           | Ensure database keys are generated securely, encrypted at rest, excluded from backup, and migrated safely.                                                                                                                                                                                                                                                                                                                                                                                                                           |
| Network logging                            | `network-logic/.../NetworkModule.kt` and `WalletCoreLogController`                                                                       | The app configures `LogLevel.NONE` on its HTTP client for release. This does not reach Wallet Core's issuance, presentation and Trust Mark requests, which Wallet Core logs at `LogLevel.ALL` through the configured logger as debug records; `WalletCoreLogController` separately filters SDK log records using the configured `logLevel`, set to `LEVEL_INFO` for release. Keep both controls and verify the resulting release logs. Never log tokens, credentials, signatures or document data. See [Diagnostic logging](GO_LIVE.md#diagnostic-logging). |
| Network security config                    | `network-logic/src/main/res/xml/network_security_config.xml`                                                                              | Cleartext disabled. No debug CA or trust-all logic in release.                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
| Analytics providers                        | `analytics-logic`                                                                                                                         | Only approved providers, with data minimization, consent, retention, and no credential contents.                                                                                                                                                                                                                                                                                                                                                                                                                                     |
| Release signing                            | `app/build.gradle.kts` and CI secrets                                                                                                     | Keystore and passwords controlled through CI secret storage, HSM/KMS, or an equivalent process.                                                                                                                                                                                                                                                                                                                                                                                                                                      |

## Deep link scheme configuration

According to the specifications, issuance, presentation, and RQES require deep-linking for the same device flows.

If you want to adjust any scheme, you can alter the *AndroidLibraryConventionPlugin* inside the build-logic module.

```kotlin
val eudiOpenId4VpScheme = "eudi-openid4vp"
val eudiOpenid4VpHost = "*"

val mdocOpenId4VpScheme = "mdoc-openid4vp"
val mdocOpenid4VpHost = "*"

val openId4VpScheme = "openid4vp"
val openid4VpHost = "*"

val haipOpenId4VpScheme = "haip-vp"
val haipOpenid4VpHost = "*"

val euEaapOpenId4VpScheme = "eu-eaap"
val euEaapOpenid4VpHost = "*"

val credentialOfferScheme = "openid-credential-offer"
val credentialOfferHost = "*"

val credentialOfferHaipScheme = "haip-vci"
val credentialOfferHaipHost = "*"

val openId4VciAuthorizationScheme = "eu.europa.ec.euidi"
val openId4VciAuthorizationHost = "authorization"

val rqesScheme = "rqes"
val rqesHost = "oauth"
val rqesPath = "/callback"

val rqesDocRetrievalScheme = "eudi-rqes"
val rqesDocRetrievalHost = "*"
```

Clause 6.4.1 of ETSI TS 119 472-2 V1.2.1 requires an EUDI Wallet to support the custom scheme
`eu-eaap` for its OpenID4VP authorization endpoint, so keep it when you change the others.

The reference configuration uses broad wildcard hosts for several custom-scheme links. For
production, restrict hosts and paths where the protocol allows it, register redirect URIs with the
issuer/verifier/QTSP, and validate every inbound URI before acting on it.

`rqesHost` and `rqesPath` are also exported as `BuildConfig.RQES_HOST` and
`BuildConfig.RQES_PATH`, and a signing callback resumes the signing only when its host and path
match (`DeepLinkType.parse`); any other link in the `rqes` scheme is ignored.
`rqesDocRetrievalHost` is also exported as `BuildConfig.RQES_DOC_RETRIEVAL_HOST`, and a document
retrieval link starts a signing only when its host matches. The reference value `*`
(`DeepLinkType.ANY_HOST`) matches any host and is meant for development; set the exact host of your
document-retrieval service for production, as the check does not support the manifest's `*.domain`
form. The certificate trust in `documentRetrievalConfig` remains the control that decides whether a
document is retrieved; see [GO_LIVE.md](GO_LIVE.md#deep-links-and-redirect-uris).

Let's assume you want to change the credential offer scheme to `custom-my-offer://`, the *AndroidLibraryConventionPlugin* should look like this:

```kotlin
val eudiOpenId4VpScheme = "eudi-openid4vp"
val eudiOpenid4VpHost = "*"

val mdocOpenId4VpScheme = "mdoc-openid4vp"
val mdocOpenid4VpHost = "*"

val openId4VpScheme = "openid4vp"
val openid4VpHost = "*"

val haipOpenId4VpScheme = "haip-vp"
val haipOpenid4VpHost = "*"

val euEaapOpenId4VpScheme = "eu-eaap"
val euEaapOpenid4VpHost = "*"

val credentialOfferScheme = "custom-my-offer"
val credentialOfferHost = "*"

val credentialOfferHaipScheme = "haip-vci"
val credentialOfferHaipHost = "*"
```

In case of an additive change, e.g., adding an extra credential offer scheme, you must adjust the following.

AndroidLibraryConventionPlugin:

```kotlin
val credentialOfferScheme = "openid-credential-offer"
val credentialOfferHost = "*"

val credentialOfferHaipScheme = "haip-vci"
val credentialOfferHaipHost = "*"

val myOwnCredentialOfferScheme = "custom-my-offer"
val myOwnCredentialOfferHost = "*"
```

```kotlin
// Manifest placeholders used for OpenId4VCI
manifestPlaceholders["credentialOfferHost"] = credentialOfferHost
manifestPlaceholders["credentialOfferScheme"] = credentialOfferScheme
manifestPlaceholders["credentialOfferHaipHost"] = credentialOfferHaipHost
manifestPlaceholders["credentialOfferHaipScheme"] = credentialOfferHaipScheme
manifestPlaceholders["myOwnCredentialOfferHost"] = myOwnCredentialOfferHost
manifestPlaceholders["myOwnCredentialOfferScheme"] = myOwnCredentialOfferScheme
```

```kotlin
addConfigField("CREDENTIAL_OFFER_SCHEME", credentialOfferScheme)
addConfigField("CREDENTIAL_OFFER_HAIP_SCHEME", credentialOfferHaipScheme)
addConfigField("MY_OWN_CREDENTIAL_OFFER_SCHEME", myOwnCredentialOfferScheme)
```

Android Manifest (inside assembly-logic module):

```xml
<intent-filter>
    <action android:name="android.intent.action.VIEW" />

    <category android:name="android.intent.category.DEFAULT" />
    <category android:name="android.intent.category.BROWSABLE" />

    <data
        android:host="${credentialOfferHost}"
        android:scheme="${credentialOfferScheme}" />

</intent-filter>

<intent-filter>
    <action android:name="android.intent.action.VIEW" />
    
    <category android:name="android.intent.category.DEFAULT" />
    <category android:name="android.intent.category.BROWSABLE" />
    
    <data
        android:host="${credentialOfferHaipHost}"
        android:scheme="${credentialOfferHaipScheme}" />

</intent-filter>

<intent-filter>
    <action android:name="android.intent.action.VIEW" />

    <category android:name="android.intent.category.DEFAULT" />
    <category android:name="android.intent.category.BROWSABLE" />

    <data
        android:host="${myOwnCredentialOfferHost}"
        android:scheme="${myOwnCredentialOfferScheme}" />

</intent-filter>
```

DeepLinkType (enum in `ui-logic/src/main/java/eu/europa/ec/uilogic/navigation/helper/DeepLinkAction.kt`):

```kotlin
enum class DeepLinkType(
    val schemas: List<String>,
    val host: String? = null,
    val path: String? = null
) {

    OPENID4VP(schemas = openId4VpSchemes),
    CREDENTIAL_OFFER(
        schemas = listOf(
            BuildConfig.CREDENTIAL_OFFER_SCHEME,
            BuildConfig.CREDENTIAL_OFFER_HAIP_SCHEME,
            BuildConfig.MY_OWN_CREDENTIAL_OFFER_SCHEME
        )
    ),
    ISSUANCE(
        schemas = listOf(BuildConfig.ISSUE_AUTHORIZATION_SCHEME),
        host = BuildConfig.ISSUE_AUTHORIZATION_HOST
    ),
    DYNAMIC_PRESENTATION(
        emptyList()
    ),
    RQES(
        schemas = listOf(BuildConfig.RQES_SCHEME),
        host = BuildConfig.RQES_HOST,
        path = BuildConfig.RQES_PATH
    ),
    RQES_DOC_RETRIEVAL(
        schemas = listOf(BuildConfig.RQES_DOC_RETRIEVAL_SCHEME),
        host = BuildConfig.RQES_DOC_RETRIEVAL_HOST
    ),
    EXTERNAL(emptyList())
}
```

For an additional OpenID4VP scheme, define its value and host in *AndroidLibraryConventionPlugin*,
export the scheme with `addConfigField` (for example `YOUR_OWN_OPENID4VP_SCHEME`), add its manifest
placeholders under `// Manifest placeholders used for OpenId4VP` and give it an intent filter in the
manifest, as shown above for a credential offer scheme. Then add it to `openId4VpSchemes` in the
core-logic module's `config` package, not to `DeepLinkType`. `DeepLinkType.OPENID4VP` and
`configureOpenId4Vp` in each flavor's `WalletCoreConfigImpl` read this list, and Wallet Core
rejects a link whose scheme is missing from it. Add the scheme to the expected schemes in
`TestWalletCoreConfig` too.

```kotlin
val openId4VpSchemes: List<String> = listOf(
    BuildConfig.OPENID4VP_SCHEME,
    BuildConfig.EUDI_OPENID4VP_SCHEME,
    BuildConfig.MDOC_OPENID4VP_SCHEME,
    BuildConfig.HAIP_OPENID4VP_SCHEME,
    BuildConfig.EU_EAAP_OPENID4VP_SCHEME,
    BuildConfig.YOUR_OWN_OPENID4VP_SCHEME
)
```

## Scoped Issuance Document Configuration

The credential configuration is derived directly from the issuer's metadata.
The issuer URL is configured per flavor via the *issuersConfig* property inside the core-logic
module at `core-logic/src/demo/java/eu/europa/ec/corelogic/config/WalletCoreConfigImpl.kt` and
`core-logic/src/dev/java/eu/europa/ec/corelogic/config/WalletCoreConfigImpl.kt`.
The *order* property determines the order in which issuers appear in *AddDocumentScreen*, if more
than one exists.
The wallet accepts credential offers only from the issuers listed in *issuersConfig*, and uses each
issuer only with its own configuration; see [GO_LIVE.md](GO_LIVE.md#issuer-configuration-issuersconfig).
An issuer's logo is loaded from the issuer's own origin, or from an origin listed in its
*logoOrigins*. Each must be an `https` origin; a logo anywhere else is replaced by a placeholder.
If you want to add or adjust the displayed scoped documents, you must modify the issuer's metadata, and the wallet will automatically resolve your changes.

## How to work with self-signed certificates

This section describes configuring the application to interact with local services that use
self-signed or private-CA certificates.

Do not disable TLS validation. Do not add a trust-all `X509TrustManager`. Do not set
`HostnameVerifier { _, _ -> true }`. Those patterns make the app vulnerable to trivial
man-in-the-middle attacks and must not be present in release builds.

For local development, use a debug-only trust anchor:

1. Create a local development CA.
2. Use that CA to sign the TLS certificates for your local issuer, verifier, and wallet-provider
   services.
3. Add the CA certificate to a debug-only resource such as
   `network-logic/src/debug/res/raw/local_dev_ca.cer`.
4. Add a debug-only `network_security_config.xml` under
   `network-logic/src/debug/res/xml/network_security_config.xml`.
5. Configure only the local development host or domain to trust that CA:

   ```xml
   <?xml version="1.0" encoding="utf-8"?>
   <network-security-config>
       <domain-config cleartextTrafficPermitted="false">
           <domain includeSubdomains="true">10.0.2.2</domain>
           <trust-anchors>
               <certificates src="@raw/local_dev_ca" />
           </trust-anchors>
       </domain-config>
       <base-config cleartextTrafficPermitted="false">
           <trust-anchors>
               <certificates src="system" />
           </trust-anchors>
       </base-config>
   </network-security-config>
   ```

6. Keep `network-logic/src/main/res/xml/network_security_config.xml` strict for release builds:

   ```xml
   <network-security-config>
       <base-config cleartextTrafficPermitted="false" />
   </network-security-config>
   ```

If a temporary trust-all client is needed for a one-off experiment, keep it out of committed source
or isolate it in a debug-only source set that cannot be compiled into release. Add CI checks that
search for `TrustAll`, `X509TrustManager`, `HostnameVerifier { _, _ -> true }`, and
`cleartextTrafficPermitted="true"` before release.

## Theme configuration

Branding and theming are split across three layers:

1. **The Compose theme** (`resources-logic` module) — colors, typography, fonts, shapes, and
   dimensions, all driven by `ThemeManager`.
2. **Branding assets** — in-app logos, launcher icon, app display name, package id, and splash
   screen.
3. **Sub-SDK theming** — the RQES signing UI carries its own theme and translations (see the RQES
   subsection under [General configuration](#general-configuration)).

> The theme is applied at runtime through `ThemeManager.instance`, which builds itself from the
> reference values in
> `resources-logic/src/main/java/eu/europa/ec/resourceslogic/theme/values/`. The
> `ThemeManager.Builder()` API exists for advanced/white-label setups but is **not** wired by
> default — for most rebrands you edit the `values/*.kt` files directly.

For a complete, step-by-step rebranding and retheming guide — covering every file you need to
change, a quick-start checklist, the light/dark palettes, logos, launcher icon, app name, splash
screen, RQES theming, and a production/accessibility checklist — see **[THEMING.md](THEMING.md)**.

## Pin Storage configuration

The application allows the configuration of the PIN storage. You can configure the following:

1. Where the pin will be stored
2. From where the pin will be retrieved
3. Pin matching and validity

Via the *StorageConfig* inside the authentication-logic module.

The reference implementation uses `PrefsPinStorageProvider`, which stores a PBKDF2-HMAC-SHA256
hash with a random salt and an iteration count, backed by the encrypted `PrefsController`. The
encrypted preferences use Jetpack DataStore with Google Tink AEAD and an Android Keystore master
key. For production, confirm the iteration count, lockout behavior, device binding, migration,
backup exclusion, and recovery policy against your security requirements.
`PrefsPinStorageProvider.setPin` refuses an empty PIN, and stores the salt, the hash and the
iteration count in a single edit, so that an interrupted change leaves the earlier PIN in place. A
provider of your own should do the same.

The factory reset clears the PIN, with every other preference except the session id and the
database key, through `PrefKeys.clearAllExceptSessionIdAndDbKey()`. A provider that keeps its data
anywhere else must be cleared by `WalletCoreResetController` as well; see
[GO_LIVE.md](GO_LIVE.md#data-deletion-and-factory-reset).

```kotlin
interface StorageConfig {
    val pinStorageProvider: PinStorageProvider
    val biometryStorageProvider: BiometryStorageProvider
    val pinThrottleProvider: PinThrottleProvider
}
```

You can provide your storage implementation by implementing the *PinStorageProvider* interface and passing it to *StorageConfigImpl* as `pinImpl` in `provideStorageConfig`.
The project utilizes Koin for Dependency Injection (DI), thus requiring adjustment of the *logicAuthenticationModule* graph to provide the configuration.

Implementation Example:

```kotlin
class PrefsPinStorageProvider(
    private val prefsController: PrefsController
) : PinStorageProvider {

    override suspend fun hasPin(): Boolean {
       // Implementation
    }

    override suspend fun setPin(pin: SecurePin) {
       // Implementation
    }

    override suspend fun isPinValid(pin: SecurePin): Boolean {
       // Implementation
    }
}
```

Config Example:

```kotlin
class StorageConfigImpl(
    private val pinImpl: PinStorageProvider,
    private val biometryImpl: BiometryStorageProvider,
    private val pinThrottleImpl: PinThrottleProvider
) : StorageConfig {
    override val pinStorageProvider: PinStorageProvider
        get() = pinImpl
    override val biometryStorageProvider: BiometryStorageProvider
        get() = biometryImpl
    override val pinThrottleProvider: PinThrottleProvider
        get() = pinThrottleImpl
}
```

Config Construction via Koin DI Example:

```kotlin
fun provideStorageConfig(
    context: Context,
    prefsController: PrefsController,
    authenticationConfig: AuthenticationConfig,
    logController: LogController,
): StorageConfig = StorageConfigImpl(
    pinImpl = PrefsPinStorageProvider(prefsController),
    biometryImpl = PrefsBiometryStorageProvider(prefsController),
    pinThrottleImpl = PrefsPinThrottleProvider(
        prefsController = prefsController,
        authenticationConfig = authenticationConfig,
        logController = logController,
        bootCount = {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        },
    )
)

val logicAuthenticationModule = module {
    singleOf(::provideStorageConfig)
    // ...
}
```

The *pinThrottleProvider* is consumed by *PinThrottleController* to enforce
brute-force protection on PIN entry. See
[PIN throttle configuration](#pin-throttle-configuration) for how to tune
attempt counts and lockout durations. A provider of your own must store the
attempt in `recordAttempt()` before it returns, because the PIN is checked
next. It returns `PinLockoutState.Idle` while attempts remain; on the last
attempt allowed it starts the lockout and returns it as
`PinLockoutState.Active`. It returns null only when the attempt could not be
stored: the PIN is then not checked. `recordSuccess()` clears the count, the
lockout level and the lockout, which the right PIN on the last attempt has
started too. It logs a failure to clear them and does not throw it.
`getState()` does not throw either: it returns `PinLockoutState.Active` when
the lockout cannot be read.

## PIN throttle configuration

The application protects against brute-force PIN attempts via an
escalating lockout mechanism. After a configurable number of consecutive
failed attempts the PIN input is disabled for an increasing duration.
Lockout state is persisted in the encrypted *PrefsController* DataStore,
so it survives process death. It runs on the elapsed real time, not the
wall clock, so a device restart begins it again in full and a change of
the date does not end it early; a lockout that cannot be read counts as
the longest one. An update of the stored lockout that cannot be
written (its new start after a restart, or its end once it has run its
course) leaves the state as it is and is logged through *LogController*.
Each attempt is counted before its PIN is checked: when it cannot be
counted, the PIN is not checked, even if it is the right one, and the
screen shows an error; see
[PIN Throttle And Lockout](GO_LIVE.md#pin-throttle-and-lockout).
State is reset on any successful PIN or biometric authentication.

The policy is configurable via the *AuthenticationConfig* interface
inside the authentication-logic module:

```kotlin
interface AuthenticationConfig {
    /**
     * Number of consecutive wrong PIN attempts allowed before the user
     * is locked out.
     */
    val maxFailedPinAttempts: Int

    /**
     * Lockout durations applied each time the user reaches
     * [maxFailedPinAttempts]. The list indexes by lockout level
     * (0 = first lockout). Once the user exceeds the size of the list,
     * the last entry is reused for every subsequent lockout.
     */
    val pinLockoutDurations: List<Duration>

    /** How long the app may stay in the background before the wallet locks. */
    val backgroundLockTimeout: Duration

    /**
     * How long the app may stay in the foreground without interaction before the wallet locks.
     * While the RQES SDK's screens are in front, protectedFlowLockTimeout applies instead.
     */
    val idleLockTimeout: Duration

    /**
     * The background limit while an issuance, presentation, signing or factory reset is in
     * progress.
     * Duration.INFINITE never locks during such a flow.
     */
    val protectedFlowLockTimeout: Duration

    /**
     * PINs refused when the user creates or changes the PIN, besides one digit repeated and
     * ascending or descending runs, which are always refused.
     */
    val commonPins: Set<String>

    /**
     * Whether the wallet can be set up, and logged in to, only on a device with a screen lock. When
     * false, a device without one gets a warning on the PIN screen at setup and on the login
     * screen, and the user goes on.
     */
    val requireDeviceSecure: Boolean
}
```

Default policy (*AuthenticationConfigImpl*):

```kotlin
class AuthenticationConfigImpl : AuthenticationConfig {
    override val maxFailedPinAttempts: Int = 3
    override val pinLockoutDurations: List<Duration> = listOf(
        30.seconds,
        90.seconds,
        5.minutes
    )
    override val backgroundLockTimeout: Duration = 60.seconds
    override val idleLockTimeout: Duration = 5.minutes
    override val protectedFlowLockTimeout: Duration = 10.minutes
    override val commonPins: Set<String> = setOf(
        "123123", "121212", "112233", "123321", "102030",
        "147258", "159753", "789456", "696969", "000123",
    )
    override val requireDeviceSecure: Boolean = false
}
```

`commonPins` applies when the PIN is set: a PIN on the list, one digit repeated or an ascending
or descending run is refused with the `quick_pin_weak` message. `requireDeviceSecure` applies at
setup and at each login. Without a screen lock the PIN screen during setup, and the login screen,
show `quick_pin_device_lock_missing`, or, when `requireDeviceSecure` is true, show
`quick_pin_device_lock_required` and accept no PIN, and at login no biometric, until a lock is set.

The three timeouts drive the session lock (*SessionController*). The screens it treats as login
screens and as protected-flow screens are listed in *ConfigUILogic* (`loginScreens`,
`protectedFlowScreens`, in `ui-logic`); keep both lists in step with the screens you add. The
proximity QR screen is not a protected-flow screen: leaving the app there stops the session. See
[Authentication and biometrics](GO_LIVE.md#authentication-and-biometrics) for the behavior.

Resulting behavior with the defaults:

| Event                                       | Behavior                                     |
|---------------------------------------------|----------------------------------------------|
| 3 consecutive wrong PIN attempts            | First lockout: 30 seconds.                   |
| 3 more wrong attempts after lockout ends    | Second lockout: 90 seconds.                  |
| 3 more wrong attempts                       | Third lockout: 5 minutes.                    |
| Each subsequent batch of 3 wrong attempts   | 5 minutes (last list entry reused).          |
| Successful PIN or biometric authentication  | Failure counter and lockout level reset.     |
| App kill                                    | Active lockout window persists.              |
| An attempt cannot be counted                | The PIN is not checked and an error is shown. Biometric authentication still works while the preferences can be read, except for its first use, which stores a value. |
| Device reboot                               | An active lockout begins again in full, and so does one that ended while the app was closed; one the wallet saw end (the login or change-PIN screen open, or a PIN entered after it) is not restarted. |
| Device date or time changed                 | No effect on the lockout.                    |

You can change the policy by providing your own *AuthenticationConfigImpl*
and wiring it in *logicAuthenticationModule*:

```kotlin
fun provideAuthenticationConfig(): AuthenticationConfig = AuthenticationConfigImpl()

val logicAuthenticationModule = module {
    singleOf(::provideAuthenticationConfig)
    // ...
}
```

The lockout is enforced through the *PinThrottleController* and applied
in both the login screen (`BiometricViewModel`, via `BiometricInteractor`)
and the change-PIN validation step (`PinViewModel`, via `QuickPinInteractor`).
The PIN input is disabled while
locked, and the existing inline error slot of the PIN composable
displays a countdown message formatted from the
`quick_pin_locked_out` plurals resource. The configured
`maxFailedPinAttempts` selects the plural form and is also the first
format argument; the second is the remaining time as `mm:ss`. Changing
the config values updates the user-facing message automatically. An
override or translation must be a `<plurals>` resource too: a
`<string>` with that name is not read.

## Analytics configuration

The application allows the configuration of multiple analytics providers. You can configure the following:

1. Initializing the provider (e.g., Firebase)
2. Screen logging
3. Event logging

Via the *AnalyticsConfig* inside the analytics-logic module.

No analytics provider is enabled by default. If you add one, also add the required SDK dependency,
document the provider's data processing role, avoid logging credential contents or verifier request
payloads, and align telemetry with consent, retention, and privacy requirements.

```kotlin
interface AnalyticsConfig {
    val analyticsProviders: Map<String, AnalyticsProvider>
        get() = emptyMap()
}
```

You can provide your implementation by implementing the *AnalyticsProvider* interface and then adding it to your *AnalyticsConfigImpl* analyticsProviders variable.
You will also need the provider's token/key, thus requiring a Map<String, AnalyticsProvider> configuration.
`provideAnalyticsConfig` in *logicAnalyticsModule* loads `eu.europa.ec.analyticslogic.config.AnalyticsConfigImpl` by name, so adding that class (with a no-argument constructor) in the analytics-logic module is enough; without it, no provider is used.

Implementation Example:

```kotlin
object MyAnalyticsProvider : AnalyticsProvider {
    override fun initialize(context: Application, key: String) {
        // Start your analytics SDK with the key here.
    }

    override fun logScreen(name: String, arguments: Map<String, String>) {
        logEvent(name, arguments)
    }

    override fun logEvent(event: String, arguments: Map<String, String>) {
        // Send the event to your analytics SDK here.
    }
}
```

Config Example:

```kotlin
class AnalyticsConfigImpl : AnalyticsConfig {
    override val analyticsProviders: Map<String, AnalyticsProvider>
        get() = mapOf("YOUR_OWN_KEY" to MyAnalyticsProvider)
}
```

How `LogicAnalyticsModule` provides it (no change needed):

```kotlin
fun provideAnalyticsConfig(): AnalyticsConfig {
    return try {
        val impl = Class.forName("eu.europa.ec.analyticslogic.config.AnalyticsConfigImpl")
        return impl.getDeclaredConstructor().newInstance() as AnalyticsConfig
    } catch (_: Exception) {
        val impl = object : AnalyticsConfig {}
        impl
    }
}
```

## Deferred Issuance configuration

Override `deferredIssuanceConfig` in a flavor's `WalletCoreConfigImpl` when needed:

```kotlin
override val deferredIssuanceConfig = DeferredIssuanceConfig(
    initialPollingDelay = 5.seconds,
    failureRetryDelay = 30.seconds,
    maxConcurrentDeferredRequests = null,
)
```

These are the shared defaults. A positive `maxConcurrentDeferredRequests` caps the requests sent
at once across documents; with `null`, every document that is due may be asked at the same time.
Each document has at most one request in flight.

* The first request waits `initialPollingDelay`, because Wallet Core does not yet expose the
  issuer's first interval.
* After a `DocumentNotReady` answer with a valid interval, the wallet stores it and waits for it
  plus one second, which allows for rounding to whole seconds. Without a valid interval it waits for
  the last valid one, or `initialPollingDelay`.
* After a `DocumentFailed` answer it waits `failureRetryDelay` or the issuer's last interval,
  whichever is longer, and keeps asking.
* `DocumentExpired`, an issuer answer `invalid_transaction_id`, a registration the issuance policy
  refuses and an issuer chain found untrusted for a reason other than its validity period stop the
  requests for that document, also after a restart. The document stays as **Failed** until the user
  removes it.

Requests start after the first unlocked Dashboard and are sent only while the app is in front and
unlocked, also while the Filters are open. A factory reset stops new requests and waits for those
in flight within the shared `workerStopTimeout`. The production decisions are in
[GO_LIVE.md](GO_LIVE.md#deferred-issuance).
