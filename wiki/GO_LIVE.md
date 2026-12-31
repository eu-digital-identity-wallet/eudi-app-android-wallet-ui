# EUDI Android Wallet Go-Live Guide

This guide says what to change in the Android reference wallet before you publish your own wallet,
where to change it, which value to use, and how to check the result.

[CONFIGURATION.md](CONFIGURATION.md) describes each setting and its default.
[HOW_TO_BUILD.md](HOW_TO_BUILD.md) covers building, and [THEMING.md](THEMING.md) covers branding.

## Table of contents

* [Before You Start](#before-you-start)
* [Go-Live Checklist](#go-live-checklist)
* [Step 1: Create The Production Build](#step-1-create-the-production-build)
* [Step 2: Identity, Branding And Signing](#step-2-identity-branding-and-signing)
* [Step 3: Trust](#step-3-trust)
* [Step 4: Issuers, Wallet Provider And Keys](#step-4-issuers-wallet-provider-and-keys)
* [Step 5: Presentation And Entry Points](#step-5-presentation-and-entry-points)
* [Step 6: Signing And Trust Mark](#step-6-signing-and-trust-mark)
* [Step 7: Data, Session And Network](#step-7-data-session-and-network)
* [Step 8: App Hardening](#step-8-app-hardening)
* [What Your Backends Must Provide](#what-your-backends-must-provide)
* [Test Before Release](#test-before-release)
* [OWASP MASVS Production Alignment](#owasp-masvs-production-alignment)
* [Release And Operate](#release-and-operate)
* [Reference Links](#reference-links)

## Before You Start

This guide is for the team that turns the reference wallet into a production wallet: the lead who
decides, the developers who make the changes, and the security, privacy, test and release staff who
check them.

The reference wallet is not ready for production as delivered. It uses demonstration services and
certificates, and some of its protections are off so that developers can work with it. Do not publish
the `demoRelease` build. Create a production build with its own values, assess its security, and
release it through a controlled process. This guide is a work plan. It is not a certification and
does not replace a security assessment.

### Out Of Scope

The Member State or the wallet provider must design, build and approve the following:

* Identity proofing before a PID is issued: selfie or video capture, liveness, document scanning,
  face matching, registry lookup, or a visit in person.
* The contract between the wallet, the issuer and any identity-proofing or population register
  service.
* Certification, accreditation, supervisory approval and governance.
* The issuer, verifier, Wallet Provider, signing and status services themselves.
* Wallets for other platforms and devices.
* Moving users from an existing national wallet.

Connect your identity proofing to the issuer, not to the wallet. The wallet should receive only the
credential offer, or the return from the issuer, after your enrolment rules are met.

## Go-Live Checklist

Do not publish until every row is true.

| Area | Required outcome | Step |
|---|---|---|
| Production build | `prodRelease` exists and is the only build you publish. | [1](#step-1-create-the-production-build) |
| Test values | No test or demo address, certificate or secret is in the production app. | [Automated Checks](#automated-checks) |
| Secrets | No production secret is in the code, the resources or `BuildConfig`. | [2](#release-signing), [6](#rqes-configuration) |
| Dependencies | Only released versions are used, and a list of all components (SBOM) exists for the release. | [1](#build-and-pipeline) |
| Identity | Application id, app name and icon are final. | [2](#application-identity) |
| Branding | No reference branding is left, and contrast is accessible. | [2](#branding-and-theme) |
| Signing | Release keys are stored and used under control. | [2](#release-signing) |
| Trusted lists | Production lists and list signer are set, and the development relaxations are gone. | [3](#etsi-trusted-lists-lote) |
| Status lists | A status list from an untrusted signer is refused. | [3](#etsi-trusted-lists-lote) |
| Reader authentication | The policy is chosen, recorded and tested. | [3](#etsi-trusted-lists-lote) |
| Registration certificates | The check is on. Every issuer and verifier passes it. | [3](#registration-certificates-the-second-trust-layer) |
| Issuers | Only your production issuers are configured. | [4](#issuer-configuration) |
| Wallet Provider | It is yours, and it verifies the app and its keys. | [4](#wallet-provider-host) |
| Document keys | Keys need user authentication where the assurance level requires it. | [4](#document-key-creation) |
| Issuance rules | Batch size, credential policy and renewal are decided. | [4](#document-issuance-rules) |
| Revocation | Behaviour on revoked, suspended and unreachable status is agreed and tested. | [4](#revocation-and-status-checking) |
| Presentation | Verifier schemes and transaction data types are approved. | [5](#openid4vp) |
| Digital Credentials API | Protocols and browsers are approved, or the API is off. | [5](#digital-credentials-api) |
| Relay attacks | The risk is documented and accepted for each way of presenting. | [5](#relay-attack-risk-in-presentation-flows) |
| Links | Every scheme is needed, and the document-retrieval host is not `*`. | [5](#deep-links-and-redirect-uris) |
| Manifest and permissions | Exported components, backup rules and permissions are reviewed. | [5](#manifest-and-permissions) |
| Remote signing | The signing service values are production values. The test secret `somesecret2` is gone. | [6](#rqes-configuration) |
| Trust Mark | It shows your wallet's real certification, from your own resource. | [6](#trust-mark-deployment) |
| Storage | The app's database and preferences are encrypted, and the protection of the stored documents is decided. All of it is left out of backups and survives an update. | [7](#sqlcipher-room-database) |
| PIN and biometrics | PIN rules, lockout, screen lock and recovery are approved. | [7](#pin-throttle-and-lockout) |
| Deletion | Removing a document and **Reset wallet** cover every store you added. | [7](#data-deletion-and-factory-reset) |
| Logs | Release logs hold no personal data, tokens or documents. | [7](#logging-and-audit) |
| Screen capture | `shouldPreventScreenCapture` is true. | [7](#screenshots-overlays-and-sensitive-ui) |
| Network | Cleartext is refused, no code accepts every certificate, and pinning is decided. | [7](#network-security) |
| Hardening | An integrity strategy is implemented, enforced by a backend, and tested. | [8](#step-8-app-hardening) |
| Backends | Issuer, verifier, Wallet Provider and signing service pass end-to-end tests. | [Backends](#what-your-backends-must-provide) |
| MASVS | The assessment is complete, and remaining risks are accepted. | [MASVS](#owasp-masvs-production-alignment) |
| Privacy and legal | The data protection impact assessment (DPIA), the privacy notice and the legal review are complete. | [Evidence](#release-evidence) |
| Operations | Monitoring, incident response, certificate rotation and a forced update are ready. | [Operate](#release-and-operate) |

## Step 1: Create The Production Build

Add a flavor of its own for production, so that its values are separate and easy to review.

### The Flavor

1. In `build-logic/convention/src/main/kotlin/project/convention/logic/AppFlavor.kt`, add `Prod`.
   Give `Dev` and `Demo` suffixes, so that they install next to the production app and testers can
   tell them apart:

   ```kotlin
   enum class AppFlavor(
       val dimension: FlavorDimension,
       val applicationIdSuffix: String? = null,
       val applicationNameSuffix: String? = null
   ) {
       Dev(
           dimension = FlavorDimension.contentType,
           applicationIdSuffix = ".dev",
           applicationNameSuffix = " Dev"
       ),
       Demo(
           dimension = FlavorDimension.contentType,
           applicationIdSuffix = ".demo",
           applicationNameSuffix = " Demo"
       ),
       Prod(dimension = FlavorDimension.contentType)
   }
   ```

   In the reference code only `Dev` has an id suffix, and no flavor has a name suffix. Without them,
   `demo` and `prod` replace each other on a device.

2. In `business-logic/src/main/java/eu/europa/ec/businesslogic/config/ConfigLogic.kt`, add `PROD` to
   the second `AppFlavor` enum, which the app reads at run time.

3. Copy `business-logic/src/demo/java/eu/europa/ec/businesslogic/config/ConfigLogicImpl.kt` to the
   `prod` source set. Set `appFlavor` to `AppFlavor.PROD`, `changelogUrl` to your release notes or
   `null`, and `forcePidActivation`.

4. Replace the values of the two files that serve every flavor. The compiler stops at each
   `when (…appFlavor)` that has no value for `PROD`:

   | File | Values to replace |
   |---|---|
   | `core-logic/src/main/java/eu/europa/ec/corelogic/config/WalletCoreConfigImpl.kt` | Everything in [Step 3](#step-3-trust), [Step 4](#step-4-issuers-wallet-provider-and-keys) and [Step 5](#step-5-presentation-and-entry-points) |
   | `business-logic/src/main/java/eu/europa/ec/businesslogic/config/RQESConfigImpl.kt` | Everything in [Step 6](#rqes-configuration) |

   A file in `src/main` is part of every app, so an address that you keep for `DEV` or `DEMO` can be
   found in the production app too. Point these two flavors to test services of your own whose
   addresses may be known, or remove them from the code you release.

5. Add the launcher icons `ic_launcher` and `ic_launcher_round` under
   `resources-logic/src/prod/res/mipmap-*`. They exist only in the `dev` and `demo` source sets, so
   the build fails without them.

6. Decide whether the wallet may be used before it holds a PID. If not, set `forcePidActivation` to
   true (see [First document requirement](CONFIGURATION.md#first-document-requirement)).

Check: `./gradlew :app:assembleProdDebug` builds, and the three apps install side by side.

### Build And Pipeline

Run at least these tasks for a release. On Windows, use `gradlew.bat` instead of `./gradlew`.

```shell
./gradlew clean
./gradlew lintProdRelease
./gradlew testProdReleaseUnitTest
./gradlew koverHtmlReportProdDebug
./gradlew dependencyCheckAnalyze
./gradlew :app:bundleProdRelease
```

The last task needs [Release Signing](#release-signing). Publish the bundle (`.aab`) on Google Play.
Use `:app:assembleProdRelease` when another channel needs an APK.

Some tests check the reference values, such as `TestConfigUILogic` (screen capture) and `TestSettingsInteractor`
(the items in Settings). When you change a value, change its test in the same commit.

The repository's workflows run code coverage, CodeQL and SonarCloud. They do not run
`dependencyCheckAnalyze` or search for secrets. Add to your own pipeline:

* A search for secrets on every branch and tag.
* Static security analysis, if you do not use these workflows.
* An SBOM and a licence review for every release.
* A malware scan of the final app.
* The [automated checks](#automated-checks) below.

For dependencies:

* Keep versions only in `gradle/libs.versions.toml`, and use released versions, not snapshots.
* Remove the Sonatype snapshots repository and `mavenLocal()` from `settings.gradle.kts`, and
  `mavenLocal()` from `build-logic/settings.gradle.kts`. A local repository makes builds differ from
  machine to machine.
* Follow the security advisories of the libraries you ship, and agree how fast you update.

## Step 2: Identity, Branding And Signing

### Application Identity

| Value | File | Production value |
|---|---|---|
| `applicationId` | `app/build.gradle.kts` | An id you own, such as `eu.example.wallet`. Fix it before real users test the app: a new id is a new app. |
| `versionCode` | `app/build.gradle.kts` | Goes up with every release. |
| `VERSION_NAME` | `version.properties` | Your version scheme, in place of `yyyy.mm.v`. |
| `appName` | `assembly-logic/build.gradle.kts` | The official name of the wallet. |

Confirm that your users' devices meet the minimum Android version in `KotlinAndroid.kt`
(`build-logic`), and keep the target version in `AndroidApplicationConventionPlugin.kt` in line with
Google Play's rules.

For each release, record the version name and code, the commit, the fingerprint of the signing
certificate and the dependency versions.

### Branding And Theme

Replace the app name, the launcher icon, the logos, the colors, the fonts and the splash screen as
[THEMING.md](THEMING.md) describes. The RQES signing screens have their own theme, so restyle them in
`RQESConfigImpl` or accept their default look.

Check: no reference branding is left, text is readable in light and dark mode (WCAG AA), and the
[THEMING.md checklist](THEMING.md#production-and-accessibility-checklist) is complete.

### Release Signing

`app/build.gradle.kts` signs release builds with a file named `sign` in the root folder, and one
password for both the keystore and the key. `sign` and `local.properties` are in `.gitignore`. Do not
keep production passwords in `local.properties`: the file is plain text, and a value under a name the build
does not know is written to `BuildConfig`, where a debug build shows it. Read them from your pipeline:

```kotlin
signingConfigs {
    create("release") {
        System.getenv("ANDROID_KEYSTORE_PATH")?.let { storeFile = file(it) }
        storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
        keyAlias = System.getenv("ANDROID_KEY_ALIAS")
        keyPassword = System.getenv("ANDROID_KEY_PASSWORD")

        enableV2Signing = true
        enableV3Signing = true
    }
}
```

* Do not commit the keystore, the passwords or the alias.
* Keep the keys in an HSM, a key service, the secret store of your pipeline, or Google Play App
  Signing. A developer's machine must not hold the only copy.
* With Google Play App Signing, protect the upload key too. Outside Google Play, plan how you rotate
  the key.
* Limit who can produce a signed release.
* Record the SHA-256 fingerprint of the signing certificate.

Check: `apksigner verify --print-certs` shows your certificate.

## Step 3: Trust

All values are in `WalletCoreConfigImpl.kt`. [Trust](CONFIGURATION.md#trust) describes
each setting, with a sample.

### ETSI Trusted Lists (LoTE)

The reference build downloads development lists and relaxes the checks on them. For production:

* **Lists.** Set `loteLocations` to the lists of your trust framework, over `https`, including
  `wrprcProviders` for registration certificates.
* **List signer.** Set `loteSignerTrustAnchors` to the certificate that signs your lists, or to a CA
  that issues only list-signing certificates. Do not use `pidissuerca02_eu`. If your scheme needs a
  different check of the list signature, set `jwtSignatureVerifier` instead.
* **Relaxations.** Remove `relaxCertificateProfiles()` and
  `pkixRevocationPolicy(PkixRevocationPolicy.Disabled)`. Both are workarounds for development
  certificates and must not ship. The same applies to the deprecated `relaxPkixRevocation()`, which
  also turns the revocation check off. The first skips the ETSI profile checks of certificates. The
  second accepts revoked certificates.
* **Revocation of certificates.** Set `pkixRevocationPolicy(PkixRevocationPolicy.CRLPriority)`
  explicitly, so that a change of the library's default does not change your wallet. Do not use
  `SoftFail`: it accepts a chain when the CRL cannot be fetched.
* **Document types.** Classify every document type you support in `classifications`. The reference
  build classifies only the PID.
* **Issuer trust.** Decide the action for each document type. `ENFORCE` refuses a document whose
  issuer is not trusted. `INFORM` stores it and shows the result. Keep `ENFORCE` for the PID, and use
  it for every other type for which you have a list. The result is not evaluated again when a list
  changes later.
* **Signed issuer metadata.** Keep `requireSignedMetadata()`.
* **Cache.** A provider removed from a list can stay trusted until the list's `nextUpdate`. Agree with
  the list operator on a `nextUpdate` that fits your permitted delay, and set `cacheTtl` and
  `fileCacheExpiration` accordingly.

The revocation check needs something from your certificate authorities. The wallet fetches
revocation lists (CRL) and online answers (OCSP) only over `https`. Every certificate below a list
entry must give `https` addresses for them, or its chain always fails. Many authorities give only
`http` addresses, so check this early. By default, the wallet asks for the revocation lists again at
almost every check and keeps none after it is closed. Wallet Core's `configureCrlSource` can keep them
on the device.

The certificate profile checks have one requirement. The PID signing certificate and the access
certificate of an organisation must have an `organizationIdentifier` in the subject.

**Status lists.** Set the policy to `ENFORCE` in `configureDocumentStatusResolver`:

```kotlin
configureDocumentStatusResolver {
    configureTrust {
        policy { default(TrustPolicy.Action.ENFORCE) }
    }
}
```

The reference build uses `INFORM`. The two values mean:

* `INFORM` accepts a status list whoever signed it, and only logs that the signer is not trusted.
* `ENFORCE` refuses a status list whose signer is not trusted.

The signature of a status list is checked against the certificate that the list itself carries. Such
a self-asserted signature proves nothing on its own: anyone can sign a list with their own
certificate. With `INFORM`, whoever can serve the list can report a document as valid and lift a
suspension. Use `ENFORCE` in production, with a classification for every type that has a status. A
type without one then fails its status check.

**Reader authentication.** Choose `readerAuthenticationEnforcement` and record the decision:

* `ENFORCE_IF_PRESENT`, the reference value, blocks a reader that authenticates but is not trusted. A
  reader that does not authenticate at all can still receive data, once the user accepts a warning.
* `ALWAYS_REQUIRE` admits only trusted readers. Use it where reader authentication must be mandatory.
* `DO_NOT_ENFORCE` is for development.

If you accept readers that do not authenticate, record who accepted that risk. Test these cases: a
trusted reader, a reader without authentication, an untrusted reader, and a request of which only a
part is signed. Do this in proximity, through the Digital Credentials API and with remote OpenID4VP.

Check: the wallet refuses a list signed by another certificate, a document from an issuer that is not
on the list, and a status list from an untrusted signer. A provider removed from a list is refused
within your permitted delay.

### Reader Trust Store

Readers and verifiers are checked against `wrpacProviders` of the trusted lists. If your trust
framework gives you certificates instead, add them to `resources-logic/src/main/res/raw` and list them
in `configureReaderAuthentication` (see
[Reader and verifier authentication](CONFIGURATION.md#reader-and-verifier-authentication)). They then
replace the trusted list for readers.

* Use clear file names, such as `ms_reader_root.pem`.
* Record the owner, purpose, fingerprint and validity of each certificate, and when it is replaced.
* Plan how you withdraw a certificate in an emergency. It needs an app update.
* Never put a private key in the repository.
* Move the `pidissuerca02_*` files from `resources-logic/src/main/res/raw` to
  `resources-logic/src/dev/res/raw` and `resources-logic/src/demo/res/raw`, so that the production
  build does not contain them. `TestResourceProviderExtensions` uses one of them: move it from
  `core-logic/src/test` to `core-logic/src/testDev`.
* Add a test that your certificates are present and the reference ones are not.

### Registration Certificates: The Second Trust Layer

An access certificate shows who an issuer or verifier is. A registration certificate shows what it is
registered to do. The second check is off until the user turns on **Check Registration Certificates** in
Settings. A production wallet must turn it on for everyone.

1. Configure `wrprcProviders`, or your own certificates (see
   [Registration certificates](CONFIGURATION.md#registration-certificates)). Without them the wallet cannot
   issue anything once the check is on.

2. In `WalletCoreConfigImpl`, make `isRegistrationCheckEnabled` return `true`.
   `configureIssuerRegistrationPolicy` and `configureWrpRegistrationPolicy` follow this value, and so
   do the wallet's own checks. Do not set the two policies directly.

3. Remove the `SettingsMenuItemType.REGISTRATION_CHECK` item from `getSettingsItemsUi` in
   `SettingsInteractor.kt`, because the switch then has no effect.

If you want users to be able to switch the check off, keep the switch and return `true` as the default in
`getRegistrationCheckEnabled` (`PrefsController.kt`, `business-logic`) instead of steps 2 and 3.
Decide this deliberately: it lets a user turn off a trust check. Test both states then. A change applies
after the app restarts.

Before release, confirm with each partner:

* Every issuer presents a registration certificate that your list accepts. It has the right role
  (`PID_Provider` for a PID, or the QEAA, PuB-EAA or EAA role) and covers every document the issuer
  offers. An issuer that fails any of these cannot issue or renew anything.
* Every verifier sends a registration certificate and asks only for what it is registered for.
  Otherwise the user must accept a warning each time.
* The access certificate and the registration certificate of a partner name the same organisation.
* The revocation status of each registration certificate can be checked. If it cannot, the certificate
  is refused.

Check: an unregistered issuer, an issuer without the right role, and a document outside the
registration are each refused with "Issuance blocked". A refused renewal leaves the user's document in
place. A verifier that asks for too much shows "Not registered data".

## Step 4: Issuers, Wallet Provider And Keys

### Issuer Configuration

Replace every entry of `issuersConfig` with your production issuers (see
[Issuers](CONFIGURATION.md#issuers)).

* Copy `issuerUrl` exactly from the issuer's `credential_issuer` value.
* Use your production `clientId`, registered with each issuer. Do not ship `eudiw-abca`.
* Register the redirect address with each issuer. It must match the app exactly.
* Keep `withParUsage` on `REQUIRED`, so that the wallet always uses Pushed Authorization Requests.
* Keep DPoP on, which binds access tokens to a key of the wallet, unless an issuer does not support
  it and the risk is accepted.
* Put the PID issuer first if the wallet needs a PID before it can be used.
* Set `logoOrigins` only if the issuer serves its logo from another address.
* Add every document type you issue to `documentCategories`, and remove the types you do not support.

The wallet refuses offers from other issuers. It can still follow redirects while it reads an offer,
so do not treat this as a limit on which hosts the wallet contacts.

Confirm that each issuer:

* Has production TLS certificates, and metadata signed with an access certificate that `wrpacProviders`
  covers. The wallet refuses any other issuer.
* Keeps its credential configuration ids, formats and document types stable. If they change, existing
  documents cannot be renewed.
* Puts its certificate chain in every document (`x5c` in an SD-JWT VC, `x5chain` in an mdoc), and delivers
  the type that was requested. The wallet refuses any other document.
* Has names in all your languages.
* Serves a Nonce Endpoint, if it uses proofs with key attestation.
* Can handle the renewals of all wallets.

### Wallet Provider Host

Set `walletProviderHost` to your own Wallet Provider. Never point a production build to the reference
service.

The app sends its public keys to `/wallet-instance-attestation/jwk` and `/key-attestation/jwk-set`. As
shipped, these endpoints do not prove that the keys are genuine: they accept any public key, and do
not know where it is stored or which app sent it. Use them only for tests, unless your backend adds
its own checks. The backend must authenticate the client before it attests anything.

For production, use Android Key Attestation or an equivalent proof from the platform. The reference
Wallet Provider has endpoints that accept it:

```text
/wallet-instance-attestation/platform-key-attestation/android
/key-attestation/platform-key-attestation/android
```

The app does not call them. Change both sides:

* **In the app**, change the paths in `WalletAttestationRepository.kt` (`network-logic`) and the
  request that `WalletCoreAttestationProviderImpl` builds (`core-logic`). Create the wallet keys with a
  challenge from the backend, and send the attestation certificate chain. The responses keep the
  fields `walletInstanceAttestation` and `keyAttestation`.
* **In the backend**, verify the certificate chain and its root, the challenge, revocation, the
  security level (trusted execution environment, TEE, or StrongBox), the purpose and algorithm of
  the key, the package name and the signing certificate.

Also verify the app and the device, not only the keys. Use Play Integrity or another check that a
server can verify, bound to a fresh challenge (see [Step 8](#step-8-app-hardening)).

Check: the backend refuses a request from a repackaged app, a request with a key created outside the
device, and a replayed request.

### Document Key Creation

The reference build creates document keys with `userAuthentication = KeyProtectionPolicy.Disabled`
(`userAuthenticationRequired = false` in the older form of the function). The keys can then be used
without verifying the user. This is not a production recommendation for a PID at Level of Assurance
High, or for any other document with high assurance.

For those documents, set `userAuthentication` to `KeyProtectionPolicy.Required`
(`userAuthenticationRequired = true`), unless an approved remote key service replaces the keys on the
device:

```kotlin
configureDocumentKeyCreation(
    userAuthentication = KeyProtectionPolicy.Required,
    strongBox = KeyProtectionPolicy.IfSupported,
    userAuthenticationTimeout = 10.seconds,
)
```

* **Timeout.** `0.seconds` asks the user for every use of a key. If an issuer needs a signature from
  every key of a batch, use a short time such as `10.seconds` instead, and record why. Test the
  issuance of a full batch, and check that the keys cannot be used outside the intended step.
* **Renewal.** Renewal in the background cannot ask the user. With `Required`, it fails when the
  issuer needs a signature from the new keys (`jwt` proofs), and the copies run out until the user
  chooses **Reissue document**. Ask your issuers to support `attestation` proofs, which need no such
  signature and which the wallet prefers. Test the automatic renewal.
* **Screen lock.** With `Required`, the wallet does not start on a device without a screen lock. Set
  `requireDeviceSecure` to true as well, so that the user is told to set one. When the user removes the
  screen lock later, Android invalidates these keys, and their documents can no longer be shared. Decide
  how the user gets them again. Test this, and the start of the app on a device without a screen lock.
  With `forcePidActivation`, the start screen reads the documents before the PIN screen and shows only a general
  error. Check the screen lock there too (`SplashInteractorImpl`).
* **StrongBox.** Keys for documents with high assurance must be in secure hardware. Decide whether the
  TEE is enough (`IfSupported`) or StrongBox is needed (`Required`).
* **Other keys.** Wallet attestation keys, DPoP keys and document keys are separate. Decide the
  protection of each. [Document keys](CONFIGURATION.md#document-keys) lists the functions that replace
  the default storage.
* **Presentation keys.** The key that encrypts a response must be new for each request and must not be
  kept. If you replace the presentation manager, confirm this.

Check: test with a new screen lock, a new fingerprint, an app update, a reinstall, a restored backup,
low storage and a renewal. After an update, pending documents still arrive and existing documents
still renew.

### Document Issuance Rules

Agree the values of `documentIssuanceConfig` with each issuer (see
[Issuance and renewal](CONFIGURATION.md#issuance-and-renewal)). Note that an issuer's own reuse policy
takes precedence.

Decide:

* Which documents must be used only once. The PID usually is, for privacy.
* How many times a user can share a document while offline. This sets the number of copies.
* What the user is told when a renewal fails for days, or when few copies are left.
* Whether issuers limit the number of requests. Start with small batches, and change them after a load
  test.

Do not delete or replace a user's document without telling the user. Show your own messages for the
causes of failure you want to explain, not the text of an exception.

### Deferred Issuance

* Agree `initialPollingDelay`, `failureRetryDelay` and `maxConcurrentDeferredRequests` with each issuer
  that delivers documents later (see [Deferred issuance](CONFIGURATION.md#deferred-issuance)).
* Decide how the user learns that a document will never arrive. The reference wallet shows "Issuance
  failed" and leaves the removal to the user.

### Revocation And Status Checking

* Confirm how each document type publishes its status.
* Set `revocationInterval` (see [Revocation](CONFIGURATION.md#revocation)). Weigh the risk of a late
  check against battery and network use.
* Decide what happens when a status cannot be refreshed for a long time. The reference wallet shows
  this in the document's details, but does not block the document.
* Decide how to treat status values that only your ecosystem defines. The reference wallet blocks the
  document and shows it as revoked. The decision is in `revocationUpdateFor`
  (`core-logic/src/main/java/eu/europa/ec/corelogic/worker/RevocationWorkManager.kt`).
* Decide whether users may refresh a status themselves. The reference wallet has no such action.
* Watch for repeated failures. The table `statusRefreshFailures` keeps the last one of each document.

If you change when background work starts, keep the first check after the login. A check that starts
before the host activity has set the session id opens a second Wallet Core instance on the same
storage.

Check: a valid, a revoked and a suspended document, an unreachable and a malformed status list, and an
expired status token. A suspended document works again after the suspension is lifted.

## Step 5: Presentation And Entry Points

### OpenID4VP

Review `configureOpenId4Vp` (see [OpenID4VP](CONFIGURATION.md#openid4vp)):

* Keep only the client id schemes your trust framework approves. Add preregistered verifiers only for a
  closed group, with an `https` address, the official name and the registered client id. No development
  verifier may be left.
* Keep only the formats and algorithms that your trust framework approves and your issuers and verifiers
  support.
* Confirm that your verifiers support the default response encryption.
* Keep the QES transaction data types only if you support remote signing.

The line "Trust framework: eIDAS" on the request screen is a fixed label. It does not show that a verifier
or a document was checked.

The transaction history keeps the data of a signing request as it was received. That includes one-time
passwords for document access, and the whole document if the request carries it. Decide whether these
belong in the history of your wallet.

### Digital Credentials API

* Keep `withEnabled(true)` only if you support this API and have tested it.
* Enable only the protocols you approve. Do not enable `OPENID4VP_V1_UNSIGNED` unless you accept
  requests from an unknown sender.
* Decide which browsers may name the website that asks (`withPrivilegedAllowlist`).
* Decide what Android may learn about the documents (`withRegisteredData`). The reference build gives Android
  their types, but not the user's attributes (`TYPES_ONLY`). According to Wallet Core, this follows the
  specifications of Implementing Regulation (EU) 2026/1731. `TYPES_AND_ATTRIBUTES` gives Android every attribute
  with its value.
* Keep the user's switch in Settings.
* Test every Android version and browser you support.

See [Digital Credentials API](CONFIGURATION.md#digital-credentials-api).

### Relay Attack Risk In Presentation Flows

In a relay attack, an attacker forwards a live request to someone else's wallet and passes the answer
back. The answer is fresh and correctly signed, so the usual replay checks succeed. The wallet cannot
prevent this alone. It shows who asks and for what, and it warns before it shares a picture of the
holder.

Decide for each way of presenting, and record the remaining risk:

| Situation | Decide |
|---|---|
| Age or another single attribute, online | Whether the risk is acceptable. If not, which extra check the verifier makes. |
| Age or identity, in person | Whether the verifier must ask for the portrait and compare it with the person. |
| Proximity with ISO/IEC 18013-5 | Whether distance or timing is checked. A QR code, Bluetooth or NFC does not prove that the holder is near. |
| Digital Credentials API | Whether the website needs account or transaction risk controls. |
| Automatic checks of high value | Which extra evidence the verifier needs, such as an attested device or a risk score. |

* Give verifiers written guidance. An answer that contains only an age is not proof that the holder is
  present. Ask each verifier how it deals with relays.
* In person, comparing the person with the disclosed portrait is the main practical defence. Ask for it only
  where it is lawful and proportionate, not for a simple age check. The verifier's privacy notice must
  mention it.
* Do not rely on timing alone, or on a time stamp that is not signed.
* Bind extra evidence to the same request, with a fresh challenge.
* Confirm that verifiers refuse a wrong or reused `nonce`, `state` or `client_id`.
* Add every claim that holds a picture to `userImageClaimKeys` (see
  [Pictures of the holder](CONFIGURATION.md#pictures-of-the-holder)).

### Deep Links And Redirect URIs

The schemes are in `AndroidLibraryConventionPlugin.kt` (see
[Deep link schemes](CONFIGURATION.md#deep-link-schemes)).

* Keep only the schemes you need.
* Keep `eu-eaap`. ETSI TS 119 472-2, clause 6.4.1, requires it. Commission Implementing Regulation (EU)
  2024/2982, as amended by (EU) 2026/1731, makes this binding on wallet providers.
* Set `rqesDocRetrievalHost`, which becomes `RQES_DOC_RETRIEVAL_HOST`, to the exact host of your
  signing service's document links. The reference value `*` accepts any host, so any website can start a
  signing with a document of its choice. The certificates in `documentRetrievalConfig` still decide
  whether the document is fetched. A QR code scanned under **Sign** is not checked against this host.
* Change `openId4VciAuthorizationScheme` (`eu.europa.ec.euidi`) and `rqesScheme` (`rqes`) to schemes that only
  your wallet uses. Otherwise another wallet built from this code can receive the return from an issuer or a
  signing service.
* Register the redirect addresses with your issuers and signing services. They must match exactly.
* If your ecosystem allows it, prefer verified App Links (`https`). Keep verifiers' domains out of them,
  or their redirects do not open in the browser. Give each App Link its own `DeepLinkType`, because
  the wallet drops links it does not know.

Any app or website can open a custom scheme, and other wallets register the same ones. Any installed
app can also send a link straight to the main activity. If you change how links are handled:

* Treat every link as untrusted input. Check its scheme, host and parameters, and refuse malformed or
  very long ones.
* Do not export internal screens, and do not add a `navDeepLink` to a screen: a link could then open it
  without the login. If your UI tests need such links, put them in a debug manifest.
* Test on your devices after a change to the launch mode of the activity: update the app, force it to
  stop, and open it again from the recent apps. A link that was already used must not run again.

Check: a changed or unknown link, a return from a signing service without `code` or `state`, a document
link from another host, and a link sent by another app do nothing harmful.

### Manifest And Permissions

Review `assembly-logic/src/main/AndroidManifest.xml`:

| Setting | Reference value | Production |
|---|---|---|
| `android:allowBackup` | `false` | Keep. |
| `android:dataExtractionRules`, `android:fullBackupContent` | Every domain is left out | Keep. Check any store you add against both files in `business-logic/src/main/res/xml`. |
| `android:largeHeap` | `true` | Remove it, unless you have measured that you need it. |
| Main activity | Exported | Needed for the launcher and links. |
| `NfcEngagementService` | Exported, with `BIND_NFC_SERVICE` | Remove it if you do not support NFC. |
| `FileProvider` | Not exported, shares only the logs folder | Keep. |
| `HIDE_OVERLAY_WINDOWS` | Requested, not used | Call `setHideOverlayWindows(true)` on sensitive screens, or remove it. |
| Camera, Bluetooth, location | Requested when needed | Explain them in the privacy notice. Location is for Bluetooth on older Android versions. |

Camera, Bluetooth and Bluetooth Low Energy are required features, so Google Play does not offer the app
to devices without them.

Check: in the merged manifest, only the components you expect are exported. Libraries add their own. To
close one, repeat it in the app's manifest with `android:exported="false"` and
`tools:replace="android:exported"`.

```shell
./gradlew :app:processProdReleaseMainManifest
```

## Step 6: Signing And Trust Mark

### RQES Configuration

Set the values of your signing service in `RQESConfigImpl.kt` (see
[Remote signing (RQES)](CONFIGURATION.md#remote-signing-rqes)):

* `name`, `endpoint` and `tsaUrl` from the service, over `https`.
* `clientId` issued to your wallet.
* `clientSecret`: do not put a real secret here. Anyone can read a value in the app. If the service
  needs a confidential client, let your backend make that call, or use a public client.
* `authFlowRedirectionURI` as registered with the service.
* `hashAlgorithm` as your rules require.
* `documentRetrievalConfig` with your certificates. Do not use the `pidissuerca02_*` files, and never
  use `DocumentRetrievalConfig.NoValidation`.
* `printLogs` stays off in release builds.
* `signingLogger` stays set, so that signatures appear in the transaction history.

Check: sign and cancel with the production service, and confirm that both show correctly in the history.
A document from a server with an unknown certificate is refused. `somesecret2` and `eudiw.dev` are not
in the app.

### Trust Mark Deployment

Override `trustMarkSource` in `WalletCoreConfigImpl` (see
[Trust Mark](CONFIGURATION.md#trust-mark)). The default points to a sample file on
`gist.githubusercontent.com` and to a page with the placeholder `WALLET_SOLUTION_ID`.

* Host the file and the image on servers of your organisation or of the certification authority. They
  are not signed, so whoever controls the server controls what the wallet shows.
* Set the link to your wallet's own certification page.
* Before each release, check that the image, the text and both links match your wallet's real certification.
  The wallet does not check it. Remove the mark when your certification ends.
* Decide whether users who update the app should see the introduction, and test it.

Check: the introduction appears once, before the PIN is created. **About EUDI Wallet** shows the same
content. Both links open the right pages. The text and the image fit with large fonts. With no network,
the screen offers to try again.

## Step 7: Data, Session And Network

### Encrypted Preferences

The app keeps its settings, the PIN hash and the database key in encrypted preferences
(`PrefsControllerImpl` in `business-logic`). A master key in Android Keystore protects them.

* The master key needs no user authentication, because background work opens the database while the
  wallet is locked. If your policy requires user authentication for it, first move the database key and
  the background work out of these preferences.
* When Android Keystore does not work, the app stops at start with `KeystoreUnavailableException`. Show
  an error with a way to get help instead. Do not fall back to a key outside the Keystore.
* Do not store PID attributes in the preferences. Store long-lived tokens only if you must.

For the PIN hash (see [PIN storage](CONFIGURATION.md#pin-storage)):

* Measure the time of a PIN check on your slowest supported device, and set the number of iterations to
  match.
* Consider a memory-hard function, or a check that also uses a hardware key.

### SQLCipher Room Database

The app's own records are in an encrypted database: the transaction history, bookmarks, revocation
records, issuer trust results, failed renewals and status checks, and the schedule of deferred
documents. The documents themselves are in Wallet Core's storage.

**Documents.** Wallet Core keeps the documents, with the values of their attributes, in the app's `no_backup`
folder. That storage is not encrypted: only the app sandbox and the encryption of the device protect it. If your
policy requires encryption at rest, pass an encrypted store with `withStorage` (see
[Document keys](CONFIGURATION.md#document-keys)).

**Migrations.** The reference build deletes every table when the database version goes up, and with them
the transaction history. The revocation records go too, so a revoked document can be shared again until the
next successful status check. Before your first update that changes the database:

1. Remove `/schemas` from `storage-logic/.gitignore`, and commit the schema of each version you release.
   Migration tests need them.
2. In `LogicStorageModule.kt`, replace `.fallbackToDestructiveMigration(true)` with your migrations:

   ```kotlin
   val MIGRATION_6_7 = object : Migration(6, 7) {
       override fun migrate(db: SupportSQLiteDatabase) {
           // The SQL of your change.
       }
   }

   return Room.databaseBuilder(
       context,
       DatabaseService::class.java,
       DatabaseService.DATABASE_NAME
   )
       .openHelperFactory(SupportOpenHelperFactory(key))
       .withDurableWrites()
       .addMigrations(MIGRATION_6_7)
       .build()
   ```

3. Test each migration with a filled database, and test the update from your last release.

**Writes.** `withDurableWrites()` has every write on disk before it returns, so a sudden loss of power does
not undo a history entry that was written. The database has no write-ahead log and therefore one
connection, so this applies to every write. Keep it if you change how the database is opened.

**Transaction history.** The history is a legal record of what the user shared, received and signed. Keep
it until the user resets or removes the wallet.

* An entry keeps the identifiers of the attributes, not their values. The data of a signing request is the
  exception: it is kept as received (see [OpenID4VP](#openid4vp)). An entry also names the other party and
  the time, so it is personal data. Cover it in the DPIA.
* An entry stays when its document is deleted. The user can delete single entries, and **Reset wallet**
  deletes all of them. Define the retention on that basis. Do not add an automatic clean-up, a deletion
  together with the document, or a "clear history" action.
* After an update, check that old entries can still be read. The wallet deletes an entry that it cannot
  read.
* If the database key is missing when the app starts, the app deletes the database and creates an empty one.
  The revocation records are lost with it. Decide whether to tell the user that the history was lost.
* The history has no size limit and is read as a whole. Test it with several years of use.
* The wallet matches the result of the registration check to a history entry by the order of events in
  Wallet Core. After every Wallet Core update, share a document with a registered and an unregistered
  verifier, and check that the history shows the right result for each. An entry without a result counts
  as not verified. Do not call `removeAllTransferEventListeners()`, or every later entry has no result.

Overwrite the database key in memory after the database is open, where that is practical.

### PIN Throttle And Lockout

The lockout is on by default, and its schedule can be changed (see
[PIN lockout](CONFIGURATION.md#pin-lockout)). The wrong-PIN count is stored before the PIN is checked. If
it cannot be stored, the PIN is not checked.

* Set the number of attempts and the durations to your policy.
* The last duration repeats without end. Decide whether it should escalate instead: a check with the
  device's screen lock, a support procedure, or deletion of the wallet.
* A local lockout cannot stop everything. It exists only on the device, and reinstalling the app removes
  it together with the wallet's data. Report repeated failures to your backend as a risk signal, without
  the PIN.

### Authentication And Biometrics

| Decide | Guidance |
|---|---|
| Biometric strength | Login uses `BIOMETRIC_STRONG`. Keep it. The prompt for document keys with a timeout also accepts weaker biometrics (`getAllowedAuthenticators` in `DeviceAuthenticationController.kt`). |
| Screen lock instead of a biometric | Document keys can also be unlocked with the device's PIN or pattern. Decide whether this is allowed for each operation. |
| New fingerprint or face | Decide whether it must end biometric login, which is the safer choice. In the reference build it does not on Android 11 and later. |
| Turning biometrics on | Settings asks for the wallet PIN first. Keep this, or someone who holds the unlocked phone could add their own fingerprint and use it. |
| PIN length and weak PINs | The PIN has 6 digits. Extend `commonPins` to your policy. |
| Device without a screen lock | Set `requireDeviceSecure` to true when documents need protected keys. |
| Lock timeouts | The defaults are 60 seconds in the background, 5 minutes without a touch, and 10 minutes during a flow. Production wallets usually lock sooner. |
| New screens | Add them to the lists in [Session lock](CONFIGURATION.md#session-lock). |
| Sensitive operations | Sharing and the wallet reset ask for the PIN or a biometric. Adding a document and signing ask for nothing more after login. Deleting a document asks only for a confirmation. Add a check where your policy needs one. |
| Recovery | Define what happens when a user forgets the PIN. The reference wallet offers no recovery. |

A new fingerprint does not end biometric login on Android 11 and later because the login key also accepts the
screen lock. To change this, allow only `AUTH_BIOMETRIC_STRONG` in `KeystoreController.kt`, and create a new key
when the old one becomes invalid.

The settings are in [PIN rules](CONFIGURATION.md#pin-rules) and
[Session lock](CONFIGURATION.md#session-lock).

While document keys do not need user authentication, only the PIN screen protects a presentation. Do not
add a way to reach the sending screen that skips it.

A local login protects the device. Your backends must not rely on it when they decide about access or
trust.

### Data Deletion And Factory Reset

Removing a document also deletes the app's records about it, except the transaction history. **Reset
wallet** deletes the documents and their keys, the history, the PIN, the settings, the logs and the cached
files. It also ends a signing that is still open.

* Every store you add must be covered by both. Delete records about one document in
  `deleteLocalDocumentMetadata` (`WalletCoreDocumentsControllerImpl`), and everything else in
  `WalletCoreResetController`. That includes your own PIN store and any data outside the app's folder.
* Keep the confirmation and the PIN or biometric check before the reset.
* Set `workerStopTimeout` above `requestTimeout`. In the reference build the reset waits 30 seconds, but a
  request may take 60, so a slow request makes the reset fail.
* After a reset, the wallet attestation and DPoP keys of each issuer remain on the device, so an issuer can
  recognise the installation. Freed pages in Wallet Core's storage files also remain for a while. If this
  is not acceptable, tell users to clear the app's data in the Android settings, or delete these files in
  the reset.
* The signing SDK keeps an open signing in memory until it ends, a new one starts, the wallet is reset or
  the app restarts. Until then the answer that the signing service still owes can continue it, also after a
  lock.
* Say in the privacy notice how users can ask issuers, verifiers and the wallet provider to delete their
  data.

### Logging And Audit

[Logging](CONFIGURATION.md#logging) lists the settings. In release builds:

* Keep `Logger.LEVEL_INFO` for Wallet Core and `LogLevel.NONE` for the HTTP client. Never publish a debug
  build: it logs tokens and documents.
* `LogControllerImpl` writes the app's own records to logcat in release builds too
  (`Timber.DebugTree()`). They contain the messages of exceptions. Plant a tree that filters them, or none.
* Do not log PID attributes, documents, status tokens, authorization codes, access or refresh tokens, DPoP
  proofs, signatures, keys, PINs, user decisions, or complete OpenID4VP and OpenID4VCI requests.
* Release builds write no log files. If your support process needs them, encrypt them, define when they
  are deleted, and share them only when the user agrees.

Keep the transaction history on in every build. It does not depend on logging.

Check: with a release build, issue, share and sign while you read logcat. No personal data and no token
appears.

### Screenshots, Overlays, And Sensitive UI

* `shouldPreventScreenCapture` is off in the reference build. Turn it on (see
  [Screen protection](CONFIGURATION.md#screen-protection)). To keep screenshots in development builds,
  derive the value from `ConfigLogic.appFlavor`.
* The setting does not cover the signing screens of the RQES SDK. Decide whether that is acceptable.
* Protect the PIN and consent screens against overlays, or record why you do not (see
  [Manifest And Permissions](#manifest-and-permissions)).
* If you add notifications, do not show PID attributes in them.
* Do not copy secrets to the clipboard.

Check: a screenshot, a screen recording and the recent-apps preview show nothing on any screen. Test an
overlay window and an accessibility service against your policy.

### Analytics And Telemetry

The reference build sends nothing. If you add a provider (see [Analytics](CONFIGURATION.md#analytics)):

* Send only what you approved, such as `issuance_started`, or `issuance_failed` with a rough category.
* Do not send PID attributes, tokens, the content of requests, full links, or the text of exceptions. The
  `arguments` of `logScreen` can contain some of these.
* Do not send document identifiers or exact times, unless they are pseudonymised and approved.
* Offer a choice where the law requires it, and update the privacy notice and the DPIA.
* Do not use third-party analytics during issuance, presentation or signing without formal approval.

Check that events also arrive from the minified release build. The app finds the class by its name, and
reports nothing when it is missing.

### Network Security

* Keep `cleartextTrafficPermitted="false"` in `network_security_config.xml`.
* Never ship code that accepts every certificate or switches off the host name check. For local services,
  use the debug-only certificate described in
  [HOW_TO_BUILD.md](HOW_TO_BUILD.md#how-to-work-with-self-signed-certificates).
* Every service must use `https`: issuers, verifiers, the Wallet Provider, signing and timestamp services,
  status lists, CRL and OCSP, and analytics.
* A certificate error must end the connection.
* Set the limits in `NetworkConfig` to fit your services (see [Network](CONFIGURATION.md#network)).
* Consider certificate pinning for services you operate, such as the Wallet Provider and your issuers.
  Before you start, have a backup pin, a rotation plan, monitoring of failures and a way to update the
  app quickly. Do not pin verifiers or public services that you do not control.
* `ResponseSizeLimit` uses an internal Ktor API. Run its tests after every Ktor update.

## Step 8: App Hardening

### RASP And App Hardening

An Android app can be unpacked, changed, repackaged and run on a compromised device. The reference app has
no protection against this beyond R8. Runtime application self-protection (RASP) makes such attacks harder
and gives your backend risk signals. It does not make them impossible.

Choose one of the paths below, or combine them. In every case the backend must enforce the decision: an
attacker can remove a check that exists only in the app.

Keep R8 on for release builds (`isMinifyEnabled` and `isShrinkResources`), and do not set
`android.enableR8.fullMode=false`. Remove keep rules you do not need. Store the mapping file of every
release securely, outside the repository.

### Hardening Path A: Google Play Integrity API

Use this path if you publish on Google Play and accept that the app depends on Google Play services.

1. The app asks your backend for a nonce.
2. The app requests an integrity token for the action and sends it to the backend.
3. The backend has Google verify the token, and then decides: allow, ask for more proof, limit, or refuse.

Never decide in the app. The backend must check that:

* The nonce belongs to this action and was not used before, and the token is fresh.
* The package name, the certificate fingerprint and the app version are yours.
* `appIntegrity` and `deviceIntegrity` meet your policy, and `accountDetails` too if the app must come from
  Google Play.
* The request comes from the right user session, where there is one.

Request a verdict when the wallet is activated, before a PID or another important document is issued,
before a presentation to a remote verifier, before remote signing, during recovery, and after suspicious
behaviour such as repeated PIN failures.

| Verdict | Suggested reaction |
|---|---|
| Genuine app and device | Continue. |
| App not recognised | Refuse high-risk actions, and ask the user to install the official app. |
| Device integrity missing | Refuse high-risk actions, or limit the wallet. |
| Basic integrity only | Limit the wallet, for example to reading. |
| Another app may capture or control the screen | Ask for more proof, or do not show sensitive screens. |

This path excludes users whose devices have no Google Play services. For a public wallet this is a policy
decision, so record it.

### Hardening Path B: DexGuard Or Commercial Protection

Use this path when you need stronger protection than R8.

* Protect release builds only. Start with the code for protocols, attestation, storage and the checks
  themselves.
* Turn on obfuscation of names and control flow, encryption of strings and resources, and the detection of
  tampering, repackaging, debuggers, root, emulators and hooking.
* Send the results to your backend, so that it can limit high-risk actions.
* Assume that addresses in the app can still be found.
* Repeat the complete functional, performance, battery and accessibility tests on the protected app,
  including issuance, presentation and signing.

A commercial tool does not replace attestation, secure storage or MASVS testing.

### Hardening Path C: Manual RASP Controls

Use this path when neither of the others is possible. These checks are easier to bypass. Combine several
weak signals into a score, spread them through the code, and let the backend decide.

| Signal | What to look at |
|---|---|
| App signature | Compare the certificate from `PackageManager.GET_SIGNING_CERTIFICATES` with your own. `signingInfo` can be null: treat that as a failure. |
| Debugger | `Debug.isDebuggerConnected()` and `Debug.waitingForDebugger()` |
| Root | `su` files, root management apps, writable system folders, test keys |
| Emulator | Build fingerprints, hardware names, missing sensors. Some real devices look unusual too. |
| Hooking | Frida ports, suspicious libraries, memory that is writable and executable |

* Send the signals with a nonce from the backend, and bind them to the session and the action. The backend
  refuses a repeated nonce.
* Treat every signal as a hint, unless the platform attests it. Treat a wrong signature or a hooking signal as
  high risk for issuance, presentation and signing.
* Do not store the expected fingerprint as plain text.
* Collect only the device data you need, and be ready to explain your rules to users and authorities.

## What Your Backends Must Provide

**Issuer**

* Signed metadata of the issuer and the authorization server.
* Production signing keys with their full certificate chains.
* A registration certificate that covers every document it offers.
* Checks of the wallet and key attestations. PAR and DPoP as your profile requires.
* A status service for the documents that can be revoked.
* Rate limits, fraud controls and audit logs.

**Verifier**

* Signed OpenID4VP requests with an approved client id scheme, and support for encrypted responses.
* A registration certificate in the request, with the name, purpose and privacy policy that the user sees.
* Requests limited to the data it needs and is registered for.
* `https` redirects.
* A policy for [relay attacks](#relay-attack-risk-in-presentation-flows).

**Wallet Provider**

* Attestation of the wallet and its keys, with real verification.
* A policy for app and device risk.
* Nonces, protection against replay, rate limits and abuse detection.
* Audit logs without unnecessary personal data.
* Availability that matches your issuers.

**Signing service**

* A production CSC endpoint, with your client and redirect address registered.
* A timestamp service, if your rules require one.
* The certificates for document retrieval.
* A signing policy and audit evidence.

For issuers and verifiers:

* Every certificate below its trusted-list entry gives its CRL and OCSP addresses as `https`.
* The registration certificate names the same organisation as the access certificate, and its revocation
  status can be checked.
* There is a process for key rotation and for incidents.

## Test Before Release

Test the release build that you will publish, with R8 on. Tests that pass on a debug build are not enough. To
install the APK on a test device:

```shell
./gradlew :app:assembleProdRelease
adb install -r app/build/outputs/apk/prod/release/app-prod-release.apk
```

Cover at least these conditions:

| Condition | Variants |
|---|---|
| Android version | The minimum version up to the newest |
| Secure hardware | StrongBox, TEE only, and none if you allow it |
| Biometrics | None, weak only, strong, changed after setup |
| Network | Wi-Fi, mobile, sign-in page of a public network, offline, TLS error |
| Languages and accessibility | Every language, screen reader, large font, large display |
| Permissions | Camera, Bluetooth and location refused |
| Installation | New, update, reinstall, restored backup |
| Attacks | Rooted device, emulator, debugger, repackaged app, proxy, relay |

Test cases:

| Area | Case | Expected |
|---|---|---|
| Start | First launch | The Trust Mark introduction appears once, then the PIN is created. |
| Start | Device without a screen lock, at setup and at a later login | A warning, or a stop when `requireDeviceSecure` is true. |
| Start | Remove the screen lock after setup | The user is told what to do, and can get the documents again. |
| Session lock | Background, no touch, and during a flow | The wallet locks after each timeout you set. |
| PIN | Wrong PIN until the lockout, then close and restart the app | The lockout continues. |
| PIN | Change the PIN | The current PIN is asked first. The new PIN works, and the old one does not. |
| Biometrics | Turn on and off in Settings | Turning on asks for the PIN. Turning off accepts the PIN or a biometric. |
| Biometrics | Add a fingerprint after setup | Biometric login works, or stops, as you decided. |
| First document | With `forcePidActivation`: no PID, failed, revoked, expired and renewed PID, PID removed | The wallet behaves as you decided in each case. |
| Issuance | From the list, from a QR code and from a link | The document is stored and shown. |
| Issuance | Leave the app during the sign-in at the issuer | The wallet returns to the issuance, or locks after `protectedFlowLockTimeout`. |
| Issuance | Document that is delivered later | It arrives while the app is open and unlocked. |
| Issuance | Offer from another issuer, malformed offer | Refused with a message. |
| Issuance | Issuer not registered, or not for this document | "Issuance blocked". A document already held stays. |
| Issuance | Issuer delivers only some documents | The success screen lists the ones that were not added. |
| Renewal | Automatic renewal, and **Reissue document** | The copies are replaced. A failure is shown in the details. |
| Renewal | Automatic renewal without a connection | It waits for a connection. No failure is shown. |
| Renewal | Issuer changed the type of the document | The user is told to add the document again. |
| Renewal | Revoked or suspended document | Not renewed. |
| Status | Revoked, suspended, expired | Marked. A revoked or suspended document cannot be shared. |
| Status | New installation | No status list is fetched before the first login. |
| Online | Same device, with every scheme including `eu-eaap` | The verifier receives the data, and its `https` page opens. |
| Online | QR code from another device | The verifier receives the data. |
| Online | Cancel or go back at the request | The verifier is told that the request was declined. The history shows it as not completed. |
| Online | Verifier refuses the answer, with and without a redirect | **Close** and Back return to the screen where it started. Returning from the browser does not open the request again. |
| Online | Redirect that is not `https` | Nothing opens. |
| Online | Verifier not registered, or asks for too much | A warning that the user must accept. |
| Online | Request for a picture of the holder | A notice about biometric data that the user must confirm. |
| Online | Verifier accepts several documents (`multiple: true`), and the wallet has two or more that fit | None is ticked, and **Share** is off until one is. Only ticked ones are sent. A revoked or suspended one is not offered. |
| Online | Request that names only a document type | The card says "No details requested". The verifier receives only the data the issuer made always visible. |
| Online | Transaction data that the wallet cannot show | The request is declined. |
| Apps and websites | Request through the Digital Credentials API, with the setting on and off | Answered, or declined. |
| In person | QR code and NFC, with Bluetooth | The reader receives the data. |
| In person | NFC contact while an online request is open, and again after it | Refused, and the online request is not affected. Afterwards NFC works. |
| In person | Reader without authentication | A warning, or refused, as you decided. |
| In person | Reader whose authentication fails | "Presentation blocked". Nothing is sent. |
| In person | Leave the app or turn the screen off at the QR code | The session ends and the screen closes. |
| In person | Bluetooth fails while sending, or the reader leaves before the user has entered the PIN | An error with only **Close**, never the success screen. A new presentation works. |
| Relay | Forward an online request, and a QR code or NFC contact, to another wallet | The result matches the risk you accepted. |
| Signing | Sign, cancel, unknown document server | Signed, cancelled, refused. |
| Links | Malformed, unknown and very long links, and links from another app | Nothing harmful happens. |
| Network | No network, each backend down, slow or very large answer | A clear message, and the app keeps working. No data is lost. |
| History | Issue, renew, share, sign and delete, then restart | Every entry is there and correct. |
| History | Signing requests with and without transaction data | The details show the data only when there was some. |
| History | Delete a pending issuance entry, then let the document arrive | A new entry appears. |
| History | Delete a presentation that has deletion requests or reports | They are deleted with it. |
| History | Deletion request or report when the other app does not open, or the record cannot be saved | A retry does not open the other app a second time. |
| Screen | Screenshot, recording and recent-apps preview | No content is visible. |
| Reset | **Reset wallet** | The wallet starts as new. No background work runs before the next login. |
| Reset | Reset during a renewal | The reset waits. If the renewal takes too long, the reset fails and nothing is deleted. |
| Reset | **Reset wallet** while the signing service is open in the browser, then approve there | No signing screen opens. The wallet stays as new. |
| Reset | A reset that fails at a later step | An error is shown, background work continues, and a second reset can finish. |
| Update | From your last release | Documents, history and settings are still there. |

### Automated Checks

Add these to your pipeline.

**In the source of the production build.** Search only `src/main` and `src/prod`, because the source sets of
the other flavors contain demonstration values on purpose. The search must find nothing:

```shell
git grep -nE 'eudiw\.dev|eudiw-abca|wallet-client|somesecret|pidissuerca02|localhost|10\.0\.2\.2' \
  -- '*/src/prod/*' '*/src/main/*.kt' '*/src/main/*.xml' ':!test-feature'

git grep -nE 'TrustAll|X509TrustManager|HostnameVerifier|checkServerTrusted' \
  -- '*/src/prod/*' '*/src/main/*.kt'

git grep -nE 'relaxCertificateProfiles|relaxPkixRevocation|PkixRevocationPolicy\.(Disabled|SoftFail)' \
  -- '*/src/prod/*' '*/src/main/*.kt'

git grep -nE 'fallbackToDestructiveMigration|NoValidation' \
  -- '*/src/prod/*' '*/src/main/*.kt'

git grep -n 'DO_NOT_ENFORCE' -- '*/src/prod/*' '*/config/WalletCoreConfigImpl.kt'

git grep -nE 'cleartextTrafficPermitted="true"|android:debuggable="true"' \
  -- '*/src/prod/*' '*/src/main/*.xml'

git grep -nE 'openId4VciAuthorizationScheme = "eu\.europa\.ec\.euidi"|rqesScheme = "rqes"|rqesDocRetrievalHost = "\*"' \
  -- build-logic
```

These two searches show decisions. Each hit of the first must match your record, and the second must
show `true`:

```shell
git grep -nE 'userAuthentication = KeyProtectionPolicy\.Disabled|default\(TrustPolicy\.Action\.INFORM\)' \
  -- '*/src/prod/*' '*/src/main/*.kt'
git grep -n -A1 'override val shouldPreventScreenCapture' -- 'ui-logic/src/main/*.kt'
```

**In the unpacked app.** Code patterns such as the ones above are not visible in a minified app. Names and
addresses are:

```shell
unzip -q app-prod-release.apk -d unpacked
grep -rlaE 'eudiw\.dev|eudiw-abca|wallet-client|somesecret|gist\.githubusercontent\.com|WALLET_SOLUTION_ID|10\.0\.2\.2' unpacked
```

If a value from `WalletCoreConfig.kt` is still found after you override it, change it in that file too. Do
not search the app for `localhost`: libraries contain it.

Also check in the finished app that:

* The application id, the version and the signing certificate are yours.
* The app is not debuggable, and `allowBackup` is `false`.
* The build produced a mapping file, which shows that R8 was on.
* The addresses of your issuers and your Wallet Provider are present.
* No service for debugging or crash reports that you did not approve is present.

### Release Evidence

Archive for every release:

* The commit, the version name and code, and the details of the build environment.
* The SBOM and the reports on dependencies, secrets, static analysis and Lint.
* The reports of the unit, device and MASVS tests, and of the penetration test or the assessment of the
  changes.
* The analysis of relay attacks with the accepted risks, and the guidance given to verifiers.
* The hash of the signed app, the fingerprint of the certificate, and the mapping file in secure storage.
* The privacy and legal approval, with the DPIA.
* The change log, and the plan for withdrawing the release.

## OWASP MASVS Production Alignment

Assess your production app against the OWASP MASVS. It defines controls but no test levels, so define your
test profile with the MASTG, the MASWE and the MAS Checklist. The reference app does not claim compliance.

| Control group | Steps | Evidence |
|---|---|---|
| MASVS-STORAGE | [Encrypted Preferences](#encrypted-preferences), [Database](#sqlcipher-room-database), [Logging](#logging-and-audit), [Screenshots](#screenshots-overlays-and-sensitive-ui), [Deletion](#data-deletion-and-factory-reset) | Inspection of the app's files after each flow. Nothing readable in backups, logs, clipboard or screenshots, or in files other than Wallet Core's document storage, unless you replaced it. Temporary files are removed. |
| MASVS-CRYPTO | [Document keys](#document-key-creation), [Encrypted Preferences](#encrypted-preferences) | Review of algorithms, key creation, random numbers and StrongBox use. No keys in the code. Rotation follows your policy. |
| MASVS-AUTH | [PIN lockout](#pin-throttle-and-lockout), [Biometrics](#authentication-and-biometrics) | Tests of the lockout, a new fingerprint, session locks and attempts to skip the login. Backends authorise every request themselves. |
| MASVS-NETWORK | [Network Security](#network-security), [Logging](#logging-and-audit) | Interception test with a proxy. TLS tests of every service. Decision on pinning. |
| MASVS-PLATFORM | [Links](#deep-links-and-redirect-uris), [Digital Credentials API](#digital-credentials-api), [Manifest](#manifest-and-permissions), [Screenshots](#screenshots-overlays-and-sensitive-ui) | Threat model of the links and exported components. Tests of requests from other apps and websites. The file provider shares only the logs folder. Permissions are asked for when needed. The wallet has no web view; if you add one, harden it. |
| MASVS-CODE | [Build And Pipeline](#build-and-pipeline), [Automated Checks](#automated-checks) | Dependency report and SBOM. A recent target version. No debug code, and no code loaded from outside the app. Error messages reveal nothing sensitive. Users can be made to update. |
| MASVS-RESILIENCE | [App Hardening](#step-8-app-hardening), [Release Signing](#release-signing) | Tests with a repackaged app, root, an emulator, a debugger and hooking. The backend reacts to each. |
| MASVS-PRIVACY | [Registration certificates](#registration-certificates-the-second-trust-layer), [Database](#sqlcipher-room-database), [Analytics](#analytics-and-telemetry) | DPIA and privacy notice. The user sees who asks, for what, and what exceeds the registration, before sharing. Review of the history and of log sharing. Permissions are justified. |

## Release And Operate

Before the first release, define and test:

* **Monitoring.** Dashboards for your backends, for failed issuance, renewals and status checks, and for
  integrity verdicts. Service levels with the Wallet Provider, the issuers and the signing service.
* **Expiry.** An alert before any certificate expires: TLS, signing, trusted lists, access and
  registration certificates. An issuer whose registration certificate expires cannot issue or renew.
* **Updates.** An emergency release, and a minimum app version. The app has no such check, so add one and let
  your backend set the version.
* **Withdrawal.** What you do when a release is bad. Android does not install an older version over a newer
  one, so plan a corrected version.
* **Keys.** What you do when a signing key of the app, an issuer or the Wallet Provider is compromised.
* **Security reports.** How people report a vulnerability, who answers, and how you disclose it.
* **Data.** Retention, deletion, backups of your backends, and who may read the audit logs.
* **Contacts.** Who is called in an incident, and prepared messages to users.

Rehearse these incidents:

* A compromised signing key of an issuer, and of the app.
* A failure of the Wallet Provider, the signing service, or the status service.
* An expired certificate, and an issuer or verifier removed from a trusted list.
* A bad release, and a mistake in an issuer's metadata.
* Integrity checks that refuse real users, or a change in Play Integrity verdicts.
* Personal data found in logs or analytics.
* A vulnerability report that needs coordinated disclosure.

Explain these to users in plain language, in the app or in your help pages:

* Why the wallet needs a PIN, and what biometrics are for.
* Why it asks for the camera, Bluetooth and location.
* Who asks for data, which data, and whether that party is trusted and registered for it.
* Why a document could not be added.
* What it means when a document is revoked, suspended or expired.
* What happens when the app or the device fails an integrity check.
* How to regain access, delete the wallet's data, and get help.

Do not show technical error messages.

## Reference Links

* EUDI Android Wallet Core: https://github.com/eu-digital-identity-wallet/eudi-lib-android-wallet-core
* EUDI Architecture and Reference Framework:
  https://github.com/eu-digital-identity-wallet/eudi-doc-architecture-and-reference-framework
* OWASP MASVS: https://mas.owasp.org/MASVS/
* OWASP MASTG: https://mas.owasp.org/MASTG/
* OpenID for Verifiable Presentations 1.0: https://openid.net/specs/openid-4-verifiable-presentations-1_0.html
* ISO/IEC 18013-5: https://www.iso.org/standard/69084.html
* Google Play Integrity API: https://developer.android.com/google/play/integrity/overview
* Play Integrity verdicts: https://developer.android.com/google/play/integrity/verdicts
* Android Key Attestation: https://developer.android.com/privacy-and-security/security-key-attestation
* DexGuard: https://www.guardsquare.com/dexguard
