package dev.bags156.launcher

import dev.bags156.launcher.search.Calculator
import dev.bags156.launcher.search.Fuzzy
import dev.bags156.launcher.search.QuickAction
import dev.bags156.launcher.search.QuickActions
import dev.bags156.launcher.search.UnitConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class SearchLogicTest {
    private fun calc(s: String) = Calculator.evaluate(s)?.value

    @Test fun calculatorBasics() {
        assertEquals(272.8, calc("1240*0.22")!!, 1e-9)
        assertEquals(272.8, calc("1,240 × 0.22")!!, 1e-9)
        assertEquals(14.0, calc("2+3*4")!!, 1e-9)
        assertEquals(20.0, calc("(2+3)*4")!!, 1e-9)
        assertEquals(1024.0, calc("2^10")!!, 1e-9)
        assertEquals(12.0, calc("15% of 80")!!, 1e-9)
        assertEquals(4.0, calc("sqrt(16)")!!, 1e-9)
        assertEquals(-2.0, calc("3-5")!!, 1e-9)
        assertEquals(48.0, calc("12x4")!!, 1e-9)
    }

    @Test fun calculatorIgnoresNonSums() {
        assertNull(calc("ember"))
        assertNull(calc("6:30"))
        assertNull(calc("555-1234"))
        assertNull(calc("+1 (479) 555 0100"))
        assertNull(calc("42"))
        assertNull(calc("135 f in c"))
    }

    @Test fun calculatorFormatsNicely() {
        assertEquals("272.8", Calculator.format(272.8))
        assertEquals("1,234,567", Calculator.format(1234567.0))
        assertEquals("0.333333333333", Calculator.format(1.0 / 3))
    }

    @Test fun unitConversions() {
        val t = UnitConverter.convert("135 f in c")!!
        assertEquals("°C", t.headline.first.symbol)
        assertEquals(57.22, t.headline.second, 0.01)
        assertEquals(8.05, UnitConverter.convert("5 mi to km")!!.headline.second, 0.01)
        assertEquals(591.47, UnitConverter.convert("2.5 cups in ml")!!.headline.second, 0.01)
        val oz = UnitConverter.convert("16 oz")!!
        assertEquals("g", oz.headline.first.symbol)
        assertEquals(453.59, oz.headline.second, 0.01)
        assertEquals(147.87, UnitConverter.convert("5 fl oz to ml")!!.headline.second, 0.01)
    }

    @Test fun unitConverterRejectsNonsense() {
        assertNull(UnitConverter.convert("ember"))
        assertNull(UnitConverter.convert("5 km to kg"))
        assertNull(UnitConverter.convert("5 m"))
        assertNull(UnitConverter.convert("hello 5 km"))
    }

    @Test fun quickActionsForNumbersAndAddresses() {
        val phone = QuickActions.parse("479-555-0100")
        assertTrue(phone.first() is QuickAction.Call)
        assertEquals("4795550100", (phone.first() as QuickAction.Call).number)
        assertTrue(QuickActions.parse("will@example.com").first() is QuickAction.Email)
        assertTrue(QuickActions.parse("github.com/bags156").first() is QuickAction.OpenUrl)
        assertTrue(QuickActions.parse("notaurl.zzzz").none { it is QuickAction.OpenUrl })
    }

    @Test fun quickActionsForTimes() {
        val evening = LocalDateTime.of(2026, 12, 14, 20, 24)
        val alarm = QuickActions.parse("6:30", evening).filterIsInstance<QuickAction.Alarm>().single()
        assertEquals(6, alarm.hour)
        assertEquals(30, alarm.minute)
        val morning = LocalDateTime.of(2026, 12, 14, 8, 0)
        assertEquals(18, QuickActions.parse("6:30", morning).filterIsInstance<QuickAction.Alarm>().single().hour)
        assertEquals(19, QuickActions.parse("7pm", morning).filterIsInstance<QuickAction.Alarm>().single().hour)
        assertTrue(QuickActions.parse("42", morning).none { it is QuickAction.Alarm })
        assertEquals(660, QuickActions.parse("11 min").filterIsInstance<QuickAction.Timer>().single().seconds)
        assertEquals(5400, QuickActions.parse("1h 30m").filterIsInstance<QuickAction.Timer>().single().seconds)
        assertEquals("6:30 AM", QuickActions.clock(6, 30))
        assertEquals("1 h 30 min", QuickActions.span(5400))
    }

    @Test fun fuzzyRanking() {
        val apps = listOf("Study Lens", "Steam", "Settings", "Google Maps", "Message Center", "Messages")
        fun best(q: String) = apps.maxByOrNull { Fuzzy.score(q, it) }
        assertEquals("Study Lens", best("stu"))
        assertEquals("Google Maps", best("gm"))
        assertEquals("Message Center", best("center"))
        assertEquals("Messages", best("messages"))
        assertEquals(0, Fuzzy.score("xyz", "Steam"))
        assertNotNull(best("mc"))
        assertEquals("Message Center", best("mc"))
    }
}
