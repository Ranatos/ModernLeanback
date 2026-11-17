package com.amazon.tv.leanbacklauncher.integrations

import android.content.Context
import android.net.Uri
import androidx.preference.PreferenceManager
import com.amazon.tv.leanbacklauncher.R
import org.json.JSONObject
import java.util.Locale

internal object OpenMeteo {
    private const val LOCATION_KEY = "open_meteo_location"

    data class Place(val query: String, val country: String, val label: String, val latitude: Double, val longitude: Double)

    data class Weather(
        val place: Place,
        val imperial: Boolean,
        val temperature: Double,
        val low: Double,
        val high: Double,
        val humidity: Int,
        val pressure: Double?,
        val wind: Double,
        val windDirection: Double,
        val code: Int,
        val isDay: Boolean,
    ) {
        private val condition = when (code) {
            0 -> R.string.weather_condition_clear
            1, 2 -> R.string.weather_condition_partly_cloudy
            3 -> R.string.weather_condition_cloudy
            45, 48 -> R.string.weather_condition_fog
            in 51..57 -> R.string.weather_condition_drizzle
            in 61..67, in 80..82 -> R.string.weather_condition_rain
            in 71..77, 85, 86 -> R.string.weather_condition_snow
            in 95..99 -> R.string.weather_condition_storm
            else -> R.string.weather_condition_unknown
        }

        fun description(context: Context): String = context.getString(condition)

        val icon: String
            get() {
                val id = when (condition) {
                    R.string.weather_condition_clear -> "01"
                    R.string.weather_condition_partly_cloudy -> "02"
                    R.string.weather_condition_cloudy -> "04"
                    R.string.weather_condition_fog -> "50"
                    R.string.weather_condition_drizzle -> "09"
                    R.string.weather_condition_rain -> "10"
                    R.string.weather_condition_snow -> "13"
                    R.string.weather_condition_storm -> "11"
                    else -> return ""
                }
                return id + if (isDay) "d" else "n"
            }
    }

    fun place(context: Context): Place? = try {
        val value = PreferenceManager.getDefaultSharedPreferences(context).getString(LOCATION_KEY, null)
        val json = value?.let(::JSONObject)
        json?.let { Place(it.getString("query"), it.getString("country"), it.getString("label"),
            it.getDouble("latitude"), it.getDouble("longitude")) }
    } catch (_: Exception) {
        null
    }

    fun save(context: Context, place: Place) {
        val value = JSONObject().put("query", place.query).put("country", place.country)
            .put("label", place.label).put("latitude", place.latitude).put("longitude", place.longitude)
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString(LOCATION_KEY, value.toString()).apply()
    }

    fun find(query: String, country: String): List<Place> {
        val uri = Uri.parse("https://geocoding-api.open-meteo.com/v1/search").buildUpon()
            .appendQueryParameter("name", query)
            .appendQueryParameter("countryCode", country)
            .appendQueryParameter("language", Locale.getDefault().language)
            .appendQueryParameter("count", "12")
            .build()
        val results = httpJson(uri.toString()).optJSONArray("results")
        if (results == null || results.length() == 0) {
            // Some countries' postal codes are missing from the city geocoder.
            return if (query.any(Char::isDigit)) postalLookup(query, country) else emptyList()
        }
        return (0 until results.length()).map { index ->
            val entry = results.getJSONObject(index)
            val label = listOf("name", "admin1", "country").mapNotNull {
                entry.optString(it).takeIf(String::isNotBlank)
            }.distinct().joinToString(", ")
            Place(query, country, label, entry.getDouble("latitude"), entry.getDouble("longitude"))
        }.distinctBy { it.label }
    }

    private fun postalLookup(query: String, country: String): List<Place> {
        val server = "https://api.zippopotam.us"
        val result = try {
            httpJson("$server/${country.lowercase(Locale.ROOT)}/${Uri.encode(query)}")
        } catch (error: HttpStatus) {
            if (error.status == 404) return emptyList() else throw error
        }
        val entries = result.optJSONArray("places") ?: return emptyList()
        return (0 until entries.length()).map { index ->
            val entry = entries.getJSONObject(index)
            val label = listOf(entry.getString("place name"), entry.optString("state"),
                Locale("", country).displayCountry).filter(String::isNotBlank).distinct().joinToString(", ")
            Place(query, country, label, entry.getDouble("latitude"), entry.getDouble("longitude"))
        }.distinctBy { it.label }
    }

    fun forecast(place: Place, imperial: Boolean): Weather {
        val current = "temperature_2m,relative_humidity_2m,wind_speed_10m,wind_direction_10m,is_day,weather_code"
        fun fetch(fields: String): JSONObject {
            val url = Uri.parse("https://api.open-meteo.com/v1/forecast").buildUpon()
                .appendQueryParameter("latitude", place.latitude.toString())
                .appendQueryParameter("longitude", place.longitude.toString())
                .appendQueryParameter("current", fields)
                .appendQueryParameter("daily", "temperature_2m_min,temperature_2m_max")
                .appendQueryParameter("temperature_unit", if (imperial) "fahrenheit" else "celsius")
                .appendQueryParameter("wind_speed_unit", if (imperial) "mph" else "ms")
                .appendQueryParameter("forecast_days", "1")
                .appendQueryParameter("timezone", "auto")
                .build()
            return httpJson(url.toString())
        }

        val response = try {
            fetch("$current,surface_pressure")
        } catch (error: HttpStatus) {
            // Some endpoints reject pressure measurements. Keep the rest of the forecast.
            if (error.status != 403) throw error
            fetch(current)
        }
        val now = response.getJSONObject("current")
        val daily = response.getJSONObject("daily")
        return Weather(place, imperial, now.getDouble("temperature_2m"),
            daily.getJSONArray("temperature_2m_min").getDouble(0),
            daily.getJSONArray("temperature_2m_max").getDouble(0),
            now.getInt("relative_humidity_2m"), now.optDouble("surface_pressure").takeIf(Double::isFinite),
            now.getDouble("wind_speed_10m"), now.getDouble("wind_direction_10m"),
            now.getInt("weather_code"), now.getInt("is_day") == 1)
    }
}
