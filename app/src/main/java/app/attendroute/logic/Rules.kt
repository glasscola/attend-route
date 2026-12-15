package app.attendroute.logic

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** 화면·알림과 상관없는 계산 규칙. 단위 시험으로 확인한다. */
object Rules {

    /** 기록에 쓰는 날짜 문자열(yyyy-MM-dd). */
    fun dayKey(date: LocalDate): String = date.toString()

    /**
     * 연속 출석 일수.
     * [doneDays] = 출석한 날(그날 남은 곳이 없고 완료가 1곳 이상인 날)의 날짜 문자열.
     * 오늘이 출석한 날이면 오늘부터, 아니면 어제부터 거꾸로 센다. 하루라도 비면 멈춘다.
     */
    fun streak(doneDays: Set<String>, today: LocalDate): Int {
        var day = if (dayKey(today) in doneDays) today else today.minusDays(1)
        var count = 0
        while (dayKey(day) in doneDays) {
            count++
            day = day.minusDays(1)
        }
        return count
    }

    /** [now] 이후 처음 오는 [time]. 같은 분이 이미 지났으면 다음 날. */
    fun nextTrigger(now: LocalDateTime, time: LocalTime): LocalDateTime {
        val todayAt = now.toLocalDate().atTime(time)
        return if (todayAt.isAfter(now)) todayAt else todayAt.plusDays(1)
    }

    /**
     * 남은 출석이 있을 때 다시 알릴 다음 시각.
     * 정한 시각에서 1시간씩 더한 시각 중 [now] 뒤의 첫 시각이고, 자정을 넘으면 null(그날은 끝).
     * 정한 시각 전이면 null(첫 알림이 따로 있다).
     */
    fun nextHourly(now: LocalDateTime, time: LocalTime): LocalDateTime? {
        val today = now.toLocalDate()
        var t = today.atTime(time)
        if (!now.isAfter(t) && now != t) return null
        while (!t.isAfter(now)) t = t.plusHours(1)
        return if (t.toLocalDate() == today) t else null
    }

    /** 돌아오면 다음 곳을 열기까지 기다리는 초. */
    const val AUTO_NEXT_SECONDS = 3

    /** 이보다 짧게 다녀오면 열기 실패·즉시 복귀로 보고 완료로 치지 않는다. */
    const val MIN_VISIT_MS = 3_000L

    /** 출석 화면에 [awayMs] 동안 다녀왔을 때 완료로 칠지. */
    fun countsAsVisit(awayMs: Long): Boolean = awayMs >= MIN_VISIT_MS

    /**
     * 화면을 열게 한 요청(공유·출석 시작)을 처리할지.
     * 화면을 다시 만들 때(회전·글자 크기·다크 모드 등, [restored])나
     * 최근 앱 목록에서 다시 열 때([fromHistory])는 이미 처리한 요청이라 다시 처리하지 않는다.
     */
    fun handlesLaunch(restored: Boolean, fromHistory: Boolean): Boolean = !restored && !fromHistory

    /**
     * 주소 모양 이름을 목록에 보일 사이트 이름으로 바꾼다.
     * "https://m.Example.com/check" → "example.com". 여러 웹 출석 화면이 모두 같은 이름으로 보이지 않게 한다.
     */
    fun siteLabel(name: String): String {
        val t = name.trim()
        val host = if (t.contains("://")) parts(t)?.host ?: t
        else t.substringBefore('/')
        var h = host.lowercase()
        for (p in listOf("www.", "m.", "mobile.")) if (h.startsWith(p) && h.count { it == '.' } >= 2) h = h.removePrefix(p)
        return h.ifEmpty { t }
    }

    /**
     * 브라우저 오류 화면의 제목인가. 페이지가 열리지 않은 채 공유하면 공유 제목이
     * "Privacy error"처럼 오류 화면 제목이 되어 장소 이름으로 쓸 수 없다(2026-12-15 에뮬레이터 Chrome).
     */
    fun isErrorTitle(title: String?): Boolean {
        val t = title?.trim()?.lowercase()?.replace('\u2019', '\'') ?: return false
        if (t.isEmpty()) return false
        return errorTitles.any { t.contains(it) }
    }

    private val errorTitles = listOf(
        "privacy error", "this site can't be reached", "webpage not available", "page not available",
        "no internet", "you're offline", "connection is not private", "your connection is not private",
        "개인 정보 보호 오류", "사이트에 연결할 수 없", "웹페이지를 사용할 수 없", "웹 페이지를 사용할 수 없",
        "인터넷에 연결되어 있지 않", "연결이 비공개로 설정되어 있지 않", "페이지를 열 수 없",
        "페이지를 표시할 수 없", "오프라인 상태",
    )

    /**
     * 주소를 받는 앱([handlers]) 중 브라우저가 아닌 앱이 하나뿐이면 그 앱. 없거나 여럿이면 null(브라우저 탭으로 연다).
     * Android 10 이하에서 REQUIRE_NON_BROWSER 대신 쓴다.
     */
    fun soleNativeApp(handlers: Set<String>, browsers: Set<String>, self: String): String? =
        (handlers - browsers - self).singleOrNull()

    /**
     * 페이지 제목을 장소 이름으로 다듬는다. "매일 출석체크 | 11번가" → "매일 출석체크".
     * 앞부분이 두 글자보다 짧으면 원래 제목을 쓴다.
     */
    fun cleanTitle(title: String): String {
        val t = title.trim()
        val first = t.split(" | ", " - ", " \u2013 ", " \u2014 ", " :: ", " : ").first().trim()
        return if (first.length >= 2) first else t
    }

    /**
     * 이름 제안에 쓸 사이트 대표 단어. "https://nid.naver.com/x" → "naver", "shop.11st.co.kr" → "11st".
     */
    fun siteWord(url: String): String {
        val labels = siteLabel(url).split('.').filter { it.isNotEmpty() }
        if (labels.size < 2) return labels.firstOrNull().orEmpty()
        val second = labels[labels.size - 2]
        val countrySecond = labels.last().length == 2 && second in setOf("co", "or", "go", "ne", "ac", "com", "net", "org")
        return if (countrySecond && labels.size >= 3) labels[labels.size - 3] else second
    }

    /** 앱 검색: 이름이나 패키지 이름에 검색어가 들어 있으면(공백·대소문자 무시) 맞는다. 빈 검색어는 모두. */
    fun matchesApp(label: String, pkg: String, query: String): Boolean {
        val q = query.replace(" ", "").lowercase()
        if (q.isEmpty()) return true
        return label.replace(" ", "").lowercase().contains(q) || pkg.lowercase().contains(q)
    }

    /** 사이트 첫 화면 주소인가(경로·검색어 없음). 출석 화면이 아니라 첫 화면을 공유한 경우를 알린다. */
    fun isHomePage(url: String): Boolean {
        val u = parts(url) ?: return false
        return (u.path.isEmpty() || u.path == "/") && u.query.isEmpty() && u.fragment.isEmpty()
    }

    /** 로그인 화면 주소인가. 로그인 화면을 등록하면 매번 로그인 화면이 열린다. */
    fun isLoginUrl(url: String): Boolean {
        val u = parts(url) ?: return false
        if (u.host in loginHosts) return true
        val path = u.path.lowercase()
        return loginWords.any { path.contains(it) }
    }

    private val loginHosts = setOf(
        "nid.naver.com", "accounts.google.com", "accounts.kakao.com", "logins.daum.net", "login.11st.co.kr",
    )
    private val loginWords = listOf("login", "signin", "sign-in", "sign_in", "logon")

    /** 주소의 사이트 이름(www. 뺌, 소문자). 주소가 아니면 null. */
    fun hostOf(url: String): String? =
        parts(url)?.host?.removePrefix("www.")

    /**
     * 새로 공유받은 출석 화면이 이미 등록한 곳과 같은 곳인지.
     * 같은 앱으로 등록했거나(앱 첫 화면만 등록한 곳 포함) 같은 사이트면 같은 곳으로 보고 "바꿀까요?"를 묻는다.
     */
    fun sameSite(oldUrl: String, oldPkg: String?, newUrl: String, newPkg: String?): Boolean {
        if (newPkg != null && oldPkg == newPkg) return true
        val a = hostOf(oldUrl) ?: return false
        return a == hostOf(newUrl)
    }

    private val urlInText = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    /** 공유받은 글에서 첫 주소를 꺼낸다. 없으면 null. */
    fun extractUrl(text: String?): String? =
        text?.let { urlInText.find(it)?.value?.trimEnd('.', ',', ')', ']') }

    /** 같은 화면 주소인지(스킴·끝의 /·# 뒤·대소문자 무시). */
    fun sameAddress(a: String?, b: String?): Boolean {
        fun key(u: String?) = u?.trim()?.substringBefore('#')?.substringAfter("://")?.trimEnd('/')?.lowercase()
        return a != null && b != null && key(a) == key(b)
    }

    /** 로그인 뒤 출석 화면으로 다시 보내는 횟수 한도(로그인이 계속 실패할 때 끝없이 돌지 않게). */
    const val MAX_LOGIN_MOVES = 3

    /**
     * 앱 안 브라우저: 페이지를 다 읽을 때마다 부른다. 로그인 화면을 지나 다른 화면에 왔으면 출석 화면으로 보낸다
     * (2026-12-15 사용자: 로그인하면 사이트 첫 화면으로 가 버림). 돌려주는 값 = (로그인 화면을 지났는지, 출석 화면으로 보낼지).
     */
    fun afterPage(loginSeen: Boolean, isLoginPage: Boolean, url: String, target: String, moves: Int): Pair<Boolean, Boolean> = when {
        isLoginPage -> true to false
        sameAddress(url, target) -> false to false
        loginSeen && moves < MAX_LOGIN_MOVES -> false to true
        else -> loginSeen to false
    }

    /** "오후 9:00"처럼 오전·오후로 보인다. */
    fun ampm(t: java.time.LocalTime): String {
        val h = t.hour % 12
        return (if (t.hour < 12) "오전 " else "오후 ") + (if (h == 0) 12 else h) + ":" + "%02d".format(t.minute)
    }

    /**
     * 사용자가 입력한 주소를 저장할 형태로 바꾼다.
     * 앞뒤 공백을 지우고, 스킴이 없으면 https:// 를 붙인다. 형식이 틀리면 null.
     */
    fun normalizeUrl(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val withScheme = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(trimmed)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val fixed = escapeLoose(withScheme)
        val u = parts(fixed) ?: return null
        if (u.scheme != "http" && u.scheme != "https") return null
        return fixed
    }

    /** 주소를 나눈 조각. host는 소문자, 포트·사용자 정보는 뺀다. */
    data class UrlParts(val scheme: String, val host: String, val path: String, val query: String, val fragment: String)

    /**
     * 주소를 너그럽게 나눈다. java.net.URI는 #이 두 번 있는 주소(…/#/event#top)나 한글 도메인을 거부해
     * 크롬 [등록]·공유가 "주소를 못 찾음"으로 끝났다(2026-12-15 사용자). 사이트 이름에 점이 없거나
     * 빈칸·이상한 글자가 있으면 null.
     */
    fun parts(url: String): UrlParts? {
        val t = url.trim()
        val sep = t.indexOf("://")
        if (sep <= 0) return null
        val scheme = t.substring(0, sep).lowercase()
        if (!scheme.all { it.isLetterOrDigit() || it == '+' || it == '.' || it == '-' }) return null
        val rest = t.substring(sep + 3)
        val authEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
        var host = rest.substring(0, authEnd).substringAfterLast('@')
        val colon = host.lastIndexOf(':')
        if (colon >= 0 && host.substring(colon + 1).all { it.isDigit() }) host = host.substring(0, colon)
        host = host.lowercase().trimEnd('.')
        if (host.isEmpty() || !host.contains('.') || host.startsWith('.')) return null
        if (host.any { it.isWhitespace() || it in "<>\"{}|\\^`[]%" }) return null
        val tail = rest.substring(authEnd)
        val fragment = tail.substringAfter('#', "")
        val beforeFrag = tail.substringBefore('#')
        val query = beforeFrag.substringAfter('?', "")
        val path = beforeFrag.substringBefore('?')
        return UrlParts(scheme, host, path, query, fragment)
    }

    private const val LOOSE_CHARS = "|{}^`\\\"<>[]"

    /**
     * 브라우저가 그대로 넘겨주는 | { } ^ 같은 문자를 %표기로 바꾼다. 주소 검사(java.net.URI)가 이런 문자를 거부해
     * 크롬 [등록]이 아무 반응 없이 끝났다(2026-12-15 사용자). 여는 화면은 같다. 주소(호스트) 부분은 건드리지 않는다.
     */
    fun escapeLoose(url: String): String {
        val start = url.indexOf("://").let { if (it < 0) 0 else url.indexOf('/', it + 3).let { p -> if (p < 0) url.length else p } }
        val sb = StringBuilder(url.substring(0, start))
        var i = start
        var seenHash = false
        while (i < url.length) {
            val c = url[i]
            if (c == '#' && !seenHash) { seenHash = true; sb.append(c); i++; continue }
            when {
                c in LOOSE_CHARS -> sb.append('%').append("%02X".format(c.code))
                c == '#' && seenHash -> sb.append("%23")
                c == '%' && !(i + 2 < url.length && url[i + 1].isHex() && url[i + 2].isHex()) -> sb.append("%25")
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    private fun Char.isHex() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private val appLink = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://\\S+$")

    /**
     * 앱 전용 주소(예: onestore://...)인지. 열 앱을 정한 곳에서만 저장을 허용한다.
     * http·https는 [normalizeUrl]로 검사하므로 여기서는 제외한다.
     */
    fun isAppLink(input: String): Boolean {
        val s = input.trim()
        if (!appLink.matches(s)) return false
        val scheme = s.substringBefore("://").lowercase()
        return scheme != "http" && scheme != "https"
    }
}
