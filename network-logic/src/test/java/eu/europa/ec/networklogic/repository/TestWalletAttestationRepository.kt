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

package eu.europa.ec.networklogic.repository

import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TestWalletAttestationRepository {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private val requests = mutableListOf<HttpRequestData>()

    @Test
    fun `Given an attestation, When the wallet asks for one, Then the key is sent and the attestation returned`() =
        coroutineRule.runTest {
            // When
            val result = getWalletAttestation(response = """{"walletInstanceAttestation":"wia"}""")

            // Then
            assertEquals("wia", result.getOrThrow())
            assertRequest(
                url = "$BASE_URL/wallet-instance-attestation/jwk",
                body = """{"jwk":{"kid":"1"}}"""
            )
        }

    @Test
    fun `Given a key attestation, When the wallet asks for one, Then the keys and the nonce are sent`() =
        coroutineRule.runTest {
            // When
            val result = getKeyAttestation(response = """{"keyAttestation":"wua"}""", nonce = "n")

            // Then
            assertEquals("wua", result.getOrThrow())
            assertRequest(
                url = "$BASE_URL/key-attestation/jwk-set",
                body = """{"nonce":"n","jwkSet":{"keys":[{"kid":"1"}]}}"""
            )
        }

    @Test
    fun `Given no nonce, When the wallet asks for a key attestation, Then an empty one is sent`() =
        coroutineRule.runTest {
            // When
            getKeyAttestation(response = """{"keyAttestation":"wua"}""", nonce = null)

            // Then
            assertRequest(
                url = "$BASE_URL/key-attestation/jwk-set",
                body = """{"nonce":"","jwkSet":{"keys":[{"kid":"1"}]}}"""
            )
        }

    @Test
    fun `Given an answer without an attestation, When the wallet asks for one, Then the request fails`() =
        coroutineRule.runTest {
            listOf(
                """{}""" to HttpStatusCode.OK,
                """{"error":"invalid_request"}""" to HttpStatusCode.BadRequest,
                """Not found""" to HttpStatusCode.NotFound,
            ).forEach { (response, status) ->
                // When
                val results = listOf(
                    getWalletAttestation(response = response, status = status),
                    getKeyAttestation(response = response, status = status),
                )

                // Then
                assertTrue(response, results.all { it.isFailure })
            }
        }

    /**
     * Expected result:
     * A `null` attestation counts as none. It is not returned as the text "null".
     */
    @Test
    fun `Given a null attestation, When the wallet asks for one, Then the request fails`() =
        coroutineRule.runTest {
            // When
            val walletAttestation =
                getWalletAttestation(response = """{"walletInstanceAttestation":null}""")
            val keyAttestation = getKeyAttestation(response = """{"keyAttestation":null}""")

            // Then
            assertTrue(walletAttestation.isFailure)
            assertTrue(keyAttestation.isFailure)
        }

    private suspend fun getWalletAttestation(
        response: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ): Result<String> = createClient(response, status).use { client ->
        WalletAttestationRepositoryImpl(client)
            .getWalletAttestation(baseUrl = BASE_URL, keyInfo = mockedKey)
    }

    private suspend fun getKeyAttestation(
        response: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        nonce: String? = null,
    ): Result<String> = createClient(response, status).use { client ->
        WalletAttestationRepositoryImpl(client)
            .getKeyAttestation(baseUrl = BASE_URL, keys = listOf(mockedKey), nonce = nonce)
    }

    /** Creates a client, set up as the wallet's, whose every request gets [response]. */
    private fun createClient(response: String, status: HttpStatusCode): HttpClient =
        HttpClient(
            MockEngine { request ->
                requests += request
                respond(content = response, status = status)
            }
        ) {
            install(ContentNegotiation) { json() }
        }

    private suspend fun assertRequest(url: String, body: String) {
        val request = requests.single()
        assertEquals(url, request.url.toString())
        assertEquals(
            Json.parseToJsonElement(body),
            Json.parseToJsonElement(request.body.toByteArray().decodeToString())
        )
    }

    private val mockedKey = JsonObject(mapOf("kid" to JsonPrimitive("1")))

    private companion object {
        const val BASE_URL = "https://provider.example"
    }
}
