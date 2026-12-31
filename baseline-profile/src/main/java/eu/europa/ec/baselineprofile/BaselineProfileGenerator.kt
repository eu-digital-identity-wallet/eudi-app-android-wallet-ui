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

package eu.europa.ec.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates the baseline profile of the app: the code that Android compiles when it installs the
 * app, so that these screens run smoothly from the first use.
 *
 * Run it for one flavor with the Gradle task below. It starts its own emulator, runs every test of
 * this class and writes `baseline-prof.txt` and `startup-prof.txt` to
 * `app/src/demoRelease/generated/baselineProfiles`. Move both files to
 * `app/src/main/baselineProfiles`, where they serve both flavors. The build reads the startup
 * profile only from a folder of that name.
 * ```
 * ./gradlew :app:generateDemoReleaseBaselineProfile
 * ```
 *
 * Refer to the
 * [baseline profile documentation](https://d.android.com/topic/performance/baselineprofiles)
 * for more information. [StartupBenchmarks] measures the effect.
 **/
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    /**
     * The start of the app. Its classes are also placed together in the app, see
     * [dex layout optimizations](https://d.android.com/topic/performance/baselineprofiles/dex-layout-optimizations).
     */
    @Test
    fun startup() {
        rule.collect(
            packageName = targetAppId,
            includeInStartupProfile = true
        ) {
            pressHome()
            startActivityAndWait()
        }
    }

    /**
     * The first use: the user reads the welcome screen, creates the PIN, sees the home screen and
     * the empty list of documents, and looks through the documents to add. It ends there, because a
     * document comes only from an issuer.
     */
    @Test
    fun onboarding() {
        rule.collect(packageName = targetAppId) {
            device.executeShellCommand("pm clear $packageName")
            pressHome()
            startActivityAndWait()

            waitFor(selector("trust_mark_screen_continue_button")).click()
            repeat(2) { enterPin() }
            waitFor(selector("success_screen_primary_button")).click()

            waitFor(selector("dashboard_screen_bottom_navigation_item_documents")).click()
            waitFor(selector("documents_screen_plus_button")).click()
            waitFor(selector("documents_tab_bottom_sheet_button_0")).click()

            waitFor(selector("add_document_screen_subtitle"), NETWORK_TIMEOUT)
            device.wait(Until.findObject(By.scrollable(true)), TIMEOUT)?.fling(Direction.DOWN)
            device.waitForIdle()
        }
    }

    private val targetAppId: String
        get() = InstrumentationRegistry.getArguments().getString("targetAppId")
            ?: throw Exception("targetAppId not passed as instrumentation runner arg")

    /** The label above the field asks for the PIN, and then to enter it again. */
    private fun MacrobenchmarkScope.enterPin() {
        val label = waitFor(selector("pin_screen_input_label")).text
        device.executeShellCommand("input text $PIN")
        check(device.wait(Until.gone(selector("pin_screen_input_label").text(label)), TIMEOUT)) {
            "The PIN was not accepted"
        }
    }

    /** The screens show the test tags of the app as resource ids. */
    private fun MacrobenchmarkScope.selector(testTag: String): BySelector =
        By.res(packageName, testTag)

    private fun MacrobenchmarkScope.waitFor(selector: BySelector, timeout: Long = TIMEOUT) =
        checkNotNull(device.wait(Until.findObject(selector), timeout)) { "Not found: $selector" }

    private companion object {
        const val PIN = "135792"
        const val TIMEOUT = 10_000L

        /** The list of documents comes from the issuers. */
        const val NETWORK_TIMEOUT = 30_000L
    }
}
