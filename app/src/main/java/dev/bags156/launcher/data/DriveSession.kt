package dev.bags156.launcher.data

const val DRIVE_MODE_ID = "drive"

enum class DriveTile(val label: String) { MAPS("Maps"), MUSIC("Music"), PHONE("Phone"), VOICE("Voice") }
enum class DriveLink { ANDROID_AUTO, BLUETOOTH }
enum class DrivePause { NONE, UNTIL_LOCK, UNTIL_RECONNECT }

data class DriveSession(val link: DriveLink? = null, val pause: DrivePause = DrivePause.NONE) {
    val paused: Boolean get() = pause != DrivePause.NONE

    fun withLink(link: DriveLink?): DriveSession = when {
        link == null -> DriveSession()
        this.link == DriveLink.BLUETOOTH && link == DriveLink.ANDROID_AUTO -> DriveSession(link)
        else -> copy(link = link)
    }

    fun pauseFor(pause: DrivePause): DriveSession = if (link == null) this else copy(pause = pause)

    fun screenOff(): DriveSession = if (pause == DrivePause.UNTIL_LOCK) copy(pause = DrivePause.NONE) else this
}
