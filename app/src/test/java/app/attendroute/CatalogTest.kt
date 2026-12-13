package app.attendroute

import app.attendroute.logic.Catalog
import app.attendroute.logic.KnownPlace
import app.attendroute.logic.Rules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    private val a = KnownPlace("a", "A 출석", "https://a.example.com/check", "", "com.a")
    private val b = KnownPlace("b", "B 출석", "https://b.example.com/check", "", "com.b")
    private val catalog = listOf(a, b)

    @Test fun addsOnlyInstalledApps() {
        val plan = Catalog.planSeed(catalog, setOf("com.a"), emptySet(), emptySet(), emptySet())
        assertEquals(listOf(a), plan.add)
        assertEquals(setOf("a"), plan.markSeeded) // 설치 안 된 b는 기억하지 않아 나중에 설치하면 등록된다
    }

    @Test fun skipsAlreadyRegisteredByUrlOrApp() {
        val byUrl = Catalog.planSeed(catalog, setOf("com.a"), emptySet(), setOf(a.url), emptySet())
        assertTrue(byUrl.add.isEmpty())
        assertEquals(setOf("a"), byUrl.markSeeded)
        val byApp = Catalog.planSeed(catalog, setOf("com.a"), emptySet(), emptySet(), setOf("com.a"))
        assertTrue(byApp.add.isEmpty())
    }

    @Test fun neverReAddsSeededKey() {
        // 사용자가 지운 곳이 다시 생기지 않는다.
        val plan = Catalog.planSeed(catalog, setOf("com.a", "com.b"), setOf("a"), emptySet(), emptySet())
        assertEquals(listOf(b), plan.add)
        assertEquals(setOf("b"), plan.markSeeded)
    }

    @Test fun oldGalaxyStoreUrlUpgradesToAttendLink() {
        val k = Catalog.upgradedUrl(Catalog.known, Catalog.GALAXY_STORE_EVENTS)
        assertEquals(Catalog.GALAXY_STORE_ATTEND, k?.url)
        assertEquals(null, Catalog.upgradedUrl(Catalog.known, "https://example.com"))
        // 새 주소도 저장 형식 검사를 통과해야 한다.
        assertEquals(Catalog.GALAXY_STORE_ATTEND, Rules.normalizeUrl(Catalog.GALAXY_STORE_ATTEND))
    }

    @Test fun knownPlacesAreSavableAndUnique() {
        // 확인된 출석 주소는 수정 창에서 그대로 다시 저장할 수 있어야 한다.
        for (k in Catalog.known) {
            assertTrue(k.key, Rules.normalizeUrl(k.url) == k.url || Rules.isAppLink(k.url))
        }
        assertEquals(Catalog.known.size, Catalog.known.map { it.key }.toSet().size)
        assertEquals(Catalog.known.size, Catalog.known.map { it.pkg }.toSet().size)
    }

    @Test fun appLinkOnlyForCustomSchemes() {
        assertTrue(Rules.isAppLink(Catalog.ONE_STORE_ATTEND))
        assertFalse(Rules.isAppLink("https://example.com"))
        assertFalse(Rules.isAppLink("example.com"))
        assertFalse(Rules.isAppLink("onestore://common/a b"))
        assertEquals(null, Rules.normalizeUrl(Catalog.ONE_STORE_ATTEND))
    }

    @Test fun sameSiteBySiteOrApp() {
        // 같은 사이트(www. 무시)면 "바꿀까요?"
        assertTrue(Rules.sameSite("https://www.a.com/old", null, "https://a.com/new?w=2", null))
        // 앱 첫 화면만 등록한 곳에 같은 앱에서 공유하면 바로 열기로 바꿀 수 있다
        assertTrue(Rules.sameSite("", "com.a", "https://event.a.com/check", "com.a"))
        // 다른 사이트·다른 앱은 새로 등록
        assertFalse(Rules.sameSite("https://a.com", "com.a", "https://b.com", "com.b"))
        assertFalse(Rules.sameSite("", "com.a", "https://b.com", null))
    }

    @Test fun shortReturnIsNotAVisit() {
        assertFalse(Rules.countsAsVisit(1_500))
        assertTrue(Rules.countsAsVisit(Rules.MIN_VISIT_MS))
    }
}
