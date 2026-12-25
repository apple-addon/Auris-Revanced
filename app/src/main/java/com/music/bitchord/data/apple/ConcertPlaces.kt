package com.music.bitchord.data.apple

import android.content.Context
import android.location.Geocoder
import android.telephony.TelephonyManager
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A town concerts are looked for in. Apple knows it by the four letters of its [hash]. */
data class ConcertCity(val name: String, val hash: String, val country: String = "", val hindi: String? = null, val urdu: String? = null) {
    fun nameIn(language: String): String = when (language) {
        "hi" -> hindi ?: name
        "ur" -> urdu ?: name
        else -> name
    }
}

/** Where concerts are looked for: the towns offered, any other by its name, and the one chosen last. */
object ConcertPlaces {
    private const val LETTERS = "0123456789bcdefghjkmnpqrstuvwxyz"

    /** The square of about 20 by 40 km a place lies in, as Apple's concert pages want it. */
    fun hash(latitude: Double, longitude: Double, length: Int = 4): String {
        val lat = doubleArrayOf(-90.0, 90.0)
        val lng = doubleArrayOf(-180.0, 180.0)
        return buildString {
            var bits = 0
            var value = 0
            var east = true
            while (this.length < length) {
                val (range, at) = if (east) lng to longitude else lat to latitude
                val middle = (range[0] + range[1]) / 2
                value = value shl 1
                if (at >= middle) {
                    value = value or 1
                    range[0] = middle
                } else {
                    range[1] = middle
                }
                east = !east
                if (++bits == 5) {
                    append(LETTERS[value])
                    bits = 0
                    value = 0
                }
            }
        }
    }

    private fun city(country: String, name: String, lat: Double, lng: Double, hindi: String? = null, urdu: String? = null) =
        ConcertCity(name, hash(lat, lng), country, hindi, urdu)

    val CITIES: List<ConcertCity> = listOf(
        city("IN", "Mumbai", 19.0760, 72.8777, "मुंबई", "ممبئی"),
        city("IN", "Delhi", 28.6139, 77.2090, "दिल्ली", "دہلی"),
        city("IN", "Bengaluru", 12.9716, 77.5946, "बेंगलुरु", "بنگلورو"),
        city("IN", "Hyderabad", 17.3850, 78.4867, "हैदराबाद", "حیدرآباد"),
        city("IN", "Chennai", 13.0827, 80.2707, "चेन्नई", "چنئی"),
        city("IN", "Kolkata", 22.5726, 88.3639, "कोलकाता", "کولکاتا"),
        city("IN", "Pune", 18.5204, 73.8567, "पुणे", "پونے"),
        city("IN", "Ahmedabad", 23.0225, 72.5714, "अहमदाबाद", "احمد آباد"),
        city("IN", "Jaipur", 26.9124, 75.7873, "जयपुर", "جے پور"),
        city("IN", "Lucknow", 26.8467, 80.9462, "लखनऊ", "لکھنؤ"),
        city("IN", "Chandigarh", 30.7333, 76.7794, "चंडीगढ़", "چنڈی گڑھ"),
        city("IN", "Kochi", 9.9312, 76.2673, "कोच्चि", "کوچی"),
        city("IN", "Indore", 22.7196, 75.8577, "इंदौर", "اندور"),
        city("IN", "Guwahati", 26.1445, 91.7362, "गुवाहाटी", "گوہاٹی"),
        city("PK", "Karachi", 24.8607, 67.0011, "कराची", "کراچی"),
        city("PK", "Lahore", 31.5204, 74.3587, "लाहौर", "لاہور"),
        city("PK", "Islamabad", 33.6844, 73.0479, "इस्लामाबाद", "اسلام آباد"),
        city("BD", "Dhaka", 23.8103, 90.4125, "ढाका", "ڈھاکہ"),
        city("AE", "Dubai", 25.2048, 55.2708, "दुबई", "دبئی"),
        city("AE", "Abu Dhabi", 24.4539, 54.3773, "अबू धाबी", "ابوظہبی"),
        city("SG", "Singapore", 1.3521, 103.8198, "सिंगापुर", "سنگاپور"),
        city("GB", "London", 51.5074, -0.1278, "लंदन", "لندن"),
        city("GB", "Manchester", 53.4808, -2.2426), city("GB", "Birmingham", 52.4862, -1.8904), city("GB", "Glasgow", 55.8642, -4.2518),
        city("US", "New York", 40.7128, -74.0060, "न्यूयॉर्क", "نیویارک"),
        city("US", "Los Angeles", 34.0522, -118.2437), city("US", "Chicago", 41.8781, -87.6298), city("US", "San Francisco", 37.7749, -122.4194),
        city("US", "Houston", 29.7604, -95.3698), city("US", "Atlanta", 33.7490, -84.3880), city("US", "Miami", 25.7617, -80.1918),
        city("US", "Seattle", 47.6062, -122.3321), city("US", "Boston", 42.3601, -71.0589), city("US", "Austin", 30.2672, -97.7431),
        city("US", "Nashville", 36.1627, -86.7816), city("US", "Las Vegas", 36.1699, -115.1398),
        city("CA", "Toronto", 43.6532, -79.3832, "टोरंटो", "ٹورنٹو"), city("CA", "Vancouver", 49.2827, -123.1207), city("CA", "Montreal", 45.5019, -73.5674),
        city("AU", "Sydney", -33.8688, 151.2093, "सिडनी", "سڈنی"), city("AU", "Melbourne", -37.8136, 144.9631, "मेलबर्न", "میلبورن"),
        city("DE", "Berlin", 52.5200, 13.4050), city("DE", "Munich", 48.1351, 11.5820), city("DE", "Hamburg", 53.5511, 9.9937),
        city("FR", "Paris", 48.8566, 2.3522, "पेरिस", "پیرس"), city("ES", "Madrid", 40.4168, -3.7038), city("IT", "Milan", 45.4642, 9.1900),
        city("NL", "Amsterdam", 52.3676, 4.9041), city("JP", "Tokyo", 35.6762, 139.6503, "टोक्यो", "ٹوکیو"), city("BR", "São Paulo", -23.5505, -46.6333),
        city("MX", "Mexico City", 19.4326, -99.1332),
    )

    /** The towns of [country], or one of each when it has none here. */
    fun offered(country: String): List<ConcertCity> =
        CITIES.filter { it.country == country.uppercase(Locale.ROOT) }.ifEmpty { CITIES.distinctBy { it.country } }

    /** Those whose name, in any of the app's languages, begins with [typed]. */
    fun matching(typed: String): List<ConcertCity> {
        val wanted = ApplePageNames.plain(typed).takeIf { it.isNotEmpty() } ?: return emptyList()
        return CITIES.filter { city -> listOfNotNull(city.name, city.hindi, city.urdu).any { ApplePageNames.plain(it).startsWith(wanted) } }.take(6)
    }

    /** Where the phone is registered, without asking for its location. */
    fun country(context: Context): String =
        context.getSystemService(TelephonyManager::class.java)?.networkCountryIso?.takeIf { it.isNotBlank() }
            ?: context.resources.configuration.locales[0].country

    /** Places called [name] anywhere, from Android's own address book of the world. */
    suspend fun search(context: Context, name: String): List<ConcertCity> = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext emptyList()
        @Suppress("DEPRECATION")
        val found = runCatching { Geocoder(context, context.resources.configuration.locales[0]).getFromLocationName(name, 5) }.getOrNull().orEmpty()
        found.filter { it.hasLatitude() && it.hasLongitude() }.map { place ->
            val parts = listOfNotNull(place.locality ?: place.subAdminArea ?: place.featureName, place.adminArea, place.countryName)
            ConcertCity(parts.distinct().joinToString(", "), hash(place.latitude, place.longitude), place.countryCode.orEmpty())
        }.filter { it.name.isNotBlank() }.distinctBy { it.name }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("concerts", Context.MODE_PRIVATE)

    fun last(context: Context): ConcertCity? = prefs(context).run {
        val hash = getString("hash", null) ?: return null
        CITIES.firstOrNull { it.hash == hash && it.name == getString("name", null) } ?: ConcertCity(getString("name", null).orEmpty(), hash)
    }

    fun choose(context: Context, city: ConcertCity) = prefs(context).edit().putString("name", city.name).putString("hash", city.hash).apply()

    /** The town of [hash]: the one chosen when it is that, else a known one. */
    fun named(context: Context, hash: String): ConcertCity? = last(context)?.takeIf { it.hash == hash } ?: CITIES.firstOrNull { it.hash == hash }
}
