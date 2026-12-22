package dev.bags156.launcher

import dev.bags156.launcher.data.ActionKind
import dev.bags156.launcher.data.AppsDisplay
import dev.bags156.launcher.data.Background
import dev.bags156.launcher.data.BackgroundKind
import dev.bags156.launcher.data.Block
import dev.bags156.launcher.data.BlockSize
import dev.bags156.launcher.data.BlockType
import dev.bags156.launcher.data.DRIVE_MODE_ID
import dev.bags156.launcher.data.Gesture
import dev.bags156.launcher.data.GestureAction
import dev.bags156.launcher.data.DrawerFavorites
import dev.bags156.launcher.data.Settings
import dev.bags156.launcher.data.DriveTile
import dev.bags156.launcher.data.IconShape
import dev.bags156.launcher.data.IconStyle
import dev.bags156.launcher.data.appIconCacheKey
import dev.bags156.launcher.data.ClockStyle
import dev.bags156.launcher.data.FrequentRow
import dev.bags156.launcher.data.Preset
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.Mode
import dev.bags156.launcher.data.ModePlace
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.data.TriggerKind
import dev.bags156.launcher.data.defaultModes
import dev.bags156.launcher.data.followMovedApps
import dev.bags156.launcher.data.launcherDataFromJson
import dev.bags156.launcher.data.toJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class DataTest {
    @Test fun driveShortcutsAndAndroidAutoChoiceSurviveBackup() {
        val settings = Settings(driveAndroidAuto = false, driveApps = mapOf(DriveTile.MAPS to "maps/Main#0"))
        val backup = LauncherData(settings = settings).toJson()
        assertEquals(settings, launcherDataFromJson(JSONObject(backup.toString())).settings)
        val old = backup.optJSONObject("settings")!!
        old.remove("driveAndroidAuto")
        old.remove("driveApps")
        val restored = launcherDataFromJson(backup).settings
        assertTrue(restored.driveAndroidAuto)
        assertTrue(restored.driveApps.isEmpty())
    }

    @Test fun roundTripKeepsEverything() {
        val modes = defaultModes().toMutableList()
        modes[0] = modes[0].copy(
            blocks = modes[0].blocks + Block(id = "f1", type = BlockType.APPS, size = BlockSize.HALF, title = "Games",
                apps = listOf("a/b#0", "c/d#0"), display = AppsDisplay.FOLDER),
            dock = listOf("x/y#0"),
            background = Background(BackgroundKind.PHOTO, "bg1.jpg", 60, 12),
        )
        val data = LauncherData(
            modes = modes,
            hidden = setOf("h/i#0"),
            renames = mapOf("a/b#0" to "Games!"),
            tags = mapOf("a/b#0" to setOf("fun", "coffee")),
            usage = mapOf("a/b#0" to 7),
            manualAt = 1234L,
            quietDismissed = true,
            frequent = listOf("a/b#0", "c/d#0"),
            drawerFavorites = listOf("c/d#0", "a/b#0"),
        ).let { it.copy(settings = it.settings.copy(name = "Will", columns = 5, iconSizePercent = 80, iconShape = IconShape.ROUNDED_SQUARE, glassHint = true, keyboardOnOpen = true,
            pinnedRows = 3, frequentRow = false, favoriteRows = 5, favoritesAutoFill = false, drawerList = false,
            gestures = it.settings.gestures + (Gesture.SWIPE_DOWN to GestureAction(ActionKind.DRAWER)))) }
        val back = launcherDataFromJson(JSONObject(data.toJson().toString()))
        assertEquals(data.settings, back.settings)
        assertEquals(data.modes, back.modes)
        assertEquals(data.hidden, back.hidden)
        assertEquals(data.renames, back.renames)
        assertEquals(data.tags, back.tags)
        assertEquals(data.usage, back.usage)
        assertEquals(data.manualAt, back.manualAt)
        assertEquals(true, back.quietDismissed)
        assertEquals(data.frequent, back.frequent)
        assertEquals(data.drawerFavorites, back.drawerFavorites)
    }

    @Test fun favoritesCanRunPastSixRows() {
        // The Kvaesitso setup wrote seven rows (35 favorites); loading used to clamp it to six.
        val seven = LauncherData().let { it.copy(settings = it.settings.copy(columns = 5, favoriteRows = 7)) }
        val back = launcherDataFromJson(JSONObject(seven.toJson().toString()))
        assertEquals(7, back.settings.favoriteRows)
        assertEquals(35, back.favoritesLimit())
        val many = JSONObject(seven.toJson().toString()).apply { getJSONObject("settings").put("favoriteRows", 99) }
        assertEquals(LauncherData.MAX_FAVORITE_ROWS, launcherDataFromJson(many).settings.favoriteRows)
        assertEquals(100, launcherDataFromJson(many).favoritesLimit())
    }

    @Test fun iconSizeLoadsOldBackupsAndClampsImportedValues() {
        fun load(size: Int?): Int {
            val settings = JSONObject().put("columns", 6)
            if (size != null) settings.put("iconSizePercent", size)
            return launcherDataFromJson(JSONObject().put("settings", settings)).settings.iconSizePercent
        }
        assertEquals(100, Settings().iconSizePercent)
        assertEquals(100, load(null))
        assertEquals(60, load(0))
        assertEquals(100, load(150))
        assertEquals(75, load(75))
        for (size in listOf(60, 80, 100)) {
            val data = LauncherData(settings = Settings(iconSizePercent = size))
            assertEquals(size, launcherDataFromJson(JSONObject(data.toJson().toString())).settings.iconSizePercent)
        }
    }

    @Test fun iconShapeLoadsOlderBackupsAndUnknownValues() {
        fun load(shape: String?) = launcherDataFromJson(JSONObject().put("settings", JSONObject().also {
            if (shape != null) it.put("iconShape", shape)
        })).settings.iconShape
        assertEquals(IconShape.CIRCLE, load(null))
        assertEquals(IconShape.CIRCLE, load("future-shape"))
        // an old file's "Default" was never a choice: it becomes round once...
        assertEquals(IconShape.CIRCLE, load("DEFAULT"))
        assertEquals(IconShape.ROUNDED_SQUARE, load("ROUNDED_SQUARE"))
        // ...while picking "App's own" after that sticks
        val chosen = launcherDataFromJson(JSONObject(LauncherData(settings = Settings(iconShape = IconShape.DEFAULT)).toJson().toString()))
        assertEquals(IconShape.DEFAULT, chosen.settings.iconShape)
        for (shape in IconShape.entries) {
            val data = LauncherData(settings = Settings(iconShape = shape, iconSizePercent = 80))
            val restored = launcherDataFromJson(JSONObject(data.toJson().toString()))
            assertEquals(shape, restored.settings.iconShape)
            assertEquals(80, restored.settings.iconSizePercent)
        }
    }

    @Test fun iconCachesSeparateShapesStylesProfilesAndThemedAccents() {
        val keys = buildSet {
            for (shape in IconShape.entries) for (style in IconStyle.entries) for (profile in listOf(0, 10)) {
                add(appIconCacheKey("pkg/Activity#$profile", style, 123, shape))
            }
        }
        assertEquals(IconShape.entries.size * IconStyle.entries.size * 2, keys.size)
        assertFalse(appIconCacheKey("pkg/Activity#0", IconStyle.THEMED, 123, IconShape.CIRCLE) ==
            appIconCacheKey("pkg/Activity#0", IconStyle.THEMED, 456, IconShape.CIRCLE))
        assertEquals(appIconCacheKey("pkg/Activity#0", IconStyle.ORIGINAL, 123, IconShape.CIRCLE),
            appIconCacheKey("pkg/Activity#0", IconStyle.ORIGINAL, 456, IconShape.CIRCLE))
    }

    @Test fun presetFindsAppsByNameThenPackage() {
        val apps = listOf(
            Preset.App("mc", "Message Center", "dev.bags156.messages"),
            Preset.App("cam", "Camera", "com.oplus.camera"),
            Preset.App("cam2", "Camera", "com.oplus.camera", mainProfile = false),
            Preset.App("store", "Google Play Store", "com.android.vending"),
            Preset.App("ph", "Phone", "com.android.dialer"),
            Preset.App("auth", "Authenticator", "com.google.android.apps.authenticator2"),
            Preset.App("amz", "Amazon Shopping", "com.amazon.mShop.android.shopping"),
            Preset.App("settings", "Settings", "com.android.settings"),
            Preset.App("site", "Site settings", "x"),
        )
        val wants = listOf(
            Preset.Want("Message Ce", prefix = true), Preset.Want("Camera"), Preset.Want("Play Store", false, "com.android.vending"),
            Preset.Want("Phone"), Preset.Want("Weather"), Preset.Want("Authentica", true), Preset.Want("Amazon Sh", true), Preset.Want("Settings"),
        )
        // Cut-short names match by their start; the main profile's Camera wins; Play Store is found by
        // package though its name differs; Weather isn't installed and is skipped; "Settings" is exact.
        assertEquals(listOf("mc", "cam", "store", "ph", "auth", "amz", "settings"), Preset.resolve(wants, apps))
        // A name you gave an app in the launcher counts too.
        assertEquals(listOf("site"), Preset.resolve(listOf(Preset.Want("Chooser")), apps, mapOf("site" to "Chooser")))
        assertEquals(35, Preset.favorites.size)
        assertEquals(10, Preset.home.size)
    }

    @Test fun theDefaultThinClockBecomesGlassOthersStay() {
        fun load(style: ClockStyle, format: Int) = launcherDataFromJson(JSONObject(
            LauncherData(settings = Settings(clockStyle = style)).toJson().put("format", format).toString())).settings.clockStyle
        assertEquals(ClockStyle.GLASS, load(ClockStyle.THIN, 3))
        assertEquals(ClockStyle.MONO, load(ClockStyle.MONO, 3))
        assertEquals(ClockStyle.THIN, load(ClockStyle.THIN, 4))
        assertEquals(ClockStyle.GLASS, Settings().clockStyle)
    }

    @Test fun drawerFavoritesAreYoursThenOftenUsedAppsNotOnHome() {
        val installed = setOf("a", "b", "c", "d", "e", "f")
        val data = LauncherData(
            drawerFavorites = listOf("c", "gone", "a"),
            usage = mapOf("a" to 50, "b" to 40, "d" to 30, "e" to 20, "f" to 10),
            hidden = setOf("e"),
        )
        // Yours first (uninstalled ones dropped), then the most used that aren't on home or already shown.
        assertEquals(listOf("c", "a", "d", "f"), DrawerFavorites.shown(data, onHome = setOf("b"), installed = installed, size = 4))
        assertEquals(listOf("c", "a"), DrawerFavorites.shown(data, setOf("b"), installed, 2))
        val off = data.copy(settings = data.settings.copy(favoritesAutoFill = false))
        assertEquals(listOf("c", "a"), DrawerFavorites.shown(off, setOf("b"), installed, 4))
    }

    @Test fun draggingAFavoriteKeepsItWhereYouPutIt() {
        // Your two, then two filled in. Drag "a" to the end: the filled ones it passed become yours too.
        assertEquals(listOf("c", "d", "f", "a"), DrawerFavorites.move(listOf("c", "a", "d", "f"), listOf("c", "a"), "a", 3))
        // Drag a filled-in app to the front: it joins your list there.
        assertEquals(listOf("d", "c", "a"), DrawerFavorites.move(listOf("c", "a", "d", "f"), listOf("c", "a"), "d", 0))
        // Swap your own two.
        assertEquals(listOf("a", "c"), DrawerFavorites.move(listOf("c", "a", "d"), listOf("c", "a"), "c", 1))
    }

    @Test fun version2FilesGetQuietModeAndLoseFrequentBlocks() {
        val modes = listOf(
            Mode(id = "everyday", name = "Everyday", dock = listOf("p/p#0"),
                blocks = listOf(Block("c", BlockType.CLOCK), Block("f", BlockType.FREQUENT), Block("n", BlockType.NOTE))),
            Mode(id = "study", name = "Study", blocks = listOf(Block("f2", BlockType.FREQUENT))),
        )
        val json = LauncherData(modes = modes).toJson().put("format", 2)
        val back = launcherDataFromJson(JSONObject(json.toString()))
        assertEquals(listOf("c", "n"), back.modes[0].blocks.map { it.id })
        assertTrue(back.modes[1].blocks.isEmpty())
        val quiet = back.modes.last()
        assertEquals(TriggerKind.DND, quiet.trigger)
        assertTrue(quiet.minimal)
        assertEquals(listOf("p/p#0"), back.pinnedOf(quiet))
        // Loading again doesn't add a second one.
        val again = launcherDataFromJson(JSONObject(back.toJson().toString()))
        assertEquals(1, again.modes.count { it.trigger == TriggerKind.DND })
    }

    @Test fun regularModesShareCurrentEverydayPinsAndKeepTheirSavedLists() {
        val everyday = Mode(id = "everyday", name = "Everyday", dock = listOf("phone", "maps", "music"))
        val modes = (defaultModes().drop(1) + Mode(id = "custom", name = "Custom")).map { mode ->
            mode.copy(dock = listOf("${mode.id}-app"))
        }
        val backup = LauncherData(modes = listOf(everyday) + modes).toJson()
        val savedModes = backup.getJSONArray("modes")
        for (index in 1 until savedModes.length()) savedModes.getJSONObject(index).remove("shareMainPins")
        val restored = launcherDataFromJson(backup)
        for (mode in modes) {
            val saved = restored.mode(mode.id)!!
            val owner = if (mode.id == DRIVE_MODE_ID) mode else everyday
            assertEquals(owner.id, restored.pinnedOwner(saved).id)
            assertEquals(owner.dock, restored.pinnedOf(saved))
            assertEquals(mode.dock, saved.dock)
        }

        val updatedEveryday = everyday.copy(dock = listOf("camera", "music", "phone"))
        val updated = restored.copy(modes = listOf(updatedEveryday) + restored.modes.drop(1))
        val work = updated.mode("work")!!
        assertEquals(updatedEveryday.dock, updated.pinnedOf(work))

        val separate = updated.copy(modes = updated.modes.map { if (it.id == work.id) it.copy(shareMainPins = false) else it })
        val roundTrip = launcherDataFromJson(JSONObject(separate.toJson().toString()))
        assertEquals(work.dock, roundTrip.pinnedOf(roundTrip.mode(work.id)!!))
    }

    @Test fun locationModeWinsOnlyInsideItsSavedPlaceAndSurvivesBackup() {
        val everyday = Mode(id = "everyday", name = "Everyday")
        val scheduled = Mode(id = "scheduled", name = "Scheduled", trigger = TriggerKind.TIME,
            startMin = 9 * 60, endMin = 17 * 60)
        val work = Mode(id = "work", name = "Workday", trigger = TriggerKind.LOCATION,
            place = ModePlace(10.25, -20.5, 500))
        val data = LauncherData(modes = listOf(everyday, scheduled, work))
        val restored = launcherDataFromJson(JSONObject(data.toJson().toString()))
        assertEquals(work, restored.mode(work.id))

        val midday = LocalDateTime.of(2026, 12, 17, 12, 0)
        val evening = midday.withHour(20)
        val atWork = setOf(work.id)
        assertEquals(scheduled.id, ModeResolver.resolve(restored, midday, emptySet()).id)
        assertEquals(work.id, ModeResolver.resolve(restored, midday, emptySet(), places = atWork).id)
        assertEquals(work.id, ModeResolver.resolve(restored, evening, emptySet(), places = atWork).id)
        assertEquals(everyday.id, ModeResolver.resolve(restored, evening, emptySet()).id)

        val disabled = data.copy(modes = listOf(everyday, scheduled, work.copy(enabled = false)))
        assertEquals(scheduled.id, ModeResolver.resolve(disabled, midday, emptySet(), places = atWork).id)
        val unconfigured = data.copy(modes = listOf(everyday, scheduled, work.copy(place = null)))
        assertEquals(scheduled.id, ModeResolver.resolve(unconfigured, midday, emptySet(), places = atWork).id)
        val manual = data.copy(manualMode = everyday.id)
        assertEquals(everyday.id, ModeResolver.resolve(manual, midday, emptySet(), places = atWork).id)
    }

    @Test fun workdayKeepsItsLayoutDuringDoNotDisturb() {
        val scheduled = LauncherData(modes = defaultModes().map {
            if (it.id == "work") it.copy(enabled = true) else it
        })
        val midday = LocalDateTime.of(2026, 12, 17, 12, 0)
        val evening = midday.withHour(20)
        val dnd = 5_000L
        assertEquals("work", ModeResolver.resolve(scheduled, midday, emptySet(), dnd).id)
        assertEquals("quiet", ModeResolver.resolve(scheduled, evening, emptySet(), dnd).id)

        val placed = scheduled.copy(modes = scheduled.modes.map {
            if (it.id == "work") it.copy(trigger = TriggerKind.LOCATION, place = ModePlace(10.25, -20.5)) else it
        })
        val matching = ModeResolver.resolve(placed, evening, emptySet(), dnd, places = setOf("work"))
        assertEquals("work", matching.id)
        assertFalse(matching.minimal)
        assertEquals("quiet", ModeResolver.resolve(placed, evening, emptySet(), dnd).id)

        val picked = placed.copy(manualMode = "work", manualAt = dnd - 1)
        assertEquals("work", ModeResolver.resolve(picked, evening, emptySet(), dnd).id)
    }

    @Test fun stayingOnDuringDoNotDisturbIsASettingPerMode() {
        val midday = LocalDateTime.of(2026, 12, 17, 12, 0)
        val dnd = 5_000L
        val office = Mode(id = "m-office", name = "Office", trigger = TriggerKind.TIME, keepOnDnd = true)
        val renamed = defaultModes().first { it.id == "work" }.copy(name = "Gym", enabled = true, keepOnDnd = false)
        val data = LauncherData(modes = defaultModes().filterNot { it.id == "work" } + office + renamed)
        // A mode you made yourself can stay on; the old Workday id alone no longer does.
        assertEquals(office.id, ModeResolver.resolve(data, midday, emptySet(), dnd).id)
        val withoutOffice = data.copy(modes = data.modes.filterNot { it.id == office.id })
        assertEquals("quiet", ModeResolver.resolve(withoutOffice, midday, emptySet(), dnd).id)
        val picked = withoutOffice.copy(manualMode = renamed.id, manualAt = dnd - 1)
        assertEquals("quiet", ModeResolver.resolve(picked, midday, emptySet(), dnd).id)

        val restored = launcherDataFromJson(JSONObject(data.toJson().toString()))
        assertTrue(restored.mode(office.id)!!.keepOnDnd)
        assertFalse(restored.mode(renamed.id)!!.keepOnDnd)
    }

    @Test fun olderFilesKeepWorkdayAndDriveOnDuringDoNotDisturb() {
        val old = LauncherData(modes = defaultModes().map { it.copy(keepOnDnd = false) }).toJson().put("format", 5)
        val modes = old.getJSONArray("modes")
        for (i in 0 until modes.length()) modes.getJSONObject(i).remove("keepOnDnd")
        val restored = launcherDataFromJson(old)
        assertEquals(setOf("work", DRIVE_MODE_ID), restored.modes.filter { it.keepOnDnd }.map { it.id }.toSet())
        assertEquals(setOf("work", DRIVE_MODE_ID), defaultModes().filter { it.keepOnDnd }.map { it.id }.toSet())
    }

    @Test fun aModesOwnPinsAreReportedWhileItSharesEverydays() {
        val everyday = Mode(id = "everyday", name = "Everyday", dock = listOf("phone", "maps"))
        val morning = Mode(id = "morning", name = "Morning", dock = listOf("news", "weather"))
        val same = Mode(id = "same", name = "Same", dock = everyday.dock)
        val data = LauncherData(modes = listOf(everyday, morning, same, Mode(id = "empty", name = "Empty")))
        assertEquals(morning.dock, data.hiddenOwnPins(morning))
        assertTrue(data.hiddenOwnPins(same).isEmpty())
        assertTrue(data.hiddenOwnPins(data.mode("empty")!!).isEmpty())
        assertTrue(data.hiddenOwnPins(everyday).isEmpty())
        val separate = morning.copy(shareMainPins = false)
        assertTrue(data.copy(modes = listOf(everyday, separate)).hiddenOwnPins(separate).isEmpty())
    }

    @Test fun quietGetsItsOwnShortListFromTheFirstRow() {
        val everyday = Mode(id = "everyday", name = "Everyday", dock = (1..10).map { "app$it" })
        val quiet = defaultModes().first { it.trigger == TriggerKind.DND }
        assertEquals(false, quiet.shareMainPins)
        fun load(q: Mode, keepShareKey: Boolean = false): LauncherData {
            val json = LauncherData(settings = Settings(columns = 5), modes = listOf(everyday, q)).toJson().put("format", 5)
            if (!keepShareKey) json.getJSONArray("modes").getJSONObject(1).remove("shareMainPins")
            return launcherDataFromJson(JSONObject(json.toString()))
        }
        val upgraded = load(quiet.copy(shareMainPins = null))
        val own = upgraded.mode(quiet.id)!!
        assertEquals(quiet.id, upgraded.pinnedOwner(own).id)
        assertEquals((1..5).map { "app$it" }, upgraded.pinnedOf(own))
        // Changing Quiet's list leaves Everyday's alone.
        val edited = upgraded.copy(modes = upgraded.modes.map { if (it.id == quiet.id) it.copy(dock = listOf("app9", "app1")) else it })
        assertEquals(everyday.dock, edited.pinnedOf(edited.modes.first()))
        assertEquals(listOf("app9", "app1"), edited.pinnedOf(edited.mode(quiet.id)!!))

        // A Quiet you set to share Everyday's pins keeps sharing.
        val sharing = load(quiet.copy(shareMainPins = true), keepShareKey = true)
        assertEquals("everyday", sharing.pinnedOwner(sharing.mode(quiet.id)!!).id)
        // Saved apps aren't replaced, and other modes aren't seeded.
        val saved = load(quiet.copy(shareMainPins = null, dock = listOf("app7")))
        assertEquals(listOf("app7"), saved.pinnedOf(saved.mode(quiet.id)!!))
        val study = Mode(id = "study", name = "Study", minimal = true, shareMainPins = false)
        val seeded = dev.bags156.launcher.data.seedMinimalPins(listOf(everyday, study, Mode(id = "x", name = "X", shareMainPins = false)), everyday.dock, 4)
        assertEquals((1..4).map { "app$it" }, seeded[1].dock)
        assertTrue(seeded[2].dock.isEmpty())
        assertEquals(everyday.dock, seeded[0].dock)
    }

    @Test fun appsKeptOffMostUsedLeaveTheRowButNotTheDrawer() {
        val installed = setOf("a", "b", "c", "d")
        val data = LauncherData(
            usage = mapOf("a" to 40, "b" to 30, "c" to 20, "d" to 10),
            frequent = listOf("a", "b"),
            notFrequent = setOf("a"),
        )
        val ranking = FrequentRow.ranking(data, emptySet(), installed)
        assertEquals(listOf("b", "c", "d"), ranking)
        // It leaves the row straight away; the next app takes its slot and the others stay put.
        assertEquals(listOf("c", "b"), FrequentRow.shown(data.frequent, ranking, emptySet(), installed, 2, data.hidden + data.notFrequent))
        assertEquals(listOf("c", "b"), FrequentRow.update(data.frequent, ranking, 2))
        // The drawer's steady ranking and favorites still include it.
        assertEquals("a", FrequentRow.lifetime(data, emptySet(), installed).first())
        val back = launcherDataFromJson(JSONObject(data.toJson().toString()))
        assertEquals(setOf("a"), back.notFrequent)
        assertTrue(launcherDataFromJson(JSONObject().put("format", dev.bags156.launcher.data.FORMAT)).notFrequent.isEmpty())
    }

    @Test fun swipingOnTheAppRowsStepsThroughEnabledModes() {
        val modes = listOf(
            Mode(id = "everyday", name = "Everyday"),
            Mode(id = "work", name = "Work", trigger = TriggerKind.TIME, startMin = 9 * 60, endMin = 17 * 60, days = 0b0011111),
            Mode(id = "off", name = "Off", enabled = false),
            Mode(id = "study", name = "Study"),
        )
        val data = LauncherData(modes = modes)
        val tuesdayNoon = LocalDateTime.of(2026, 12, 15, 12, 0)
        val evening = LocalDateTime.of(2026, 12, 15, 20, 0)
        // At noon Work shows by schedule: next is Study (Off is skipped), previous is Everyday.
        assertEquals("study", ModeResolver.step(data, tuesdayNoon, emptySet(), 0L, 1))
        assertEquals("everyday", ModeResolver.step(data, tuesdayNoon, emptySet(), 0L, -1))
        // Stepping onto the mode that would show anyway hands control back ("" = automatic).
        assertEquals("", ModeResolver.step(data.copy(manualMode = "study"), tuesdayNoon, emptySet(), 0L, -1))
        // It wraps around: from Study forward is Everyday, which is automatic in the evening.
        assertEquals("", ModeResolver.step(data.copy(manualMode = "study"), evening, emptySet(), 0L, 1))
    }

    @Test fun olderFilesGetTheNewGestureDefaults() {
        val json = LauncherData().toJson()
        json.getJSONObject("settings").put("gestures", JSONObject().put("SWIPE_UP", JSONObject().put("kind", "NOTIFICATIONS")))
        val back = launcherDataFromJson(JSONObject(json.toString())).settings.gestures
        assertEquals(ActionKind.NOTIFICATIONS, back[Gesture.SWIPE_UP]?.kind)
        assertEquals(ActionKind.MODE_NEXT, back[Gesture.ROWS_LEFT]?.kind)
        assertEquals(ActionKind.MODE_PREV, back[Gesture.ROWS_RIGHT]?.kind)
        assertEquals(ActionKind.ALARMS, back[Gesture.CLOCK_TAP]?.kind)
        assertEquals(ActionKind.CALENDAR, back[Gesture.DATE_TAP]?.kind)
    }

    @Test fun leavingQuietShowsTheUsualModeWhileDoNotDisturbStaysOn() {
        val data = LauncherData(modes = defaultModes())
        val evening = LocalDateTime.of(2026, 12, 14, 21, 0)
        assertEquals("quiet", ModeResolver.resolve(data, evening, emptySet(), dndSince = 5_000L).id)
        // Left for now (Do Not Disturb from a schedule the launcher can't turn off): the usual mode shows.
        assertEquals("everyday", ModeResolver.resolve(data.copy(quietDismissed = true), evening, emptySet(), 5_000L).id)
        // Older saved data has no such field: not left.
        val older = JSONObject(data.toJson().toString()).apply { remove("quietDismissed") }
        assertEquals(false, launcherDataFromJson(older).quietDismissed)
    }

    @Test fun doNotDisturbWinsUnlessAModeWasPickedAfterIt() {
        val data = LauncherData(modes = defaultModes())
        val evening = LocalDateTime.of(2026, 12, 14, 21, 0)
        assertEquals("everyday", ModeResolver.resolve(data, evening, emptySet(), dndSince = 0L).id)
        assertEquals("quiet", ModeResolver.resolve(data, evening, emptySet(), dndSince = 5_000L).id)
        // Picked by hand before Do Not Disturb came on: Do Not Disturb wins.
        assertEquals("quiet", ModeResolver.resolve(data.copy(manualMode = "study", manualAt = 4_000L), evening, emptySet(), 5_000L).id)
        // Picked by hand after: the pick wins.
        assertEquals("study", ModeResolver.resolve(data.copy(manualMode = "study", manualAt = 6_000L), evening, emptySet(), 5_000L).id)
        // Turned off: no minimal mode.
        val off = data.copy(modes = data.modes.map { if (it.id == "quiet") it.copy(enabled = false) else it })
        assertEquals("everyday", ModeResolver.resolve(off, evening, emptySet(), 5_000L).id)
        assertEquals("When Do Not Disturb is on", ModeResolver.describe(data.modes.first { it.id == "quiet" }))
    }

    @Test fun mostUsedRowKeepsAppsInPlace() {
        // B stays in the top three, so it keeps slot two; C dropped out and D takes its slot.
        assertEquals(listOf("A", "B", "D"), FrequentRow.update(listOf("A", "B", "C"), listOf("D", "B", "A", "C"), 3))
        // Same top apps in a new order: nothing moves.
        assertEquals(listOf("A", "B", "C"), FrequentRow.update(listOf("A", "B", "C"), listOf("C", "A", "B"), 3))
        // Empty to start: fills in order of use.
        assertEquals(listOf("X", "Y"), FrequentRow.update(emptyList(), listOf("X", "Y"), 4))
        // A newly pinned app leaves the row and the next one takes its slot, as at the next screen-off.
        assertEquals(listOf("A", "D", "C"), FrequentRow.shown(listOf("A", "B", "C"), listOf("A", "C", "D"), setOf("B"), setOf("A", "B", "C", "D"), 3))
        assertEquals(listOf("A", "D", "C"), FrequentRow.update(listOf("A", "B", "C"), listOf("A", "C", "D"), 3))
        // An app hidden from the drawer leaves the row right away, not at the next screen-off.
        assertEquals(listOf("A", "D", "C"), FrequentRow.shown(listOf("A", "K", "C"), listOf("A", "C", "D"), emptySet(), setOf("A", "C", "D", "K"), 3, hidden = setOf("K")))
        val data = LauncherData(usage = mapOf("a" to 3, "b" to 9, "h" to 20, "gone" to 50), hidden = setOf("h"))
        assertEquals(listOf("b", "a"), FrequentRow.ranking(data, emptySet(), setOf("a", "b", "h")))
    }

    @Test fun oldOrPartialFilesStillLoad() {
        val back = launcherDataFromJson(JSONObject("""{"settings":{"name":"Will"}}"""))
        assertEquals("Will", back.settings.name)
        assertTrue(back.modes.isNotEmpty())
        assertEquals(TriggerKind.MANUAL, back.modes.first().trigger)
    }

    @Test fun olderFilesGetTheNewKeyboardDefault() {
        val old = launcherDataFromJson(JSONObject("""{"format":1,"settings":{"keyboardOnOpen":true}}"""))
        assertFalse(old.settings.keyboardOnOpen)
        // 0.4.3 resets it once more: the keyboard comes up only from search.
        val before043 = launcherDataFromJson(JSONObject("""{"format":4,"settings":{"keyboardOnOpen":true}}"""))
        assertFalse(before043.settings.keyboardOnOpen)
        val current = launcherDataFromJson(JSONObject("""{"format":5,"settings":{"keyboardOnOpen":true}}"""))
        assertTrue(current.settings.keyboardOnOpen)
    }

    @Test fun modeWindows() {
        val night = defaultModes().first { it.id == "night" }.copy(enabled = true)
        val mondayLate = LocalDateTime.of(2026, 12, 14, 23, 30)
        val tuesdayEarly = LocalDateTime.of(2026, 12, 15, 5, 59)
        val tuesdayMorning = LocalDateTime.of(2026, 12, 15, 6, 0)
        assertTrue(ModeResolver.inWindow(night, mondayLate))
        assertTrue(ModeResolver.inWindow(night, tuesdayEarly))
        assertFalse(ModeResolver.inWindow(night, tuesdayMorning))
        val work = defaultModes().first { it.id == "work" }.copy(enabled = true)
        assertTrue(ModeResolver.inWindow(work, LocalDateTime.of(2026, 12, 14, 10, 0)))
        assertFalse(ModeResolver.inWindow(work, LocalDateTime.of(2026, 12, 19, 10, 0))) // Saturday
    }

    @Test fun resolverOrder() {
        val modes = defaultModes().map {
            when (it.id) {
                "work" -> it.copy(enabled = true)
                "drive" -> it.copy(enabled = true, btAddress = "AA:BB:CC:DD:EE:FF", btName = "Car")
                else -> it
            }
        }
        val data = LauncherData(modes = modes)
        val weekdayMorning = LocalDateTime.of(2026, 12, 14, 10, 0)
        assertEquals("work", ModeResolver.resolve(data, weekdayMorning, emptySet()).id)
        assertEquals("drive", ModeResolver.resolve(data, weekdayMorning, setOf("aa:bb:cc:dd:ee:ff")).id)
        assertEquals("study", ModeResolver.resolve(data.copy(manualMode = "study"), weekdayMorning, setOf("AA:BB:CC:DD:EE:FF")).id)
        assertEquals("everyday", ModeResolver.resolve(data, LocalDateTime.of(2026, 12, 14, 20, 0), emptySet()).id)
        assertEquals("Weekdays, 9 AM to 5 PM", ModeResolver.describe(modes.first { it.id == "work" }))
    }

    @Test fun appThatMovesItsLauncherScreenKeepsItsPlace() {
        val old = "com.example.chat/com.example.chat.Main#0"
        val now = "com.example.chat/com.example.chat.IconBlue#0"
        val gone = "com.example.gone/com.example.gone.Main#0"
        val work = "com.example.chat/com.example.chat.Main#10"
        val data = LauncherData(
            modes = listOf(Mode(id = "everyday", name = "Everyday", dock = listOf("a/a.A#0", old, gone, now),
                blocks = listOf(Block("b1", BlockType.APPS, apps = listOf(old))))),
            drawerFavorites = listOf(old), hidden = setOf(old), renames = mapOf(old to "Chats"),
            usage = mapOf(old to 5, now to 2), lastUsed = mapOf(old to 10L, now to 7L),
            settings = Settings(gestures = mapOf(Gesture.SWIPE_LEFT to GestureAction(ActionKind.APP, old))),
        )
        val installed = setOf("a/a.A#0", now, "com.example.chat/com.example.chat.Other#10", "com.example.chat/com.example.chat.Two#10")
        val moved = data.followMovedApps(installed)
        // Takes the old pin's place once, with no duplicate; an uninstalled app's pin stays for when it's back.
        assertEquals(listOf("a/a.A#0", now, gone), moved.modes[0].dock)
        assertEquals(listOf(now), moved.modes[0].blocks[0].apps)
        assertEquals(listOf(now), moved.drawerFavorites)
        assertEquals(setOf(now), moved.hidden)
        assertEquals(mapOf(now to "Chats"), moved.renames)
        assertEquals(mapOf(now to 7), moved.usage)
        assertEquals(mapOf(now to 10L), moved.lastUsed)
        assertEquals(now, moved.settings.gestures[Gesture.SWIPE_LEFT]?.app)
        // Nothing to move: the same object back, so nothing is saved.
        assertTrue(moved.followMovedApps(installed) === moved)
        // An app with several launcher screens in that profile is left alone.
        val inWork = data.copy(modes = listOf(Mode(id = "everyday", name = "Everyday", dock = listOf(work))))
        assertEquals(listOf(work), inWork.followMovedApps(installed).modes[0].dock)
    }
}
