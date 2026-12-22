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

package eu.europa.ec.commonfeature.interactor

import eu.europa.ec.authenticationlogic.config.AuthenticationConfig
import eu.europa.ec.authenticationlogic.controller.device.DeviceLockController
import eu.europa.ec.authenticationlogic.controller.session.SessionController
import eu.europa.ec.authenticationlogic.controller.storage.PinStorageController
import eu.europa.ec.authenticationlogic.controller.throttle.PinThrottleController
import eu.europa.ec.authenticationlogic.provider.PinLockoutState
import eu.europa.ec.authenticationlogic.secure.SecurePin
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.mockedExceptionWithMessage
import eu.europa.ec.testfeature.util.mockedExceptionWithNoMessage
import eu.europa.ec.testfeature.util.mockedGenericErrorMessage
import eu.europa.ec.testfeature.util.securePin
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class TestQuickPinInteractor {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var pinStorageController: PinStorageController

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var pinThrottleController: PinThrottleController

    @Mock
    private lateinit var authenticationConfig: AuthenticationConfig

    @Mock
    private lateinit var sessionController: SessionController

    @Mock
    private lateinit var deviceLockController: DeviceLockController

    private lateinit var interactor: QuickPinInteractor

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)

        interactor = QuickPinInteractorImpl(
            pinStorageController = pinStorageController,
            resourceProvider = resourceProvider,
            pinThrottleController = pinThrottleController,
            authenticationConfig = authenticationConfig,
            sessionController = sessionController,
            deviceLockController = deviceLockController,
        )

        whenever(resourceProvider.genericErrorMessage())
            .thenReturn(mockedGenericErrorMessage)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region hasPin

    // Case 1:
    // pinStorageController.hasPin() returns false.
    @Test
    fun `Given Case 1, When hasPin is called, Then it returns false`() {
        coroutineRule.runTest {
            // Given
            whenever(pinStorageController.hasPin())
                .thenReturn(false)

            // When
            val actual = interactor.hasPin()

            // Then
            val expected = false

            assertEquals(expected, actual)
            verify(pinStorageController, times(1))
                .hasPin()
        }
    }

    // Case 2:
    // pinStorageController.hasPin() returns true.
    @Test
    fun `Given Case 2, When hasPin is called, Then it returns true`() {
        coroutineRule.runTest {
            // Given
            whenever(pinStorageController.hasPin())
                .thenReturn(true)

            // When
            val actual = interactor.hasPin()

            // Then
            val expected = true

            assertEquals(expected, actual)
            verify(pinStorageController, times(1))
                .hasPin()
        }
    }
    //endregion

    //region setPin

    // Case 1:
    // isPinMatched returns Success.
    // pinStorageController.setPin() throws no errors.
    @Test
    fun `Given Case 1, When setPin is called, Then it returns Success`() {
        coroutineRule.runTest {
            // Given
            val newPin = securePin(mockedPin)
            val initialPin = securePin(mockedPin)

            // When
            interactor.setPin(
                newPin = newPin,
                initialPin = initialPin,
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorSetPinPartialState.Success,
                    awaitItem()
                )
            }

            verify(pinStorageController, times(1))
                .setPin(any<SecurePin>())
            verify(sessionController, times(1)).unlock()
        }
    }

    // Case 2:
    // isPinMatched returns Failed.
    @Test
    fun `Given Case 2, When setPin is called, Then it returns Failed with the appropriate error message`() {
        coroutineRule.runTest {
            // Given
            whenever(resourceProvider.getString(R.string.quick_pin_non_match))
                .thenReturn(mockedPinsDontMatchMessage)

            val newPin = securePin(mockedNewPin)
            val initialPin = securePin(mockedInitialPin)

            // When
            interactor.setPin(
                newPin = newPin,
                initialPin = initialPin,
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorSetPinPartialState.Failed(
                        errorMessage = mockedPinsDontMatchMessage
                    ),
                    awaitItem()
                )

                verify(resourceProvider, times(1))
                    .getString(R.string.quick_pin_non_match)
            }
            verify(sessionController, never()).unlock()
        }
    }

    // Case 3:
    // isPinMatched returns Success.
    // pinStorageController.setPin() throws an exception with a message.
    @Test
    fun `Given Case 3, When setPin is called, Then it returns Failed with exception's localized message`() {
        coroutineRule.runTest {
            // Given
            val newPin = securePin(mockedPin)
            val initialPin = securePin(mockedPin)
            whenever(pinStorageController.setPin(any<SecurePin>()))
                .thenThrow(mockedExceptionWithMessage)

            // When
            interactor.setPin(
                newPin = newPin,
                initialPin = initialPin,
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorSetPinPartialState.Failed(
                        errorMessage = mockedExceptionWithMessage.localizedMessage!!
                    ),
                    awaitItem()
                )
            }
            verify(sessionController, never()).unlock()
        }
    }

    // Case 5:
    // setPin succeeds. Explicitly verifies the `finally` block closes initialPin and does
    // NOT close newPin, exercising the `if (shouldClearInitialPin)` true / `if (shouldClearNewPin)`
    // false branches with mocked SecurePins so Kover's branch tracker registers both outcomes.
    @Test
    fun `Given Case 5, When setPin is called and succeeds, Then finally closes initialPin and skips newPin`() {
        coroutineRule.runTest {
            // Given
            val newPin = mock<SecurePin>()
            val initialPin = mock<SecurePin>()
            whenever(initialPin.contentEquals(newPin)).thenReturn(true)
            stubDigits(newPin, mockedPin)

            // When
            interactor.setPin(newPin = newPin, initialPin = initialPin).runFlowTest {
                assertEquals(QuickPinInteractorSetPinPartialState.Success, awaitItem())
            }

            // Then
            verify(initialPin).close()
            verify(newPin, never()).close()
        }
    }

    // Case 6:
    // setPin's pins do not match. Explicitly verifies the `finally` block closes newPin and
    // does NOT close initialPin, exercising the `if (shouldClearInitialPin)` false /
    // `if (shouldClearNewPin)` true branches.
    @Test
    fun `Given Case 6, When setPin is called with mismatched pins, Then finally closes newPin and skips initialPin`() {
        coroutineRule.runTest {
            // Given
            whenever(resourceProvider.getString(R.string.quick_pin_non_match))
                .thenReturn(mockedPinsDontMatchMessage)
            val newPin = mock<SecurePin>()
            val initialPin = mock<SecurePin>()
            whenever(initialPin.contentEquals(newPin)).thenReturn(false)

            // When
            interactor.setPin(newPin = newPin, initialPin = initialPin).runFlowTest {
                assertEquals(
                    QuickPinInteractorSetPinPartialState.Failed(
                        errorMessage = mockedPinsDontMatchMessage
                    ),
                    awaitItem()
                )
            }

            // Then
            verify(newPin).close()
            verify(initialPin, never()).close()
        }
    }

    // Case 4:
    // isPinMatched returns Success.
    // pinStorageController.setPin() throws an exception with no message.
    @Test
    fun `Given Case 4, When setPin is called, Then it returns Failed with the generic error message`() {
        coroutineRule.runTest {
            // Given
            val newPin = securePin(mockedPin)
            val initialPin = securePin(mockedPin)
            whenever(pinStorageController.setPin(any<SecurePin>()))
                .thenThrow(mockedExceptionWithNoMessage)

            // When
            interactor.setPin(
                newPin = newPin,
                initialPin = initialPin,
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorSetPinPartialState.Failed(
                        errorMessage = mockedGenericErrorMessage
                    ),
                    awaitItem()
                )
            }
        }
    }

    @Test
    fun `Given matching PINs that are easy to guess, When setPin is called, Then it returns Failed and stores nothing`() {
        coroutineRule.runTest {
            // Given
            whenever(resourceProvider.getString(R.string.quick_pin_weak))
                .thenReturn(mockedWeakPinMessage)

            // When
            interactor.setPin(
                newPin = securePin(mockedWeakPin),
                initialPin = securePin(mockedWeakPin),
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorSetPinPartialState.Failed(
                        errorMessage = mockedWeakPinMessage
                    ),
                    awaitItem()
                )
            }
            verify(pinStorageController, never()).setPin(any())
            verify(sessionController, never()).unlock()
        }
    }
    //endregion

    //region changePin

    // Case 1:
    // pinStorageController.setPin() throws no errors.
    @Test
    fun `Given Case 1, When changePin is called, Then it returns Success`() {
        coroutineRule.runTest {
            // When
            interactor.changePin(
                newPin = securePin(mockedNewPin)
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorSetPinPartialState.Success,
                    awaitItem()
                )
            }
        }
    }

    // Case 2:
    // pinStorageController.setPin() throws an exception with a message.
    @Test
    fun `Given Case 2, When changePin is called, Then it returns Failed with exception's localized message`() {
        coroutineRule.runTest {
            // Given
            whenever(pinStorageController.setPin(any<SecurePin>()))
                .thenThrow(mockedExceptionWithMessage)

            // When
            interactor.changePin(
                newPin = securePin(mockedNewPin)
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorSetPinPartialState.Failed(
                        errorMessage = mockedExceptionWithMessage.localizedMessage!!
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 3:
    // pinStorageController.setPin() throws an exception with no message.
    @Test
    fun `Given Case 3, When changePin is called, Then it returns Failed with the generic error message`() {
        coroutineRule.runTest {
            // Given
            whenever(pinStorageController.setPin(any<SecurePin>()))
                .thenThrow(mockedExceptionWithNoMessage)

            // When
            interactor.changePin(
                newPin = securePin(mockedNewPin)
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorSetPinPartialState.Failed(
                        errorMessage = mockedGenericErrorMessage
                    ),
                    awaitItem()
                )
            }
        }
    }

    @Test
    fun `Given a new PIN that is easy to guess, When changePin is called, Then it returns Failed and stores nothing`() {
        coroutineRule.runTest {
            // Given
            whenever(resourceProvider.getString(R.string.quick_pin_weak))
                .thenReturn(mockedWeakPinMessage)

            // When
            interactor.changePin(
                newPin = securePin(mockedWeakPin)
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorSetPinPartialState.Failed(
                        errorMessage = mockedWeakPinMessage
                    ),
                    awaitItem()
                )
            }
            verify(pinStorageController, never()).setPin(any())
        }
    }
    //endregion

    //region isCurrentPinValid

    // Case 1:
    // pinStorageController.isPinValid() == pin is true.
    @Test
    fun `Given Case 1, When isCurrentPinValid is called, Then it returns Success`() {
        coroutineRule.runTest {
            // Given
            whenever(pinThrottleController.recordAttempt()).thenReturn(PinLockoutState.Idle)
            whenever(pinStorageController.isPinValid(any<SecurePin>()))
                .thenReturn(true)

            // When
            interactor.isCurrentPinValid(
                pin = securePin(mockedPin)
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorPinValidPartialState.Success,
                    awaitItem()
                )
            }
        }
    }

    // Case 2:
    // pinStorageController.isPinValid() == pin is false.
    @Test
    fun `Given Case 2, When isCurrentPinValid is called, Then it returns Failed with the appropriate error message`() {
        coroutineRule.runTest {
            // Given
            whenever(pinThrottleController.recordAttempt()).thenReturn(PinLockoutState.Idle)
            whenever(pinStorageController.isPinValid(any<SecurePin>()))
                .thenReturn(false)

            whenever(resourceProvider.getString(R.string.quick_pin_invalid_error))
                .thenReturn(mockedInvalidPinMessage)

            // When
            interactor.isCurrentPinValid(
                pin = securePin(mockedNewPin)
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorPinValidPartialState.Failed(
                        errorMessage = mockedInvalidPinMessage
                    ),
                    awaitItem()
                )

                verify(resourceProvider, times(1))
                    .getString(R.string.quick_pin_invalid_error)
            }
        }
    }

    // Case 3:
    // pinStorageController.isPinValid() throws an exception with a message.
    @Test
    fun `Given Case 3, When isCurrentPinValid is called, Then it returns Failed with exception's localized message`() {
        coroutineRule.runTest {
            // Given
            whenever(pinThrottleController.recordAttempt()).thenReturn(PinLockoutState.Idle)
            whenever(pinStorageController.isPinValid(any<SecurePin>()))
                .thenThrow(mockedExceptionWithMessage)

            // When
            interactor.isCurrentPinValid(
                pin = securePin(mockedPin)
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorPinValidPartialState.Failed(
                        errorMessage = mockedExceptionWithMessage.localizedMessage!!
                    ),
                    awaitItem()
                )
            }
        }
    }

    // Case 4:
    // pinStorageController.isPinValid() throws an exception with no message.
    @Test
    fun `Given Case 4, When isCurrentPinValid is called, Then it returns Failed with the generic error message`() {
        coroutineRule.runTest {
            // Given
            whenever(pinThrottleController.recordAttempt()).thenReturn(PinLockoutState.Idle)
            whenever(pinStorageController.isPinValid(any<SecurePin>()))
                .thenThrow(mockedExceptionWithNoMessage)

            // When
            interactor.isCurrentPinValid(
                pin = securePin(mockedPin)
            ).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorPinValidPartialState.Failed(
                        errorMessage = mockedGenericErrorMessage
                    ),
                    awaitItem()
                )
            }
        }
    }

    @Test
    fun `Given an attempt that cannot be stored, When isCurrentPinValid is called, Then it returns Failed and the PIN is not checked`() {
        coroutineRule.runTest {
            // Given
            val pin = securePin(mockedPin)
            whenever(pinThrottleController.recordAttempt()).thenReturn(null)
            whenever(pinStorageController.isPinValid(any<SecurePin>())).thenReturn(true)
            whenever(resourceProvider.getString(R.string.quick_pin_attempt_not_saved))
                .thenReturn(mockedNotSavedMessage)

            // When
            interactor.isCurrentPinValid(pin = pin).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorPinValidPartialState.Failed(
                        errorMessage = mockedNotSavedMessage
                    ),
                    awaitItem()
                )
            }
            verify(pinStorageController, never()).isPinValid(any())
            verify(pinThrottleController, never()).recordSuccess()
            assertTrue(pin.isCleared)
        }
    }

    @Test
    fun `Given a throttle controller that throws, When isCurrentPinValid is called, Then it returns Failed and the PIN is not checked`() {
        coroutineRule.runTest {
            // Given
            val pin = securePin(mockedPin)
            whenever(pinThrottleController.recordAttempt()).thenThrow(mockedExceptionWithNoMessage)
            whenever(pinStorageController.isPinValid(any<SecurePin>())).thenReturn(true)

            // When
            interactor.isCurrentPinValid(pin = pin).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorPinValidPartialState.Failed(
                        errorMessage = mockedGenericErrorMessage
                    ),
                    awaitItem()
                )
            }
            verify(pinStorageController, never()).isPinValid(any())
            assertTrue(pin.isCleared)
        }
    }

    @Test
    fun `Given the right PIN on the last attempt allowed, When isCurrentPinValid is called, Then the attempt is counted before the check and cleared after it`() {
        coroutineRule.runTest {
            // Given
            val pin = securePin(mockedPin)
            whenever(pinThrottleController.recordAttempt()).thenReturn(mockedLockout)
            whenever(pinStorageController.isPinValid(any<SecurePin>())).thenReturn(true)

            // When
            val result = interactor.isCurrentPinValid(pin = pin).first()

            // Then
            assertEquals(QuickPinInteractorPinValidPartialState.Success, result)
            inOrder(pinThrottleController, pinStorageController) {
                verify(pinThrottleController).recordAttempt()
                verify(pinStorageController).isPinValid(pin)
                verify(pinThrottleController).recordSuccess()
            }
            assertTrue(pin.isCleared)
        }
    }

    @Test
    fun `Given a count that takes time to clear, When isCurrentPinValid is called, Then it returns Success only once the count is cleared`() {
        coroutineRule.runTest {
            // Given
            var isCountCleared = false
            whenever(pinThrottleController.recordAttempt()).thenReturn(PinLockoutState.Idle)
            whenever(pinStorageController.isPinValid(any<SecurePin>())).thenReturn(true)
            whenever(pinThrottleController.recordSuccess()).doSuspendableAnswer {
                delay(mockedClearDuration)
                isCountCleared = true
            }

            // When
            val (result, wasCountCleared) = interactor.isCurrentPinValid(pin = securePin(mockedPin))
                .map { it to isCountCleared }
                .first()

            // Then
            assertEquals(QuickPinInteractorPinValidPartialState.Success, result)
            assertTrue(wasCountCleared)
        }
    }

    @Test
    fun `Given a wrong PIN on the last attempt allowed, When isCurrentPinValid is called, Then it returns LockedOut and the count stays`() {
        coroutineRule.runTest {
            // Given
            whenever(pinThrottleController.recordAttempt()).thenReturn(mockedLockout)
            whenever(pinStorageController.isPinValid(any<SecurePin>())).thenReturn(false)
            whenever(resourceProvider.getString(R.string.quick_pin_invalid_error))
                .thenReturn(mockedInvalidPinMessage)

            // When
            interactor.isCurrentPinValid(pin = securePin(mockedPin)).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorPinValidPartialState.LockedOut(
                        remaining = mockedLockout.remaining
                    ),
                    awaitItem()
                )
            }
            verify(pinThrottleController, never()).recordSuccess()
        }
    }

    @Test
    fun `Given a check that fails on the last attempt allowed, When isCurrentPinValid is called, Then it returns LockedOut`() {
        coroutineRule.runTest {
            // Given
            whenever(pinThrottleController.recordAttempt()).thenReturn(mockedLockout)
            whenever(pinStorageController.isPinValid(any<SecurePin>()))
                .thenThrow(mockedExceptionWithMessage)

            // When
            interactor.isCurrentPinValid(pin = securePin(mockedPin)).runFlowTest {
                // Then
                assertEquals(
                    QuickPinInteractorPinValidPartialState.LockedOut(
                        remaining = mockedLockout.remaining
                    ),
                    awaitItem()
                )
            }
        }
    }
    //endregion

    //region pin throttle delegation

    @Test
    fun `Given a configured maximum of failed PIN attempts, When maxFailedPinAttempts is read, Then the configured value is returned`() {
        // Given
        whenever(authenticationConfig.maxFailedPinAttempts).thenReturn(5)

        // When
        val result = interactor.maxFailedPinAttempts

        // Then
        assertEquals(5, result)
    }

    @Test
    fun `Given a throttle state, When getPinLockoutState is called, Then the throttle controller state is returned`() =
        coroutineRule.runTest {
            // Given
            val expected = PinLockoutState.Idle
            whenever(pinThrottleController.getState()).thenReturn(expected)

            // When
            val result = interactor.getPinLockoutState()

            // Then
            assertEquals(expected, result)
            verify(pinThrottleController).getState()
        }
    //endregion

    @Test
    fun `Given repeated digits, runs and common PINs, When getWeakPinError is called, Then each is rejected`() {
        // Given
        whenever(authenticationConfig.commonPins).thenReturn(setOf("147258"))
        whenever(resourceProvider.getString(R.string.quick_pin_weak))
            .thenReturn(mockedWeakPinMessage)

        listOf("000000", "123456", "654321", "147258").forEach { value ->

            // When
            val error = interactor.getWeakPinError(securePin(value))

            // Then
            assertEquals(mockedWeakPinMessage, error)
        }
    }

    @Test
    fun `Given a PIN that is not easy to guess, When getWeakPinError is called, Then it returns null`() {
        // Given
        whenever(authenticationConfig.commonPins).thenReturn(setOf("147258"))

        // When
        val error = interactor.getWeakPinError(securePin("135792"))

        // Then
        assertNull(error)
    }

    @Test
    fun `Given a device with a screen lock, When getDeviceLockNotice is called, Then it returns null`() {
        // Given
        whenever(deviceLockController.isDeviceSecure()).thenReturn(true)
        whenever(authenticationConfig.requireDeviceSecure).thenReturn(true)

        // When
        val notice = interactor.getDeviceLockNotice()

        // Then
        assertNull(notice)
    }

    @Test
    fun `Given no screen lock and none required, When getDeviceLockNotice is called, Then it returns a Warning`() {
        // Given
        whenever(deviceLockController.isDeviceSecure()).thenReturn(false)
        whenever(authenticationConfig.requireDeviceSecure).thenReturn(false)
        whenever(resourceProvider.getString(R.string.quick_pin_device_lock_missing))
            .thenReturn(mockedDeviceLockMissingMessage)

        // When
        val notice = interactor.getDeviceLockNotice()

        // Then
        assertEquals(DeviceLockNotice.Warning(mockedDeviceLockMissingMessage), notice)
    }

    @Test
    fun `Given no screen lock and one required, When getDeviceLockNotice is called, Then it returns Blocking`() {
        // Given
        whenever(deviceLockController.isDeviceSecure()).thenReturn(false)
        whenever(authenticationConfig.requireDeviceSecure).thenReturn(true)
        whenever(resourceProvider.getString(R.string.quick_pin_device_lock_required))
            .thenReturn(mockedDeviceLockRequiredMessage)

        // When
        val notice = interactor.getDeviceLockNotice()

        // Then
        assertEquals(DeviceLockNotice.Blocking(mockedDeviceLockRequiredMessage), notice)

    }

    //region Mocked objects needed for tests.
    private val mockedPin = "1357"
    private val mockedNewPin = "5821"
    private val mockedWeakPin = "1234"
    private val mockedWeakPinMessage = "This PIN is too easy to guess"
    private val mockedDeviceLockMissingMessage = "This device has no screen lock"
    private val mockedDeviceLockRequiredMessage = "Set a screen lock"
    private val mockedInitialPin = "0000"
    private val mockedPinsDontMatchMessage = "Pins do not match"
    private val mockedInvalidPinMessage = "Invalid quick pin"
    private val mockedNotSavedMessage = "The attempt could not be saved"
    private val mockedLockout = PinLockoutState.Active(remaining = 30.seconds, total = 30.seconds)
    private val mockedClearDuration = 300.milliseconds

    /** Lets a mocked [SecurePin] answer `readChars` as if it held [digits]. */
    private fun stubDigits(pin: SecurePin, digits: String) {
        whenever(pin.readChars<Boolean>(any())).thenAnswer { invocation ->
            invocation.getArgument<(CharArray) -> Boolean>(0).invoke(digits.toCharArray())
        }
    }
    //endregion
}