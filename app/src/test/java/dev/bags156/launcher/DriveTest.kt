package dev.bags156.launcher

import dev.bags156.launcher.data.DRIVE_MODE_ID
import dev.bags156.launcher.data.DriveLink
import dev.bags156.launcher.data.DrivePause
import dev.bags156.launcher.data.DriveSession
import dev.bags156.launcher.data.LauncherData
import dev.bags156.launcher.data.ModeResolver
import dev.bags156.launcher.data.defaultModes
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class DriveTest {
    private val now = LocalDateTime.of(2026, 12, 16, 18, 0)
    private val data = LauncherData(modes = defaultModes().map {
        if (it.id == DRIVE_MODE_ID) it.copy(enabled = true, btAddress = "car") else it
    })
    private val projected = DriveSession(DriveLink.ANDROID_AUTO)

    @Test fun projectionShowsDriveAndPausingReturnsToTheUsualMode() {
        val selected = data.copy(manualMode = "study", manualAt = 6_000L)
        assertEquals(DRIVE_MODE_ID, ModeResolver.resolve(selected, now, emptySet(), 5_000L, projected).id)
        val paused = projected.pauseFor(DrivePause.UNTIL_LOCK)
        assertEquals("study", ModeResolver.resolve(selected, now, emptySet(), 5_000L, paused).id)
        assertEquals(DRIVE_MODE_ID, ModeResolver.resolve(selected, now, emptySet(), 5_000L, paused.resumeAfterLock()).id)
        assertEquals("quiet", ModeResolver.resolve(data, now, emptySet(), 5_000L, paused).id)
    }

    @Test fun carBluetoothKeepsDriveDuringDoNotDisturb() {
        val bluetooth = DriveSession(DriveLink.BLUETOOTH)
        assertEquals(DRIVE_MODE_ID, ModeResolver.resolve(data, now, setOf("car"), 0L, bluetooth).id)
        assertEquals(DRIVE_MODE_ID, ModeResolver.resolve(data, now, setOf("car"), 5_000L, bluetooth).id)
        val paused = bluetooth.pauseFor(DrivePause.UNTIL_LOCK)
        assertEquals("quiet", ModeResolver.resolve(data, now, setOf("car"), 5_000L, paused).id)
    }

    @Test fun skipSurvivesLockAndClearsOnDisconnect() {
        val skip = projected.pauseFor(DrivePause.UNTIL_RECONNECT).resumeAfterLock()
        assertEquals("everyday", ModeResolver.resolve(data.copy(manualMode = DRIVE_MODE_ID), now, setOf("car"), drive = skip).id)
        val disconnected = skip.withLink(null)
        assertEquals("everyday", ModeResolver.resolve(data, now, emptySet(), drive = disconnected).id)
        val reconnected = disconnected.withLink(DriveLink.ANDROID_AUTO)
        assertEquals(DRIVE_MODE_ID, ModeResolver.resolve(data, now, emptySet(), drive = reconnected).id)
    }

    @Test fun disabledDriveAndAndroidAutoPreferenceAreRespected() {
        val disabled = data.copy(modes = defaultModes())
        assertEquals("everyday", ModeResolver.resolve(disabled, now, emptySet(), drive = projected).id)
        val bluetoothOnly = data.copy(settings = data.settings.copy(driveAndroidAuto = false))
        assertEquals("everyday", ModeResolver.resolve(bluetoothOnly, now, emptySet(), drive = projected).id)
        assertEquals(DRIVE_MODE_ID, ModeResolver.resolve(bluetoothOnly, now, setOf("car")).id)
    }

    @Test fun manuallySelectedDriveCanPauseWithoutACarConnection() {
        val selected = data.copy(manualMode = DRIVE_MODE_ID)
        val paused = DriveSession().pauseFor(DrivePause.UNTIL_LOCK).withLink(null)
        assertEquals("everyday", ModeResolver.resolve(selected, now, emptySet(), drive = paused).id)
        assertEquals(DRIVE_MODE_ID, ModeResolver.resolve(selected, now, emptySet(), drive = paused.resumeAfterLock()).id)
    }

    @Test fun usePhoneStaysActiveWhenAndroidAutoTakesOverFromBluetooth() {
        val paused = DriveSession(DriveLink.BLUETOOTH).pauseFor(DrivePause.UNTIL_LOCK)
        val projecting = paused.withLink(DriveLink.ANDROID_AUTO)
        assertEquals(DrivePause.UNTIL_LOCK, projecting.pause)
        assertEquals(projected, projecting.resumeAfterLock())
    }

    @Test fun androidAutoReconnectResumesDriveEvenIfCarBluetoothStayedConnected() {
        val skipped = projected.pauseFor(DrivePause.UNTIL_RECONNECT)
        val bluetooth = skipped.withLink(DriveLink.BLUETOOTH)
        assertEquals(DrivePause.UNTIL_RECONNECT, bluetooth.pause)
        assertEquals(DrivePause.NONE, bluetooth.withLink(DriveLink.ANDROID_AUTO).pause)
    }
}
