package com.svaga.archive

import java.util.Locale

internal object StorageFormat {

    fun size(bytes: Long): String {
        if (bytes < 0) return "—"

        return when {
            bytes >= 1073741824L ->
                String.format(
                    Locale.getDefault(),
                    "%.2f ГиБ",
                    bytes / 1073741824.0
                )

            bytes >= 1048576L ->
                String.format(
                    Locale.getDefault(),
                    "%.2f МиБ",
                    bytes / 1048576.0
                )

            bytes >= 1024L ->
                String.format(
                    Locale.getDefault(),
                    "%.2f КиБ",
                    bytes / 1024.0
                )

            else -> "$bytes Б"
        }
    }

    fun language(code: String): String =
        when (code.lowercase(Locale.ROOT)) {
            "ru", "rus" -> "Русский"
            "en", "eng" -> "Английский"
            "ja", "jp", "jpn" -> "Японский"
            "de" -> "Немецкий"
            "fr" -> "Французский"
            "es" -> "Испанский"
            "it" -> "Итальянский"
            "zh" -> "Китайский"
            "ko" -> "Корейский"
            "pt" -> "Португальский"
            "multi" -> "Многоязычный"
            "" -> "Не указан"
            else -> code.uppercase(Locale.ROOT)
        }
}
