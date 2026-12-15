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

    @Test fun siteLabelMakesWebPlacesDistinct() {
        assertEquals("example.com", Rules.siteLabel("example.com"))
        assertEquals("example.com", Rules.siteLabel("https://m.Example.com/check"))
        assertEquals("example.com", Rules.siteLabel("www.example.com/a"))
        assertEquals("attend-a.example.com", Rules.siteLabel("attend-a.example.com"))
        assertEquals("m.com", Rules.siteLabel("m.com"))
    }

    @Test fun errorPageTitlesAreNotUsedAsNames() {
        assertTrue(Rules.isErrorTitle("Privacy error"))
        assertTrue(Rules.isErrorTitle("This site can\u2019t be reached"))
        assertTrue(Rules.isErrorTitle("개인 정보 보호 오류"))
        assertTrue(Rules.isErrorTitle("웹페이지를 사용할 수 없음"))
        assertFalse(Rules.isErrorTitle("NAVER"))
        assertFalse(Rules.isErrorTitle("갤럭시 스토어 출석체크"))
        assertFalse(Rules.isErrorTitle(null))
        assertFalse(Rules.isErrorTitle(" "))
    }

    @Test fun soleNativeAppSkipsBrowsers() {
        val browsers = setOf("com.android.chrome", "com.sec.android.app.sbrowser")
        assertEquals(null, Rules.soleNativeApp(browsers, browsers, "app.attendroute.mobile"))
        assertEquals(
            "com.google.android.youtube",
            Rules.soleNativeApp(browsers + "com.google.android.youtube", browsers, "app.attendroute.mobile"),
        )
        assertEquals(null, Rules.soleNativeApp(setOf("a.one", "a.two"), browsers, "app.attendroute.mobile"))
        assertEquals(null, Rules.soleNativeApp(setOf("app.attendroute.mobile"), browsers, "app.attendroute.mobile"))
    }

    @Test fun cleanTitleKeepsMainPart() {
        assertEquals("매일 출석체크", Rules.cleanTitle("매일 출석체크 | 11번가"))
        assertEquals("출석 이벤트", Rules.cleanTitle("출석 이벤트 - 쇼핑몰"))
        assertEquals("NAVER", Rules.cleanTitle(" NAVER "))
        assertEquals("A - 출석", Rules.cleanTitle("A - 출석"))
    }

    @Test fun homeAndLoginPagesAreDetected() {
        assertTrue(Rules.isHomePage("https://m.naver.com/"))
        assertTrue(Rules.isHomePage("https://example.com"))
        assertFalse(Rules.isHomePage("https://example.com/attend"))
        assertFalse(Rules.isHomePage("https://example.com/?event=1"))
        assertTrue(Rules.isLoginUrl("https://nid.naver.com/nidlogin.login"))
        assertTrue(Rules.isLoginUrl("https://shop.example.com/member/login?next=/attend"))
        assertFalse(Rules.isLoginUrl("https://example.com/attend"))
    }

    @Test fun siteWordPicksMainDomain() {
        assertEquals("naver", Rules.siteWord("https://nid.naver.com/nidlogin.login"))
        assertEquals("naver", Rules.siteWord("https://m.naver.com/"))
        assertEquals("11st", Rules.siteWord("https://shop.11st.co.kr/attend"))
        assertEquals("example", Rules.siteWord("https://attend-a.example.com"))
    }

    @Test fun appSearchMatchesNameOrPackage() {
        assertTrue(Rules.matchesApp("Galaxy Store", "com.sec.android.app.samsungapps", ""))
        assertTrue(Rules.matchesApp("갤럭시 스토어", "com.sec.android.app.samsungapps", "갤럭시스토어"))
        assertTrue(Rules.matchesApp("Galaxy Store", "com.sec.android.app.samsungapps", "galaxy"))
        assertTrue(Rules.matchesApp("원스토어", "com.skt.skaf.A000Z00040", "skaf"))
        assertFalse(Rules.matchesApp("원스토어", "com.skt.skaf.A000Z00040", "네이버"))
    }

    @Test fun appLinkOnlyForCustomSchemes() {
        assertTrue(Rules.isAppLink("myapp://attend/list?x=1"))
        assertFalse(Rules.isAppLink("https://example.com"))
        assertFalse(Rules.isAppLink("example.com"))
        assertFalse(Rules.isAppLink("myapp://attend/a b"))
        assertNull(Rules.normalizeUrl("myapp://attend/list?x=1"))
    }

    @Test fun afterLoginGoesToAttendPage() {
        val t = "https://m.site.kr/attend"
        // 출석 화면 → 로그인 화면으로 보내짐
        assertEquals(true to false, Rules.afterPage(false, true, "https://m.site.kr/login", t, 0))
        // 로그인 뒤 첫 화면에 옴 → 출석 화면으로
        assertEquals(false to true, Rules.afterPage(true, false, "https://m.site.kr/", t, 0))
        // 로그인 뒤 바로 출석 화면이면 그대로
        assertEquals(false to false, Rules.afterPage(true, false, "https://m.site.kr/attend/#top", t, 0))
        // 로그인 없이 다른 곳으로 옮겨 다니면 간섭하지 않음
        assertEquals(false to false, Rules.afterPage(false, false, "https://m.site.kr/event", t, 0))
        // 한도를 넘으면 더 보내지 않음
        assertEquals(true to false, Rules.afterPage(true, false, "https://m.site.kr/", t, Rules.MAX_LOGIN_MOVES))
    }

    @Test fun ampmTime() {
        assertEquals("오후 9:00", Rules.ampm(LocalTime.of(21, 0)))
        assertEquals("오전 12:05", Rules.ampm(LocalTime.of(0, 5)))
        assertEquals("오후 12:30", Rules.ampm(LocalTime.of(12, 30)))
        assertEquals("오전 7:45", Rules.ampm(LocalTime.of(7, 45)))
    }

    @Test fun looseCharactersAreEscapedNotRejected() {
        // 크롬이 그대로 넘겨주는 문자(2026-12-15: 크롬 [등록]이 아무 반응 없이 끝남)
        assertEquals("https://m.example.org/event?a=1%7C2", Rules.normalizeUrl("https://m.example.org/event?a=1|2"))
        assertEquals("https://m.example.org/a?x=%7B1%7D", Rules.normalizeUrl("https://m.example.org/a?x={1}"))
        assertEquals("https://m.example.org/a?q=50%25", Rules.normalizeUrl("https://m.example.org/a?q=50%"))
        // 이미 %표기된 것과 한글은 그대로
        assertEquals("https://m.example.org/a?x=%7C", Rules.normalizeUrl("https://m.example.org/a?x=%7C"))
        assertEquals("https://m.example.org/출석", Rules.normalizeUrl("https://m.example.org/출석"))
        assertEquals("https://example.org", Rules.normalizeUrl("example.org"))
        // 여전히 틀린 주소는 거부
        assertNull(Rules.normalizeUrl("https://a b.org"))
        assertNull(Rules.normalizeUrl("https://localhost/x"))
    }

    @Test fun lenientAddressesAreAccepted() {
        // #이 두 번(앱 같은 사이트), 한글 도메인, 포트, 밑줄 — 예전에는 "주소를 못 찾음"(2026-12-15 사용자)
        assertEquals("https://m.example.org/#/event%23top", Rules.normalizeUrl("https://m.example.org/#/event#top"))
        assertEquals("https://출석.한국/a", Rules.normalizeUrl("https://출석.한국/a"))
        assertEquals("https://example.org:8443/a", Rules.normalizeUrl("https://example.org:8443/a"))
        assertEquals("https://m_event.example.org/a", Rules.normalizeUrl("https://m_event.example.org/a"))
        assertEquals("출석.한국", Rules.siteLabel("https://출석.한국/a"))
        assertEquals("example.org", Rules.hostOf("https://www.Example.org:8443/x?y#z"))
        assertTrue(Rules.isHomePage("https://example.org/"))
        assertFalse(Rules.isHomePage("https://example.org/#/event"))
        assertTrue(Rules.isLoginUrl("https://m.example.org/member/login?x=1#a#b"))
        assertNull(Rules.normalizeUrl("ftp://example.org/a"))
        assertNull(Rules.normalizeUrl("https://nodot/a"))
    }
}
