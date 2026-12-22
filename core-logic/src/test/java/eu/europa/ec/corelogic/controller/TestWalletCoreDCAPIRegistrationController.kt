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

package eu.europa.ec.corelogic.controller

import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.eudi.wallet.dcapi.registration.DCAPIRegistration
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify

class TestWalletCoreDCAPIRegistrationController {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val steps = mutableListOf<String>()

    private val logController: LogController = mock()

    private val registryError = IllegalStateException("registry unavailable")

    @Test
    fun `Given an attached registration, When Wallet Core updates the registration, Then the update is passed on`() {
        coroutineRule.runTest {
            // Given
            val controller = controller()
            controller.attach { registration() }

            // When
            controller.registerCredentials()

            // Then
            assertEquals(listOf("register"), steps)
        }
    }

    @Test
    fun `Given the user turned the Digital Credential API off, When Wallet Core updates the registration, Then the registry is cleared instead`() {
        coroutineRule.runTest {
            // Given
            val controller = controller(enabled = false)
            controller.attach { registration() }

            // When
            controller.registerCredentials()

            // Then
            assertEquals(listOf("clear registry"), steps)
        }
    }

    @Test
    fun `Given the setting is off and the registry cannot be cleared, When Wallet Core updates the registration, Then the update does not fail`() {
        coroutineRule.runTest {
            // Given
            val controller = WalletCoreDCAPIRegistrationControllerImpl(
                clearRegistry = { throw registryError },
                isEnabled = { false },
                getBlockedDocumentIds = { emptySet() },
                logController = logController,
            )
            controller.attach { registration() }

            // When
            controller.registerCredentials()
            controller.unregisterCredentials()

            // Then
            assertEquals(emptyList<String>(), steps)
            verify(logController, times(2))
                .e("WalletCoreDCAPIRegistrationControllerImpl", registryError)
        }
    }

    @Test
    fun `Given the reset holds the registration, When Wallet Core updates it meanwhile, Then the update runs after the registry is cleared`() {
        coroutineRule.runTest {
            // Given
            val controller = controller()
            controller.attach { registration() }
            val release = CompletableDeferred<Unit>()

            // When
            coroutineRule.testScope.launch {
                controller.clearAround {
                    steps.add("delete documents")
                    release.await()
                }
            }
            coroutineRule.testScope.runCurrent()
            coroutineRule.testScope.launch { controller.registerCredentials() }
            coroutineRule.testScope.runCurrent()
            release.complete(Unit)
            coroutineRule.testScope.runCurrent()

            // Then
            assertEquals(listOf("delete documents", "clear registry", "register"), steps)
        }
    }

    @Test
    fun `Given an update in progress, When the reset holds the registration, Then it waits for the update`() {
        coroutineRule.runTest {
            // Given
            val controller = controller()
            val release = CompletableDeferred<Unit>()
            controller.attach { registration(release) }

            // When
            coroutineRule.testScope.launch { controller.registerCredentials() }
            coroutineRule.testScope.runCurrent()
            coroutineRule.testScope.launch { controller.clearAround { steps.add("delete documents") } }
            coroutineRule.testScope.runCurrent()
            release.complete(Unit)
            coroutineRule.testScope.runCurrent()

            // Then
            assertEquals(
                listOf(
                    "register started",
                    "register",
                    "delete documents",
                    "clear registry"
                ), steps
            )
        }
    }

    @Test
    fun `Given the registry cannot be cleared, When the reset holds the registration, Then the result is still returned`() {
        coroutineRule.runTest {
            // Given
            val controller = WalletCoreDCAPIRegistrationControllerImpl(
                clearRegistry = { throw registryError },
                isEnabled = { true },
                getBlockedDocumentIds = { emptySet() },
                logController = logController,
            )

            // When
            val result = controller.clearAround { true }

            // Then
            assertEquals(true, result)
            verify(logController).e("WalletCoreDCAPIRegistrationControllerImpl", registryError)
        }
    }

    @Test
    fun `Given no wallet has been built, When the reset holds the registration, Then the registry is still cleared`() {
        coroutineRule.runTest {
            // When
            controller().clearAround { steps.add("delete documents") }

            // Then
            assertEquals(listOf("delete documents", "clear registry"), steps)
        }
    }

    @Test
    fun `Given blocked documents, When Wallet Core updates the registration, Then they are excluded from it`() {
        coroutineRule.runTest {
            // Given
            var blocked = setOf("revoked")
            val controller = controller(getBlockedDocumentIds = { blocked })
            var excludedDuringUpdate = emptySet<String>()
            controller.attach {
                object : DCAPIRegistration {
                    override suspend fun registerCredentials() {
                        excludedDuringUpdate = controller.excludedDocumentIds
                        steps.add("register")
                    }

                    override suspend fun unregisterCredentials() = Unit
                }
            }

            // When
            controller.registerCredentials()

            // Then
            assertEquals(setOf("revoked"), excludedDuringUpdate)

            // When
            blocked = emptySet()
            controller.registerCredentials()

            // Then
            assertEquals(emptySet<String>(), excludedDuringUpdate)
            assertEquals(listOf("register", "register"), steps)
        }
    }

    @Test
    fun `Given the blocked documents cannot be read, When Wallet Core updates the registration, Then the registry is cleared instead`() {
        coroutineRule.runTest {
            // Given
            val error = IllegalStateException("unreadable")
            val controller = controller(getBlockedDocumentIds = { throw error })
            controller.attach { registration() }

            // When
            controller.registerCredentials()

            // Then
            assertEquals(listOf("clear registry"), steps)
            verify(logController).e("WalletCoreDCAPIRegistrationControllerImpl", error)
        }
    }

    private fun controller(
        enabled: Boolean = true,
        getBlockedDocumentIds: suspend () -> Set<String> = { emptySet() },
    ) = WalletCoreDCAPIRegistrationControllerImpl(
        clearRegistry = { steps.add("clear registry") },
        isEnabled = { enabled },
        getBlockedDocumentIds = getBlockedDocumentIds,
        logController = logController,
    )

    private fun registration(release: CompletableDeferred<Unit>? = null) =
        object : DCAPIRegistration {
            override suspend fun registerCredentials() {
                if (release != null) {
                    steps.add("register started")
                    release.await()
                }
                steps.add("register")
            }

            override suspend fun unregisterCredentials() {
                steps.add("unregister")
            }
        }
}