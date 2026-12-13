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

    /** 하나씩 확인한 곳만 넣는다(2026-12-13 기준 갤럭시 스토어뿐). */
    val known = listOf(
        KnownPlace(
            key = "galaxy_store",
            name = "갤럭시 스토어 출석체크",
            url = GALAXY_STORE_ATTEND,
            memo = "출석 화면이 열리면 출석 버튼을 누르세요",
            pkg = GALAXY_STORE_PACKAGE,
            oldUrls = listOf(GALAXY_STORE_EVENTS),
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
