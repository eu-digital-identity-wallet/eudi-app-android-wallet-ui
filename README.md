# EUDI Android Wallet reference application

[![License: EUPL 1.2](https://img.shields.io/badge/License-EUPL%201.2-blue.svg)](https://joinup.ec.europa.eu/software/page/eupl)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF.svg?logo=kotlin)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-2026.12.00-4285F4.svg?logo=jetpackcompose)](https://developer.android.com/jetpack/compose)
[![Android API](https://img.shields.io/badge/Android%20API-29%2B-3DDC84.svg?logo=android)](https://developer.android.com/about/versions/10)
[![SonarCloud](https://img.shields.io/badge/SonarCloud-enabled-F3702A.svg?logo=sonarcloud)](https://sonarcloud.io)

:heavy_exclamation_mark: **Important!** Before you proceed, please read
the [EUDI Wallet Reference Implementation project description](https://github.com/eu-digital-identity-wallet/.github/blob/main/profile/reference-implementation.md)

----

## Table of contents

* [Overview](#overview)
* [Specifications Employed](#specifications-employed)
* [Important things to know](#important-things-to-know)
* [How to use the application](#how-to-use-the-application)
* [How to build - Quick start guide](#how-to-build---quick-start-guide)
* [Application configuration](#application-configuration)
* [Production go-live guide](#production-go-live-guide)
* [Release automation](#release-automation)
* [Package structure](#package-structure)
* [Demo videos](#demo-videos)
* [How to contribute](#how-to-contribute)
* [License](#license)

## Overview

The EUDI Wallet Reference Implementation follows the [Architecture and Reference Framework](https://github.com/eu-digital-identity-wallet/eudi-doc-architecture-and-reference-framework/blob/main/docs/index.md) (ARF). It shows an interoperable platform for digital identification, authentication and electronic signatures, based on common standards across the European Union. It is built from reusable modules.

With this Android app a user can:

1. Obtain, store and present a PID, an mDL and other documents.
2. Share data online with websites and apps, and in person over Bluetooth.
3. See who asks for the data and what they are registered for. The app authenticates the verifiers and readers that request data.
4. Sign documents with a remote qualified electronic signature (QES).

## Specifications Employed

The app uses the EUDI [Wallet Core](https://github.com/eu-digital-identity-wallet/eudi-lib-android-wallet-core) and other EUDI libraries. It supports:

- OpenID4VCI v1 (issuance)
- OpenID4VP v1 with DCQL (online presentation)
- ISO/IEC 18013-5 (proximity presentation)
- ISO mdoc and OpenID4VP requests over the Digital Credentials API (presentation to apps and websites)
- ETSI TS 119 602 trusted lists (trust in issuers, verifiers, status lists and registration certificates)

You can test with these services:

- Issuers: [EUDI Issuer](https://issuer.eudiw.dev/), with the source of the [Python](https://github.com/eu-digital-identity-wallet/eudi-srv-web-issuing-eudiw-py) and [Kotlin](https://github.com/eu-digital-identity-wallet/eudi-srv-pid-issuer) issuers
- Online verifier: [EUDI Verifier](https://verifier.eudiw.dev), with the source of its [website](https://github.com/eu-digital-identity-wallet/eudi-web-verifier) and [backend](https://github.com/eu-digital-identity-wallet/eudi-srv-web-verifier-endpoint-23220-4-kt)
- Proximity verifier: the [EUDI Verifier app](https://github.com/eu-digital-identity-wallet/eudi-app-multiplatform-verifier-ui), which can request a PID, an mDL and an Employee ID

## Important things to know

This app is a reference implementation. It shows how to use the EUDI libraries together, and it is not ready for production.

Only the latest version of the software is supported. This project is tested with BrowserStack.

Do not publish `devRelease` or `demoRelease`. They use test services, test certificates and settings chosen for development. Before you use the app in production:

- Follow the [go-live guide](wiki/GO_LIVE.md). It lists everything to replace, decide and test.
- Read what is [out of scope](wiki/GO_LIVE.md#out-of-scope), such as enrolment and identity proofing.
- Set your own values with the [configuration guide](wiki/CONFIGURATION.md), including the [PIN storage](wiki/CONFIGURATION.md#pin-storage) if you need another one, and the [session lock](wiki/CONFIGURATION.md#session-lock).
- Assess the app against [OWASP MASVS](https://mas.owasp.org/MASVS/). The reference implementation does not claim compliance; see the guide's [MASVS section](wiki/GO_LIVE.md#owasp-masvs-production-alignment).

The wallet checks issuers and verifiers in two steps. An access certificate proves who they are. A registration certificate says what they are registered to do. The second check is off by default. You turn it on with "Check Registration Certificates" in Settings; restart the app after the change. See [Registration Certificates](wiki/GO_LIVE.md#registration-certificates-the-second-trust-layer).

## How to use the application

### Minimum device requirements

- Android 10 (API level 29) or later
- A camera and Bluetooth Low Energy. NFC is optional: with it, a reader can connect by a tap instead of the QR code.

### Prerequisites

Download the app from the [releases](https://github.com/eu-digital-identity-wallet/eudi-app-android-wallet-ui/releases), or build it yourself ([How to build](wiki/HOW_TO_BUILD.md)). For the proximity flow you also need a second device with the [EUDI Verifier app](https://github.com/eu-digital-identity-wallet/eudi-app-multiplatform-verifier-ui).

### App launch

1. Launch the app.
2. Read the introduction of the EUDI Wallet Trust Mark and tap "Continue".
3. Type a six-digit PIN and confirm it. A PIN that is easy to guess is refused.
4. Tap "GO TO HOME".

The next time, log in with the PIN. To use a biometric, turn on "Authenticate with biometrics" in Settings. The wallet asks for the login again after one minute in the background or five minutes without use.

### Issuance flow (Scoped - Wallet initiated)

1. Open the "Documents" tab, tap "Add document" and select "From list".
2. Select a PID.
3. The issuer's page opens in the browser. Choose "Country Selection", then "FormEU", and tap "Submit".
4. Fill in the form with any data. Use a birth date more than 18 years ago; the test signing service needs it.
5. On the success screen, tap "Close".

### Issuance flow (Credential Offer - Issuer-initiated)

1. On another device, open the issuer's [credential offer page](https://issuer.eudiw.dev/credential_offer), choose the documents and create the QR code. A `dev` build needs the [dev issuer](https://ec.dev.issuer.eudiw.dev/credential_offer).
2. In the wallet, open the "Documents" tab, tap "Add document" and select "Scan QR".
3. Scan the QR code, check the offered documents and tap "Accept".
4. Continue on the issuer's page as in the flow above.
5. On the success screen, tap "Close".

The wallet accepts offers only from the [issuers in its configuration](wiki/CONFIGURATION.md#issuers).

A document can come in several copies. A copy for one-time use is shared only once, so that two verifiers cannot link their data by it. The "Documents" tab and the document's details show how many copies are left; to hide the number, turn off "Batch issuance counter" in Settings. [Issuance and renewal](wiki/CONFIGURATION.md#issuance-and-renewal) describes how many are issued and when the wallet asks for new ones.

### Presentation (Online authentication/Same device) flow

1. In the browser of the same device, open <https://verifier.eudiw.dev>.
2. Expand the Person Identification Data (PID) card. Choose "Specific attributes" and a format, and tap "Next".
3. Choose "Select Attributes", pick the attributes and tap "Next".
4. Tap "Open with your Wallet", then "Open". Log in if the wallet asks for it.
5. Check who asks and which data they want. If there is a choice of documents, make it. When
   the verifier accepts several, tick the ones to share.
6. Tap "Share" and enter your PIN, or use your biometric.
7. Tap "Close". The browser opens again with the result.

To decline, tap "Cancel" or go back instead. The verifier is told that you declined.

To use the wallet with a website on another device, tap "Authenticate" on the "Home" tab, select "Online" and scan the QR code of the website.

### Offering documents to apps and websites

Apps and websites can ask for a document through Android (Digital Credentials API).

1. Add a PID or an mDL to the wallet.
2. In a browser that supports the Digital Credentials API, open a website that uses it, and start its request.
3. In the Android dialog, select the document of the EUDI Wallet.
4. Log in, check the request and tap "Share". Confirm with your PIN or your biometric.

To stop these requests, turn off "Allow document requests from apps and websites (DC API)" in Settings.

### Proximity flow

1. On the "Home" tab, tap "Authenticate" and select "In person". Turn on Bluetooth and allow the permissions if Android asks for them.
2. Scan the QR code with the verifier app. Keep the wallet open meanwhile; the code stops working when you leave the app or the screen turns off.
3. Choose the attributes you want to share.
4. Accept the warning. The EUDI Verifier app sends no certificate, so the wallet cannot verify who asks.
5. Tap "Share" and enter your PIN, or use your biometric.
6. Tap "Close". The verifier app shows the data.

### Signing a document

You need a PID of a person older than 18 in the wallet. The test signing service asks for it.

1. On the "Home" tab, tap "Sign" and select "From device".
2. Tap "Select document" and choose a PDF file.
3. Choose the signing service and continue. Sign in on its page in the browser and return to the wallet.
4. Choose a certificate and approve the signature.
5. View or share the signed document.

### Removing a document and resetting the wallet

- To remove a document, open it in the "Documents" tab, tap "Remove from wallet" and confirm with "Remove". Its entries in the history stay.
- To start again, tap "Reset wallet" in Settings and confirm. It deletes your documents, history, PIN, settings and logs.

### Warnings you may see

| Message | Meaning |
| --- | --- |
| "Issuance blocked" | The wallet could not verify the issuer, or the issuer is not registered for this document. Nothing is stored. |
| "Issuance failed" | A document that should arrive later could not be fetched. The wallet tries again when that can help. You can also remove it. |
| "Issuer verification not performed" | The document was added, but its issuer was not checked against a trusted list. In this configuration only the PID is checked. |
| "Presentation blocked" | The wallet could not verify the verifier. Nothing is sent. |
| "The identity of this relying party could not be verified." | The verifier sent no certificate that proves who it is. Share only if you trust it. |
| "The information registered about the entity could not be obtained." | The verifier's registration is missing or not valid. |
| "Not registered data" | The verifier asks for data that it is not registered for. |
| "Share your portrait?" | The verifier asks for your picture, which can be used as biometric data. |
| "This device has no screen lock." | Set a screen lock in the device settings to protect the wallet better. |

When a warning shows on a request, "Share" works only after you accept the risk.

## How to build - Quick start guide

1. Install Android Studio and JDK 17. The build finds the Android SDK through `ANDROID_HOME`, or through `sdk.dir` in `local.properties`, which Android Studio writes when it opens the project.
2. Clone the repository:

   ```shell
   git clone https://github.com/eu-digital-identity-wallet/eudi-app-android-wallet-ui.git
   cd eudi-app-android-wallet-ui
   ```

3. Connect a device or start an emulator, and install the `dev` version:

   ```shell
   ./gradlew :app:installDevDebug
   ```

[HOW_TO_BUILD.md](wiki/HOW_TO_BUILD.md) describes the requirements, the build variants, the tests, and how to use local services.

## Application configuration

[CONFIGURATION.md](wiki/CONFIGURATION.md) describes every setting. [THEMING.md](wiki/THEMING.md) describes how to change the look of the app.

## Production go-live guide

[GO_LIVE.md](wiki/GO_LIVE.md) is for teams that prepare a production wallet. It covers the production build, trust, issuers, signing, data protection, app hardening, tests and operation.

## Release automation

[fastlane/USAGE.md](fastlane/USAGE.md) describes the Fastlane lanes, their variables and what to watch for. The list of lanes in [fastlane/README.md](fastlane/README.md) is generated.

## Package structure

| Module | Contains |
| --- | --- |
| `app` | The app: application id, signing and release build |
| `assembly-logic` | The application class, the main activity, the manifest and the app name |
| `core-logic` | Wallet Core: issuers, trust, issuance, presentation, status checks and transaction history |
| `business-logic` | Flavor settings, signing services, encrypted preferences and logging |
| `authentication-logic` | PIN, biometrics, lockout and session lock |
| `storage-logic` | The encrypted database |
| `network-logic` | The HTTP client and the Wallet Provider's API |
| `analytics-logic` | The connection point for an analytics SDK |
| `resources-logic` | Texts, colors, fonts, images and certificates |
| `ui-logic` | Shared Compose components, navigation and deep links |
| `common-feature` | Shared screens: PIN, biometrics, QR scanner, request and success |
| `startup-feature`, `dashboard-feature`, `issuance-feature`, `presentation-feature`, `proximity-feature` | One user flow each |
| `test-logic`, `test-feature`, `baseline-profile` | Test helpers and performance profiles. They are not part of the app. |

```mermaid
graph TD;
  assembly-logic --> app

  startup-feature --> assembly-logic
  dashboard-feature --> assembly-logic
  presentation-feature --> assembly-logic
  proximity-feature --> assembly-logic
  issuance-feature --> assembly-logic
  
  test-logic --> test-feature
  test-feature --> common-feature
  
  test-logic --> business-logic
  test-logic --> ui-logic
  test-logic --> network-logic
  test-logic --> authentication-logic
  test-logic --> core-logic
  test-logic --> storage-logic
  test-logic --> resources-logic
  test-logic --> assembly-logic

  common-feature --> startup-feature
  common-feature --> dashboard-feature
  common-feature --> presentation-feature
  common-feature --> proximity-feature
  common-feature --> issuance-feature

  business-logic --> common-feature
  ui-logic --> common-feature
  network-logic --> common-feature
  resources-logic --> common-feature
  analytics-logic --> common-feature 
  authentication-logic --> common-feature 
  core-logic --> common-feature

  business-logic --> core-logic
  resources-logic --> core-logic
  authentication-logic --> core-logic
  network-logic --> core-logic
  storage-logic --> core-logic

  business-logic --> ui-logic
  resources-logic --> ui-logic
  analytics-logic --> ui-logic
  core-logic --> ui-logic
  authentication-logic --> ui-logic

  business-logic --> network-logic
  
  business-logic --> storage-logic

  resources-logic --> business-logic

  resources-logic --> authentication-logic
  business-logic --> authentication-logic
```

## Demo videos

Issuance

[Issuance](https://github.com/user-attachments/assets/eeecc356-8b96-4c86-8347-7a9dd5e5251d)

Presentation

[Presentation](https://github.com/user-attachments/assets/2ffc230f-f3fd-4efb-95aa-5a536a3f86ac)

Proximity

[Proximity](https://github.com/user-attachments/assets/63da7498-1b83-4949-a058-ab086584d1c8)

## How to contribute

We welcome contributions to this project. To ensure that the process is smooth for everyone
involved, follow the guidelines found in [CONTRIBUTING.md](CONTRIBUTING.md).

## License

### License details

Copyright (c) 2026 European Commission

Licensed under the EUPL, Version 1.2 or - as soon they will be approved by the European
Commission - subsequent versions of the EUPL (the "Licence"); You may not use this work
except in compliance with the Licence.

You may obtain a copy of the Licence at:
https://joinup.ec.europa.eu/software/page/eupl

Unless required by applicable law or agreed to in writing, software distributed under 
the Licence is distributed on an "AS IS" basis, WITHOUT WARRANTIES OR CONDITIONS OF 
ANY KIND, either express or implied. See the Licence for the specific language 
governing permissions and limitations under the Licence.
