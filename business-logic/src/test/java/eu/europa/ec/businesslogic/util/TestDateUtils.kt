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

package eu.europa.ec.businesslogic.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.util.TimeZone

class TestDateUtils {

    @Test
    fun `Given a complete ISO date or date and time, When toDateFormatted is called, Then the date written in it is returned`() {
        // Given
        val texts = listOf(
            "2020-01-15",
            "2020-01-15Z",
            "2020-01-15T23:30:00",
            "2020-01-15T23:30:00.123",
            "2020-01-15T23:30:00Z",
            "2020-01-15T00:30:00.123+05:00",
        )

        // When
        val results = texts.map { it.toDateFormatted() }

        // Then
        assertEquals(List(texts.size) { "15 Jan 2020" }, results)
    }

    /** Dates before October 1582 differ between the calendar of ISO 8601 and the Julian one. */
    @Test
    fun `Given a date of long ago, When toDateFormatted is called, Then the day written in it is returned in every time zone`() {
        // Given
        val texts = listOf("0001-01-01", "1234-05-12", "1900-01-01")
        val defaultTimeZone = TimeZone.getDefault()

        try {
            listOf("UTC", "Europe/Warsaw", "America/Los_Angeles").forEach { timeZone ->
                TimeZone.setDefault(TimeZone.getTimeZone(timeZone))

                // When
                val results = texts.map { it.toDateFormatted() }

                // Then
                assertEquals(listOf("1 Jan 1", "12 May 1234", "1 Jan 1900"), results)
            }
        } finally {
            TimeZone.setDefault(defaultTimeZone)
        }
    }

    @Test
    fun `Given a text that only resembles a date, When toDateFormatted is called, Then null is returned`() {
        // Given
        val texts = listOf(
            "1234-5678-9012",
            "210-55-1234",
            "2020-01-15-7788",
            "2020-01-15 and more",
            "2020-13-01",
            "2021-02-29",
            "20200115",
            "",
        )

        // When
        val results = texts.map { it.toDateFormatted() }

        // Then
        results.forEach { assertNull(it) }
    }

    @Test
    fun `Given a day from a date picker, When it is read in any time zone, Then it is the picked day`() {
        // Given
        val picked = LocalDate.of(2026, 11, 5)
        val defaultTimeZone = TimeZone.getDefault()

        try {
            listOf(
                "UTC",
                "America/Martinique",
                "Atlantic/Azores",
                "Pacific/Auckland"
            ).forEach { timeZone ->
                TimeZone.setDefault(TimeZone.getTimeZone(timeZone))

                // When
                val result = utcMillisToLocalDate(localDateToUtcMillis(picked))

                // Then
                assertEquals(picked, result)
            }
        } finally {
            TimeZone.setDefault(defaultTimeZone)
        }
    }
}
