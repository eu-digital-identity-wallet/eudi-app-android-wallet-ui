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

package eu.europa.ec.uilogic.component

import androidx.compose.material3.ExperimentalMaterial3Api
import eu.europa.ec.businesslogic.util.localDateToUtcMillis
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
class TestLimitedSelectableDates {

    private val firstDay = LocalDate.of(2026, 3, 10)
    private val lastDay = LocalDate.of(2026, 3, 12)

    @Test
    fun `Given both limits, When the days are offered, Then they include the limits and nothing outside`() {
        // When
        val offered = offeredDays(lowerLimit = firstDay, upperLimit = lastDay)

        // Then
        assertEquals(listOf(firstDay, firstDay.plusDays(1), lastDay), offered)
    }

    @Test
    fun `Given a missing limit, When the days are offered, Then its side is open`() {
        // When
        val withoutLower = offeredDays(lowerLimit = null, upperLimit = lastDay)
        val withoutUpper = offeredDays(lowerLimit = firstDay, upperLimit = null)

        // Then
        assertEquals(shownDays - lastDay.plusDays(1), withoutLower)
        assertEquals(shownDays - firstDay.minusDays(1), withoutUpper)
    }

    /** The picker works in UTC, so in any other time zone its midnight is another hour or day. */
    @Test
    fun `Given both limits, When the days are offered in any time zone, Then they are the same days`() {
        // Given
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
                val offered = offeredDays(lowerLimit = firstDay, upperLimit = lastDay)

                // Then
                assertEquals(listOf(firstDay, firstDay.plusDays(1), lastDay), offered)
            }
        } finally {
            TimeZone.setDefault(defaultTimeZone)
        }
    }

    /** From the day before the limits to the day after them. */
    private val shownDays = List(5) { day -> firstDay.plusDays(day - 1L) }

    private fun offeredDays(lowerLimit: LocalDate?, upperLimit: LocalDate?): List<LocalDate> {
        val selectableDates = LimitedSelectableDates(lowerLimit, upperLimit)
        return shownDays.filter { day ->
            selectableDates.isSelectableDate(localDateToUtcMillis(day))
        }
    }
}
