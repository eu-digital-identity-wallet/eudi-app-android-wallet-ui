# How to configure the application

<a id="general-configuration"></a>
This page describes every setting of the wallet: what it does, its default, and when to change it.
[GO_LIVE.md](GO_LIVE.md) says which values a production wallet needs and how to check them.
[HOW_TO_BUILD.md](HOW_TO_BUILD.md) covers building, build variants, local services and self-signed
certificates.

## Table of contents

* [Where the settings are](#where-the-settings-are)
* [Issuers](#issuers)
* [Wallet Provider attestation](#wallet-provider-attestation)
* [Trust](#trust)
* [Registration certificates](#registration-certificates)
* [Presentation](#presentation)
* [Document keys and issuance](#document-keys-and-issuance)
* [Deferred issuance](#deferred-issuance)
* [Revocation](#revocation)
* [Remote signing (RQES)](#remote-signing-rqes)
* [First document requirement](#first-document-requirement)
* [Digital Credentials API](#digital-credentials-api)
* [Deep link schemes](#deep-link-schemes)
* [PIN storage](#pin-storage)
* [PIN lockout](#pin-lockout)
* [Session lock](#session-lock)
* [Screen protection](#screen-protection)
* [Network](#network)
* [Logging](#logging)
* [Analytics](#analytics)
* [Trust Mark](#trust-mark)
* [Theme](#theme)
* [Production reference](#production-reference)

## Where the settings are

| Class | Holds | File |
|---|---|---|
| `WalletCoreConfigImpl` | Issuers, Wallet Provider, trust, presentation, keys, issuance | `core-logic/src/main/java/eu/europa/ec/corelogic/config/WalletCoreConfigImpl.kt` |
| `WalletCoreConfig` | The interface, with its defaults | `core-logic/src/main/java/eu/europa/ec/corelogic/config/WalletCoreConfig.kt` |
| `ConfigLogicImpl` | Flavor name, first document requirement, changelog link | `business-logic/src/<flavor>/java/eu/europa/ec/businesslogic/config/ConfigLogicImpl.kt` |
| `RQESConfigImpl` | Signing services | `business-logic/src/main/java/eu/europa/ec/businesslogic/config/RQESConfigImpl.kt` |
| `AuthenticationConfigImpl` | PIN rules, PIN lockout, session lock | `authentication-logic/src/main/java/eu/europa/ec/authenticationlogic/config/AuthenticationConfig.kt` |
| `ConfigUILogicImpl` | Screen lists, pictures of the holder, screen protection | `ui-logic/src/main/java/eu/europa/ec/uilogic/config/ConfigUILogicImpl.kt` |
| `NetworkConfigImpl` | Timeouts and response size | `network-logic/src/main/java/eu/europa/ec/networklogic/config/NetworkConfig.kt` |
| `AndroidLibraryConventionPlugin` | Deep link schemes and hosts | `build-logic/convention/src/main/kotlin/AndroidLibraryConventionPlugin.kt` |

`<flavor>` is `dev` or `demo`. The two flavors differ in the issuer URLs, the Wallet Provider host,
the PID batch size, the signing endpoint and the changelog link. Everything else is the same.

`WalletCoreConfigImpl` and `RQESConfigImpl` serve both flavors. A value that differs is chosen by the
flavor:

```kotlin
override val walletProviderHost: String
    get() = when (configLogic.appFlavor) {
        AppFlavor.DEV -> "https://dev.wallet-provider.eudiw.dev"
        AppFlavor.DEMO -> "https://wallet-provider.eudiw.dev"
    }
```

To change a default of `WalletCoreConfig`, override the property in `WalletCoreConfigImpl`, for one
flavor in the same way.

## Issuers

`issuersConfig` in `WalletCoreConfigImpl` lists the OpenID4VCI issuers the wallet uses. The wallet
accepts credential offers only from these issuers, and uses each one only with its own settings.

| Flavor | Issuer URLs |
|---|---|
| `demo` | `https://issuer.eudiw.dev`, `https://issuer-backend.eudiw.dev` |
| `dev` | `https://ec.dev.issuer.eudiw.dev`, `https://dev.issuer-backend.eudiw.dev` |

```kotlin
override val issuersConfig: List<VciConfig>
    get() = listOf(
        VciConfig(
            issuerUrl = "https://issuer.example.eu",
            config = OpenId4VciManager.Config.Builder()
                .withClientAuthenticationType(
                    OpenId4VciManager.ClientAuthenticationType.AttestationBased(
                        clientId = "your-client-id"
                    )
                )
                .withAuthFlowRedirectionURI(BuildConfig.ISSUE_AUTHORIZATION_DEEPLINK)
                .withParUsage(OpenId4VciManager.Config.ParUsage.REQUIRED)
                .withDPopConfig(DPopConfig.Default)
                .withSupportedCredentialReusePolicies(
                    CredentialReusePolicies.Supported(
                        policyTypes = setOf(
                            EudiReusePolicyType.RotatingBatch,
                            EudiReusePolicyType.OnceOnly,
                            EudiReusePolicyType.LimitedTime,
                        )
                    )
                )
                .build(),
            order = 0,
            logoOrigins = listOf("https://cdn.example.eu"),
        )
    )
```

| Setting | Reference value | What it does |
|---|---|---|
| `issuerUrl` | See above | The issuer's `credential_issuer` value, compared exactly. Copy it from the issuer's metadata, with or without the trailing slash as it appears there. |
| `clientId` | `eudiw-abca` | The client identifier the wallet presents to the issuer, together with its wallet attestation. |
| `withAuthFlowRedirectionURI` | `eu.europa.ec.euidi://authorization` | The redirect after the user signs in at the issuer. Register it with the issuer. It comes from the [deep link schemes](#deep-link-schemes). |
| `withParUsage` | `REQUIRED` | Pushed Authorization Requests. With `REQUIRED`, issuance fails if the issuer does not offer them. Use `IF_SUPPORTED` only for such an issuer. |
| `withDPopConfig` | `DPopConfig.Default` | Binds access tokens to a key of the wallet. `DPopConfig.Custom` sets where that key is kept and how it is unlocked. |
| `withSupportedCredentialReusePolicies` | All three types | The reuse policies the wallet accepts from the issuer. See [Document keys and issuance](#document-keys-and-issuance). |
| `order` | `0`, `1` | The position of the issuer in the "Add document from list" screen. |
| `logoOrigins` | Empty, or `https://eudiw.dev` for `issuer-backend` | Other `https` origins the issuer's logo may come from. A logo from any other place is replaced by a placeholder. |

The documents offered on the "Add document from list" screen, with their names and claims, come from
the issuer's metadata. To add or change a document there, change the metadata.

What the wallet does with a credential offer:

* An offer that carries its content must name a configured `issuerUrl`. An offer given as a link
  must be on the `https` origin of a configured issuer. Otherwise the user sees "This offer comes
  from an issuer that this wallet is not set up to use".
* An offer whose transaction code is not a number of 4 to 6 digits is refused.
* The answer to the sign-in may name the authorization server (`iss`). If it names another one, or none
  although the server announces that it does, the issuance fails.
* Re-issuance and deferred issuance use the configured issuer that issued the document. If you
  remove an issuer from the list, its documents cannot be renewed.

An issuer that accepts proofs with key attestation must serve a Nonce Endpoint that returns a
`c_nonce`.

### Document categories

`documentCategories` in `WalletCoreConfig` maps document types to the groups of the Documents
screen, such as Government, Travel and Finance. The type is the `docType` of an mdoc or the `vct` of
an SD-JWT VC. A type that is not listed appears under Other.

```kotlin
override val documentCategories: DocumentCategories
    get() = DocumentCategories(
        value = mapOf(
            DocumentCategory.Government to listOf(
                DocumentIdentifier.MdocPid,
                DocumentIdentifier.OTHER(formatType = "org.iso.18013.5.1.mDL"),
            )
        )
    )
```

## Wallet Provider attestation

`walletProviderHost` in `WalletCoreConfigImpl` is the base URL of the service that attests the
wallet and its keys. Issuers require these attestations.

```kotlin
override val walletProviderHost: String
    get() = "https://wallet-provider.example.eu"
```

The reference values are `https://wallet-provider.eudiw.dev` (`demo`) and
`https://dev.wallet-provider.eudiw.dev` (`dev`).

`WalletAttestationRepositoryImpl` in `network-logic` sends the wallet's public keys to two paths:

| Path | Response field |
|---|---|
| `/wallet-instance-attestation/jwk` | `walletInstanceAttestation` |
| `/key-attestation/jwk-set` | `keyAttestation` |

The requests hold only public keys and, for the key attestation, the issuer's nonce. They do not
show where the keys are stored or which app sent them. See [Wallet Provider
Host](GO_LIVE.md#wallet-provider-host) before you use it in production.

The wallet attestation keys are kept by Wallet Core in Android Keystore. To keep them elsewhere,
pass your own key manager with `withWalletKeyManager` where `provideEudiWallet` builds the wallet
(`core-logic/src/main/java/eu/europa/ec/corelogic/di/LogicCoreModule.kt`).

## Trust

All trust settings are in `config` of `WalletCoreConfigImpl`. Both flavors take their trust anchors
from ETSI TS 119 602 Lists of Trusted Entities (LoTE), which the wallet downloads. One source then
serves issuers, status lists, readers and verifiers, and registration certificates.

### Trusted lists

```kotlin
configureEtsiTrust {
    loteLocations(
        SupportedLists(
            pidProviders = Uri("https://lists.example.eu/PIDProviders.jwt"),
            wrpacProviders = Uri("https://lists.example.eu/WRPACProviders.jwt"),
            wrprcProviders = Uri("https://lists.example.eu/WRPRCProviders.jwt"),
            pubEaaProviders = Uri("https://lists.example.eu/PubEAAProviders.jwt"),
        )
    )
    classifications(
        AttestationClassifications(
            pids = AttestationIdentifierPredicate.any(
                identifiers = setOf(
                    AttestationIdentifier.MDoc(docType = DocumentIdentifier.MdocPid.formatType),
                    AttestationIdentifier.SDJwtVc(vct = DocumentIdentifier.SdJwtPid.formatType),
                )
            ),
            pubEAAs = AttestationIdentifierPredicate.any(
                identifiers = setOf(
                    AttestationIdentifier.MDoc(docType = "org.iso.18013.5.1.mDL"),
                )
            ),
        )
    )
    loteSignerTrustAnchors(
        resourceProvider.getX509CertificateFromRaw(R.raw.your_list_signer)
    )
    pkixRevocationPolicy(PkixRevocationPolicy.CRLPriority)
}
```

| Setting | Reference value | What it does |
|---|---|---|
| `loteLocations` | The lists under `https://trustedlist.serviceproviders.eudiw.dev/LOTE/json/` | The lists to download. `wrpacProviders` covers access certificates of issuers and verifiers, `wrprcProviders` covers registration certificates. |
| `classifications` | The two PID types | Says which list applies to which document type. A type that is not classified is not evaluated. |
| `loteSignerTrustAnchors` | `pidissuerca02_eu` | Who may sign the lists: the list-signing certificate, or a CA that issues only list-signing certificates. A certificate set here directly is not checked for revocation. |
| `jwtSignatureVerifier` | Not set | Your own check of the list signature. Replaces `loteSignerTrustAnchors`. |
| `relaxCertificateProfiles()` | Set | Development only. Skips the ETSI certificate profile checks. |
| `pkixRevocationPolicy` | `PkixRevocationPolicy.Disabled` | Development only. How revocation of certificates in a chain is checked. |
| `fileCacheExpiration` | 24 hours | How long a downloaded list is kept when it gives no future `nextUpdate`. |
| `cacheTtl` | 20 minutes | How long trust anchors are kept in memory. |

`configureEtsiTrust` fails when the locations or the classifications are missing, or when neither
`loteSignerTrustAnchors` nor `jwtSignatureVerifier` is set.

The values of `PkixRevocationPolicy`:

| Value | Meaning |
|---|---|
| `CRLPriority` | Checks the CRL, then OCSP if the CRL is not available. Fails when neither answers. The library default. |
| `OCSPPriority` | The same with OCSP first. |
| `CRLOnly` | Checks the CRL only. |
| `SoftFail` | Checks the CRL only, and accepts the chain when the CRL cannot be fetched. |
| `Disabled` | No check. The deprecated `relaxPkixRevocation()` does the same. |

Revocation information is fetched only from `https` addresses.

A list is read again only after its own `nextUpdate`, or after `fileCacheExpiration` when it gives
none. A provider removed from a list can therefore stay trusted until then.

### Issuer trust

```kotlin
configureIssuerTrust {
    policy {
        default(TrustPolicy.Action.INFORM)
        forContext(VerificationContext.PID, TrustPolicy.Action.ENFORCE)
    }
    requireSignedMetadata()
}
```

* `ENFORCE` refuses a document whose issuer is not trusted or cannot be evaluated. The document is
  not stored.
* `INFORM` stores the document. Its details then show the result, for example "Issuer trust not
  confirmed".

Both flavors enforce trust for the PID and use `INFORM` for every other type. `forDocType` and
`forVct` set the action for one document type. A type under `ENFORCE` must be classified in the
trusted lists, or it is always refused.

`requireSignedMetadata()` refuses an issuer whose metadata is unsigned, or signed with a certificate
that `wrpacProviders` does not cover. This applies whether or not registration certificates are
checked.

### Status list trust

```kotlin
configureDocumentStatusResolver {
    configureTrust {
        policy { default(TrustPolicy.Action.ENFORCE) }
    }
}
```

A status list says whether a document is still valid. Its signature is checked against the
certificate in the list itself, so only this trust policy shows who signed it. `ENFORCE` refuses a
list whose signer is not trusted. `INFORM`, the value in both flavors, accepts the list whoever
signed it. Under `ENFORCE`, every document type that has a status must be classified, or its status
check fails. A rule for one type uses the status context, for example
`forContext(VerificationContext.PIDStatus, TrustPolicy.Action.ENFORCE)`.

### Reader and verifier authentication

`readerAuthenticationEnforcement` in `WalletCoreConfigImpl` decides whether a reader must prove who
it is. Set it only there: Wallet Core and the request screen both read this value.

```kotlin
override val readerAuthenticationEnforcement: ReaderAuthenticationEnforcement
    get() = ReaderAuthenticationEnforcement.ALWAYS_REQUIRE
```

| Value | mdoc request, in proximity or through the Digital Credentials API |
|---|---|
| `ENFORCE_IF_PRESENT` (reference) | A request with reader authentication must be trusted as a whole. A request without it reaches the request screen with a warning that the user must accept. |
| `ALWAYS_REQUIRE` | Only a request with trusted reader authentication reaches the request screen. |
| `DO_NOT_ENFORCE` | For development. Reader trust is not required. |

A request that is refused shows "Presentation blocked". A reader signature that does not verify is
refused under every value.

Remote OpenID4VP requests with the `X509SanDns` and `X509Hash` schemes must always be signed with a
trusted certificate. A preregistered verifier has no certificate: it reaches the request screen with
a warning under `ENFORCE_IF_PRESENT`, and is blocked under `ALWAYS_REQUIRE`.

By default readers are checked against `wrpacProviders`. To use your own certificates, add them to
`resources-logic/src/main/res/raw` and list them. They replace the trusted list for readers:

```kotlin
configureReaderAuthentication {
    trustedCertificates(
        resourceProvider.provideContext(),
        R.raw.your_reader_ca,
        R.raw.your_second_reader_ca,
    )
    setEnforcement(readerAuthenticationEnforcement)
}
```

The wallet checks the revocation of these chains with revocation lists (CRL) only. Every certificate
below your CA must give an `https` address for its CRL, or the reader is refused.

The `pidissuerca02_*` files in that folder are not reader anchors. `RQESConfigImpl` uses them to
retrieve documents for signing, and `pidissuerca02_eu` also anchors the signer of the reference
trusted lists.

## Registration certificates

An access certificate says who an issuer or verifier is. A registration certificate says what it is
registered to issue or to ask for. The wallet can check registration certificates in addition to the
trust checks above. In both flavors this check is off until the user turns on
**Check Registration Certificates** in Settings. A change applies after the app restarts.

With the check on:

* A document is added or renewed only if the issuer's registration is valid and covers that document
  type. Otherwise the user sees "Issuance blocked", nothing is stored, and the document the user
  already holds stays.
* A verifier without a valid registration still reaches the request screen. The user must accept a
  warning before sharing.
* A verifier that asks for more than it is registered for keeps its verified mark. The extra data is
  marked "Not registered data", and the user must accept a warning.
* The privacy policy named in the registration is shown as a link only if its address is `https`.

With the check off, registration details and their warnings are not shown, and the verified mark
depends on the access certificate alone.

To turn it on for every user, set the value in `WalletCoreConfigImpl`:

```kotlin
override val isRegistrationCheckEnabled: Boolean
    get() = true
```

`config` in the same class passes this value to `configureIssuerRegistrationPolicy` and
`configureWrpRegistrationPolicy`, and the wallet's own checks read it too. Do not change the two
policies on their own, because the wallet's own checks would then stay off. Keep the constructor
parameter `registrationCheckProvider`, which `LogicCoreModule.kt` passes.

The switch in Settings then has no effect. Remove the `SettingsMenuItemType.REGISTRATION_CHECK` item
from `getSettingsItemsUi` in
`dashboard-feature/src/main/java/eu/europa/ec/dashboardfeature/interactor/SettingsInteractor.kt`.

The certificates are checked against `wrprcProviders`. To use your own certificates instead, call
these functions in `config`. Each takes a list of `X509Certificate`:

```kotlin
val registrarCa = resourceProvider.getX509CertificateFromRaw(R.raw.your_registrar_ca)

configureWrpRegistrationTrust(trustedCertificates = listOf(registrarCa))
configureIssuerRegistrationTrust(trustedCertificates = listOf(registrarCa))
```

Configure one of the two sources before you turn the check on. With no trusted lists and no
certificates of your own, the wallet fails to start. With trusted lists but no `wrprcProviders`, every
registration certificate fails and nothing can be issued.

With your own certificates, every certificate below your CA must give an `https` address for its CRL. If
another CA signs the status lists of the registration certificates, pass it as
`trustedStatusListCertificates`. Otherwise the check fails: issuance is blocked, and every verifier shows
a warning.

Keep `requireSignedMetadata()`. With `preferSignedMetadata()`, `ignoreSignedMetadata()` or
`doNotVerify()`, issuer registration is not checked at all.

## Presentation

### OpenID4VP

```kotlin
configureOpenId4Vp {
    withClientIdSchemes(
        listOf(
            ClientIdScheme.X509SanDns,
            ClientIdScheme.X509Hash,
        )
    )
    withSchemes(openId4VpSchemes)
    withFormats(Format.MsoMdoc.ES256, Format.SdJwtVc.ES256)
    withTransactionDataTypes(
        TransactionDataType.QES_APPROVAL,
        TransactionDataType.QES,
    )
}
```

| Setting | What it does |
|---|---|
| `withClientIdSchemes` | How a verifier identifies itself. Both reference schemes need a signed request and a trusted certificate. |
| `withSchemes` | The link schemes on which the wallet accepts requests. See [Deep link schemes](#deep-link-schemes). |
| `withFormats` | The document formats and signature algorithms the wallet can present. |
| `withTransactionDataTypes` | The types of data to sign that a request may carry. |
| `withEncryptionAlgorithms`, `withEncryptionMethods` | How the response is encrypted. Not set in either flavor: the default is ECDH-ES with A256GCM, then A128GCM. |

By default the wallet answers only requests that ask for an encrypted response.

To accept a verifier that you register in the wallet, add `ClientIdScheme.Preregistered` to the
list. `withClientIdSchemes` replaces the whole list, so keep the other schemes:

```kotlin
withClientIdSchemes(
    listOf(
        ClientIdScheme.X509SanDns,
        ClientIdScheme.X509Hash,
        ClientIdScheme.Preregistered(
            preregisteredVerifiers = listOf(
                PreregisteredVerifier(
                    clientId = "your-verifier-client-id",
                    legalName = "Your Verifier",
                    verifierApi = "https://verifier.example.eu",
                )
            )
        ),
    )
)
```

If that verifier signs its requests, also pass its public keys in `jwkSet`, and its algorithm in
`jwsAlgorithm` when it is not ES256.

When the user leaves a request with Cancel or Back, the wallet tells the verifier that the request
was declined. After a presentation, the wallet opens the verifier's redirect only if it is an
`https` address, and always as a web link.

### Transaction data

Both flavors accept `QES_APPROVAL` and `QES`, which ask the user to approve a signature. The request
screen shows every field under "Data to be signed". The wallet declines a request that contains data
it cannot show in full, and a request with a type that is not configured is refused.

Add another type only after the app can show it. The request screen shows hashes as the verifier
sent them. The wallet does not compare them with the document.

### Pictures of the holder

`userImageClaimKeys` in `ConfigUILogicImpl` lists the claims that hold a picture of the holder:

```kotlin
override val userImageClaimKeys: Set<String>
    get() = setOf("portrait", "picture")
```

These claims are shown as images. A request that includes one shows a notice about biometric data,
and **Share** asks for confirmation. Add any other claim of your documents that holds a picture of
the holder. The list does not cover other biometric data, such as the `biometric_template_*`
elements of a driving licence. Extend the check if your documents carry them.

## Document keys and issuance

### Document keys

```kotlin
configureDocumentKeyCreation(
    userAuthentication = KeyProtectionPolicy.Required,
    strongBox = KeyProtectionPolicy.IfSupported,
    userAuthenticationTimeout = 10.seconds,
)
```

| Setting | Reference value | What it does |
|---|---|---|
| `userAuthentication` | `KeyProtectionPolicy.Disabled` | Whether the device must verify the user before a document key is used. |
| `userAuthenticationTimeout` | `30.seconds` | How long a key stays usable after the user is verified. `0.seconds` asks for every use of a key. |
| `strongBox` | `KeyProtectionPolicy.IfSupported` | Whether keys are created in StrongBox. |

`KeyProtectionPolicy.Required` prevents the wallet from starting on a device that cannot do it: for
user authentication, a device without a screen lock. Set `requireDeviceSecure` to true as well (see
[PIN rules](#pin-rules)). `IfSupported` creates keys without the protection on such a device.
`Disabled` never asks for it. A change applies to new keys only.

Documents are kept in Wallet Core's own storage, which is not encrypted, with their keys in Android
Keystore. To replace either,
change `provideEudiWallet` in
`core-logic/src/main/java/eu/europa/ec/corelogic/di/LogicCoreModule.kt`, where `EudiWallet` is built:

| Function | Replaces |
|---|---|
| `withSecureAreas` | Where document keys are created and used |
| `withStorage` | Where documents are stored |
| `withDocumentManager` | The whole document manager |
| `withWalletKeyManager` | The keys for wallet attestation |
| `withPresentationManager` | The presentation protocols. The transaction history then stays empty for presentations, unless your manager records them. |

### Issuance and renewal

`documentIssuanceConfig` in `WalletCoreConfigImpl` says how many copies of a document the wallet
asks for and when it renews them. If the issuer publishes a reuse policy that the wallet supports
(`withSupportedCredentialReusePolicies`), the issuer's policy applies instead.

```kotlin
override val documentIssuanceConfig: DocumentIssuanceConfig
    get() = DocumentIssuanceConfig(
        defaultPolicy = CredentialPolicy.RotatingBatch(
            numberOfCredentials = 1,
            reissueTriggerLifetimeLeft = 24.hours,
        ),
        documentSpecificPolicies = mapOf(
            DocumentIdentifier.MdocPid to CredentialPolicy.OnceOnly(
                numberOfCredentials = 10,
                reissueTriggerUnused = 2,
            ),
            DocumentIdentifier.SdJwtPid to CredentialPolicy.OnceOnly(
                numberOfCredentials = 10,
                reissueTriggerUnused = 2,
            ),
        ),
        reissuanceRule = ReIssuanceRule(backgroundInterval = 15.minutes),
    )
```

These are the `demo` values. The `dev` flavor asks for 60 copies of the PID.

| Setting | What it does |
|---|---|
| `CredentialPolicy.OnceOnly` | Each copy is shared once and then deleted, so two verifiers cannot link them. |
| `CredentialPolicy.RotatingBatch` | The copies are used in turn and can be shared more than once. |
| `CredentialPolicy.LimitedTime` | One copy, shared until it expires. |
| `numberOfCredentials` | How many copies to ask for. |
| `reissueTriggerUnused` | Renew when this many unused copies are left, or fewer. |
| `reissueTriggerLifetimeLeft` | Renew when this much validity is left, or less. It must be shorter than the validity that the issuer gives, or the document is due again after every renewal. |
| `backgroundInterval` | How often the wallet looks for documents to renew. Android runs periodic work at most every 15 minutes. |

The "Documents" tab and the details of a document show how many of its copies are left. The "Batch
issuance counter" switch in Settings hides the number; it is on by default.

Renewal in the background never opens a browser. If the issuer asks the user to sign in again, the
renewal fails, and the document's details say so. It also fails when the document keys need user
authentication and the issuer asks for a signature from them, because the user cannot be asked in the
background. The user can then choose "Reissue document". A
revoked or suspended document is not renewed.

Renewal in the background waits until the device has a connection. If the issuer has changed the type
of the document since it was issued, the document cannot be renewed. "Reissue document" then tells the
user to add the document again.

If an issuer delivers only some of the documents of a request, the success screen lists the ones that
were not added.

## Deferred issuance

An issuer can accept a request and deliver the document later. The document is shown as Pending, and
the wallet asks for it again until it arrives.

```kotlin
override val deferredIssuanceConfig: DeferredIssuanceConfig
    get() = DeferredIssuanceConfig(
        initialPollingDelay = 5.seconds,
        failureRetryDelay = 30.seconds,
        maxConcurrentDeferredRequests = 3,
    )
```

| Setting | Default | What it does |
|---|---|---|
| `initialPollingDelay` | 5 seconds | The wait before the first request, and while the issuer has given no interval. |
| `failureRetryDelay` | 30 seconds | The shortest wait after a failed request. A longer interval from the issuer is kept. |
| `maxConcurrentDeferredRequests` | `null` | How many documents may be asked for at the same time. `null` means no limit. |

The delays must be above zero, and so must the limit when it is set.

When the issuer gives an interval, the wallet waits for that interval plus one second. It asks only
while it is open and unlocked. A document that cannot be delivered is shown as "Issuance
failed", and stays until the user removes it. This happens when the issuer says that the request
expired or is unknown, or when the issuer is not trusted or not registered.

## Revocation

The wallet checks the status of its documents after the first login of each run, and then on an
interval:

```kotlin
override val revocationInterval: Duration
    get() = 15.minutes
```

The default is 15 minutes, the shortest interval Android allows for periodic work. Checks also run
while the app is closed, but never before the first login after installation.

A revoked or suspended document cannot be shared. A suspended one can be used again when the issuer
lifts the suspension. When a check fails, the document keeps its last known state, and its details
say that the status could not be refreshed. Whether the wallet accepts a status list depends on the
[status list trust](#status-list-trust).

`workerStopTimeout` is how long **Reset wallet** waits for this work, for renewals and for deferred
requests to stop:

```kotlin
override val workerStopTimeout: Duration
    get() = 90.seconds
```

The default is 30 seconds. If the work has not stopped by then, the reset fails before it deletes
anything, and the user can try again. Set it above `requestTimeout` of the [network](#network)
settings, which is 60 seconds.

## Remote signing (RQES)

`RQESConfigImpl` configures the signing services (QTSPs) and the RQES UI SDK, which shows the signing
screens.

```kotlin
class RQESConfigImpl(
    val context: Context,
    override val signingLogger: RqesSigningLogger,
) : EudiRQESUiConfig {

    override val qtsps: List<QtspData>
        get() = listOf(
            QtspData(
                name = "Your signing service",
                endpoint = "https://qtsp.example.eu/csc/v2".toUriOrEmpty(),
                tsaUrl = "https://tsa.example.eu",
                clientId = "your-client-id",
                clientSecret = "not-a-secret",
                authFlowRedirectionURI = URI.create(BuildConfig.RQES_DEEPLINK),
                hashAlgorithm = HashAlgorithmOID.SHA_256,
            )
        )

    override val printLogs: Boolean get() = BuildConfig.DEBUG

    override val documentRetrievalConfig: DocumentRetrievalConfig
        get() = DocumentRetrievalConfig.X509Certificates(
            context = context,
            certificates = listOf(R.raw.your_document_retrieval_ca),
        )
}
```

| Setting | Reference value | What it does |
|---|---|---|
| `name` | `Wallet-Centric` | The name the user sees when choosing a service. |
| `endpoint` | `https://walletcentric.signer.eudiw.dev/csc/v2`, and `https://walletcentric.signer.dev.eudiw.dev/csc/v2` in `dev` | The CSC API of the service. |
| `tsaUrl` | `https://timestamp.sectigo.com/qualified` | The timestamp service. |
| `clientId`, `clientSecret` | `wallet-client`, `somesecret2` | How the app identifies itself to the service. Anyone can read a value in the app, so it is not a secret. |
| `authFlowRedirectionURI` | `rqes://oauth/callback` | The redirect after the user approves. Register it with the service. |
| `hashAlgorithm` | `HashAlgorithmOID.SHA_256` | The hash used for signing. |
| `documentRetrievalConfig` | Seven `pidissuerca02_*` certificates | Which certificates the wallet trusts when it fetches a document to sign. |
| `printLogs` | Debug builds only | Diagnostic output of the SDK. |
| `signingLogger` | Set by `ConfigLogicImpl` | Records signatures in the transaction history. Keep it. |

`translations` and `themeManager` change the texts and the look of the signing screens. See
[THEMING.md](THEMING.md).

When the user leaves the app during a signing and comes back through the launcher icon, the wallet
shows the signing again. If the wallet has locked in the meantime, the signing screen is
closed, and the user starts from the dashboard after login.

## First document requirement

`forcePidActivation` in `ConfigLogicImpl` decides whether the wallet needs a PID before it can be
used. The default is false.

```kotlin
override val forcePidActivation: Boolean
    get() = true
```

When it is true:

* While the wallet holds no document, it opens on the "Add document from list" screen after login.
* An offer without a PID is refused while the wallet holds no PID: "Wallet needs to be activated
  first with a National ID".
* Removing the last PID, or the one the wallet treats as its main PID, removes every other document
  too.

`changelogUrl` in the same class is the address behind **Changelog** in Settings. It opens the
release page in `demo`. It is `null` in `dev`, which hides the item.

## Digital Credentials API

The Digital Credentials API lets apps and websites ask the wallet for documents through Android.

```kotlin
configureDCAPI {
    withEnabled(true)
    withSupportedProtocols(
        DCAPIProtocol.ISO_MDOC,
        DCAPIProtocol.OPENID4VP_V1_SIGNED,
    )
    withRegisteredData(DCAPIRegisteredData.TYPES_ONLY)
}
```

| Setting | Reference value | What it does |
|---|---|---|
| `withEnabled` | `true` | Turns the API on. |
| `withSupportedProtocols` | ISO mdoc and signed OpenID4VP | The protocols the wallet answers. At least one is required, or the app fails to start. |
| `withPrivilegedAllowlist` | Wallet Core's own list | The browsers that may name the website that asks. |
| `withRegisteredData` | `TYPES_ONLY` | What Android learns about each document, see below. |

`withRegisteredData` has two values:

* `TYPES_ONLY`: Android learns the type of each document, but not its attributes or their values. According to
  Wallet Core, this follows the specifications that Implementing Regulation (EU) 2026/1731 refers to
  (OIDFVP-HAIP-ADD-API-01 and ISO/IEC 18013-ADD-API-01). Android then offers every document of the requested
  type, also one that lacks requested data. An OpenID4VP request for data the document lacks ends in an error.
  For an ISO mdoc request the wallet shares the requested data that the document has, and shows an error only
  if it has none.
* `TYPES_AND_ATTRIBUTES` (Wallet Core's default): Android learns every attribute of each document with its
  value. It offers only documents that fit the request; for an ISO mdoc request of version 1.0, one requested
  attribute is enough. According to Wallet Core, this does not follow those specifications.

With both values Android also learns the name of each document, the issuer's logo, and the protocols and
signature algorithms it can be used with. With `TYPES_ONLY` it learns as well which attribute names the issuer
declares for the type, whether the document has them or not.

A changed value takes effect when the wallet registers its documents again: when a document is added, renewed
or deleted, when the revocation check changes which documents are blocked, or when the user turns the switch
in Settings on. To register them at once, call `WalletCoreDCAPIRegistrationController.registerCredentials()`
from a coroutine when the user has logged in and the wallet has loaded its documents. Before that, the call
does nothing.

`DCAPIProtocol.OPENID4VP_V1_UNSIGNED` accepts requests that do not prove who sent them. Add it only if
your rules allow that.

The user can turn the API off with "Allow document requests from apps and websites (DC API)" in
Settings. It is on by default, and the switch is shown only when `withEnabled` is true. While it is
off, the wallet removes its documents from Android's list and declines every request. Documents that
are revoked or suspended are never offered to other apps.

## Deep link schemes

The schemes and hosts are values in `AndroidLibraryConventionPlugin`, which writes them to
`BuildConfig` and to the manifest.

| Purpose | Values in the plugin | Reference value |
|---|---|---|
| Presentation (OpenID4VP) | `openId4VpScheme`, `eudiOpenId4VpScheme`, `mdocOpenId4VpScheme`, `haipOpenId4VpScheme`, `euEaapOpenId4VpScheme` | `openid4vp`, `eudi-openid4vp`, `mdoc-openid4vp`, `haip-vp`, `eu-eaap` |
| Credential offers | `credentialOfferScheme`, `credentialOfferHaipScheme` | `openid-credential-offer`, `haip-vci` |
| Return from an issuer | `openId4VciAuthorizationScheme`, `openId4VciAuthorizationHost` | `eu.europa.ec.euidi://authorization` |
| Return from a signing service | `rqesScheme`, `rqesHost`, `rqesPath` | `rqes://oauth/callback` |
| Document to sign | `rqesDocRetrievalScheme`, `rqesDocRetrievalHost` | `eudi-rqes`, any host |

To change a scheme, change its value in the plugin. Keep `eu-eaap`: ETSI TS 119 472-2, clause 6.4.1,
requires every EUDI Wallet to support it.

`rqesDocRetrievalHost` is `*` in the reference build, which accepts any host. Set the exact host of
your document service, for example `documents.example.eu`. The form `*.example.eu` is not supported,
and no link would match.

What the wallet does with a link:

* A link that matches no purpose above is dropped.
* A link that arrives while the wallet is locked opens after login. The return from an issuer is the
  exception: if the wallet locks during the sign-in, the user starts the issuance again.
* A return from a signing service is used only when its host and path match, and when it carries both
  `code` and `state`. The signing SDK uses only the one it waits for.
* A link that arrives during **Reset wallet** is dropped.

### Add a scheme for credential offers

1. In `AndroidLibraryConventionPlugin`, add the values, a `BuildConfig` field and the manifest
   placeholders:

   ```kotlin
   val myCredentialOfferScheme = "my-offer"
   val myCredentialOfferHost = "*"

   addConfigField("MY_CREDENTIAL_OFFER_SCHEME", myCredentialOfferScheme)

   manifestPlaceholders["myCredentialOfferScheme"] = myCredentialOfferScheme
   manifestPlaceholders["myCredentialOfferHost"] = myCredentialOfferHost
   ```

2. In `assembly-logic/src/main/AndroidManifest.xml`, add an intent filter to the main activity:

   ```xml
   <intent-filter>
       <action android:name="android.intent.action.VIEW" />

       <category android:name="android.intent.category.DEFAULT" />
       <category android:name="android.intent.category.BROWSABLE" />

       <data
           android:host="${myCredentialOfferHost}"
           android:scheme="${myCredentialOfferScheme}" />
   </intent-filter>
   ```

3. In `ui-logic/src/main/java/eu/europa/ec/uilogic/navigation/helper/DeepLinkAction.kt`, add
   `BuildConfig.MY_CREDENTIAL_OFFER_SCHEME` to `DeepLinkType.CREDENTIAL_OFFER`.

### Add a scheme for presentation

Do steps 1 and 2 above. Then, instead of step 3, add the `BuildConfig` field to `openId4VpSchemes` in
`core-logic/src/main/java/eu/europa/ec/corelogic/config/OpenId4VpSchemes.kt`. The link router and
Wallet Core both read that list. Add the scheme to the expected list in `TestWalletCoreConfig` too.

## PIN storage

`StorageConfig` in `authentication-logic` names the three stores for the PIN, the biometric choice
and the PIN lockout. `provideStorageConfig` in `LogicAuthenticationModule.kt` builds it.

The reference store, `PrefsPinStorageProvider`, keeps a PBKDF2-HMAC-SHA256 hash with a random 32-byte
salt and 210,000 iterations. The hash is in the encrypted preferences (`PrefsController`), whose key
is in Android Keystore.

To keep the PIN elsewhere, implement `PinStorageProvider` and pass it as `pinImpl` in
`provideStorageConfig`:

```kotlin
class MyPinStorageProvider : PinStorageProvider {

    override suspend fun hasPin(): Boolean = TODO("Is a PIN stored?")

    override suspend fun setPin(pin: SecurePin) {
        TODO("Store the PIN, or keep the current one if that fails")
    }

    override suspend fun isPinValid(pin: SecurePin): Boolean = TODO("Compare in constant time")
}
```

A store of your own must follow three rules:

* Refuse an empty PIN.
* Store everything about the PIN in one step, so that an interrupted change keeps the current PIN.
* Be cleared by **Reset wallet**. The reset clears the preferences. Anything kept elsewhere must be
  added to `WalletCoreResetController`.

## PIN lockout

After a number of wrong PINs in a row, the wallet refuses the PIN for a while. The settings are in
`AuthenticationConfigImpl`, which `provideAuthenticationConfig` in `LogicAuthenticationModule.kt`
supplies:

```kotlin
override val maxFailedPinAttempts: Int = 3

override val pinLockoutDurations: List<Duration> = listOf(
    30.seconds,
    90.seconds,
    5.minutes,
)
```

The first lockout lasts 30 seconds, the second 90 seconds, and every later one 5 minutes: the last
value repeats. An empty list turns the lockout off. The message on the screen follows these settings.

| Event | Effect |
|---|---|
| Right PIN, or successful biometric login | The count and the lockout level start again from zero. |
| The app is closed, or the date is changed | No effect on the lockout. |
| The device restarts | A lockout that was running starts again in full. |
| The stored lockout cannot be read | Counts as the longest lockout. |
| The attempt cannot be stored | The PIN is not checked, even if it is right. The user is asked to try again. |
| The app is reinstalled | The count, the lockout and the wallet's data are gone. |

Each attempt is stored before the PIN is checked, so closing the app does not give extra attempts.
Biometric login stays available during a lockout.

To store the attempts elsewhere, implement `PinThrottleProvider` and pass it as `pinThrottleImpl` in
`provideStorageConfig`:

* `recordAttempt()` stores the attempt before it returns. It returns `null` only when it could not,
  and `PinLockoutState.Active` when the attempt starts a lockout.
* `getState()` does not throw. It returns `PinLockoutState.Active` when the lockout cannot be read.
* `recordSuccess()` clears the count, the level and the lockout. It does not throw either.

### PIN rules

| Setting | Default | What it does |
|---|---|---|
| `commonPins` | Ten PINs, such as `123123` and `121212` | PINs the user may not choose. One digit repeated, and runs such as `123456` or `654321`, are always refused. |
| `requireDeviceSecure` | `false` | Whether the device must have a screen lock. When false, the user sees a warning at setup and at login. When true, the wallet cannot be set up or opened until a lock is set. |

The PIN has 6 digits.

If you translate or change the lockout message, keep `quick_pin_locked_out` a `<plurals>` resource.

## Session lock

The wallet locks when it is left alone, and asks for the PIN or a biometric again. The settings are
in `AuthenticationConfigImpl`:

```kotlin
override val backgroundLockTimeout: Duration = 60.seconds
override val idleLockTimeout: Duration = 5.minutes
override val protectedFlowLockTimeout: Duration = 10.minutes
```

| Setting | The wallet locks after |
|---|---|
| `backgroundLockTimeout` | This long in the background. |
| `idleLockTimeout` | This long in front of the user without a touch. |
| `protectedFlowLockTimeout` | This long in the background while the user adds, shares or signs something, or resets the wallet. Such steps send the user to a website and back. It also applies while the RQES signing screens are in front. |

A new process always starts locked.

`ConfigUILogicImpl` lists the screens involved. Keep the lists up to date when you add a screen:

* `loginScreens`: the screens a locked wallet may show. A login screen that is not listed sends the
  user back to the login.
* `protectedFlowScreens`: the screens on which `protectedFlowLockTimeout` applies.

If you start a visit to a website from a screen that is not in `protectedFlowScreens`, mark it with
`SessionController.beginExternalFlow()` and `endExternalFlow()`. If you add a dialog or a popup with
its own window, report touches in it as `WrapModalBottomSheet` does, or the wallet can lock while the
user is using it.

The proximity QR screen closes, and its session stops, as soon as the user leaves the app or turns
the screen off. An online request also ends an in-person session, and the wallet refuses NFC readers
until the user has left the screens of that request.

## Screen protection

`shouldPreventScreenCapture` in `ConfigUILogicImpl` keeps the wallet out of screenshots, screen
recordings and the recent-apps preview (`FLAG_SECURE`). The default is false, so that testers can
take screenshots.

```kotlin
override val shouldPreventScreenCapture: Boolean
    get() = true
```

It covers every screen, dialog and bottom sheet of the wallet, in every flavor. It does not cover the
RQES signing screens, which are a separate activity of the SDK.

## Network

`NetworkConfigImpl` in `network-logic` sets the limits of the HTTP client. Wallet Core uses this
client for issuers, verifiers, trusted lists, status lists and the Trust Mark. The app uses it for the
Wallet Provider.

```kotlin
override val requestTimeout: Duration = 60.seconds
```

| Setting | Default | Limits |
|---|---|---|
| `connectTimeout` | 15 seconds | Setting up a connection |
| `socketTimeout` | 30 seconds | The wait for the next data |
| `requestTimeout` | 60 seconds | A whole request |
| `maxResponseBodySize` | 10 MiB | The size of one response |

A request that passes a limit fails like any other network error.

The limits do not apply to:

* The RQES SDK, which has its own clients.
* CRL and OCSP downloads, which Android makes itself.
* Images from other parties, such as logos. The app loads them only over `https`, follows redirects only
  within the same origin, and stops after 2 MiB (`MAX_REMOTE_IMAGE_BYTES` in `RemoteImageHelper.kt`).

A picture inside a document, such as the portrait, is not shown when it has more than 40 megapixels.

`network-logic/src/main/res/xml/network_security_config.xml` refuses cleartext traffic. For local
services with their own certificates, see
[self-signed certificates](HOW_TO_BUILD.md#how-to-work-with-self-signed-certificates).

## Logging

| Setting | Where | Debug builds | Release builds |
|---|---|---|---|
| Wallet Core's log level | `configureLogging` in `WalletCoreConfigImpl` | `Logger.LEVEL_DEBUG` | `Logger.LEVEL_INFO` |
| Log of the HTTP client | `provideHttpClient` in `NetworkModule.kt` | `LogLevel.BODY` | `LogLevel.NONE` |
| Log files | `shouldWriteLogFile`, set in `provideLogController` | Written, and shared with **Retrieve logs** in Settings | Not written, and existing files are deleted |
| Log of the RQES SDK | `printLogs` in `RQESConfigImpl` | On | Off |

Keep Wallet Core's level at `LEVEL_INFO` in release builds. At `LEVEL_DEBUG`, Wallet Core logs its
HTTP traffic with tokens and documents, whatever level the HTTP client has. `WalletCoreLogController`
drops the records above the configured level.

The app's own records go to logcat in every build. `LogControllerImpl` in `business-logic` is the
place to filter or remove them.

The transaction history is separate from logging and works in every build. The user sees it under
Transactions. An entry records who asked, for which documents and which attributes, but not the
values of the attributes. It also keeps the data of a signing request as it was received.

## Analytics

No analytics provider is included. To add one, add the provider's SDK to `analytics-logic` and create
this class there, with exactly this name and package, and a constructor without parameters:

```kotlin
package eu.europa.ec.analyticslogic.config

import android.app.Application
import eu.europa.ec.analyticslogic.provider.AnalyticsProvider

class AnalyticsConfigImpl : AnalyticsConfig {
    override val analyticsProviders: Map<String, AnalyticsProvider>
        get() = mapOf("YOUR_KEY" to MyAnalyticsProvider)
}

object MyAnalyticsProvider : AnalyticsProvider {

    override fun initialize(context: Application, key: String) {
        // Start the SDK with the key.
    }

    override fun logScreen(name: String, arguments: Map<String, String>) {
        // Send the screen name only.
    }

    override fun logEvent(event: String, arguments: Map<String, String>) {
        // Send the event.
    }
}
```

The app finds the class by its name when it starts. If it is missing or cannot be created, the app
runs without analytics and reports nothing.

`logScreen` is called for every screen. Its `arguments` are the navigation arguments, which can hold
request links and document identifiers. Do not send them.

## Trust Mark

`trustMarkSource` in `WalletCoreConfig` supplies the Trust Mark that the wallet shows at its first
start and under **About EUDI Wallet** in the side menu. Both flavors use the default, which points to
a sample. Override it in `WalletCoreConfigImpl`:

```kotlin
override val trustMarkSource: TrustMarkSource
    get() = TrustMarkSource.Static(
        information = TrustMarkInformation(
            trustMarkResourceURL = "https://wallet.example.eu/trust-mark.json",
            listOfCertifiedWalletsURL = "https://eidas.ec.europa.eu/efda/wallet/certified",
            walletSolutionInfoPageURL = "https://eidas.ec.europa.eu/efda/wallet/certified?id=YOUR_ID",
        )
    )
```

| Setting | Used for |
|---|---|
| `trustMarkResourceURL` | A JSON file with the text and the address of the image. The image must be on `https`. |
| `listOfCertifiedWalletsURL` | The link "EUDI Wallet Provider Trusted List" |
| `walletSolutionInfoPageURL` | The link "Certification information page" |

`TrustMarkSource.Dynamic` takes a `TrustMarkProvider`, which can fetch these values from your backend.

The file is not signed, and the wallet does not check who published it. It does not check whether
your wallet is certified either: it shows what the file says.

## Theme

Colours, fonts, logos, the launcher icon, the app name, the splash screen and the signing screens are
described in [THEMING.md](THEMING.md).

## Production reference

Every setting to review before release, with its place and its description. The production values are
in [GO_LIVE.md](GO_LIVE.md).

| Setting | File | See |
|---|---|---|
| Application id, version code, signing | `app/build.gradle.kts` | [Identity](GO_LIVE.md#step-2-identity-branding-and-signing) |
| Version name | `version.properties` | [Identity](GO_LIVE.md#step-2-identity-branding-and-signing) |
| App name | `assembly-logic/build.gradle.kts` | [THEMING.md](THEMING.md) |
| Flavors and their suffixes | `AppFlavor.kt` in `build-logic` | [Production build](GO_LIVE.md#step-1-create-the-production-build) |
| `issuersConfig` | `WalletCoreConfigImpl.kt` | [Issuers](#issuers) |
| `documentCategories` | `WalletCoreConfig.kt` | [Document categories](#document-categories) |
| `walletProviderHost` | `WalletCoreConfigImpl.kt` | [Wallet Provider attestation](#wallet-provider-attestation) |
| `configureEtsiTrust` | `WalletCoreConfigImpl.kt` | [Trusted lists](#trusted-lists) |
| `configureIssuerTrust` | `WalletCoreConfigImpl.kt` | [Issuer trust](#issuer-trust) |
| `configureDocumentStatusResolver` | `WalletCoreConfigImpl.kt` | [Status list trust](#status-list-trust) |
| `readerAuthenticationEnforcement` | `WalletCoreConfigImpl.kt` | [Reader and verifier authentication](#reader-and-verifier-authentication) |
| `isRegistrationCheckEnabled` | `WalletCoreConfigImpl.kt` | [Registration certificates](#registration-certificates) |
| `configureOpenId4Vp` | `WalletCoreConfigImpl.kt` | [OpenID4VP](#openid4vp) |
| `userImageClaimKeys` | `ConfigUILogicImpl.kt` | [Pictures of the holder](#pictures-of-the-holder) |
| `configureDocumentKeyCreation` | `WalletCoreConfigImpl.kt` | [Document keys](#document-keys) |
| `documentIssuanceConfig` | `WalletCoreConfigImpl.kt` | [Issuance and renewal](#issuance-and-renewal) |
| `deferredIssuanceConfig` | `WalletCoreConfig.kt` | [Deferred issuance](#deferred-issuance) |
| `revocationInterval`, `workerStopTimeout` | `WalletCoreConfig.kt` | [Revocation](#revocation) |
| Signing services | `RQESConfigImpl.kt` | [Remote signing (RQES)](#remote-signing-rqes) |
| `forcePidActivation`, `changelogUrl` | `ConfigLogicImpl.kt` | [First document requirement](#first-document-requirement) |
| `configureDCAPI` | `WalletCoreConfigImpl.kt` | [Digital Credentials API](#digital-credentials-api) |
| Schemes, `rqesDocRetrievalHost` | `AndroidLibraryConventionPlugin.kt` | [Deep link schemes](#deep-link-schemes) |
| PIN storage | `LogicAuthenticationModule.kt` | [PIN storage](#pin-storage) |
| PIN lockout, PIN rules, lock timeouts | `AuthenticationConfig.kt` | [PIN lockout](#pin-lockout), [Session lock](#session-lock) |
| `loginScreens`, `protectedFlowScreens` | `ConfigUILogicImpl.kt` | [Session lock](#session-lock) |
| `shouldPreventScreenCapture` | `ConfigUILogicImpl.kt` | [Screen protection](#screen-protection) |
| Network limits and cleartext rules | `NetworkConfig.kt`, `network_security_config.xml` | [Network](#network) |
| Log levels | `WalletCoreConfigImpl.kt`, `NetworkModule.kt` | [Logging](#logging) |
| Database key and migrations | `LogicStorageModule.kt` | [SQLCipher Room Database](GO_LIVE.md#sqlcipher-room-database) |
| `AnalyticsConfigImpl` | `analytics-logic` | [Analytics](#analytics) |
| `trustMarkSource` | `WalletCoreConfig.kt` | [Trust Mark](#trust-mark) |
