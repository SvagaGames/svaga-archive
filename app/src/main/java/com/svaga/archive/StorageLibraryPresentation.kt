package com.svaga.archive

internal object StorageLibraryPresentation {

    fun qualityLabel(flag: String): String =
        when (flag) {
            "bad_dump" -> "Возможный дефект дампа"
            "overdump" -> "Избыточный дамп"
            "alternate" -> "Альтернативная версия"
            "good_dump_marker" -> "Отметка хорошего дампа"
            "hack" -> "Модифицированная версия"
            else -> flag
        }

    fun statusLabel(status: String): String =
        when (status) {
            "active" -> "Доступен"
            "pending_registration" -> "Ожидает подключения"
            "quality_review" -> "Проверка качества"
            "archive_review" -> "Проверка архива"
            "identity_review" -> "Уточнение игры"
            "binding_proposal" -> "Проверка привязки"
            "unmatched" -> "Нет карточки каталога"
            else -> "На проверке"
        }

    fun languageLabel(languages: List<String>): String =
        languages
            .filter { it.isNotBlank() && it != "unknown" }
            .map(StorageFormat::language)
            .distinct()
            .joinToString(", ")
            .ifBlank { "Язык не определён" }

    fun sortedVersions(
        versions: List<StorageLibraryVersion>
    ): List<StorageLibraryVersion> =
        versions.sortedWith(
            compareBy<StorageLibraryVersion>(
                { !it.downloadEnabled },
                { !it.verified },
                { "bad_dump" in it.flags },
                {
                    when {
                        "ru" in it.languages -> 0
                        "en" in it.languages -> 1
                        "ja" in it.languages -> 2
                        else -> 3
                    }
                },
                { "overdump" in it.flags },
                { "alternate" in it.flags },
                { it.storageId },
            )
        )
}
