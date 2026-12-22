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

import android.net.Uri
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface FormValidator {
    suspend fun validateForm(form: Form): FormValidationResult
}

class FormValidatorImpl(
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : FormValidator {

    override suspend fun validateForm(form: Form): FormValidationResult =
        withContext(dispatcher) {
            for (input in form.inputs) {
                val (rules, value) = input
                for (rule in rules) {
                    validateRule(rule, value)?.let {
                        return@withContext it
                    }
                }
            }
            return@withContext FormValidationResult(isValid = true)
        }

    private fun validateRule(rule: Rule, value: String): FormValidationResult? {
        return when (rule) {
            is Rule.ValidateUrl -> checkValidationResult(
                isValidUrl(
                    value = value,
                    shouldValidateSchema = rule.shouldValidateSchema,
                    shouldValidateHost = rule.shouldValidateHost,
                    shouldValidatePath = rule.shouldValidatePath,
                    shouldValidateQuery = rule.shouldValidateQuery,
                ),
                rule.errorMessage
            )
        }
    }

    @Suppress("KotlinConstantConditions")
    private fun checkValidationResult(
        isValid: Boolean,
        errorMessage: String
    ): FormValidationResult? {
        return if (!isValid) {
            FormValidationResult(
                isValid,
                errorMessage
            )
        } else null
    }

    private fun isValidUrl(
        value: String,
        shouldValidateSchema: Boolean,
        shouldValidateHost: Boolean,
        shouldValidatePath: Boolean,
        shouldValidateQuery: Boolean,
    ): Boolean {
        if (value.isEmpty()) return false
        return try {
            val uri = Uri.decode(value).toUri()

            if (shouldValidateSchema && uri.scheme.isNullOrEmpty()) {
                return false
            }
            if (shouldValidateHost && uri.host.isNullOrEmpty()) {
                return false
            }
            if (shouldValidatePath && uri.path.isNullOrEmpty()) {
                return false
            }
            if (shouldValidateQuery && uri.query.isNullOrEmpty()) {
                return false
            }

            true
        } catch (_: Exception) {
            false
        }
    }
}

data class Form(val inputs: Map<List<Rule>, String>)
data class FormValidationResult(val isValid: Boolean, val message: String = "")

sealed class Rule(val errorMsg: String) {
    data class ValidateUrl(
        val shouldValidateSchema: Boolean,
        val shouldValidateHost: Boolean,
        val shouldValidatePath: Boolean,
        val shouldValidateQuery: Boolean,
        val errorMessage: String
    ) : Rule(errorMessage)
}