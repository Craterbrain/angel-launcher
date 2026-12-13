package vibes.launcher.angel.data

internal fun sortFavorites(favorites: List<AppModel>, savedOrder: List<String>): List<AppModel> {
    if (savedOrder.isEmpty()) return favorites

    return favorites.sortedWith { a, b ->
        val indexA = savedOrder.indexOf(a.packageName)
        val indexB = savedOrder.indexOf(b.packageName)
        when {
            indexA != -1 && indexB != -1 -> indexA.compareTo(indexB)
            indexA != -1 -> -1
            indexB != -1 -> 1
            else -> a.displayLabel.compareTo(b.displayLabel, ignoreCase = true)
        }
    }
}

internal fun groupAppsByInitial(apps: List<AppModel>): List<AppListItem> = buildList {
    var currentLetter = ""
    for (app in apps) {
        val firstChar = app.displayLabel.firstOrNull()?.uppercaseChar() ?: '#'
        val groupLetter = if (firstChar in 'A'..'Z') firstChar.toString() else "#"
        if (groupLetter != currentLetter) {
            currentLetter = groupLetter
            add(AppListItem.Header(currentLetter))
        }
        add(AppListItem.App(app))
    }
}

internal fun decodeFavoriteOrder(value: String?): List<String> =
    value?.split(",")?.filter { it.isNotBlank() }.orEmpty()

internal fun encodeFavoriteOrder(packages: List<String>): String = packages.joinToString(",")
