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

import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Date

private val isoDateFormatters = listOf(
    DateTimeFormatter.ISO_DATE,
    DateTimeFormatter.ISO_DATE_TIME
)

private const val DAY_MONTH_YEAR_SHORT_PATTERN = "dd MMM yyyy"
const val DAY_MONTH_YEAR_FULL_PATTERN = "dd MMMM yyyy"
const val FULL_DATETIME_PATTERN = "dd MMM yyyy hh:mm a"
const val FULL_DATETIME_PATTERN_24H_SEPARATED_BY_DASH = "dd MMMM yyyy - HH:mm"
private const val HOURS_MINUTES_DATETIME_PATTERN = "hh:mm a"
private const val MONTH_YEAR_DATETIME_PATTERN = "MMMM yyyy"
private const val DAY_MONTH_YEAR_TEXT_FIELD_PATTERN = "dd/MM/yyyy"

val fullDateTimeFormatter: DateTimeFormatter = DateTimeFormatter
    .ofPattern(FULL_DATETIME_PATTERN)
    .withLocale(LocaleUtils.getLocaleFromSelectedLanguage(LocaleUtils.PROJECT_DEFAULT_LOCALE))

val hoursMinutesFormatter: DateTimeFormatter = DateTimeFormatter
    .ofPattern(HOURS_MINUTES_DATETIME_PATTERN)
    .withLocale(LocaleUtils.getLocaleFromSelectedLanguage(LocaleUtils.PROJECT_DEFAULT_LOCALE))

val monthYearFormatter: DateTimeFormatter = DateTimeFormatter
    .ofPattern(MONTH_YEAR_DATETIME_PATTERN)
    .withLocale(LocaleUtils.getLocaleFromSelectedLanguage(LocaleUtils.PROJECT_DEFAULT_LOCALE))

/**
 * Formats a text that is a complete and valid date, or date and time, as a date. The date is the
 * one written in the text, whatever its offset.
 *
 * @return The formatted date, or null for any other text, such as an identifier that only starts
 * like a date.
 */
fun String.toDateFormatted(
    selectedLanguage: String = LocaleUtils.PROJECT_DEFAULT_LOCALE,
    dateFormatStyle: FormatStyle = FormatStyle.MEDIUM,
): String? = toLocalDate()?.toDateFormatted(selectedLanguage, dateFormatStyle)

fun LocalDate.toDateFormatted(
    selectedLanguage: String = LocaleUtils.PROJECT_DEFAULT_LOCALE,
    dateFormatStyle: FormatStyle = FormatStyle.MEDIUM,
): String {
    val formatter = DateTimeFormatter
        .ofLocalizedDate(dateFormatStyle)
        .withLocale(LocaleUtils.getLocaleFromSelectedLanguage(selectedLanguage))
    return this.format(formatter)
}

fun LocalDateTime.formatLocalDateTime(
    pattern: String = DAY_MONTH_YEAR_SHORT_PATTERN,
    selectedLanguage: String = LocaleUtils.PROJECT_DEFAULT_LOCALE,
): String {
    val formatter = DateTimeFormatter.ofPattern(
        pattern,
        LocaleUtils.getLocaleFromSelectedLanguage(selectedLanguage)
    )
    return this.format(formatter)
}

/**
 * The date written in a complete and valid date, or date and time, as [DateTimeFormatter.ISO_DATE]
 * and [DateTimeFormatter.ISO_DATE_TIME] define them; null for any other text.
 */
fun String.toLocalDate(): LocalDate? = isoDateFormatters.firstNotNullOfOrNull { formatter ->
    runCatching { LocalDate.parse(this, formatter) }.getOrNull()
}

fun Instant.formatInstant(
    pattern: String = DAY_MONTH_YEAR_SHORT_PATTERN,
    zoneId: ZoneId = ZoneId.systemDefault(),
    selectedLanguage: String = LocaleUtils.PROJECT_DEFAULT_LOCALE,
): String {
    val formatter = DateTimeFormatter.ofPattern(
        pattern,
        LocaleUtils.getLocaleFromSelectedLanguage(selectedLanguage)
    ).withZone(zoneId)
    return formatter.format(this)
}

fun LocalDateTime.isJustNow(): Boolean {
    return ChronoUnit.MINUTES.between(this, LocalDateTime.now()) == 0L
}

fun LocalDateTime.isWithinLastHour(): Boolean {
    return ChronoUnit.MINUTES.between(this, LocalDateTime.now()) < 60
}

fun LocalDateTime.minutesToNow(): Long {
    return ChronoUnit.MINUTES.between(this, LocalDateTime.now())
}

fun LocalDateTime.isToday(): Boolean {
    return this.toLocalDate() == LocalDateTime.now().toLocalDate()
}

fun LocalDateTime.isWithinThisWeek(): Boolean {
    val startOfWeek = LocalDateTime.now().toLocalDate()
        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val endOfWeek = startOfWeek.plusDays(6)

    return this.toLocalDate().isAfter(startOfWeek.minusDays(1)) &&
            this.toLocalDate().isBefore(endOfWeek.plusDays(1))
}

fun LocalDateTime.startOfDay(): LocalDateTime =
    this.withHour(0).withMinute(0).withSecond(0)

fun LocalDateTime.endOfDay(): LocalDateTime =
    this.withHour(23).withMinute(59).withSecond(59)

fun LocalDateTime.startOfWeek(): LocalDateTime =
    this.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).startOfDay()

fun LocalDateTime.endOfWeek(): LocalDateTime =
    this.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).endOfDay()

fun LocalDateTime.startOfMonth(): LocalDateTime =
    this.with(TemporalAdjusters.firstDayOfMonth()).startOfDay()

fun LocalDateTime.endOfMonth(): LocalDateTime =
    this.with(TemporalAdjusters.lastDayOfMonth()).endOfDay()

fun String.toInstantOrNull(
    pattern: String = FULL_DATETIME_PATTERN,
    selectedLanguage: String = LocaleUtils.PROJECT_DEFAULT_LOCALE,
): Instant? = runCatching {
    val formatter = DateTimeFormatter.ofPattern(
        pattern,
        LocaleUtils.getLocaleFromSelectedLanguage(selectedLanguage)
    )
    LocalDateTime.parse(this, formatter)
        .atZone(ZoneId.systemDefault())
        .toInstant()
}.getOrNull()

fun Instant.plusOneDay(): Instant {
    return if (this == Instant.MAX) {
        this
    } else {
        this.atZone(ZoneId.systemDefault())
            .toLocalDate()
            .plusDays(1)
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
    }
}

fun convertMillisToDate(
    millis: Long,
    selectedLanguage: String = LocaleUtils.PROJECT_DEFAULT_LOCALE,
): String {
    val formatter = SimpleDateFormat(
        DAY_MONTH_YEAR_TEXT_FIELD_PATTERN,
        LocaleUtils.getLocaleFromSelectedLanguage(selectedLanguage)
    )
    return formatter.format(Date(millis))
}

fun Long?.toDisplayedDate(): String {
    return this?.let { dateValue ->
        convertMillisToDate(dateValue).takeIf {
            dateValue > Long.MIN_VALUE && dateValue < Long.MAX_VALUE
        }
    }.orEmpty()
}

fun convertLocalDateToFormattedString(
    localDate: LocalDate,
    selectedLanguage: String = LocaleUtils.PROJECT_DEFAULT_LOCALE
): String {
    val formatter = DateTimeFormatter.ofPattern(
        DAY_MONTH_YEAR_TEXT_FIELD_PATTERN,
        LocaleUtils.getLocaleFromSelectedLanguage(selectedLanguage)
    )
    return localDate.format(formatter)
}

fun LocalDate?.toDisplayedDate(): String {
    return this?.let { convertLocalDateToFormattedString(it) }.orEmpty()
}

fun Instant.toLocalDateTime(zoneId: ZoneId = ZoneId.systemDefault()): LocalDateTime {
    return LocalDateTime.ofInstant(this, zoneId)
}

fun Instant.toLocalDate(zoneId: ZoneId = ZoneId.systemDefault()): LocalDate {
    return this.atZone(zoneId).toLocalDate()
}

/** The day that a date picker returned as [utcMillis], which is the start of that day in UTC. */
fun utcMillisToLocalDate(utcMillis: Long): LocalDate {
    return Instant.ofEpochMilli(utcMillis).toLocalDate(ZoneOffset.UTC)
}

fun localDateToUtcMillis(localDate: LocalDate): Long {
    return localDateToMillis(localDate = localDate, zoneId = ZoneOffset.UTC)
}

fun localDateToMillis(localDate: LocalDate, zoneId: ZoneId = ZoneId.systemDefault()): Long {
    return localDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
}

fun LocalDate.toLocalDateTime(time: LocalTime = LocalTime.MIDNIGHT): LocalDateTime {
    return this.atTime(time)
}