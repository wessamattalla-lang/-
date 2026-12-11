package com.example.data

import com.example.model.SatChannel
import com.example.model.SatelliteCatalog
import com.example.model.SatelliteTarget

object UpdatedChannelDatabase {

    const val RELEASE_DATE_LABEL = "2026-12-11"
    const val RELEASE_DATE_AR = "11-12-2026 (أحدث نسخة)"

    /**
     * Returns an up-to-date channel pack dated [RELEASE_DATE_LABEL] for one or multiple selected satellites.
     */
    fun buildUpdatedChannelsForSatellites(selectedSatelliteIds: Set<String>): List<SatChannel> {
        val targetIds = if (selectedSatelliteIds.isEmpty()) setOf("nilesat") else selectedSatelliteIds
        val merged = mutableListOf<SatChannel>()
        SatelliteCatalog.satellites.forEach { sat ->
            if (sat.id in targetIds) {
                merged.addAll(channelsForSatellite(sat))
            }
        }
        return merged.take(400).mapIndexed { idx, ch ->
            ch.copy(number = (idx + 1).toLong())
        }
    }

    private fun channelsForSatellite(sat: SatelliteTarget): List<SatChannel> {
        val sName = sat.nameEn
        return when (sat.id) {
            "nilesat" -> listOf(
                SatChannel(1, "Al Quran Al Kareem", 12149, "H", 27500, "ديني", favorite = true, satelliteName = sName),
                SatChannel(2, "Al Sunnah Al Nabawiya", 12149, "H", 27500, "ديني", favorite = true, satelliteName = sName),
                SatChannel(3, "Al Majd Quran", 12054, "V", 27500, "ديني", favorite = true, satelliteName = sName),
                SatChannel(4, "MBC 1 HD", 11470, "V", 27500, "عام", favorite = true, satelliteName = sName),
                SatChannel(5, "MBC Masr HD", 12015, "V", 27500, "عام", favorite = true, satelliteName = sName),
                SatChannel(6, "MBC Masr 2 HD", 11823, "V", 27500, "عام", favorite = true, satelliteName = sName),
                SatChannel(7, "MBC 2 HD", 11470, "V", 27500, "أفلام", favorite = true, satelliteName = sName),
                SatChannel(8, "MBC Action HD", 11470, "V", 27500, "أفلام", favorite = false, satelliteName = sName),
                SatChannel(9, "MBC Drama HD", 11470, "V", 27500, "مسلسلات", favorite = false, satelliteName = sName),
                SatChannel(10, "ON E HD", 11861, "V", 27500, "عام", favorite = true, satelliteName = sName),
                SatChannel(11, "ON Drama HD", 11861, "V", 27500, "مسلسلات", favorite = false, satelliteName = sName),
                SatChannel(12, "DMC HD", 12092, "V", 27500, "عام", favorite = true, satelliteName = sName),
                SatChannel(13, "DMC Drama HD", 12092, "V", 27500, "مسلسلات", favorite = false, satelliteName = sName),
                SatChannel(14, "CBC HD", 11785, "V", 27500, "عام", favorite = false, satelliteName = sName),
                SatChannel(15, "CBC Drama HD", 11785, "V", 27500, "مسلسلات", favorite = false, satelliteName = sName),
                SatChannel(16, "Al Hayah HD", 12207, "V", 27500, "عام", favorite = false, satelliteName = sName),
                SatChannel(17, "Al Nahar HD", 11785, "V", 27500, "عام", favorite = false, satelliteName = sName),
                SatChannel(18, "Sada El Balad HD", 11823, "V", 27500, "عام", favorite = false, satelliteName = sName),
                SatChannel(19, "Al Kahera Wal Nas", 11765, "H", 27500, "عام", favorite = false, satelliteName = sName),
                SatChannel(20, "OnTime Sports 1 HD", 11861, "V", 27500, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(21, "OnTime Sports 2 HD", 11861, "V", 27500, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(22, "Al Ahly TV HD", 12341, "H", 27500, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(23, "Zamalek TV HD", 11449, "H", 27500, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(24, "Rotana Cinema Egypt", 12226, "H", 27500, "أفلام", favorite = false, satelliteName = sName),
                SatChannel(25, "Rotana Classic", 12226, "H", 27500, "أفلام", favorite = false, satelliteName = sName),
                SatChannel(26, "Al Jazeera HD", 10971, "V", 27500, "أخبار", favorite = false, satelliteName = sName),
                SatChannel(27, "Al Arabiya HD", 11747, "V", 27500, "أخبار", favorite = false, satelliteName = sName),
                SatChannel(28, "Al Hadath HD", 11747, "V", 27500, "أخبار", favorite = false, satelliteName = sName),
                SatChannel(29, "Spacetoon", 11785, "V", 27500, "أطفال", favorite = false, satelliteName = sName),
                SatChannel(30, "CN Arabic", 11277, "V", 27500, "أطفال", favorite = false, satelliteName = sName),
                SatChannel(31, "National Geographic AD", 11411, "H", 30000, "وثائقي", favorite = true, satelliteName = sName),
                SatChannel(32, "Zee Alwan", 11938, "V", 27500, "مسلسلات", favorite = false, satelliteName = sName)
            )
            "eutelsat7w", "eutelsat8w" -> listOf(
                SatChannel(1, "Mix Bel Araby", 11938, "V", 27500, "أفلام", favorite = true, satelliteName = sName),
                SatChannel(2, "Mix Hollywood", 11938, "V", 27500, "أفلام", favorite = true, satelliteName = sName),
                SatChannel(3, "Al Ghad TV", 10795, "V", 27500, "أخبار", favorite = false, satelliteName = sName),
                SatChannel(4, "Asharq News", 12322, "V", 30000, "أخبار", favorite = false, satelliteName = sName),
                SatChannel(5, "beIN Sports News", 12604, "H", 27500, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(6, "beIN Sports Xtra 1", 12604, "H", 27500, "رياضة", favorite = true, satelliteName = sName)
            )
            "amos4w" -> listOf(
                SatChannel(1, "Sport 1 HD", 11030, "V", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(2, "Sport 2 HD", 11030, "V", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(3, "Sport 3 HD", 10842, "V", 30000, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(4, "Sport 4 HD", 10842, "V", 30000, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(5, "5 Sport HD", 10806, "V", 30000, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(6, "5 Plus HD", 10972, "V", 30000, "رياضة", favorite = false, scrambled = true, satelliteName = sName),
                SatChannel(7, "Kan 11 HD", 11095, "H", 11500, "عام", favorite = false, satelliteName = sName)
            )
            "badr" -> listOf(
                SatChannel(1, "Saudi Quran HD", 12149, "H", 27500, "ديني", favorite = true, satelliteName = sName),
                SatChannel(2, "SSC 1 HD", 12418, "H", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(3, "SSC Extra 1 HD", 12418, "H", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(4, "Abu Dhabi Sports 1 HD", 11804, "H", 27500, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(5, "Dubai Sports 1 HD", 12130, "V", 30000, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(6, "MBC 1 Badr HD", 11270, "V", 27500, "عام", favorite = false, satelliteName = sName)
            )
            "eshailsat" -> listOf(
                SatChannel(1, "beIN Sports HD 1", 11013, "H", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(2, "beIN Sports HD 2", 11013, "H", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(3, "beIN Sports Premium 1", 11054, "H", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(4, "Alkass One HD", 10770, "H", 27500, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(5, "Alkass Two HD", 10770, "H", 27500, "رياضة", favorite = false, satelliteName = sName)
            )
            "hotbird" -> listOf(
                SatChannel(1, "Canal+ Sport 1 PL", 11278, "V", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(2, "Eleven Sports 1 HD", 11488, "H", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(3, "Polsat Sport Premium 1", 11117, "V", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(4, "Eurosport 1 HD", 11278, "V", 27500, "رياضة", favorite = false, scrambled = true, satelliteName = sName),
                SatChannel(5, "Rai 1 HD", 11766, "V", 29900, "عام", favorite = false, satelliteName = sName),
                SatChannel(6, "Rai Sport HD", 11804, "V", 27500, "رياضة", favorite = false, satelliteName = sName),
                SatChannel(7, "TVP Sport HD", 11449, "H", 27500, "رياضة", favorite = false, scrambled = true, satelliteName = sName)
            )
            "astra19" -> listOf(
                SatChannel(1, "Sky Sport Bundesliga 1", 12032, "H", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(2, "DAZN 1 Bar HD", 11171, "H", 22000, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(3, "ZDF HD", 11362, "H", 22000, "عام", favorite = false, satelliteName = sName),
                SatChannel(4, "Das Erste HD", 11494, "H", 22000, "عام", favorite = false, satelliteName = sName),
                SatChannel(5, "Eurosport 1 DE", 12226, "H", 27500, "رياضة", favorite = false, satelliteName = sName)
            )
            "turksat" -> listOf(
                SatChannel(1, "TRT 1 HD", 11794, "V", 30000, "عام", favorite = true, satelliteName = sName),
                SatChannel(2, "TRT Spor HD", 11958, "V", 27500, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(3, "A Spor HD", 12054, "H", 27500, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(4, "TV 8.5 HD", 12356, "H", 7100, "رياضة", favorite = false, satelliteName = sName),
                SatChannel(5, "ATV HD", 12054, "H", 27500, "عام", favorite = false, satelliteName = sName)
            )
            "yahsat" -> listOf(
                SatChannel(1, "Varzish TV HD", 11785, "H", 27500, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(2, "Football HD", 11785, "H", 27500, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(3, "Gem Sport HD", 12015, "H", 27500, "رياضة", favorite = false, satelliteName = sName),
                SatChannel(4, "Rotana Cinema Yahsat", 11843, "V", 27500, "أفلام", favorite = false, satelliteName = sName)
            )
            "bulgariasat" -> listOf(
                SatChannel(1, "Arena Sport 1 HD", 12380, "H", 30000, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(2, "Arena Sport 2 HD", 12380, "H", 30000, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(3, "Diema Sport HD", 12303, "H", 30000, "رياضة", favorite = false, scrambled = true, satelliteName = sName)
            )
            "eutelsat16e" -> listOf(
                SatChannel(1, "Arena Sport 1 HR", 11554, "V", 30000, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(2, "Sport Klub 1 HD", 11221, "H", 30000, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(3, "SuperSport 1 AL", 10845, "H", 30000, "رياضة", favorite = false, scrambled = true, satelliteName = sName)
            )
            "thor" -> listOf(
                SatChannel(1, "Digi Sport 1 RO", 11823, "H", 30000, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(2, "Prima Sport 1 HD", 12034, "V", 30000, "رياضة", favorite = false, scrambled = true, satelliteName = sName)
            )
            "azerspace" -> listOf(
                SatChannel(1, "CBC Sport HD", 11175, "H", 30000, "رياضة", favorite = true, satelliteName = sName),
                SatChannel(2, "Idman TV HD", 11175, "H", 30000, "رياضة", favorite = true, satelliteName = sName)
            )
            "hispasat30w" -> listOf(
                SatChannel(1, "Sport TV 1 HD", 12130, "H", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName),
                SatChannel(2, "Eleven Sports 1 PT", 12398, "H", 27500, "رياضة", favorite = true, scrambled = true, satelliteName = sName)
            )
            else -> {
                val freq = sat.sampleTp.substringBefore(" ").toLongOrNull() ?: 11747L
                val pol = if (sat.sampleTp.contains(" H ")) "H" else "V"
                val sr = sat.sampleTp.substringAfterLast(" ").toLongOrNull() ?: 27500L
                listOf(
                    SatChannel(1, "${sat.nameEn.substringBefore(" ")} Sport HD", freq, pol, sr, "رياضة", favorite = true, satelliteName = sName),
                    SatChannel(2, "${sat.nameEn.substringBefore(" ")} Info TV", freq, pol, sr, "عام", favorite = false, satelliteName = sName)
                )
            }
        }
    }
}
