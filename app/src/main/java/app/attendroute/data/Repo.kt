package app.attendroute.data

import android.content.Context
import app.attendroute.logic.Catalog
import app.attendroute.logic.Rules
import java.time.LocalDate

/** 화면과 알림이 함께 쓰는 저장소 동작. */
class Repo(context: Context) {
    val dao = AttendDb.get(context).dao()
    val settings = Settings(context)

    fun today(): String = Rules.dayKey(LocalDate.now())

    sealed interface SaveResult {
        data object Ok : SaveResult
        data object BadUrl : SaveResult
        data object Duplicate : SaveResult
        data object EmptyName : SaveResult
    }

    suspend fun savePlace(
        id: Long?,
        name: String,
        urlInput: String,
        memo: String,
        targetPackage: String?,
    ): SaveResult {
        if (name.isBlank()) return SaveResult.EmptyName
        // 열 앱을 골랐으면 주소 없이도 저장한다(앱 첫 화면을 연다).
        val url = if (urlInput.isBlank() && targetPackage != null) {
            ""
        } else {
            Rules.normalizeUrl(urlInput)
                // 앱 전용 주소(확인된 출석 바로가기 등)는 열 앱이 정해져 있을 때만 그대로 저장한다.
                ?: urlInput.trim().takeIf { targetPackage != null && Rules.isAppLink(it) }
                ?: return SaveResult.BadUrl
        }
        if (url.isNotEmpty() && dao.countUrl(url, id ?: -1) > 0) return SaveResult.Duplicate
        if (id == null) {
            dao.insertPlace(
                Place(
                    name = name.trim(), url = url, memo = memo.trim(),
                    targetPackage = targetPackage, sortOrder = dao.maxOrder() + 1,
                ),
            )
        } else {
            val old = dao.place(id) ?: return SaveResult.Ok
            dao.updatePlace(old.copy(name = name.trim(), url = url, memo = memo.trim(), targetPackage = targetPackage))
        }
        return SaveResult.Ok
    }

    sealed interface ShareResult {
        /** 새로 등록했다. */
        data class Added(val place: Place) : ShareResult
        /** 같은 곳이 이미 있다: 출석 화면을 바꿀지 묻는다. */
        data class SameSite(
            val old: Place, val url: String, val pkg: String?, val name: String, val browser: String? = null,
        ) : ShareResult
        /** 똑같은 주소가 이미 있다. */
        data class Exists(val place: Place) : ShareResult
    }

    /** 출석 화면에서 공유로 들어온 주소를 입력 창 없이 등록한다. */
    suspend fun registerShared(url: String, name: String, pkg: String?, browser: String? = null): ShareResult {
        val places = dao.places()
        places.firstOrNull { it.url == url }?.let { return ShareResult.Exists(it) }
        places.firstOrNull { Rules.sameSite(it.url, it.targetPackage, url, pkg) }
            ?.let { return ShareResult.SameSite(it, url, pkg, name, browser) }
        return ShareResult.Added(addPlace(name, url, pkg, browser = browser))
    }

    /** "새로 추가"를 고른 경우. */
    suspend fun addPlace(name: String, url: String, pkg: String?, memo: String = "", browser: String? = null): Place {
        val id = dao.insertPlace(
            Place(name = name, url = url, memo = memo, targetPackage = pkg, sortOrder = dao.maxOrder() + 1,
                browserPackage = browser),
        )
        refreshDoneDay(today())
        return dao.place(id)!!
    }

    /** 이름만 바꾼다(공유 직후 등록 창에서). */
    suspend fun rename(place: Place, name: String) {
        if (name.isBlank() || name.trim() == place.name) return
        dao.updatePlace(place.copy(name = name.trim()))
    }

    /** 같은 곳의 출석 화면을 새 주소로 바꾼다(주소가 바뀌었을 때). */
    suspend fun replaceUrl(old: Place, url: String, pkg: String?, browser: String? = null) {
        dao.updatePlace(
            old.copy(url = url, targetPackage = pkg ?: old.targetPackage, browserPackage = browser ?: old.browserPackage),
        )
    }

    /** 공유 버튼이 없는 앱: 앱 첫 화면을 여는 곳으로 등록한다. 이미 있으면 그곳을 돌려준다. */
    suspend fun registerAppHome(pkg: String, label: String, memo: String): Pair<Place, Boolean> {
        dao.places().firstOrNull { it.targetPackage == pkg }?.let { return it to false }
        return addPlace(label, "", pkg, memo) to true
    }

    /**
     * 설치된 출석 앱 중 아직 등록하지 않은 곳을 자동으로 등록한다.
     * 앱을 열 때마다 불러도 되고, 새로 등록한 곳의 이름을 돌려준다.
     */
    suspend fun seedKnown(isInstalled: (String) -> Boolean): List<String> {
        // 예전 주소로 등록된 곳은 새 주소로 바꾼다(예: 이벤트 목록 → 출석 화면 바로).
        for (p in dao.places()) {
            val k = Catalog.upgradedUrl(Catalog.known, p.url) ?: continue
            val oldMemo = p.memo.isBlank() || p.memo.contains("맨 위의 '출석체크'")
            dao.updatePlace(p.copy(url = k.url, memo = if (oldMemo) k.memo else p.memo))
        }
        val existing = dao.places()
        val plan = Catalog.planSeed(
            catalog = Catalog.known,
            installed = Catalog.known.map { it.pkg }.filter(isInstalled).toSet(),
            seeded = settings.seededKeys,
            existingUrls = existing.map { it.url }.toSet(),
            existingPkgs = existing.mapNotNull { it.targetPackage }.toSet(),
        )
        for (k in plan.add) {
            dao.insertPlace(
                Place(name = k.name, url = k.url, memo = k.memo, targetPackage = k.pkg, sortOrder = dao.maxOrder() + 1),
            )
        }
        if (plan.markSeeded.isNotEmpty()) settings.seededKeys = settings.seededKeys + plan.markSeeded
        if (plan.add.isNotEmpty()) refreshDoneDay(today())
        return plan.add.map { it.name }
    }

    /** 완료로 기록한 곳을 건너뜀으로 고친다. */
    suspend fun markSkippedInstead(placeId: Long) {
        dao.deleteRecord(today(), placeId)
        mark(placeId, STATUS_SKIPPED)
    }

    suspend fun streakNow(): Int = Rules.streak(dao.doneDays().toSet(), LocalDate.now())

    suspend fun move(id: Long, delta: Int) {
        val list = dao.places().toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + delta
        if (from < 0 || to !in list.indices) return
        val item = list.removeAt(from)
        list.add(to, item)
        dao.updatePlaces(list.mapIndexed { i, p -> p.copy(sortOrder = i) })
    }

    /** 오늘 아직 기록이 없는 켜진 장소들(순서대로). */
    suspend fun pendingToday(): List<Place> {
        val done = dao.records(today()).map { it.placeId }.toSet()
        return dao.places().filter { it.enabled && it.id !in done }
    }

    /** 결과를 기록하고, 남은 곳이 없으면 출석한 날을 갱신한다. */
    suspend fun mark(placeId: Long, status: String) {
        val day = today()
        dao.insertRecord(CheckRecord(day, placeId, status, System.currentTimeMillis()))
        refreshDoneDay(day)
    }

    suspend fun unmark(placeId: Long) {
        val day = today()
        dao.deleteRecord(day, placeId)
        refreshDoneDay(day)
    }

    suspend fun setEnabled(place: Place, enabled: Boolean) {
        dao.updatePlace(place.copy(enabled = enabled))
        refreshDoneDay(today())
    }

    suspend fun remove(placeId: Long) {
        dao.removePlace(placeId)
        refreshDoneDay(today())
    }

    private suspend fun refreshDoneDay(day: String) {
        val records = dao.records(day)
        val recorded = records.map { it.placeId }.toSet()
        val enabled = dao.places().filter { it.enabled }
        val doneCount = records.count { it.status == STATUS_DONE }
        if (enabled.isNotEmpty() && enabled.all { it.id in recorded } && doneCount > 0) {
            dao.putDoneDay(DoneDay(day, doneCount))
        } else {
            dao.deleteDoneDay(day)
        }
    }

    companion object {
        const val STATUS_DONE = "DONE"
        const val STATUS_SKIPPED = "SKIPPED"
    }
}
