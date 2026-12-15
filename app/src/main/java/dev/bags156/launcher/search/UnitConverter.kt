package dev.bags156.launcher.search

/**
 * Unit conversions typed into search: "135 f in c", "5 km to mi", "16 oz", "2.5 cups in ml".
 * With no target unit it shows the most useful conversions for that kind of unit.
 */
object UnitConverter {
    enum class Kind { LENGTH, MASS, VOLUME, TEMPERATURE, SPEED, AREA, DATA, TIME }

    data class Measure(val symbol: String, val name: String, val kind: Kind, val factor: Double, val aliases: List<String>)

    data class Conversion(val value: Double, val from: Measure, val results: List<Pair<Measure, Double>>) {
        val headline: Pair<Measure, Double> get() = results.first()
    }

    private val units: List<Measure> = listOf(
        // Length, metres
        Measure("mm", "millimetres", Kind.LENGTH, 0.001, listOf("millimeter", "millimeters", "millimetre", "millimetres")),
        Measure("cm", "centimetres", Kind.LENGTH, 0.01, listOf("centimeter", "centimeters", "centimetre", "centimetres")),
        Measure("m", "metres", Kind.LENGTH, 1.0, listOf("meter", "meters", "metre", "metres")),
        Measure("km", "kilometres", Kind.LENGTH, 1000.0, listOf("kilometer", "kilometers", "kilometre", "kilometres", "kms")),
        Measure("in", "inches", Kind.LENGTH, 0.0254, listOf("inch", "inches", "\"")),
        Measure("ft", "feet", Kind.LENGTH, 0.3048, listOf("foot", "feet", "'")),
        Measure("yd", "yards", Kind.LENGTH, 0.9144, listOf("yard", "yards")),
        Measure("mi", "miles", Kind.LENGTH, 1609.344, listOf("mile", "miles")),
        // Mass, grams
        Measure("mg", "milligrams", Kind.MASS, 0.001, listOf("milligram", "milligrams")),
        Measure("g", "grams", Kind.MASS, 1.0, listOf("gram", "grams", "gr")),
        Measure("kg", "kilograms", Kind.MASS, 1000.0, listOf("kilogram", "kilograms", "kilo", "kilos", "kgs")),
        Measure("oz", "ounces", Kind.MASS, 28.349523125, listOf("ounce", "ounces")),
        Measure("lb", "pounds", Kind.MASS, 453.59237, listOf("lbs", "pound", "pounds")),
        Measure("st", "stone", Kind.MASS, 6350.29318, listOf("stone", "stones")),
        // Volume, millilitres (US customary)
        Measure("ml", "millilitres", Kind.VOLUME, 1.0, listOf("milliliter", "milliliters", "millilitre", "millilitres")),
        Measure("l", "litres", Kind.VOLUME, 1000.0, listOf("liter", "liters", "litre", "litres", "ltr")),
        Measure("tsp", "teaspoons", Kind.VOLUME, 4.92892159375, listOf("teaspoon", "teaspoons")),
        Measure("tbsp", "tablespoons", Kind.VOLUME, 14.78676478125, listOf("tablespoon", "tablespoons", "tbs")),
        Measure("fl oz", "fluid ounces", Kind.VOLUME, 29.5735295625, listOf("floz", "fl.oz", "fluid ounce", "fluid ounces")),
        Measure("cup", "cups", Kind.VOLUME, 236.5882365, listOf("cups", "c.")),
        Measure("pt", "pints", Kind.VOLUME, 473.176473, listOf("pint", "pints")),
        Measure("qt", "quarts", Kind.VOLUME, 946.352946, listOf("quart", "quarts")),
        Measure("gal", "gallons", Kind.VOLUME, 3785.411784, listOf("gallon", "gallons")),
        // Temperature, handled separately
        Measure("°C", "Celsius", Kind.TEMPERATURE, 1.0, listOf("c", "celsius", "°c", "degc", "centigrade")),
        Measure("°F", "Fahrenheit", Kind.TEMPERATURE, 1.0, listOf("f", "fahrenheit", "°f", "degf")),
        Measure("K", "kelvin", Kind.TEMPERATURE, 1.0, listOf("k", "kelvin")),
        // Speed, metres per second
        Measure("km/h", "kilometres per hour", Kind.SPEED, 1 / 3.6, listOf("kmh", "kph", "kmph", "km/hr")),
        Measure("mph", "miles per hour", Kind.SPEED, 0.44704, listOf("mi/h", "miph")),
        Measure("m/s", "metres per second", Kind.SPEED, 1.0, listOf("mps")),
        Measure("kn", "knots", Kind.SPEED, 0.514444, listOf("knot", "knots", "kt", "kts")),
        // Area, square metres
        Measure("m²", "square metres", Kind.AREA, 1.0, listOf("m2", "sqm", "sq m", "square meter", "square meters", "square metres")),
        Measure("ft²", "square feet", Kind.AREA, 0.09290304, listOf("ft2", "sqft", "sq ft", "square foot", "square feet")),
        Measure("km²", "square kilometres", Kind.AREA, 1e6, listOf("km2", "sqkm", "sq km")),
        Measure("mi²", "square miles", Kind.AREA, 2589988.110336, listOf("mi2", "sqmi", "sq mi", "square mile", "square miles")),
        Measure("acre", "acres", Kind.AREA, 4046.8564224, listOf("acres", "ac")),
        Measure("ha", "hectares", Kind.AREA, 10000.0, listOf("hectare", "hectares")),
        // Data, bytes (decimal)
        Measure("B", "bytes", Kind.DATA, 1.0, listOf("b", "byte", "bytes")),
        Measure("KB", "kilobytes", Kind.DATA, 1e3, listOf("kb", "kilobyte", "kilobytes")),
        Measure("MB", "megabytes", Kind.DATA, 1e6, listOf("mb", "megabyte", "megabytes")),
        Measure("GB", "gigabytes", Kind.DATA, 1e9, listOf("gb", "gigabyte", "gigabytes")),
        Measure("TB", "terabytes", Kind.DATA, 1e12, listOf("tb", "terabyte", "terabytes")),
        // Time, seconds
        Measure("s", "seconds", Kind.TIME, 1.0, listOf("sec", "secs", "second", "seconds")),
        Measure("min", "minutes", Kind.TIME, 60.0, listOf("mins", "minute", "minutes")),
        Measure("h", "hours", Kind.TIME, 3600.0, listOf("hr", "hrs", "hour", "hours")),
        Measure("day", "days", Kind.TIME, 86400.0, listOf("days", "d")),
        Measure("wk", "weeks", Kind.TIME, 604800.0, listOf("week", "weeks")),
    )

    private val lookup: Map<String, Measure> = buildMap {
        units.forEach { u ->
            put(u.symbol.lowercase(), u)
            u.aliases.forEach { put(it.lowercase(), u) }
        }
    }

    /** The conversions shown when no target unit is typed. */
    private val defaults: Map<String, List<String>> = mapOf(
        "mm" to listOf("in"), "cm" to listOf("in", "ft"), "m" to listOf("ft", "yd"), "km" to listOf("mi"),
        "in" to listOf("cm", "mm"), "ft" to listOf("m", "cm"), "yd" to listOf("m"), "mi" to listOf("km"),
        "mg" to listOf("g"), "g" to listOf("oz"), "kg" to listOf("lb", "st"), "oz" to listOf("g"), "lb" to listOf("kg"),
        "st" to listOf("kg", "lb"),
        "ml" to listOf("fl oz", "cup"), "l" to listOf("gal", "qt"), "tsp" to listOf("ml"), "tbsp" to listOf("ml", "tsp"),
        "fl oz" to listOf("ml"), "cup" to listOf("ml", "fl oz"), "pt" to listOf("ml", "l"), "qt" to listOf("l"),
        "gal" to listOf("l"),
        "°C" to listOf("°F", "K"), "°F" to listOf("°C", "K"), "K" to listOf("°C", "°F"),
        "km/h" to listOf("mph"), "mph" to listOf("km/h"), "m/s" to listOf("km/h", "mph"), "kn" to listOf("km/h", "mph"),
        "m²" to listOf("ft²"), "ft²" to listOf("m²"), "km²" to listOf("mi²"), "mi²" to listOf("km²"), "acre" to listOf("ha", "ft²"),
        "ha" to listOf("acre"),
        "B" to listOf("KB"), "KB" to listOf("MB"), "MB" to listOf("GB", "KB"), "GB" to listOf("MB", "TB"), "TB" to listOf("GB"),
        "s" to listOf("min"), "min" to listOf("h", "s"), "h" to listOf("min", "day"), "day" to listOf("h", "wk"),
        "wk" to listOf("day"),
    )

    private val pattern = Regex(
        """^\s*(-?[0-9][0-9,]*(?:\.[0-9]+)?|-?\.[0-9]+)\s*([a-z°'"²./ ]+?)\s*(?:(?:to|in|into|as|->|=)\s*([a-z°'"²./ ]+?))?\s*$""",
        RegexOption.IGNORE_CASE
    )

    fun unitFor(text: String): Measure? = lookup[text.trim().lowercase().replace(Regex("\\s+"), " ")]

    fun convert(input: String): Conversion? {
        val m = pattern.find(input) ?: return null
        val value = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        val fromText = m.groupValues[2].trim()
        val from = unitFor(fromText) ?: return null
        // A lone "c", "d", "b" etc. right after a number is too ambiguous unless a target is given.
        val toText = m.groupValues[3].trim()
        if (toText.isEmpty() && fromText.length == 1 && fromText.lowercase() in listOf("c", "d", "b", "s", "h", "k", "g", "l", "m")) {
            if (fromText.lowercase() !in listOf("c", "f", "k")) return null
        }
        val targets: List<Measure> = if (toText.isNotEmpty()) {
            val to = unitFor(toText) ?: return null
            if (to.kind != from.kind || to == from) return null
            listOf(to)
        } else {
            defaults[from.symbol].orEmpty().mapNotNull { sym -> units.firstOrNull { it.symbol == sym } }
        }
        if (targets.isEmpty()) return null
        return Conversion(value, from, targets.map { it to convertValue(value, from, it) })
    }

    fun convertValue(value: Double, from: Measure, to: Measure): Double {
        if (from.kind == Kind.TEMPERATURE) {
            val c = when (from.symbol) {
                "°F" -> (value - 32) * 5 / 9
                "K" -> value - 273.15
                else -> value
            }
            return when (to.symbol) {
                "°F" -> c * 9 / 5 + 32
                "K" -> c + 273.15
                else -> c
            }
        }
        return value * from.factor / to.factor
    }

    fun format(v: Double): String {
        val abs = kotlin.math.abs(v)
        val rounded = when {
            abs >= 1000 -> String.format(java.util.Locale.US, "%,.0f", v)
            abs >= 100 -> String.format(java.util.Locale.US, "%.1f", v)
            abs >= 1 -> String.format(java.util.Locale.US, "%.2f", v)
            abs == 0.0 -> "0"
            else -> String.format(java.util.Locale.US, "%.4g", v)
        }
        return if (rounded.contains('.') && !rounded.contains('e')) rounded.trimEnd('0').trimEnd('.') else rounded
    }
}
