package app.attendroute

import app.attendroute.logic.Rules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class RulesTest {
    private val today = LocalDate.of(2026, 12, 13)

    @Test fun streakCountsFromTodayWhenDone() {
        val days = setOf("2026-12-13", "2026-12-12", "2026-12-11", "2026-12-09")
        assertEquals(3, Rules.streak(days, today))
    }

    @Test fun streakCountsFromYesterdayWhenTodayNotDoneYet() {
        val days = setOf("2026-12-12", "2026-12-11")
        assertEquals(2, Rules.streak(days, today))
    }

    @Test fun streakZeroWhenGap() {
        assertEquals(0, Rules.streak(setOf("2026-12-10"), today))
    }

    @Test fun streakCrossesMonthAndYear() {
        val days = setOf("2027-01-01", "2026-12-31", "2026-12-30")
        assertEquals(3, Rules.streak(days, LocalDate.of(2027, 1, 1)))
    }

    @Test fun nextTriggerLaterToday() {
        val now = LocalDateTime.of(2026, 12, 13, 8, 0)
        assertEquals(LocalDateTime.of(2026, 12, 13, 9, 0), Rules.nextTrigger(now, LocalTime.of(9, 0)))
    }

    @Test fun nextTriggerTomorrowWhenPassedOrEqual() {
        val now = LocalDateTime.of(2026, 12, 13, 9, 0)
        assertEquals(LocalDateTime.of(2026, 12, 14, 9, 0), Rules.nextTrigger(now, LocalTime.of(9, 0)))
    }

    @Test fun hourlyRepeatsUntilMidnight() {
        val t = LocalTime.of(21, 0)
        val d = LocalDate.of(2026, 12, 13)
        assertEquals(d.atTime(22, 0), Rules.nextHourly(d.atTime(21, 0, 1), t))
        assertEquals(d.atTime(23, 0), Rules.nextHourly(d.atTime(22, 0, 1), t))
        assertNull(Rules.nextHourly(d.atTime(23, 0, 1), t)) // 자정을 넘기지 않는다
        assertNull(Rules.nextHourly(d.atTime(20, 59), t)) // 정한 시각 전에는 다시 알림 없음
    }

    @Test fun hourlyKeepsMinuteOfSetTime() {
        val d = LocalDate.of(2026, 12, 13)
        assertEquals(d.atTime(11, 30), Rules.nextHourly(d.atTime(10, 45), LocalTime.of(9, 30)))
    }

    @Test fun extractUrlFromSharedText() {
        assertEquals(
            "https://apps.samsung.com/appquery/promotionList.as",
            Rules.extractUrl("갤럭시 스토어 이벤트 https://apps.samsung.com/appquery/promotionList.as 확인하세요"),
        )
        assertNull(Rules.extractUrl("주소 없음"))
    }

    @Test fun normalizeUrlAddsScheme() {
        assertEquals("https://example.com/check", Rules.normalizeUrl("  example.com/check "))
        assertEquals("http://example.com", Rules.normalizeUrl("http://example.com"))
    }

    @Test fun normalizeUrlRejectsBadInput() {
        assertNull(Rules.normalizeUrl(""))
        assertNull(Rules.normalizeUrl("hello"))
        assertNull(Rules.normalizeUrl("example .com"))
        assertNull(Rules.normalizeUrl("ftp://example.com"))
        assertNull(Rules.normalizeUrl("javascript://alert.x"))
    }

    @Test fun launchRequestHandledOnlyOnFreshStart() {
        assertTrue(Rules.handlesLaunch(restored = false, fromHistory = false))
        assertFalse(Rules.handlesLaunch(restored = true, fromHistory = false))
        assertFalse(Rules.handlesLaunch(restored = false, fromHistory = true))
        assertFalse(Rules.handlesLaunch(restored = true, fromHistory = true))
    }
}
