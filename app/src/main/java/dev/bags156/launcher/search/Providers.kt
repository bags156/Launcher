package dev.bags156.launcher.search

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class ContactHit(val id: Long, val name: String, val phone: String?, val photo: Uri?, val lookupUri: Uri)
data class EventHit(val id: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean, val location: String)
data class SettingHit(val label: String, val keywords: List<String>, val action: String)

/** Reads contacts and calendar events for search and the calendar block, when you've allowed it. */
object Providers {
    fun hasContacts(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun hasCalendar(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun contacts(context: Context, query: String, limit: Int = 4): List<ContactHit> {
        if (!hasContacts(context) || query.isBlank()) return emptyList()
        val out = ArrayList<ContactHit>()
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(query.trim()))
        val cols = arrayOf(
            ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
            ContactsContract.Contacts.PHOTO_THUMBNAIL_URI, ContactsContract.Contacts.HAS_PHONE_NUMBER,
        )
        runCatching {
            context.contentResolver.query(uri, cols, null, null, null)?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getLong(0)
                    val name = c.getString(2) ?: continue
                    val phone = if (c.getInt(4) > 0) firstPhone(context, id) else null
                    out += ContactHit(
                        id = id, name = name, phone = phone,
                        photo = c.getString(3)?.let(Uri::parse),
                        lookupUri = ContactsContract.Contacts.getLookupUri(id, c.getString(1)),
                    )
                }
            }
        }
        return out
    }

    private fun firstPhone(context: Context, contactId: Long): String? = runCatching {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?", arrayOf(contactId.toString()),
            "${ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY} DESC",
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    fun searchEvents(context: Context, query: String, limit: Int = 4): List<EventHit> {
        if (!hasCalendar(context) || query.isBlank()) return emptyList()
        val now = System.currentTimeMillis()
        val builder = CalendarContract.Instances.CONTENT_SEARCH_URI.buildUpon()
        ContentUris.appendId(builder, now - 24 * 3600_000L)
        ContentUris.appendId(builder, now + 90L * 24 * 3600_000L)
        builder.appendPath(query.trim())
        return readEvents(context, builder.build(), limit)
    }

    fun upcoming(context: Context, days: Int = 7, limit: Int = 5): List<EventHit> {
        if (!hasCalendar(context)) return emptyList()
        val now = System.currentTimeMillis()
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, now)
        ContentUris.appendId(builder, now + days * 24 * 3600_000L)
        return readEvents(context, builder.build(), limit).filter { it.allDay || it.end > now }
    }

    private fun readEvents(context: Context, uri: Uri, limit: Int): List<EventHit> {
        val out = ArrayList<EventHit>()
        val cols = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION,
        )
        runCatching {
            context.contentResolver.query(uri, cols, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "(No title)"
                    out += EventHit(c.getLong(0), title, c.getLong(2), c.getLong(3), c.getInt(4) == 1, c.getString(5).orEmpty())
                }
            }
        }
        return out
    }

    fun eventIntent(e: EventHit): Intent =
        Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)

    /** "Today 3:00 PM", "Tomorrow", "Fri 9:30 AM", "Dec 22". */
    fun whenText(e: EventHit, zone: ZoneId = ZoneId.systemDefault()): String {
        val start = Instant.ofEpochMilli(e.begin).atZone(if (e.allDay) ZoneId.of("UTC") else zone)
        val today = LocalDate.now(zone)
        val day = start.toLocalDate()
        val dayText = when {
            day == today -> "Today"
            day == today.plusDays(1) -> "Tomorrow"
            day.isBefore(today.plusDays(7)) -> day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())
            else -> day.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) + " " + day.dayOfMonth
        }
        if (e.allDay) return dayText
        return dayText + " " + QuickActions.clock(start.hour, start.minute)
    }

    val settings: List<SettingHit> = listOf(
        SettingHit("Wi-Fi", listOf("wifi", "wireless", "internet", "network"), Settings.ACTION_WIFI_SETTINGS),
        SettingHit("Bluetooth", listOf("bt", "pair", "headphones"), Settings.ACTION_BLUETOOTH_SETTINGS),
        SettingHit("Mobile network", listOf("cellular", "sim", "data", "carrier"), Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
        SettingHit("Data usage", listOf("data", "usage"), Settings.ACTION_DATA_USAGE_SETTINGS),
        SettingHit("Airplane mode", listOf("flight", "plane"), Settings.ACTION_AIRPLANE_MODE_SETTINGS),
        SettingHit("VPN", listOf("vpn", "private"), Settings.ACTION_VPN_SETTINGS),
        SettingHit("NFC and payments", listOf("nfc", "tap", "pay"), Settings.ACTION_NFC_SETTINGS),
        SettingHit("Display", listOf("brightness", "screen", "refresh", "dark"), Settings.ACTION_DISPLAY_SETTINGS),
        SettingHit("Night light", listOf("blue light", "eye comfort", "night"), "android.settings.NIGHT_DISPLAY_SETTINGS"),
        SettingHit("Sound and vibration", listOf("volume", "ringtone", "vibrate", "sound"), Settings.ACTION_SOUND_SETTINGS),
        SettingHit("Do not disturb", listOf("dnd", "silent", "focus"), "android.settings.ZEN_MODE_SETTINGS"),
        SettingHit("Battery", listOf("power", "charge", "battery"), Intent.ACTION_POWER_USAGE_SUMMARY),
        SettingHit("Storage", listOf("space", "files", "memory"), Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        SettingHit("Apps", listOf("applications", "installed"), Settings.ACTION_APPLICATION_SETTINGS),
        SettingHit("Default apps", listOf("browser", "home", "launcher", "default"), Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
        SettingHit("Notifications", listOf("alerts", "badges"), "android.settings.NOTIFICATION_SETTINGS"),
        SettingHit("Location", listOf("gps", "location"), Settings.ACTION_LOCATION_SOURCE_SETTINGS),
        SettingHit("Security", listOf("lock", "fingerprint", "face", "password"), Settings.ACTION_SECURITY_SETTINGS),
        SettingHit("Privacy", listOf("permissions", "privacy"), Settings.ACTION_PRIVACY_SETTINGS),
        SettingHit("Accessibility", listOf("accessibility", "a11y"), Settings.ACTION_ACCESSIBILITY_SETTINGS),
        SettingHit("Date and time", listOf("clock", "timezone", "time"), Settings.ACTION_DATE_SETTINGS),
        SettingHit("Languages", listOf("language", "keyboard", "input"), Settings.ACTION_LOCALE_SETTINGS),
        SettingHit("Cast", listOf("chromecast", "screen mirror", "cast"), Settings.ACTION_CAST_SETTINGS),
        SettingHit("Developer options", listOf("developer", "adb", "usb debugging"), Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
        SettingHit("About phone", listOf("about", "version", "build"), Settings.ACTION_DEVICE_INFO_SETTINGS),
        SettingHit("Wallpaper", listOf("background", "wallpaper"), Intent.ACTION_SET_WALLPAPER),
    )

    fun matchSettings(query: String, limit: Int = 3): List<SettingHit> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        return settings.map { s ->
            s to maxOf(Fuzzy.score(q, s.label), s.keywords.maxOf { Fuzzy.score(q, it) } - 50)
        }.filter { it.second >= 450 }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    fun quickActionIntent(a: QuickAction): Intent = when (a) {
        is QuickAction.Call -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(a.number)))
        is QuickAction.Message -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(a.number)))
        is QuickAction.Email -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + a.address))
        is QuickAction.AddContact -> Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).apply {
            a.phone?.let { putExtra(ContactsContract.Intents.Insert.PHONE, it) }
            a.email?.let { putExtra(ContactsContract.Intents.Insert.EMAIL, it) }
        }
        is QuickAction.OpenUrl -> Intent(Intent.ACTION_VIEW, Uri.parse(a.url))
        is QuickAction.Alarm -> Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, a.hour).putExtra(AlarmClock.EXTRA_MINUTES, a.minute)
        is QuickAction.Timer -> Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, a.seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        is QuickAction.Event -> {
            val date = if (a.tomorrow) LocalDate.now().plusDays(1) else LocalDate.now()
            val begin = date.atTime(a.hour, a.minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + 3600_000L)
        }
    }

    fun webIntent(template: String, query: String): Intent {
        val url = template.replace("%s", Uri.encode(query.trim()))
        return Intent(Intent.ACTION_VIEW, Uri.parse(url))
    }
}
