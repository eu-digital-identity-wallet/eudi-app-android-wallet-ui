# Building The Reference Apps To Interact With Issuing And Verifying Services

## Table of contents

* [Overview](#overview)
* [Prerequisites](#prerequisites)
* [Build variants](#build-variants)
* [Build commands](#build-commands)
* [Running with remote services](#running-with-remote-services)
* [Running with local services](#running-with-local-services)
* [Why 10.0.2.2?](#why-10022)
* [How to work with self-signed certificates](#how-to-work-with-self-signed-certificates)
* [Production note](#production-note)

## Overview

This guide helps developers build the Android Wallet application and connect it to either the
hosted reference services or locally running issuer/verifier services.

For production deployment, use this file only as a build reference. Production teams must also
follow [the go-live guide](GO_LIVE.md).

## Prerequisites

Install or prepare:

* Android Studio, preferably the current stable version.
* Android SDK Platform 37.1, because the project compiles with `compileSdk = 37` and
  `compileSdkMinor = 1`. The Android Gradle Plugin installs it on the first build if the SDK
  licenses are accepted.
* Android SDK Build Tools compatible with Android Gradle Plugin used in `gradle/libs.versions.toml`.
* JDK 17 or newer to start Gradle. Gradle itself and the unit tests run on JDK 21, which Gradle
  downloads if it is missing. `gradle/gradle-daemon-jvm.properties` sets the version for Gradle
  itself. The build logic sets the one for the unit tests, and configures Java/Kotlin target 17.
* Git.
* A physical Android device or emulator running Android 10/API 29 or higher.

You do not need to install Gradle separately. Use the checked-in Gradle wrapper. The commands on this
page are for macOS and Linux. On Windows, use `gradlew.bat` instead of `./gradlew`.

```shell
./gradlew --version
```

Clone and open the project:

```shell
git clone https://github.com/eu-digital-identity-wallet/eudi-app-android-wallet-ui.git
cd eudi-app-android-wallet-ui
```

Then open the folder in Android Studio.

## Build variants

The application has two product flavors:

* `dev`: development/reference service configuration. The application ID has the `.dev` suffix.
* `demo`: demo/reference service configuration.

The application has two build types:

* `debug`: debuggable, no minification, verbose network logging.
* `release`: not debuggable, minified, network logging disabled, signed with the configured release
  signing config.

The resulting app build variants are:

* `devDebug`
* `devRelease`
* `demoDebug`
* `demoRelease`

The baseline-profile plugin also adds `*BenchmarkRelease` and `*NonMinifiedRelease` variants, used
only for profiling.

To select a variant in Android Studio, open **Build > Select Build Variant** and choose the active
variant for the `:app` module. Android Studio will apply the matching variants to the dependent
modules.

## Build commands

From the project root:

```shell
./gradlew :app:assembleDevDebug
./gradlew :app:assembleDemoDebug
```

Release builds:

```shell
./gradlew :app:assembleDevRelease
./gradlew :app:assembleDemoRelease
```

Run tests and checks:

```shell
./gradlew test
./gradlew lint
./gradlew dependencyCheckAnalyze
```

`dependencyCheckAnalyze` reads `NVD_API_KEY` from `local.properties` or the environment.

APK outputs are created under:

```text
app/build/outputs/apk/<flavor>/<build-type>/
```

Examples:

```text
app/build/outputs/apk/dev/debug/app-dev-debug.apk
app/build/outputs/apk/demo/release/app-demo-release.apk
```

Release signing is configured in `app/build.gradle.kts`. It expects a keystore file named `sign` in the
project root, and reads two values from `local.properties` or the environment:

| `local.properties` | Environment variable | Value |
|---|---|---|
| `androidKeyAlias` | `ANDROID_KEY_ALIAS` | The alias of the key |
| `androidKeyPassword` | `ANDROID_KEY_PASSWORD` | The password of both the keystore and the key |

Use the environment variables for a real release key. These two values, `NVD_API_KEY` and `sdk.*` stay out
of the app. Every other value you add to `local.properties` is written to the `BuildConfig` of the library
modules, so anyone who has a debug build can read it. To keep such a value out of the app too, add its name
to `ignoreList` in `AndroidLibraryConventionPlugin.kt`.

If your keystore has a password of its own, change the signing config first. For production signing, see
[GO_LIVE.md](GO_LIVE.md#release-signing).

## Running with remote services

Each flavor is configured to use the hosted reference services: `dev` the development services, and
`demo` the demonstration services. The addresses are in the flavor's `WalletCoreConfigImpl.kt`; see
[Issuers](CONFIGURATION.md#issuers) and
[Wallet Provider attestation](CONFIGURATION.md#wallet-provider-attestation). They are for testing only.

To run the app against the hosted services:

1. Select `devDebug` or `demoDebug`.
2. Connect a device or start an emulator.
3. Run the `:app` configuration from Android Studio, or install the APK with `adb install`.
4. Follow the user flows in the [README](../README.md#how-to-use-the-application).

## Running with local services

To test against services running on your own workstation, start the required services first:

* [Issuer](https://github.com/eu-digital-identity-wallet/eudi-srv-web-issuing-eudiw-py)
* [Web Verifier UI](https://github.com/eu-digital-identity-wallet/eudi-web-verifier)
* [Web Verifier Endpoint](https://github.com/eu-digital-identity-wallet/eudi-srv-web-verifier-endpoint-23220-4-kt)
* a wallet-provider service, or keep the hosted `walletProviderHost`

Then change these two values in the `WalletCoreConfigImpl.kt` of the flavor you build, and keep the
others. [Issuers](CONFIGURATION.md#issuers) describes the complete entry.

| Value | Emulator | Physical device |
|---|---|---|
| `issuerUrl` in `issuersConfig` | `https://10.0.2.2:8443` | `https://192.168.1.50:8443` |
| `walletProviderHost` | `https://10.0.2.2:8444` | `https://192.168.1.50:8444` |

The ports and the device's address are examples. Use the ports of your services and the LAN IP address of
your computer. Add that address, or your development DNS name, as a `<domain>` in the debug network
security config described below.

From Android 17, an app needs a permission to reach an address of the local network. Debug builds
declare it (`ACCESS_LOCAL_NETWORK`, in `assembly-logic/src/debug/AndroidManifest.xml`) and release
builds do not. The wallet does not ask for it, so allow it once after you install the app: open the
app's permissions in the Android settings and allow "Nearby devices", or run:

```shell
adb shell pm grant eu.europa.ec.euidi.dev android.permission.ACCESS_LOCAL_NETWORK
```

For a `demo` build, use `eu.europa.ec.euidi`.

The issuer/verifier metadata, redirect URIs, and wallet deep links must match the app's configured
schemes and hosts. See [Deep link schemes](CONFIGURATION.md#deep-link-schemes) for those values.

`issuerUrl` must be exactly the `credential_issuer` value the local issuer publishes in its offers and
metadata, so configure the issuer with the address the device uses, for example
`https://10.0.2.2:8443`. The wallet refuses an offer from any other issuer, and refuses an offer passed
by reference unless it is hosted on that issuer's `https` origin.

The reference trust configuration also applies to local services. The issuer's metadata must be
signed with a certificate on the `wrpacProviders` list, and a PID issuer must be on `pidProviders`.
The hosted development lists do not contain your services, so point `loteLocations` at lists that do,
and pass the certificate that signs those lists, or a CA that issues only list-signing certificates, to
`loteSignerTrustAnchors(...)` (see
[Trusted lists](CONFIGURATION.md#trusted-lists)). With *Check Registration
Certificates* on, the issuer also needs a registration certificate on `wrprcProviders`. A local
verifier's access certificate, and a proximity reader's reader-authentication certificate, must
chain to an entry on `wrpacProviders`; otherwise the wallet shows "Presentation blocked".

The wallet opens a verifier's redirect only if it is an `https` URL, and loads issuer logos only over
`https`. A local verifier UI served over `http` is not returned to after a presentation.

## Why 10.0.2.2?

When using the Android emulator, `10.0.2.2` is a special alias that routes to `localhost` on your
development machine. If your issuer is running locally on your host, the emulator can access it via
`https://10.0.2.2:<port>`.

Physical devices do not understand `10.0.2.2`. Use your workstation's reachable LAN IP address or a
controlled development DNS name.

## How to work with self-signed certificates

For local development, prefer trusting a local development CA over disabling TLS validation.

Do not add a trust-all `X509TrustManager`, do not set
`HostnameVerifier { _, _ -> true }`, and do not permit cleartext traffic in production or in code
that can be accidentally built into a release artifact.

Recommended local-development approach:

1. Create or obtain a local development CA certificate.
2. Sign the local issuer/verifier/wallet-provider TLS certificates with that CA.
3. Add the CA certificate to a debug-only resource, for example:

   ```text
   network-logic/src/debug/res/raw/local_dev_ca.cer
   ```

4. Add a debug-only network security config, for example:

   ```text
   network-logic/src/debug/res/xml/network_security_config.xml
   ```

5. Configure that debug-only file to trust the local CA:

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

6. Leave `network-logic/src/main/res/xml/network_security_config.xml` as it is. It applies to release
   builds, refuses cleartext traffic, and must not trust a debug-only certificate.

If you need an emergency trust-all client for a short local experiment, keep it outside committed
source or behind an explicit debug-only source set that cannot be compiled into release. Remove it
before opening a pull request.

## Production note

The hosted reference values, local IP addresses, self-signed certificates, debug CAs, and demo trust
anchors described here are not production configuration.

Before launching a real wallet, create a production flavor, replace all endpoints and trust anchors, and
follow [GO_LIVE.md](GO_LIVE.md). Its [automated checks](GO_LIVE.md#automated-checks) find code that
accepts every certificate, and local addresses that were left behind.
