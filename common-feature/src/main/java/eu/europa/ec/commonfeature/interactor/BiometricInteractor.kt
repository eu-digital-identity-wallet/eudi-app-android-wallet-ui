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

import android.content.Context
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import eu.europa.ec.authenticationlogic.config.AuthenticationConfig
import eu.europa.ec.authenticationlogic.controller.authentication.BiometricAuthenticationController
import eu.europa.ec.authenticationlogic.controller.authentication.BiometricsAuthenticate
import eu.europa.ec.authenticationlogic.controller.authentication.BiometricsAvailability
import eu.europa.ec.authenticationlogic.controller.session.SessionController
import eu.europa.ec.authenticationlogic.controller.storage.BiometryStorageController
import eu.europa.ec.authenticationlogic.controller.throttle.PinThrottleController
import eu.europa.ec.authenticationlogic.provider.PinLockoutState
import eu.europa.ec.authenticationlogic.secure.SecurePin
import kotlinx.coroutines.flow.Flow

interface BiometricInteractor {
    val maxFailedPinAttempts: Int

    fun getBiometricsAvailability(): BiometricsAvailability
    suspend fun getBiometricUserSelection(): Boolean
    suspend fun storeBiometricsUsageDecision(shouldUseBiometrics: Boolean)
    fun authenticateWithBiometrics(
        context: Context,
        notifyOnAuthenticationFailure: Boolean,
        listener: (BiometricsAuthenticate) -> Unit
    )

    fun launchBiometricSystemScreen()

    /** Counts the attempt before it checks [pin]; see [QuickPinInteractor.isCurrentPinValid]. */
    fun isPinValid(pin: SecurePin): Flow<QuickPinInteractorPinValidPartialState>

    suspend fun getPinLockoutState(): PinLockoutState

    /** Clears the counted attempts and the lockout after a successful biometric authentication. */
    suspend fun resetPinThrottle()

    /**
     * What the login screen says on a device without a screen lock, or null when the device has
     * one, under the same rules as setup ([QuickPinInteractor.getDeviceLockNotice]), so that a
     * screen lock removed after setup is noticed.
     */
    fun getDeviceLockNotice(): DeviceLockNotice?

    /** Marks the wallet as unlocked after a successful login. */
    fun unlockSession()
}

class BiometricInteractorImpl(
    private val biometryStorageController: BiometryStorageController,
    private val biometricAuthenticationController: BiometricAuthenticationController,
    private val quickPinInteractor: QuickPinInteractor,
    private val pinThrottleController: PinThrottleController,
    private val authenticationConfig: AuthenticationConfig,
    private val sessionController: SessionController,
) : BiometricInteractor {

    override val maxFailedPinAttempts: Int
        get() = authenticationConfig.maxFailedPinAttempts

    override fun isPinValid(pin: SecurePin): Flow<QuickPinInteractorPinValidPartialState> =
        quickPinInteractor.isCurrentPinValid(pin)

    override suspend fun getPinLockoutState(): PinLockoutState =
        pinThrottleController.getState()

    override suspend fun resetPinThrottle() {
        pinThrottleController.recordSuccess()
    }

    override fun getDeviceLockNotice(): DeviceLockNotice? =
        quickPinInteractor.getDeviceLockNotice()

    override suspend fun storeBiometricsUsageDecision(shouldUseBiometrics: Boolean) {
        biometryStorageController.setUseBiometricsAuth(shouldUseBiometrics)
    }

    override suspend fun getBiometricUserSelection(): Boolean {
        return biometryStorageController.getUseBiometricsAuth()
    }

    override fun getBiometricsAvailability(): BiometricsAvailability {
        return biometricAuthenticationController.getBiometricsAvailability(BIOMETRIC_STRONG)
    }

    override fun authenticateWithBiometrics(
        context: Context,
        notifyOnAuthenticationFailure: Boolean,
        listener: (BiometricsAuthenticate) -> Unit
    ) {
        biometricAuthenticationController.authenticate(
            context,
            notifyOnAuthenticationFailure,
            listener
        )
    }

    override fun launchBiometricSystemScreen() {
        biometricAuthenticationController.launchBiometricSystemScreen(BIOMETRIC_STRONG)
    }

    override fun unlockSession() {
        sessionController.unlock()
    }
}