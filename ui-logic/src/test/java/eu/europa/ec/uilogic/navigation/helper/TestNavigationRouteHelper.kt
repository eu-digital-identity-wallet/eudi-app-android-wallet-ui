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

package eu.europa.ec.uilogic.navigation.helper

import eu.europa.ec.uilogic.config.ConfigUILogicImpl
import eu.europa.ec.uilogic.navigation.CommonScreens
import eu.europa.ec.uilogic.navigation.DashboardScreens
import eu.europa.ec.uilogic.navigation.IssuanceScreens
import eu.europa.ec.uilogic.navigation.PresentationScreens
import eu.europa.ec.uilogic.navigation.ProximityScreens
import eu.europa.ec.uilogic.navigation.StartupScreens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TestNavigationRouteHelper {

    private val config = ConfigUILogicImpl()

    @Test
    fun `Given only login screens on the back stack, When requiresLogin is checked, Then no login is required`() {
        // Given
        val backStack = listOf(
            StartupScreens.Splash.screenRoute,
            CommonScreens.Biometric.screenRoute,
        )

        // When
        val required = requiresLogin(backStack, config.loginScreens)

        // Then
        assertFalse(required)
    }

    @Test
    fun `Given a login screen opened on top of the dashboard, When requiresLogin is checked, Then login is required`() {
        // Given
        val backStack = listOf(
            DashboardScreens.Dashboard.screenRoute,
            CommonScreens.TrustMark.screenRoute,
        )

        // When
        val required = requiresLogin(backStack, config.loginScreens)

        // Then
        assertTrue(required)
    }

    @Test
    fun `Given the PIN confirmation of a presentation in front, When requiresLogin is checked, Then login is required`() {
        // Given
        val backStack = listOf(
            DashboardScreens.Dashboard.screenRoute,
            PresentationScreens.PresentationRequest.screenRoute,
            CommonScreens.Biometric.screenRoute,
        )

        // When
        val required = requiresLogin(backStack, config.loginScreens)

        // Then
        assertTrue(required)
    }

    @Test
    fun `Given an empty back stack, When requiresLogin is checked, Then no login is required`() {
        // When
        val required = requiresLogin(emptyList(), config.loginScreens)

        // Then
        assertFalse(required)
    }

    @Test
    fun `Given the reference configuration, When its protected-flow screens are read, Then they are the issuance, presentation, proximity and signing screens`() {
        // Then
        assertEquals(
            listOf(
                IssuanceScreens.AddDocument,
                IssuanceScreens.DocumentOffer,
                IssuanceScreens.DocumentOfferCode,
                PresentationScreens.PresentationRequest,
                PresentationScreens.PresentationLoading,
                ProximityScreens.Request,
                ProximityScreens.Loading,
                DashboardScreens.DocumentSign,
                DashboardScreens.ResetWallet,
                CommonScreens.Biometric,
            ),
            config.protectedFlowScreens,
        )
        config.protectedFlowScreens.forEach { screen ->
            assertTrue(
                screen.screenRoute,
                isProtectedRoute(screen.screenRoute, config.protectedFlowScreens)
            )
        }
    }

    @Test
    fun `Given the dashboard or document details, When isProtectedRoute is checked, Then neither is protected`() {
        // Then
        assertFalse(
            isProtectedRoute(
                DashboardScreens.Dashboard.screenRoute,
                config.protectedFlowScreens
            )
        )
        assertFalse(
            isProtectedRoute(
                DashboardScreens.DocumentDetails.screenRoute,
                config.protectedFlowScreens
            )
        )
    }

    @Test
    fun `Given no destination, When isProtectedRoute is checked, Then it is not protected`() {
        // When
        val isProtected = isProtectedRoute(null, config.protectedFlowScreens)

        // Then
        assertFalse(isProtected)
    }

    @Test
    fun `Given no arguments, When generateComposableArguments is called, Then they are empty`() {
        // When
        val arguments = generateComposableArguments(emptyMap<String, String>())

        // Then
        assertEquals("", arguments)
    }

    @Test
    fun `Given one argument, When generateComposableArguments is called, Then it is a query of one pair`() {
        // When
        val arguments = generateComposableArguments(mapOf("requestUri" to "openid4vp://request"))

        // Then
        assertEquals("?requestUri=openid4vp://request", arguments)
    }

    @Test
    fun `Given several arguments, When generateComposableArguments is called, Then they are joined in order`() {
        // Given
        val values =
            linkedMapOf("flowType" to "PRE_AUTHENTICATION", "issuerId" to "pid", "count" to "2")

        // When
        val arguments = generateComposableArguments(values)

        // Then
        assertEquals("?flowType=PRE_AUTHENTICATION&issuerId=pid&count=2", arguments)
    }
}