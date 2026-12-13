package vibes.launcher.angel.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppListOrderingTest {
    @Test
    fun favoritesWithoutSavedOrderKeepTheirIncomingOrder() {
        val favorites = listOf(app("com.z", "Zebra"), app("com.a", "Alpha"))

        assertEquals(favorites, sortFavorites(favorites, emptyList()))
        assertTrue(sortFavorites(emptyList(), listOf("com.z")).isEmpty())
    }

    @Test
    fun savedFavoritesComeFirstAndRemainingFavoritesSortByDisplayLabel() {
        val alpha = app("com.alpha", "Zulu", "alpha")
        val beta = app("com.beta", "Beta")
        val camera = app("com.camera", "Camera")
        val notes = app("com.notes", "Notes")
        val savedOrder = listOf("com.removed", notes.packageName, camera.packageName, notes.packageName)

        assertEquals(
            listOf(notes, camera, alpha, beta),
            sortFavorites(listOf(beta, camera, alpha, notes), savedOrder)
        )
    }

    @Test
    fun alphabetHeadersFollowDisplayLabelsAndKeepInputOrderWithinEachSection() {
        val unnamed = app("com.empty", "")
        val numeric = app("com.numeric", "7 Notes")
        val renamed = app("com.renamed", "Camera", "alpha")
        val blankAlias = app("com.blank", "Archive", " \t")
        val nonLatin = app("com.nonlatin", "天気")

        assertEquals(
            listOf(
                AppListItem.Header("#"), AppListItem.App(unnamed), AppListItem.App(numeric),
                AppListItem.Header("A"), AppListItem.App(renamed), AppListItem.App(blankAlias),
                AppListItem.Header("#"), AppListItem.App(nonLatin)
            ),
            groupAppsByInitial(listOf(unnamed, numeric, renamed, blankAlias, nonLatin))
        )
        assertTrue(groupAppsByInitial(emptyList()).isEmpty())
    }

    @Test
    fun favoriteOrderRoundTripsAsCommaSeparatedPackageNames() {
        val packages = listOf("com.z", "com.a_beta", "com.z")
        val encoded = encodeFavoriteOrder(packages)

        assertEquals("com.z,com.a_beta,com.z", encoded)
        assertEquals(packages, decodeFavoriteOrder(encoded))
        assertEquals(emptyList<String>(), decodeFavoriteOrder(encodeFavoriteOrder(emptyList())))
    }

    @Test
    fun missingSavedOrderAndBlankEntriesAreIgnored() {
        assertEquals(emptyList<String>(), decodeFavoriteOrder(null))
        assertEquals(listOf("com.z", "com.a"), decodeFavoriteOrder(",com.z,,  ,com.a,"))
    }

    private fun app(packageName: String, label: String, customLabel: String? = null) =
        AppModel(label, packageName, isHidden = false, isPinned = true, activityName = null, customLabel = customLabel)
}
