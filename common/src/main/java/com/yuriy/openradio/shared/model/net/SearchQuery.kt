/*
 * Copyright 2026 Libre Radio contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.yuriy.openradio.shared.model.net

import java.util.Locale

/**
 * Search text with optional limits: a country, a genre (tag) and a page offset. All of them travel inside
 * the plain query string, the only search parameter of the media session, so every combination is its own
 * cache key of the service and the catalog applies the limits itself (over the whole result, every page).
 */
data class SearchQuery(
    val text: String,
    val countryCode: String? = null,
    val genre: String? = null,
    val offset: Int = 0,
    /** Not null: random stations in the limits; a new value each time, so the service does not repeat its cache. */
    val random: String? = null
) {

    fun encode(): String {
        if (countryCode == null && genre == null && offset == 0 && random == null) {
            return text
        }
        val sb = StringBuilder(MARK)
        countryCode?.let { sb.append(KEY_COUNTRY).append(it.uppercase(Locale.ROOT)).append(MARK) }
        genre?.let { sb.append(KEY_GENRE).append(it.replace(MARK, " ")).append(MARK) }
        if (offset > 0) {
            sb.append(KEY_OFFSET).append(offset).append(MARK)
        }
        random?.let { sb.append(KEY_RANDOM).append(it.replace(MARK, " ")).append(MARK) }
        return sb.append(MARK).append(text).toString()
    }

    companion object {

        private const val MARK = "\u0001"
        private const val KEY_COUNTRY = "country:"
        private const val KEY_GENRE = "genre:"
        private const val KEY_OFFSET = "offset:"
        private const val KEY_RANDOM = "random:"

        fun decode(value: String): SearchQuery {
            if (value.startsWith(MARK).not()) {
                return SearchQuery(value)
            }
            // MARK key:value MARK key:value MARK MARK text
            val end = value.indexOf(MARK + MARK)
            if (end < 0) {
                return SearchQuery(value)
            }
            var country: String? = null
            var genre: String? = null
            var offset = 0
            var random: String? = null
            for (part in value.substring(MARK.length, end).split(MARK)) {
                when {
                    part.startsWith(KEY_COUNTRY) -> country = part.substring(KEY_COUNTRY.length).ifEmpty { null }
                    part.startsWith(KEY_GENRE) -> genre = part.substring(KEY_GENRE.length).ifEmpty { null }
                    part.startsWith(KEY_OFFSET) -> offset = part.substring(KEY_OFFSET.length).toIntOrNull() ?: 0
                    part.startsWith(KEY_RANDOM) -> random = part.substring(KEY_RANDOM.length)
                }
            }
            return SearchQuery(value.substring(end + 2 * MARK.length), country, genre, offset, random)
        }
    }
}
