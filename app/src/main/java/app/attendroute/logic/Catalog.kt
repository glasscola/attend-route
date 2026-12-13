package app.attendroute.logic

/** 출석 이벤트가 있다고 확인한 앱. 설치돼 있으면 첫 실행 때 자동으로 등록한다. */
data class KnownPlace(
    val key: String,
    val name: String,
    val url: String,
    val memo: String,
    val pkg: String,
    /** 예전에 쓰던 주소. 이 주소로 등록된 곳은 [url]로 바꾼다. */
    val oldUrls: List<String> = emptyList(),
)

/** 자동 등록 계획. [add] = 새로 넣을 곳, [markSeeded] = 다시 넣지 않도록 기억할 키. */
data class SeedPlan(val add: List<KnownPlace>, val markSeeded: Set<String>)

object Catalog {
    const val GALAXY_STORE_PACKAGE = "com.sec.android.app.samsungapps"
    const val GALAXY_STORE_EVENTS = "https://apps.samsung.com/appquery/promotionList.as"

    /**
     * 갤럭시 스토어 출석체크 화면을 바로 여는 주소.
     * 이벤트 목록의 '출석체크'를 누를 때 스토어가 쓰는 링크(GMPLaunch, action=each_event)를 기록에서 찾았다(2026-12-13).
     * url 안의 20261127082933은 스토어 쪽 배포 번호라 바뀌면 다시 찾아야 한다.
     */
    const val GALAXY_STORE_ATTEND =
        "https://apps.samsung.com/appquery/GMPLaunch?action=each_event&url=" +
            "https%3A%2F%2Fgmp.samsungapps.com%2Fresources%2F20261127082933%2FActivated%2Fhtml%2FMain%2Findex.html%3Ft%3Dprm"

    const val ONE_STORE_PACKAGE = "com.skt.skaf.A000Z00040"

    /**
     * 원스토어 '날마다 포인트'(혜택 → 무료 포인트 → 날마다 포인트) 출석 화면을 바로 여는 주소.
     * 원스토어 8.41.0의 주소 처리 코드에서 찾았다: gamification/list의 provider 값이 출석 제공자(humanworks)다.
     * 앱을 끈 상태에서 열어 출석 화면이 바로 뜨는 것을 노트9에서 확인했다(2026-12-13). 앱이 바뀌면 다시 확인한다.
     */
    const val ONE_STORE_ATTEND = "onestore://common/gamification/list?provider=humanworks"

    const val ALIEXPRESS_PACKAGE = "com.alibaba.aliexpresshd"

    /**
     * 알리익스프레스 계정 → Coins 화면 주소. 알리 앱이 이 주소를 받아 앱 안의 코인 화면으로 바로 연다(노트9 확인, 2026-12-13).
     * 로그인한 상태의 화면 내용은 아직 확인하지 못했다.
     */
    const val ALIEXPRESS_COINS =
        "https://m.aliexpress.com/p/coin-index/index.html?_immersiveMode=true&from=myaenew" +
            "&adc_translate=true&adc_manifest=coinindex&disableNav=YES&wh_ttid=adc"

    /** 하나씩 확인한 곳만 넣는다(2026-12-13 기준 갤럭시 스토어·원스토어·알리익스프레스). */
    val known = listOf(
        KnownPlace(
            key = "galaxy_store",
            name = "갤럭시 스토어 출석체크",
            url = GALAXY_STORE_ATTEND,
            memo = "출석 화면이 열리면 출석 버튼을 누르세요",
            pkg = GALAXY_STORE_PACKAGE,
            oldUrls = listOf(GALAXY_STORE_EVENTS),
        ),
        KnownPlace(
            key = "one_store",
            name = "원스토어 날마다 포인트",
            url = ONE_STORE_ATTEND,
            memo = "홍보 창이 뜨면 닫고 출석 버튼을 누르세요",
            pkg = ONE_STORE_PACKAGE,
        ),
        KnownPlace(
            key = "aliexpress",
            name = "알리익스프레스 코인",
            url = ALIEXPRESS_COINS,
            memo = "코인 화면이 열리면 출석 버튼을 누르세요",
            pkg = ALIEXPRESS_PACKAGE,
        ),
    )

    /**
     * 설치된 앱 중 아직 등록하지 않은 곳을 고른다.
     * - 설치되지 않았으면 건너뛰고 기억하지 않는다(나중에 설치하면 그때 등록).
     * - 이미 같은 주소나 같은 앱으로 등록돼 있으면 넣지 않고 기억만 한다.
     * - 한 번 기억한 키는 다시 넣지 않는다(사용자가 지운 곳이 되살아나지 않게).
     */
    fun planSeed(
        catalog: List<KnownPlace>,
        installed: Set<String>,
        seeded: Set<String>,
        existingUrls: Set<String>,
        existingPkgs: Set<String>,
    ): SeedPlan {
        val add = mutableListOf<KnownPlace>()
        val mark = mutableSetOf<String>()
        for (k in catalog) {
            if (k.key in seeded || k.pkg !in installed) continue
            mark += k.key
            if (k.url !in existingUrls && k.pkg !in existingPkgs) add += k
        }
        return SeedPlan(add, mark)
    }

    /** 예전 주소로 등록된 곳의 새 주소. 해당 없으면 null. */
    fun upgradedUrl(catalog: List<KnownPlace>, url: String): KnownPlace? =
        catalog.firstOrNull { url in it.oldUrls }
}
