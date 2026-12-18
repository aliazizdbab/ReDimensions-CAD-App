package com.redimensions.cad.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

object UnitFormatter {

    fun mmToUnit(mm: Double, unit: MeasurementUnit): Double {
        return mm / unit.millimetersPerUnit
    }

    fun mm2ToUnit2(mm2: Double, unit: MeasurementUnit): Double {
        val factor = unit.millimetersPerUnit
        return mm2 / (factor * factor)
    }

    fun formatLength(
        mmValue: Double,
        unit: MeasurementUnit,
        decimalPlaces: Int = 2,
        imperialFormat: ImperialFormat = ImperialFormat.DECIMAL
    ): String {
        val safeDecimals = decimalPlaces.coerceIn(0, 4)
        if (unit.isImperial && imperialFormat != ImperialFormat.DECIMAL) {
            return formatImperial(mmValue, imperialFormat)
        }
        val converted = mmToUnit(mmValue, unit)
        val formatted = String.format(Locale.US, "%.${safeDecimals}f", converted)
        return "$formatted ${unit.symbol}"
    }

    fun formatArea(
        mm2Value: Double,
        unit: MeasurementUnit,
        decimalPlaces: Int = 2
    ): String {
        val safeDecimals = decimalPlaces.coerceIn(0, 4)
        val converted = mm2ToUnit2(mm2Value, unit)
        val formatted = String.format(Locale.US, "%.${safeDecimals}f", converted)
        return "$formatted ${unit.areaSymbol()}"
    }

    fun formatAngle(degrees: Double, decimalPlaces: Int = 1): String {
        val safeDecimals = decimalPlaces.coerceIn(0, 3)
        return String.format(Locale.US, "%.${safeDecimals}f°", degrees)
    }

    fun formatCoordinate(
        mmValue: Double,
        unit: MeasurementUnit,
        decimalPlaces: Int = 2
    ): String {
        val safeDecimals = decimalPlaces.coerceIn(0, 4)
        val converted = mmToUnit(mmValue, unit)
        return String.format(Locale.US, "%.${safeDecimals}f", converted)
    }

    private fun formatImperial(mmValue: Double, format: ImperialFormat): String {
        val sign = if (mmValue < 0) "-" else ""
        val totalInches = abs(mmValue) / MeasurementUnit.IN.millimetersPerUnit

        val denom = when (format) {
            ImperialFormat.FRACTION_16, ImperialFormat.FEET_INCHES_16 -> 16
            ImperialFormat.FRACTION_32, ImperialFormat.FEET_INCHES_32 -> 32
            ImperialFormat.FRACTION_64, ImperialFormat.FEET_INCHES_64 -> 64
            ImperialFormat.DECIMAL -> 16
        }

        val useFeetInches = format == ImperialFormat.FEET_INCHES_16 ||
            format == ImperialFormat.FEET_INCHES_32 ||
            format == ImperialFormat.FEET_INCHES_64

        val totalTicks = (totalInches * denom).roundToInt()
        val wholeInchesTotal = totalTicks / denom
        val remTicks = totalTicks % denom

        val fracPart = if (remTicks > 0) {
            val g = gcd(remTicks, denom)
            "${remTicks / g}/${denom / g}"
        } else {
            ""
        }

        if (!useFeetInches) {
            return when {
                wholeInchesTotal == 0 && fracPart.isNotEmpty() -> "$sign$fracPart\""
                fracPart.isNotEmpty() -> "$sign$wholeInchesTotal $fracPart\""
                else -> "$sign$wholeInchesTotal\""
            }
        }

        val feet = wholeInchesTotal / 12
        val inches = wholeInchesTotal % 12
        val inchStr = when {
            inches == 0 && fracPart.isNotEmpty() -> "$fracPart\""
            fracPart.isNotEmpty() -> "$inches $fracPart\""
            else -> "$inches\""
        }
        return if (feet > 0) {
            "$sign${feet}' $inchStr"
        } else {
            "$sign$inchStr"
        }
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = abs(a)
        var y = abs(b)
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return if (x == 0) 1 else x
    }
}
