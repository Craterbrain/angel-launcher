package vibes.launcher.angel.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vibes.launcher.angel.data.AppModel

class IconCacheKeyTest {

    private fun app(lastUpdateTime: Long = 1L) = AppModel(
        label = "Foo",
        packageName = "com.foo",
        isHidden = false,
        isPinned = false,
        activityName = "com.foo.MainActivity",
        lastUpdateTime = lastUpdateTime
    )

    @Test
    fun reloadedAppsCompareEqual() {
        // DiffUtil relies on this: two loads of an unchanged app must not count as a change
        assertEquals(app(), app())
    }

    @Test
    fun updatedAppGetsNewKey() {
        assertNotEquals(
            IconCacheManager.appIconKey(app(lastUpdateTime = 1L), null, 0, 96),
            IconCacheManager.appIconKey(app(lastUpdateTime = 2L), null, 0, 96)
        )
    }

    @Test
    fun keyStartsWithPackageSoItCanBeInvalidatedAlone() {
        val key = IconCacheManager.appIconKey(app(), "com.pack", 1, 96)
        assertTrue(key.startsWith("com.foo|"))
        // A package whose name extends this one must not share the prefix
        assertTrue(!key.startsWith("com.foo_bar|"))
    }

    @Test
    fun customIconAndPackAreDistinct() {
        val custom = app().copy(customIconPack = "com.pack", customIconDrawable = "foo")
        assertNotEquals(
            IconCacheManager.appIconKey(app(), "com.pack", 1, 96),
            IconCacheManager.appIconKey(custom, "com.pack", 1, 96)
        )
    }

    @Test
    fun underscoresInPackAndDrawableNamesDoNotCollide() {
        val first = app().copy(customIconPack = "com.pack_theme", customIconDrawable = "clock")
        val second = app().copy(customIconPack = "com.pack", customIconDrawable = "theme_clock")

        assertNotEquals(
            IconCacheManager.appIconKey(first, null, 0, 96),
            IconCacheManager.appIconKey(second, null, 0, 96)
        )
    }

    @Test
    fun anotherPaletteGetsNewKey() {
        // Dark mode or new wallpaper colours: icons drawn in the system palette must be drawn again
        assertNotEquals(
            IconCacheManager.appIconKey(app(), null, 0, 96, palette = "32|d6e3ff,f4789|1"),
            IconCacheManager.appIconKey(app(), null, 0, 96, palette = "16|d6e3ff,f4789|1")
        )
    }
}
