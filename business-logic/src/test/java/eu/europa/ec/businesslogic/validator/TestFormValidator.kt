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

package eu.europa.ec.businesslogic.validator

import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TestFormValidator {

    private val plainErrorMessage = "error message"

    @get:org.junit.Rule
    val coroutineRule = CoroutineTestRule()

    private val formValidation: FormValidator = FormValidatorImpl()

    private val validationError = FormValidationResult(
        false,
        plainErrorMessage
    )

    private val validationSuccess = FormValidationResult(true)

    @Test
    fun `Given a URL rule that checks schema, host, path and query, When URLs are validated, Then only complete URLs pass`() =
        coroutineRule.runTest {
            // Given
            val rules = listOf(
                Rule.ValidateUrl(
                    shouldValidateSchema = true,
                    shouldValidateHost = true,
                    shouldValidatePath = true,
                    shouldValidateQuery = true,
                    errorMessage = plainErrorMessage
                )
            )

            // Then
            validateForm(
                rules = rules,
                value = "https://www.example.com/path/to/resource?query=parameter&another=example",
                expectedValidationResult = validationSuccess
            )

            validateForm(
                rules = rules,
                value = "www.example.com/path/to/resource?query=parameter&another=example",
                expectedValidationResult = validationError
            )

            validateForm(
                rules = rules,
                value = "https:///path/to/resource?query=parameter&another=example",
                expectedValidationResult = validationError
            )

            validateForm(
                rules = rules,
                value = "https://www.example.com?query=parameter&another=example",
                expectedValidationResult = validationError
            )

            validateForm(
                rules = rules,
                value = "https://www.example.com/path/to/resource",
                expectedValidationResult = validationError
            )

            validateForm(
                rules = rules,
                value = "",
                expectedValidationResult = validationError
            )

            validateForm(
                rules = rules,
                value = "invalid-url",
                expectedValidationResult = validationError
            )

            validateForm(
                rules = rules,
                value = "123456789",
                expectedValidationResult = validationError
            )
        }

    /**
     * Invalid URLs are validated first, then valid ones.
     */
    @Test
    fun `Given a URL rule that checks schema and query, When custom-scheme and web URLs are validated, Then only custom-scheme links with a query pass`() =
        coroutineRule.runTest {
            // Given
            val rules = listOf(
                Rule.ValidateUrl(
                    shouldValidateSchema = true,
                    shouldValidateHost = false,
                    shouldValidatePath = false,
                    shouldValidateQuery = true,
                    errorMessage = plainErrorMessage
                )
            )

            // Then
            validateForm(
                rules = rules,
                value = "",
                expectedValidationResult = validationError
            )
            validateForm(
                rules = rules,
                value = "invalid_url",
                expectedValidationResult = validationError
            )
            validateForm(
                rules = rules,
                value = "123456789",
                expectedValidationResult = validationError
            )
            validateForm(
                rules = rules,
                value = "http://example.com",
                expectedValidationResult = validationError
            )
            validateForm(
                rules = rules,
                value = "https://notarealproject.com/otherpath",
                expectedValidationResult = validationError
            )
            validateForm(
                rules = rules,
                value = "https://notarealproject.com/bad_query_param?",
                expectedValidationResult = validationError
            )
            validateForm(
                rules = rules,
                value = "ftp://projectsite.com",
                expectedValidationResult = validationError
            )

            validateForm(
                rules = rules,
                value = "mocked_scheme://?mocked_query_param=some_value",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "mocked_scheme://mocked_host?mocked_query_param=some_value",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "mocked_scheme://mocked_host?mocked_query_param1=some_value1&mocked_query_param2=some_value2",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "mocked-scheme://mocked-host?mocked-query-param=some-value",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "mocked.scheme://mocked.host?mocked.query.param=some.value",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "eudi-openid4vp%3A%2F%2Fdev.verifier-backend.eudiw.dev%3Fclient_id%3Ddev.verifier-backend.eudiw.dev%26request_uri%3Dhttps%3A%2F%2Fdev.verifier-backend.eudiw.dev%2Fwallet%2Frequest.jwt%2F1234",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "openid-credential-offer://credential_offer?credential_offer=%7B%22credential_issuer%22:%20%22https://dev.issuer.eudiw.dev%22%2C%20%22credential_configuration_ids%22:%20%5B%22eu.europa.ec.eudi.pid_mdoc%22%5D%2C%20%22grants%22:%20%7B%22urn:ietf:params:oauth:grant-type:pre-authorized_code%22:%20%7B%22pre-authorized_code%22:%20%22some_code%22%2C%20%22tx_code%22:%20%7B%22length%22:%205%2C%20%22input_mode%22:%20%22numeric%22%2C%20%22description%22:%20%22Please%20provide%20the%20one-time%20code.%22%7D%7D%7D%7D",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "openid-credential-offer://?credential_offer=%7B%22credential_issuer%22%3A%22https%3A%2F%2Fdev.issuer-backend.eudiw.dev%22%2C%22credential_configuration_ids%22%3A%5B%22eu.europa.ec.eudi.pid_mso_mdoc%22%5D%2C%22grants%22%3A%7B%22authorization_code%22%3A%7B%22authorization_server%22%3A%22https%3A%2F%2Fdev.auth.eudiw.dev%2Frealms%2Fpid-issuer-realm%22%7D%7D%7D",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "eudi-openid4vp://dev.verifier-backend.eudiw.dev?client_id=dev.verifier-backend.eudiw.dev&request_uri=https://dev.verifier-backend.eudiw.dev/wallet/request.jwt/1234",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "openid-credential-offer://credential_offer?credential_offer={\"credential_issuer\": \"https://dev.issuer.eudiw.dev\", \"credential_configuration_ids\": [\"eu.europa.ec.eudi.pid_mdoc\"], \"grants\": {\"urn:ietf:params:oauth:grant-type:pre-authorized_code\": {\"pre-authorized_code\": \"some_code\", \"tx_code\": {\"length\": 5, \"input_mode\": \"numeric\", \"description\": \"Please provide the one-time code.\"}}}}",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "openid-credential-offer://?credential_offer={\"credential_issuer\":\"https://dev.issuer-backend.eudiw.dev\",\"credential_configuration_ids\":[\"eu.europa.ec.eudi.pid_mso_mdoc\"],\"grants\":{\"authorization_code\":{\"authorization_server\":\"https://dev.auth.eudiw.dev/realms/pid-issuer-realm\"}}}",
                expectedValidationResult = validationSuccess
            )
        }

    @Test
    fun `Given a URL rule that validates only the host, When URLs are validated, Then a URL with a host passes and one without fails`() =
        coroutineRule.runTest {
            // Given
            val rules = listOf(
                Rule.ValidateUrl(
                    shouldValidateSchema = false,
                    shouldValidateHost = true,
                    shouldValidatePath = false,
                    shouldValidateQuery = false,
                    errorMessage = plainErrorMessage,
                )
            )

            // Then
            validateForm(
                rules = rules,
                value = "https://www.example.com",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "https:///path",
                expectedValidationResult = validationError
            )
        }

    /**
     * Mirrors the host test above for the path guard.
     */
    @Test
    fun `Given a URL rule that validates only the path, When URLs are validated, Then a URL with a path passes and one without fails`() =
        coroutineRule.runTest {
            // Given
            val rules = listOf(
                Rule.ValidateUrl(
                    shouldValidateSchema = false,
                    shouldValidateHost = false,
                    shouldValidatePath = true,
                    shouldValidateQuery = false,
                    errorMessage = plainErrorMessage,
                )
            )

            // Then
            validateForm(
                rules = rules,
                value = "https://www.example.com/some/path",
                expectedValidationResult = validationSuccess
            )
            validateForm(
                rules = rules,
                value = "https://www.example.com",
                expectedValidationResult = validationError
            )
        }

    /**
     * Each `if (shouldValidate* && ...)` short-circuits to false when shouldValidate* is false.
     * Empty value → early return false (still validationError because isValidUrl returns false)
     * Non-empty but no components — none of the guards fire because shouldValidate* are all false,
     * so isValidUrl returns true → validationSuccess.
     */
    @Test
    fun `Given a URL rule that validates nothing, When an empty and a non-empty value are validated, Then the empty one fails and the other passes`() =
        coroutineRule.runTest {
            // Given
            val rules = listOf(
                Rule.ValidateUrl(
                    shouldValidateSchema = false,
                    shouldValidateHost = false,
                    shouldValidatePath = false,
                    shouldValidateQuery = false,
                    errorMessage = plainErrorMessage,
                )
            )

            // Then
            validateForm(
                rules = rules,
                value = "",
                expectedValidationResult = validationError
            )
            validateForm(
                rules = rules,
                value = "abc",
                expectedValidationResult = validationSuccess
            )
        }

    private suspend fun validateForm(
        rules: List<Rule>,
        value: String,
        expectedValidationResult: FormValidationResult
    ) {
        val actualValidationResult = formValidation.validateForm(
            Form(mapOf(rules to value))
        )
        assertEquals(expectedValidationResult, actualValidationResult)
    }
}