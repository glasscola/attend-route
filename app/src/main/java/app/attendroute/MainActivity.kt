package app.attendroute

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings as SysSettings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.attendroute.alarm.Alarms
import app.attendroute.data.CheckRecord
import app.attendroute.data.Place
import app.attendroute.data.Repo
import app.attendroute.logic.Catalog
import app.attendroute.logic.Rules
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

class MainActivity : ComponentActivity() {
    private lateinit var repo: Repo

    /** 진행 중인 출석. null이면 진행 화면을 닫은 상태. */
    private val runningId = MutableStateFlow<Long?>(null)
    /** 공유로 등록한 결과. 화면에 "등록했어요"·"바꿀까요?"를 띄운다. */
    private val shareOutcome = MutableStateFlow<Repo.ShareResult?>(null)
    private val today = MutableStateFlow(Rules.dayKey(LocalDate.now()))
    private var tab by mutableIntStateOf(0)

    /** 첫 실행(또는 새로 설치한 출석 앱)에서 자동 등록한 곳 이름. 안내 카드에 보인다. */
    private val seededNames = MutableStateFlow<List<String>>(emptyList())

    /**
     * 차례로 열기 상태.
     * [routeOpenId] = 차례로 열기로 연 곳, [routeAway] = 그 화면으로 나가 있는 중.
     * 돌아오면(onStart) 완료로 기록하고 [Rules.AUTO_NEXT_SECONDS]초 뒤 다음 곳을 연다.
     */
    private var routeOpenId: Long? = null
    private var routeOpenedAt = 0L
    private var routeAway = false
    private var returning = false
    private val autoNext = MutableStateFlow<AutoNext?>(null)
    private var autoJob: Job? = null

    /** 방금 완료로 기록한 곳과 다음 곳. [paused]면 초 세기를 멈춘 상태. */
    data class AutoNext(val doneId: Long, val next: Place?, val secs: Int, val paused: Boolean)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = Repo(this)
        lifecycleScope.launch {
            val added = repo.seedKnown { pkg -> packageManager.getLaunchIntentForPackage(pkg) != null }
            if (added.isNotEmpty()) seededNames.value = added
        }
        handle(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                today.value = Rules.dayKey(LocalDate.now())
            }
        }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF3D5AFE))) {
                AppScreen()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        val id = routeOpenId
        if (routeAway && id != null) {
            routeOpenId = null
            routeAway = false
            if (Rules.countsAsVisit(SystemClock.elapsedRealtime() - routeOpenedAt)) {
                returning = true
                lifecycleScope.launch { onReturned(id) }
            }
            // 너무 빨리 돌아오면 진행 카드의 버튼으로 직접 고른다.
        }
    }

    override fun onStop() {
        super.onStop()
        if (routeOpenId != null) routeAway = true
        // 초를 세는 중에 다른 화면으로 나가면 멈춘다(백그라운드에서 다음 곳을 열지 않는다).
        if (autoJob?.isActive == true) {
            autoJob?.cancel()
            autoNext.value = autoNext.value?.copy(paused = true)
        }
    }

    private fun handle(intent: Intent?) {
        when (intent?.action) {
            ACTION_START -> {
                // 출석 화면에서 알림으로 돌아온 경우는 onStart가 처리한다(두 곳이 겹쳐 열리지 않게).
                val counting = autoNext.value?.paused == false
                if (!routeAway && !returning && !counting) lifecycleScope.launch { startNext() }
            }
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val url = Rules.extractUrl(text)
                    ?.let { Rules.normalizeUrl(it) }
                if (url == null) {
                    Toast.makeText(this, "공유한 내용에서 주소를 찾지 못했어요.", Toast.LENGTH_LONG).show()
                } else {
                    val pkg = sharePackage()
                    repo.settings.pendingPkg = null
                    val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()
                        ?.takeIf { it.isNotEmpty() && Rules.extractUrl(it) == null }?.take(30)
                    val name = subject ?: pkg?.let { appLabel(it) } ?: Rules.hostOf(url) ?: "출석 화면"
                    lifecycleScope.launch {
                        shareOutcome.value = repo.registerShared(url, name, pkg)
                        tab = 1
                    }
                }
            }
        }
    }

    /**
     * 공유를 보낸 앱. 등록하려고 연 앱(pendingPkg)이 먼저이고, 없으면 보낸 앱(referrer).
     * 브라우저는 넣지 않는다(브라우저 탭으로 열어 로그인을 유지).
     */
    private fun sharePackage(): String? {
        val fromRef = referrer?.takeIf { it.scheme == "android-app" }?.host
        return listOfNotNull(repo.settings.pendingPkg, fromRef)
            .firstOrNull { it != packageName && it != "android" && !isBrowser(it) && isInstalled(it) }
    }

    private fun isInstalled(pkg: String) = packageManager.getLaunchIntentForPackage(pkg) != null

    private fun isBrowser(pkg: String): Boolean =
        packageManager.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
            PackageManager.MATCH_ALL,
        ).any { it.activityInfo.packageName == pkg }

    /** 등록하려고 앱을 연다. 출석체크 화면에서 공유하면 그 앱으로 열리게 저장된다. */
    private fun openForRegister(pkg: String) {
        val launch = packageManager.getLaunchIntentForPackage(pkg) ?: return
        repo.settings.pendingPkg = pkg
        startActivity(launch)
        Toast.makeText(this, "출석체크 화면까지 들어가서 [공유] → [출석 루트]를 누르세요", Toast.LENGTH_LONG).show()
    }

    private fun openBrowserForRegister() {
        repo.settings.pendingPkg = null
        try {
            startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER))
            Toast.makeText(this, "출석 페이지를 열고 [공유] → [출석 루트]를 누르세요", Toast.LENGTH_LONG).show()
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "브라우저를 찾지 못했어요.", Toast.LENGTH_SHORT).show()
        }
    }

    /** 오늘 남은 첫 장소를 열고 진행 화면을 띄운다. */
    private suspend fun startNext() {
        autoJob?.cancel()
        autoNext.value = null
        val next = repo.pendingToday().firstOrNull()
        if (next == null) {
            runningId.value = null
            // 다 끝났으면 떠 있는 출석 알림도 지운다.
            androidx.core.app.NotificationManagerCompat.from(this).cancel(Alarms.NOTIFICATION_ID)
            Toast.makeText(this, "오늘 출석을 모두 마쳤어요.", Toast.LENGTH_SHORT).show()
            return
        }
        openRoute(next)
    }

    /** 차례로 열기로 연다. 돌아오면 완료로 기록된다. */
    private fun openRoute(place: Place) {
        runningId.value = place.id
        routeAway = false
        if (Opener.open(this, place) == Opener.How.FAILED) {
            routeOpenId = null
            Toast.makeText(this, "이 주소를 열 수 있는 앱이 없어요.", Toast.LENGTH_LONG).show()
        } else {
            routeOpenId = place.id
            routeOpenedAt = SystemClock.elapsedRealtime()
        }
    }

    /** 출석 화면에서 돌아왔다: 완료로 기록하고 몇 초 뒤 다음 곳을 연다. */
    private suspend fun onReturned(id: Long) {
        try {
            repo.mark(id, Repo.STATUS_DONE)
            tab = 0
            val next = repo.pendingToday().firstOrNull()
            if (next == null) {
                runningId.value = null
                androidx.core.app.NotificationManagerCompat.from(this).cancel(Alarms.NOTIFICATION_ID)
                autoNext.value = AutoNext(id, null, 0, paused = true)
                Toast.makeText(this, "오늘 출석 끝 · 연속 ${repo.streakNow()}일", Toast.LENGTH_SHORT).show()
                return
            }
            autoNext.value = AutoNext(id, next, Rules.AUTO_NEXT_SECONDS, paused = false)
            runCountdown()
        } finally {
            returning = false
        }
    }

    private fun runCountdown() {
        autoJob?.cancel()
        autoJob = lifecycleScope.launch {
            for (s in Rules.AUTO_NEXT_SECONDS downTo 1) {
                autoNext.value = autoNext.value?.copy(secs = s, paused = false) ?: return@launch
                delay(1000)
            }
            val next = autoNext.value?.next ?: return@launch
            autoNext.value = null
            openRoute(next)
        }
    }

    private fun pauseCountdown() {
        autoJob?.cancel()
        autoNext.value = autoNext.value?.copy(paused = true)
    }

    private fun openPlace(place: Place) {
        if (Opener.open(this, place) == Opener.How.FAILED) {
            Toast.makeText(this, "이 주소를 열 수 있는 앱이 없어요.", Toast.LENGTH_LONG).show()
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun AppScreen() {
        val places by repo.dao.placesFlow().collectAsState(initial = emptyList())
        val day by today.collectAsState()
        val records by remember(day) { repo.dao.recordsFlow(day) }.collectAsState(initial = emptyList())
        val doneDays by repo.dao.doneDaysFlow().collectAsState(initial = emptyList())
        val running by runningId.collectAsState()
        val outcome by shareOutcome.collectAsState()
        val auto by autoNext.collectAsState()
        var editing by remember { mutableStateOf<Draft?>(null) }
        var adding by remember { mutableStateOf(false) }
        var grid by remember { mutableStateOf<GridMode?>(null) }
        var homeAdded by remember { mutableStateOf<Place?>(null) }


        Scaffold(
            topBar = { TopAppBar(title = { Text("출석 루트", fontWeight = FontWeight.Bold) }) },
            bottomBar = {
                NavigationBar {
                    listOf("오늘", "장소", "설정").forEachIndexed { i, label ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i },
                            icon = { Text(listOf("✓", "≡", "⚙")[i], fontSize = 18.sp) },
                            label = { Text(label) },
                        )
                    }
                }
            },
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                when (tab) {
                    0 -> TodayTab(places, records, doneDays, running, auto, onAdd = { adding = true })
                    1 -> PlacesTab(places, onEdit = { editing = it }, onAdd = { adding = true })
                    else -> SettingsTab()
                }
            }
        }

        if (adding) {
            AddGuideDialog(
                places = places,
                onPickApp = { adding = false; grid = GridMode.OPEN },
                onBrowser = { adding = false; openBrowserForRegister() },
                onNoShare = { adding = false; grid = GridMode.HOME },
                onManual = { adding = false; editing = Draft() },
                onDismiss = { adding = false },
            )
        }
        grid?.let { mode ->
            AppGrid(mode, onDismiss = { grid = null }) { pkg, label ->
                grid = null
                if (mode == GridMode.OPEN) {
                    openForRegister(pkg)
                } else {
                    lifecycleScope.launch {
                        val (p, isNew) = repo.registerAppHome(pkg, label, "")
                        if (isNew) {
                            homeAdded = p
                        } else {
                            Toast.makeText(this@MainActivity, "이미 등록된 앱이에요: ${p.name}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
        homeAdded?.let { p ->
            AlertDialog(
                onDismissRequest = { homeAdded = null },
                title = { Text("등록했어요") },
                text = {
                    Text(
                        "${p.name}: 앱 첫 화면이 열려요. 출석 메뉴는 직접 눌러 주세요.\n" +
                            "나중에 출석체크 화면에서 공유하면 그 화면이 바로 열리게 바꿀 수 있어요.",
                    )
                },
                confirmButton = { TextButton(onClick = { homeAdded = null }) { Text("확인") } },
                dismissButton = {
                    TextButton(onClick = { homeAdded = null; editing = Draft.of(p) }) { Text("메모 남기기") }
                },
            )
        }
        outcome?.let { o -> ShareOutcomeDialog(o, onRename = { editing = Draft.of(it) }) }
        editing?.let { draft ->
            PlaceDialog(draft, onDismiss = { editing = null })
        }
    }

    @Composable
    private fun TodayTab(
        places: List<Place>,
        records: List<CheckRecord>,
        doneDays: List<String>,
        running: Long?,
        auto: AutoNext?,
        onAdd: () -> Unit,
    ) {
        val scope = rememberCoroutineScope()
        val seeded by seededNames.collectAsState()
        var canNotify by remember { mutableStateOf(Alarms.canNotify(this)) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            canNotify = it
        }
        val active = places.filter { it.enabled }
        val byId = records.associateBy { it.placeId }
        val remaining = active.count { it.id !in byId }
        val streak = Rules.streak(doneDays.toSet(), LocalDate.now())
        val resting = repo.settings.restDay == repo.today()

        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (seeded.isNotEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE6F4EA))) {
                        Column(Modifier.padding(12.dp).fillMaxWidth()) {
                            Text("설치된 출석 앱을 찾아 등록했어요", fontWeight = FontWeight.SemiBold)
                            Text(seeded.joinToString(", "))
                            Text("장소 탭에서 끄거나 지울 수 있어요.", color = Color.Gray, fontSize = 13.sp)
                            TextButton(onClick = { seededNames.value = emptyList() }) { Text("확인") }
                        }
                    }
                }
            }
            if (!canNotify && Build.VERSION.SDK_INT >= 33) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE))) {
                        Column(Modifier.padding(12.dp).fillMaxWidth()) {
                            Text("매일 ${repo.settings.notifyTime}에 출석 알림을 보내려면 허용해 주세요.")
                            Button(onClick = { permission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) {
                                Text("알림 허용")
                            }
                        }
                    }
                }
            }
            if (auto != null) {
                item { AutoNextCard(auto, places, byId, remaining, streak) }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE8EAFF))) {
                    Column(Modifier.padding(16.dp).fillMaxWidth()) {
                        Text(
                            if (active.isEmpty()) "출석할 곳을 등록하세요"
                            else if (remaining == 0) "오늘 출석 끝!" else "오늘 ${remaining}곳 남음",
                            fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        )
                        Text("연속 ${streak}일" + if (resting) " · 오늘은 쉬는 날" else "")
                        if (active.isEmpty()) {
                            Spacer(Modifier.padding(4.dp))
                            Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("＋ 출석 화면 추가") }
                        }
                        Spacer(Modifier.padding(4.dp))
                        if (remaining > 0 && running == null && auto == null) {
                            Button(onClick = { scope.launch { startNext() } }, modifier = Modifier.fillMaxWidth()) {
                                Text("출석 시작")
                            }
                        }
                    }
                }
            }
            val current = places.firstOrNull { it.id == running }
            if (current != null && auto == null) {
                item { ProgressCard(current, active, byId.keys) }
            }
            items(active, key = { it.id }) { place ->
                val rec = byId[place.id]
                Card {
                    Row(Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(place.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                when (rec?.status) {
                                    Repo.STATUS_DONE -> "완료"
                                    Repo.STATUS_SKIPPED -> "건너뜀"
                                    else -> "남음"
                                },
                                color = if (rec == null) Color(0xFF3D5AFE) else Color.Gray,
                            )
                        }
                        if (rec == null) {
                            TextButton(onClick = { openPlace(place) }) { Text("열기") }
                        } else {
                            TextButton(onClick = { scope.launch { repo.unmark(place.id) } }) { Text("되돌리기") }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ProgressCard(place: Place, active: List<Place>, recorded: Set<Long>) {
        val scope = rememberCoroutineScope()
        val index = active.indexOfFirst { it.id == place.id } + 1
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF4E0))) {
            Column(Modifier.padding(16.dp).fillMaxWidth()) {
                Text("진행 중 ${index}/${active.size}", color = Color.Gray)
                Text(place.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (place.memo.isNotBlank()) Text(place.memo)
                Text(
                    "출석 화면에서 직접 출석하고 돌아오면 완료로 기록하고 다음 곳을 열어요. " +
                        "바로 돌아왔거나 열리지 않았으면 아래에서 고르세요.",
                    color = Color.Gray, fontSize = 13.sp,
                )
                Spacer(Modifier.padding(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { scope.launch { repo.mark(place.id, Repo.STATUS_DONE); startNext() } },
                        enabled = place.id !in recorded,
                    ) { Text("완료하고 다음") }
                    OutlinedButton(
                        onClick = { scope.launch { repo.mark(place.id, Repo.STATUS_SKIPPED); startNext() } },
                        enabled = place.id !in recorded,
                    ) { Text("건너뛰기") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { openRoute(place) }) { Text("다시 열기") }
                    TextButton(onClick = { runningId.value = null }) { Text("그만하기") }
                }
            }
        }
    }

    /** 돌아온 뒤: "3초 뒤 다음: ○○ [멈춤]" 또는 멈춘 뒤 고치기. */
    @Composable
    private fun AutoNextCard(
        auto: AutoNext,
        places: List<Place>,
        byId: Map<Long, CheckRecord>,
        remaining: Int,
        streak: Int,
    ) {
        val scope = rememberCoroutineScope()
        val doneName = places.firstOrNull { it.id == auto.doneId }?.name ?: "방금 연 곳"
        val status = byId[auto.doneId]?.status
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF4E0))) {
            Column(Modifier.padding(16.dp).fillMaxWidth()) {
                Text(
                    "$doneName: " + when (status) {
                        Repo.STATUS_DONE -> "완료로 기록했어요"
                        Repo.STATUS_SKIPPED -> "건너뜀으로 고쳤어요"
                        else -> "남음으로 되돌렸어요"
                    },
                    fontWeight = FontWeight.SemiBold,
                )
                if (!auto.paused && auto.next != null) {
                    Text("${auto.secs}초 뒤 다음: ${auto.next.name}", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.padding(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { pauseCountdown() }) { Text("멈춤") }
                        OutlinedButton(onClick = { scope.launch { startNext() } }) { Text("지금 열기") }
                    }
                } else {
                    if (remaining == 0) {
                        Text("오늘 출석 끝 · 연속 ${streak}일", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Text("멈췄어요. 남은 곳 ${remaining}곳", color = Color.Gray)
                    }
                    Spacer(Modifier.padding(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (remaining > 0) {
                            Button(onClick = { scope.launch { startNext() } }) { Text("계속") }
                        }
                        if (status == Repo.STATUS_DONE) {
                            OutlinedButton(onClick = { scope.launch { repo.markSkippedInstead(auto.doneId) } }) {
                                Text("건너뜀으로")
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (status != null) {
                            TextButton(onClick = { scope.launch { repo.unmark(auto.doneId) } }) { Text("되돌리기") }
                        }
                        TextButton(onClick = { autoNext.value = null; runningId.value = null }) { Text("닫기") }
                    }
                }
            }
        }
    }

    @Composable
    private fun PlacesTab(places: List<Place>, onEdit: (Draft) -> Unit, onAdd: () -> Unit) {
        val scope = rememberCoroutineScope()
        var deleting by remember { mutableStateOf<Place?>(null) }
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("＋ 출석 화면 추가") }
                Text(
                    "출석체크 화면에서 [공유] → [출석 루트]를 누르면 바로 등록돼요. " +
                        "출석 화면이 바뀌면 같은 방법으로 다시 공유하세요.",
                    color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
                )
            }
            items(places, key = { it.id }) { place ->
                Card(onClick = { onEdit(Draft.of(place)) }) {
                    Column(Modifier.padding(12.dp).fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(place.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (place.url.isBlank()) "앱 첫 화면 · " + appLabel(place.targetPackage)
                                    else "출석 화면 바로 · " + (Rules.hostOf(place.url) ?: place.url),
                                    color = Color.Gray, fontSize = 12.sp, maxLines = 1,
                                )
                            }
                            Switch(checked = place.enabled, onCheckedChange = { on ->
                                scope.launch { repo.setEnabled(place, on) }
                            })
                        }
                        Row {
                            TextButton(onClick = { scope.launch { repo.move(place.id, -1) } }) { Text("▲") }
                            TextButton(onClick = { scope.launch { repo.move(place.id, 1) } }) { Text("▼") }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { openPlace(place) }) { Text("시험 열기") }
                            TextButton(onClick = { onEdit(Draft.of(place)) }) { Text("수정") }
                            TextButton(onClick = { deleting = place }) { Text("삭제", color = Color(0xFFD32F2F)) }
                        }
                    }
                }
            }
        }
        deleting?.let { p ->
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text("삭제할까요?") },
                text = { Text("'${p.name}'과 이 장소의 출석 기록을 지웁니다.") },
                confirmButton = {
                    TextButton(onClick = { scope.launch { repo.remove(p.id) }; deleting = null }) { Text("삭제") }
                },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text("취소") } },
            )
        }
    }

    @Composable
    private fun PlaceDialog(draft: Draft, onDismiss: () -> Unit) {
        val scope = rememberCoroutineScope()
        var name by remember { mutableStateOf(draft.name) }
        var url by remember { mutableStateOf(draft.url) }
        var memo by remember { mutableStateOf(draft.memo) }
        var pkg by remember { mutableStateOf(draft.targetPackage) }
        var picking by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(if (draft.id == null) "출석할 곳 추가" else "출석할 곳 수정") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("이름") }, singleLine = true)
                    OutlinedTextField(
                        url, { url = it }, singleLine = true,
                        label = { Text(if (pkg == null) "출석 화면 주소" else "출석 화면 주소(비우면 앱 첫 화면)") },
                    )
                    OutlinedTextField(memo, { memo = it }, label = { Text("메모(선택)") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("열 앱", fontWeight = FontWeight.SemiBold)
                            Text(pkg?.let { appLabel(it) } ?: "자동(주소에 맞는 앱 → 브라우저)", color = Color.Gray, fontSize = 13.sp)
                        }
                        TextButton(onClick = { picking = true }) { Text("바꾸기") }
                    }
                    error?.let { Text(it, color = Color(0xFFD32F2F)) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        when (repo.savePlace(draft.id, name, url, memo, pkg)) {
                            Repo.SaveResult.Ok -> onDismiss()
                            Repo.SaveResult.BadUrl -> error = "주소 형식을 확인하세요. 예: https://example.com"
                            Repo.SaveResult.Duplicate -> error = "이미 등록한 주소예요."
                            Repo.SaveResult.EmptyName -> error = "이름을 입력하세요."
                        }
                    }
                }) { Text("저장") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
        )
        if (picking) {
            AppPicker(
                onPick = { picked ->
                    pkg = picked
                    if (picked != null && name.isBlank()) name = appLabel(picked)
                    picking = false
                },
                onDismiss = { picking = false },
            )
        }
    }

    enum class GridMode { OPEN, HOME }

    /** [＋ 출석 화면 추가]: 출석체크 화면까지 가서 공유하는 방법을 안내한다. */
    @Composable
    private fun AddGuideDialog(
        places: List<Place>,
        onPickApp: () -> Unit,
        onBrowser: () -> Unit,
        onNoShare: () -> Unit,
        onManual: () -> Unit,
        onDismiss: () -> Unit,
    ) {
        val scope = rememberCoroutineScope()
        // 공유 버튼이 없는 곳을 위해 미리 찾아 둔 출석(설치돼 있고 아직 등록 안 한 것).
        val suggestions = Catalog.known.filter { k ->
            isInstalled(k.pkg) && places.none { it.url == k.url || it.targetPackage == k.pkg }
        }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("출석 화면 등록") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. 출석할 앱이나 사이트를 열어 출석체크 화면까지 들어가세요")
                    Text("2. 그 화면에서 [공유] → [출석 루트]를 누르세요")
                    Text("3. 끝! 다음부터 그 화면이 바로 열려요")
                    Button(onClick = onPickApp, modifier = Modifier.fillMaxWidth()) { Text("앱 고르기") }
                    OutlinedButton(onClick = onBrowser, modifier = Modifier.fillMaxWidth()) { Text("브라우저 열기") }
                    suggestions.forEach { k ->
                        OutlinedButton(
                            onClick = {
                                scope.launch { repo.addPlace(k.name, k.url, k.pkg, k.memo) }
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("추천: ${k.name}") }
                    }
                    TextButton(onClick = onNoShare) { Text("공유 버튼이 없나요? → 앱 첫 화면으로 등록") }
                    TextButton(onClick = onManual) { Text("주소 직접 입력") }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        )
    }

    /** 앱 아이콘 격자. 한 번 누르면 고른다. */
    @Composable
    private fun AppGrid(mode: GridMode, onDismiss: () -> Unit, onPick: (String, String) -> Unit) {
        val apps = remember {
            val pm = packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .filter { it.activityInfo.packageName != packageName }
                .distinctBy { it.activityInfo.packageName }
                .sortedBy { it.loadLabel(pm).toString() }
        }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(if (mode == GridMode.OPEN) "어느 앱에서 출석하세요?" else "첫 화면을 열 앱") },
            text = {
                Column {
                    Text(
                        if (mode == GridMode.OPEN) "앱이 열리면 출석체크 화면까지 들어가서 [공유] → [출석 루트]를 누르세요."
                        else "누르면 바로 등록돼요. 매일 그 앱의 첫 화면이 열려요.",
                        color = Color.Gray, fontSize = 13.sp,
                    )
                    Spacer(Modifier.padding(4.dp))
                    LazyVerticalGrid(GridCells.Fixed(4), modifier = Modifier.heightIn(max = 420.dp)) {
                        items(apps.size) { i ->
                            val info = apps[i]
                            val label = remember(info) { info.loadLabel(packageManager).toString() }
                            val icon = remember(info) {
                                info.loadIcon(packageManager).toBitmap(96, 96).asImageBitmap()
                            }
                            Column(
                                Modifier.clickable { onPick(info.activityInfo.packageName, label) }.padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Image(icon, contentDescription = label, modifier = Modifier.size(44.dp))
                                Text(
                                    label, fontSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        )
    }

    /** 공유로 등록한 뒤: 등록했어요 / 이미 있어요 / 바꿀까요? */
    @Composable
    private fun ShareOutcomeDialog(o: Repo.ShareResult, onRename: (Place) -> Unit) {
        val close = { shareOutcome.value = null }
        when (o) {
            is Repo.ShareResult.Added -> AlertDialog(
                onDismissRequest = close,
                title = { Text("등록했어요") },
                text = { Text("${o.place.name}\n다음부터 이 출석 화면이 바로 열려요.") },
                confirmButton = { TextButton(onClick = close) { Text("확인") } },
                dismissButton = { TextButton(onClick = { close(); onRename(o.place) }) { Text("이름 바꾸기") } },
            )
            is Repo.ShareResult.Exists -> AlertDialog(
                onDismissRequest = close,
                title = { Text("이미 등록돼 있어요") },
                text = { Text("${o.place.name}의 출석 화면과 같아요.") },
                confirmButton = { TextButton(onClick = close) { Text("확인") } },
            )
            is Repo.ShareResult.SameSite -> AlertDialog(
                onDismissRequest = close,
                title = { Text("출석 화면을 바꿀까요?") },
                text = { Text("'${o.old.name}'에 등록된 화면을 방금 공유한 화면으로 바꿔요.") },
                confirmButton = {
                    TextButton(onClick = {
                        lifecycleScope.launch { repo.replaceUrl(o.old, o.url, o.pkg) }
                        Toast.makeText(this, "바꿨어요", Toast.LENGTH_SHORT).show()
                        close()
                    }) { Text("바꾸기") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            lifecycleScope.launch { repo.addPlace(o.name, o.url, o.pkg) }
                            close()
                        }) { Text("따로 추가") }
                        TextButton(onClick = close) { Text("취소") }
                    }
                },
            )
        }
    }

    /** 홈 화면에 보이는 앱 목록에서 고른다. null = 자동. */
    @Composable
    private fun AppPicker(onPick: (String?) -> Unit, onDismiss: () -> Unit) {
        val apps = remember {
            val pm = packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .filter { it.first != packageName }
                .distinctBy { it.first }
                .sortedBy { it.second }
        }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("열 앱 고르기") },
            text = {
                LazyColumn(Modifier.fillMaxWidth()) {
                    item {
                        TextButton(onClick = { onPick(null) }, modifier = Modifier.fillMaxWidth()) {
                            Text("자동(주소에 맞는 앱 → 브라우저)", modifier = Modifier.fillMaxWidth())
                        }
                    }
                    items(apps, key = { it.first }) { (pkgName, label) ->
                        TextButton(onClick = { onPick(pkgName) }, modifier = Modifier.fillMaxWidth()) {
                            Text(label, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        )
    }

    private fun appLabel(pkg: String?): String {
        if (pkg == null) return "자동"
        return runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault("설치되지 않은 앱")
    }

    @Composable
    private fun SettingsTab() {
        val s = repo.settings
        var notify by remember { mutableStateOf(s.notifyTime) }
        var hourly by remember { mutableStateOf(s.hourlyRepeat) }
        var exact by remember { mutableStateOf(s.exactWanted) }
        var canNotify by remember { mutableStateOf(Alarms.canNotify(this)) }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            canNotify = it
        }

        fun pick(initial: LocalTime, onPick: (LocalTime) -> Unit) {
            TimePickerDialog(this, { _, h, m -> onPick(LocalTime.of(h, m)) }, initial.hour, initial.minute, true).show()
        }

        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!canNotify && Build.VERSION.SDK_INT >= 33) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEBEE))) {
                    Column(Modifier.padding(12.dp)) {
                        Text("알림 권한이 꺼져 있어 출석 알림을 보낼 수 없어요.")
                        Button(onClick = { permission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) {
                            Text("알림 허용")
                        }
                    }
                }
            }
            // notify·hourly가 바뀌면 다시 그려지면서 다음 알림도 다시 계산된다.
            val next = remember(notify, hourly) { Alarms.nextAlarm(this@MainActivity) }
            Text(
                "다음 알림: " + (if (next.toLocalDate() == LocalDate.now()) "오늘 " else "내일 ") +
                    "%02d:%02d".format(next.hour, next.minute),
                color = Color(0xFF3D5AFE), fontWeight = FontWeight.SemiBold,
            )
            SettingRow("매일 알림", notify.toString()) {
                pick(notify) { notify = it; s.notifyTime = it; Alarms.scheduleAll(this@MainActivity) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("남았으면 1시간마다 다시 알림", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (hourly) "자정 전까지 (예: ${notify.hour}시 → ${(notify.hour + 1) % 24}시 → …)" else "끔",
                        color = Color.Gray, fontSize = 13.sp,
                    )
                }
                Switch(checked = hourly, onCheckedChange = { on ->
                    hourly = on
                    s.hourlyRepeat = on
                    Alarms.scheduleAll(this@MainActivity)
                })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("정확한 시각에 알림", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (exact && !Alarms.canExact(this@MainActivity)) "권한이 없어 10분 안에 울려요"
                        else if (exact) "정한 분에 울려요" else "정한 시각부터 10분 안에 울려요",
                        color = Color.Gray, fontSize = 13.sp,
                    )
                }
                Switch(checked = exact, onCheckedChange = { on ->
                    exact = on; s.exactWanted = on
                    if (on && !Alarms.canExact(this@MainActivity) && Build.VERSION.SDK_INT >= 31) {
                        startActivity(
                            Intent(SysSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")),
                        )
                    }
                    Alarms.scheduleAll(this@MainActivity)
                })
            }
            OutlinedButton(onClick = {
                lifecycleScope.launch {
                    val n = repo.pendingToday().size
                    if (n == 0) Toast.makeText(this@MainActivity, "남은 출석이 없어 알림을 보내지 않아요.", Toast.LENGTH_SHORT).show()
                    else Alarms.postReminder(this@MainActivity, n, again = false)
                }
            }) { Text("알림 미리 보기") }
            Text(
                "출석 루트는 출석 화면을 열어 주기만 합니다. 출석 버튼은 직접 누르세요. 비밀번호를 묻거나 저장하지 않고, 모든 기록은 이 휴대폰에만 있습니다.",
                color = Color.Gray, fontSize = 13.sp,
            )
        }
    }

    @Composable
    private fun SettingRow(title: String, value: String, onClick: () -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(value, color = Color.Gray)
            }
            TextButton(onClick = onClick) { Text("변경") }
            Spacer(Modifier.width(4.dp))
        }
    }

    data class Draft(
        val id: Long? = null,
        val name: String = "",
        val url: String = "",
        val memo: String = "",
        val targetPackage: String? = null,
    ) {
        companion object {
            fun of(p: Place) = Draft(p.id, p.name, p.url, p.memo, p.targetPackage)
        }
    }

    companion object {
        const val ACTION_START = "app.attendroute.START"
    }
}
