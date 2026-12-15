package app.attendroute

import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.app.PendingIntent
import android.os.Build
import androidx.core.content.ContextCompat
import android.widget.RemoteViews
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings as SysSettings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.attendroute.alarm.Alarms
import app.attendroute.data.CheckRecord
import app.attendroute.data.Place
import app.attendroute.data.Repo
import app.attendroute.logic.Rules
import app.attendroute.ui.AppDialog
import app.attendroute.ui.AppSwitch
import app.attendroute.ui.AttendTheme
import app.attendroute.ui.BottomTabs
import app.attendroute.ui.BrandBar
import app.attendroute.ui.DialogActions
import app.attendroute.ui.Dim
import app.attendroute.ui.FieldShape
import app.attendroute.ui.Figure
import app.attendroute.ui.IconAction
import app.attendroute.ui.Ink
import app.attendroute.ui.Line
import app.attendroute.ui.LineIcons
import app.attendroute.ui.Mark
import app.attendroute.ui.Notice
import app.attendroute.ui.PrimaryButton
import app.attendroute.ui.ProgressLine
import app.attendroute.ui.SecondaryButton
import app.attendroute.ui.SectionTitle
import app.attendroute.ui.StatusMark
import app.attendroute.ui.SubText
import app.attendroute.ui.TextAction
import app.attendroute.ui.VBar
import app.attendroute.ui.fieldColors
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

    /** 방금 공유한 화면에 대한 안내(오류 화면·로그인 화면·사이트 첫 화면). */
    private enum class ShareNote { NONE, ERROR, LOGIN, HOME, APP_HOME }

    /** 다른 앱 위에 띄우는 [등록] 버튼과, 그 권한을 기다리는 앱. */
    private lateinit var bubble: RegisterBubble
    private val overlayAsk = MutableStateFlow<String?>(null)
    private var overlayWaiting: String? = null
    private val shareNote = MutableStateFlow(ShareNote.NONE)
    private val today = MutableStateFlow(Rules.dayKey(LocalDate.now()))

    /** 알림이 화면에 나올 수 있는지, 정확한 시각 예약을 할 수 있는지. 화면으로 돌아올 때마다 다시 본다. */
    private val notifyOk = MutableStateFlow(true)
    private val exactOk = MutableStateFlow(true)
    private val notifyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshAlertState()
    }
    private var tab by mutableIntStateOf(0)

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
        bubble = RegisterBubble(this)
        tab = savedInstanceState?.getInt(KEY_TAB, 0) ?: 0
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (Rules.handlesLaunch(restored = savedInstanceState != null, fromHistory = fromHistory)) handle(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                today.value = Rules.dayKey(LocalDate.now())
            }
        }
        setContent {
            AttendTheme {
                AppScreen()
            }
        }
    }

    /** 화면을 다시 만들어도(회전·글자 크기 등) 보던 탭을 유지한다. */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, tab)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshAlertState()
        checkReturned()
        // '다른 앱 위에 표시'를 허용하고 돌아왔으면 그 앱을 [등록] 버튼과 함께 연다.
        val waiting = overlayWaiting
        if (waiting != null && RegisterBubble.canShow(this)) {
            overlayWaiting = null
            launchWithBubble(waiting)
        } else {
            // 출석 루트로 돌아오면 떠 있던 [등록] 버튼은 치운다.
            bubble.hide()
        }
    }

    override fun onDestroy() {
        bubble.hide()
        super.onDestroy()
    }

    override fun onPause() {
        super.onPause()
        // 연 화면의 첫 화면이 투명하면(알리익스프레스) 이 화면이 멈춤(onStop)까지 가지 않는다.
        // 그래서 나간 것을 onPause로 본다(2026-12-15 노트9: 돌아와도 완료로 기록되지 않던 원인).
        if (routeOpenId != null) routeAway = true
    }

    private fun refreshAlertState() {
        notifyOk.value = Alarms.canNotify(this)
        val exact = Alarms.canExact(this)
        // '알람 및 리마인더'를 방금 허용하고 돌아왔으면 정확한 시각으로 다시 예약한다.
        if (exact && !exactOk.value) Alarms.scheduleAll(this)
        exactOk.value = exact
    }

    /**
     * 알림 권한 요청(안드로이드 13+). 두 번까지는 시스템 창으로 묻고, 그 뒤에는
     * 시스템이 창을 더 띄우지 않으므로 앱 알림 설정 화면을 연다.
     */
    private fun askNotify() {
        val s = repo.settings
        if (Build.VERSION.SDK_INT >= 33 && !notifyOk.value && s.notifyAsks < 2 &&
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            s.notifyAsks = s.notifyAsks + 1
            notifyPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = Intent(SysSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(SysSettings.EXTRA_APP_PACKAGE, packageName)
            runCatching { startActivity(intent) }
        }
    }

    /** '알람 및 리마인더'(정확한 시각 알람) 허용 화면을 연다. 안드로이드 14부터 새로 설치하면 꺼져 있다. */
    private fun askExact() {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            startActivity(
                Intent(SysSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")),
            )
        }
    }

    /** 알림이 안 나오거나 늦게 나올 상태면 이유와 고치는 버튼을 보인다. 둘 다 괜찮으면 아무것도 안 보인다. */
    @Composable
    private fun AlertSetup(modifier: Modifier = Modifier) {
        val okNotify by notifyOk.collectAsState()
        val okExact by exactOk.collectAsState()
        val time = Rules.ampm(repo.settings.notifyTime)
        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!okNotify) {
                Notice(
                    "알림이 꺼져 있어요",
                    "이대로면 매일 $time 출석 알림이 오지 않아요.",
                    accent = Ink.Red,
                ) { PrimaryButton("알림 켜기", onClick = { askNotify() }) }
            }
            if (!okExact) {
                Notice(
                    "알림이 최대 10분 늦을 수 있어요",
                    "‘알람 및 리마인더’를 허용하면 $time 정각에 와요.",
                    accent = Ink.Red,
                ) { PrimaryButton("허용하기", onClick = { askExact() }) }
            }
        }
    }

    /** 차례로 열기로 연 화면에서 돌아왔는지 본다. onStart가 아니라 onResume에서 부른다(위 onPause 참고). */
    private fun checkReturned() {
        val id = routeOpenId
        // 진행 화면을 닫았으면(그만하기·닫기) 돌아와도 완료로 기록하지 않는다.
        if (routeAway && id != null && runningId.value != id) {
            stopRoute()
        } else if (routeAway && id != null) {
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
                // 출석 화면에서 알림으로 돌아온 경우는 onResume이 처리한다(두 곳이 겹쳐 열리지 않게).
                val counting = autoNext.value?.paused == false
                if (!routeAway && !returning && !counting) lifecycleScope.launch { startNext() }
            }
            ACTION_PLACES -> tab = 1
            // 우리 브라우저 탭 버튼만 받는다(다른 앱이 보낸 등록 요청은 무시).
            ACTION_REGISTER_URL ->
                if (intent.getStringExtra(EXTRA_TOKEN) == repo.settings.registerToken) registerFromWeb(intent)
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val url = Rules.extractUrl(text)
                    ?.let { Rules.normalizeUrl(it) }
                if (url == null) {
                    // 무엇이 왔는지 보여 줘야 원인을 찾을 수 있다(2026-12-15 사용자: 계속 "주소를 못 찾음").
                    Toast.makeText(this, "공유한 내용에서 주소를 찾지 못했어요.\n받은 내용: ${text?.take(80) ?: "(없음)"}", Toast.LENGTH_LONG).show()
                } else {
                    val pkg = sharePackage()
                    val browser = shareBrowser()
                    repo.settings.pendingPkg = null
                    val rawSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()
                    val fromError = Rules.isErrorTitle(rawSubject)
                    val subject = rawSubject
                        ?.takeIf { it.isNotEmpty() && !fromError && Rules.extractUrl(it) == null }
                        ?.let { Rules.cleanTitle(it) }?.take(30)
                    val name = subject ?: pkg?.let { appLabel(it) } ?: Rules.siteLabel(url)
                    val note = when {
                        fromError -> ShareNote.ERROR
                        Rules.isLoginUrl(url) -> ShareNote.LOGIN
                        pkg == null && Rules.isHomePage(url) -> ShareNote.HOME
                        else -> ShareNote.NONE
                    }
                    lifecycleScope.launch {
                        shareNote.value = note
                        shareOutcome.value = repo.registerShared(url, name, pkg, browser)
                        tab = 1
                    }
                }
            }
        }
    }

    /**
     * 공유를 보낸 앱. 등록하려고 연 앱(pendingPkg)이 먼저이고, 없으면 보낸 앱(referrer).
     * 브라우저는 넣지 않는다(사이트는 출석 루트 안 브라우저로 연다).
     */
    private fun sharePackage(): String? {
        val fromRef = referrer?.takeIf { it.scheme == "android-app" }?.host
        return listOfNotNull(repo.settings.pendingPkg, fromRef)
            .firstOrNull { it != packageName && it != "android" && !isBrowser(it) && isInstalled(it) }
    }

    /** 공유를 보낸 앱이 브라우저면 그 브라우저(기록만 남긴다). */
    private fun shareBrowser(): String? =
        referrer?.takeIf { it.scheme == "android-app" }?.host
            ?.takeIf { it != packageName && isBrowser(it) }

    private fun isInstalled(pkg: String) = packageManager.getLaunchIntentForPackage(pkg) != null

    private fun isBrowser(pkg: String): Boolean =
        packageManager.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
            PackageManager.MATCH_ALL,
        ).any { it.activityInfo.packageName == pkg }

    /**
     * 등록하려고 앱을 연다. 출석 화면에서 공유하면 그 앱으로 열리게 저장된다.
     * 공유 버튼이 없는 앱이 많아 화면 아래에 둥근 [등록] 버튼을 띄운다(권한이 없으면 먼저 묻는다).
     */
    private fun openForRegister(pkg: String) {
        if (packageManager.getLaunchIntentForPackage(pkg) == null) return
        if (RegisterBubble.canShow(this)) launchWithBubble(pkg) else overlayAsk.value = pkg
    }

    /** 등록하려고 열 화면: 그 앱의 첫 화면. 다른 앱의 출석 화면 주소를 미리 넣어 두지 않는다(2026-12-15 사용자). */
    private fun openIntentFor(pkg: String): Intent? = packageManager.getLaunchIntentForPackage(pkg)

    private fun launchWithBubble(pkg: String) {
        val open = openIntentFor(pkg) ?: return
        repo.settings.pendingPkg = pkg
        try {
            startActivity(open)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "이 앱을 열 수 없어요.", Toast.LENGTH_SHORT).show()
            return
        }
        bubble.show(onRegister = { registerFromBubble(pkg) }, onClose = { bubble.hide() })
        Toast.makeText(
            this,
            if (!bubble.isShown) "출석 화면까지 들어가서 [공유] → [출석 루트]를 누르세요"
            else "출석 화면에서 [공유] → [출석 루트], 공유가 없으면 [등록]을 누르세요 (버튼은 맨 아래로 끌어내면 닫혀요)",
            Toast.LENGTH_LONG,
        ).show()
    }

    /**
     * [등록] 버튼: 그 앱을 앱 첫 화면으로 등록하고 출석 루트로 돌아온다.
     * 다른 앱의 지금 화면은 Android가 알려 주지 않는다. 그 화면 그대로 등록하려면 공유를 쓴다.
     */
    private fun registerFromBubble(pkg: String) {
        bubble.hide()
        repo.settings.pendingPkg = null
        lifecycleScope.launch {
            val (p, isNew) = repo.registerAppHome(pkg, appLabel(pkg), "")
            shareNote.value = ShareNote.APP_HOME
            shareOutcome.value = if (isNew) Repo.ShareResult.Added(p) else Repo.ShareResult.Exists(p)
            tab = 1
            startActivity(
                Intent(this@MainActivity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
    }

    /**
     * '사이트 열기': 크롬 탭(없으면 기본 브라우저 탭)을 구글 첫 화면으로 열고 아래 막대에 둥근 [등록]을 단다
     * (2026-12-15 사용자: 크롬이 열리고 알아서 들어가 [등록]). 누르면 브라우저가 지금 주소를 data로 넘겨준다.
     * 크롬 앱 자체에는 다른 앱이 버튼을 달 수 없어서 크롬 탭(Custom Tab)으로 연다.
     */
    private fun openWebForRegister() {
        repo.settings.pendingPkg = null
        val browser = CustomTabsClient.getPackageName(this, listOf(CHROME), true)
            ?: CustomTabsClient.getPackageName(this, null)
        val back = Intent(this, MainActivity::class.java).setAction(ACTION_REGISTER_URL)
            .putExtra(EXTRA_TOKEN, repo.settings.registerToken)
        val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val pending = PendingIntent.getActivity(this, REQ_REGISTER_URL, back, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
        val bar = RemoteViews(packageName, R.layout.ct_register_bar)
        val tab = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .setSecondaryToolbarViews(bar, intArrayOf(R.id.ct_register), pending)
            .build()
        if (browser != null) tab.intent.setPackage(browser)
        try {
            tab.launchUrl(this, Uri.parse(START_PAGE))
            Toast.makeText(this, "출석 화면까지 들어가서 아래 [등록]을 누르세요", Toast.LENGTH_LONG).show()
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "브라우저를 찾지 못했어요.", Toast.LENGTH_SHORT).show()
        }
    }

    /** 브라우저 탭의 [등록]: 브라우저가 넘겨준 지금 주소와 제목으로 등록한다(제목이 없으면 사이트 이름, 등록 창에서 고칠 수 있음). */
    private fun registerFromWeb(intent: Intent) {
        val url = intent.dataString?.let { Rules.normalizeUrl(it) }
        if (url == null) {
            // 예전에는 아무 안내 없이 끝나서 버튼이 안 눌린 것처럼 보였다(2026-12-15 사용자).
            Toast.makeText(this, "이 화면 주소는 등록할 수 없어요.\n받은 주소: ${intent.dataString?.take(80) ?: "(브라우저가 주소를 넘겨주지 않음)"}", Toast.LENGTH_LONG).show()
            return
        }
        val rawTitle = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()
        val fromError = Rules.isErrorTitle(rawTitle)
        val name = rawTitle
            ?.takeIf { it.isNotEmpty() && !fromError && Rules.extractUrl(it) == null && !it.contains("://") }
            ?.let { Rules.cleanTitle(it) }?.take(30)
            ?: Rules.siteLabel(url)
        val note = when {
            fromError -> ShareNote.ERROR
            Rules.isLoginUrl(url) -> ShareNote.LOGIN
            Rules.isHomePage(url) -> ShareNote.HOME
            else -> ShareNote.NONE
        }
        lifecycleScope.launch {
            shareNote.value = note
            shareOutcome.value = repo.registerShared(url, name, null, null)
            tab = 1
        }
    }

    /**
     * 오늘 남은 첫 장소를 열고 진행 화면을 띄운다.
     * 버튼에서 부를 때는 lifecycleScope로 부른다: 시작하자마자 카드가 바뀌어 카드의 scope가 취소되면
     * 다음 곳을 열지 못한다(2026-12-15 노트9: [지금 열기]를 눌러도 열리지 않음).
     */
    private suspend fun startNext() {
        autoJob?.cancel()
        autoNext.value = null
        val next = repo.pendingToday().firstOrNull()
        if (next == null) {
            stopRoute()
            // 다 끝났으면 떠 있는 출석 알림도 지운다.
            androidx.core.app.NotificationManagerCompat.from(this).cancel(Alarms.NOTIFICATION_ID)
            Toast.makeText(this, "오늘 출석을 모두 마쳤어요.", Toast.LENGTH_SHORT).show()
            return
        }
        openRoute(next)
    }

    /**
     * 차례로 열기를 끝낸다(그만하기·닫기·모두 마침).
     * 마지막에 연 곳을 잊어야, 나중에 다른 앱(공유 등)에서 돌아왔을 때 완료로 기록하고 다시 이어 가지 않는다.
     */
    private fun stopRoute() {
        autoJob?.cancel()
        autoNext.value = null
        routeOpenId = null
        routeAway = false
        runningId.value = null
    }

    /** 차례로 열기로 연다. 돌아오면 완료로 기록된다. */
    private fun openRoute(place: Place) {
        // 버튼을 빠르게 두 번 누르면 같은 곳이 두 번 열리던 것을 막는다.
        if (routeOpenId == place.id && SystemClock.elapsedRealtime() - routeOpenedAt < DOUBLE_TAP_MS) return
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

    /**
     * 로그인하느라 출석 화면까지 못 간 곳을 다시 연다(2026-12-15 원스토어: 로그인 뒤 메인으로 가 버림).
     * 다른 앱이 로그인을 마쳤는지는 알 수 없어서 자동으로는 못 하고, 돌아와서 한 번 누르게 한다.
     * 완료 기록을 지우고 같은 곳을 차례로 열기로 다시 연다(이번엔 로그인돼 있어 바로 들어간다).
     */
    private suspend fun reopenAfterLogin(id: Long) {
        autoJob?.cancel()
        autoNext.value = null
        repo.unmark(id)
        val place = repo.dao.place(id) ?: return
        openRoute(place)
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
        var grid by remember { mutableStateOf(false) }
        // 처음 켰을 때, 그리고 처음 등록한 뒤에 알림 권한을 자동으로 묻는다(안드로이드 13+, 최대 두 번).
        val hasPlaces = places.isNotEmpty()
        androidx.compose.runtime.LaunchedEffect(hasPlaces) {
            val asks = repo.settings.notifyAsks
            if (Build.VERSION.SDK_INT >= 33 && !Alarms.canNotify(this@MainActivity) &&
                (asks == 0 || (hasPlaces && asks == 1))
            ) askNotify()
        }

        Scaffold(
            containerColor = Ink.White,
            contentColor = Ink.Navy,
            topBar = { BrandBar("출석 루트") },
            bottomBar = { BottomTabs(tab, TABS) { tab = it } },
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
                onPickApp = { adding = false; grid = true },
                onBrowser = { adding = false; openWebForRegister() },
                onDismiss = { adding = false },
            )
        }
        if (grid) {
            AppGrid(onDismiss = { grid = false }) { pkg, _ ->
                grid = false
                openForRegister(pkg)
            }
        }
        val askOverlay by overlayAsk.collectAsState()
        askOverlay?.let { pkg ->
            AppDialog(
                title = "등록 버튼 띄우기",
                onDismiss = { overlayAsk.value = null },
                actions = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(
                            "허용하러 가기",
                            onClick = {
                                overlayAsk.value = null
                                overlayWaiting = pkg
                                startActivity(
                                    Intent(
                                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:$packageName"),
                                    ),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextAction(
                            "버튼 없이 열기",
                            onClick = {
                                overlayAsk.value = null
                                repo.settings.pendingPkg = pkg
                                openIntentFor(pkg)?.let { runCatching { startActivity(it) } }
                            },
                            modifier = Modifier.fillMaxWidth(), color = Ink.Navy,
                        )
                    }
                },
            ) {
                Text("공유 버튼이 없는 앱에서도 등록할 수 있게, 앱 위에 둥근 [등록] 버튼을 띄워요.")
                Text("‘출석 루트’의 ‘다른 앱 위에 표시’를 켜고 뒤로 돌아오세요.", color = Ink.Sub)
            }
        }
        outcome?.let { o -> ShareOutcomeDialog(o, onRename = { editing = Draft.of(it) }) }
        editing?.let { draft ->
            PlaceDialog(draft, onDismiss = { editing = null })
        }
    }

    // ───────────────────────── 오늘 ─────────────────────────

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
        val active = places.filter { it.enabled }
        val byId = records.associateBy { it.placeId }
        val remaining = active.count { it.id !in byId }
        val streak = Rules.streak(doneDays.toSet(), LocalDate.now())
        // 아래는 표시용 집계(켜 둔 곳만, 기존 기록을 그대로 읽는다). 건너뜀은 완료 수에 넣지 않는다.
        val doneCount = active.count { byId[it.id]?.status == Repo.STATUS_DONE }
        val skippedCount = active.count { byId[it.id]?.status == Repo.STATUS_SKIPPED }
        val current = places.firstOrNull { it.id == running }
        val nextId = auto?.next?.id
            ?: current?.id?.takeIf { it !in byId }
            ?: active.firstOrNull { it.id !in byId }?.id

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Dim.Screen, end = Dim.Screen, bottom = 24.dp),
        ) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    when {
                        auto != null -> AutoSummary(auto, places, byId, remaining)
                        active.isEmpty() -> EmptySummary(places.isNotEmpty(), streak, onAdd)
                        else -> {
                            StatusLine("오늘 남은 출석")
                            if (remaining == 0) Figure("0", "곳 · 오늘 출석 끝") else Figure("$remaining", "곳")
                        }
                    }
                    if (active.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        ProgressLine(doneCount.toFloat() / active.size)
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                            Text(
                                "$doneCount / ${active.size} 완료" + if (skippedCount > 0) " · ${skippedCount}곳 건너뜀" else "",
                                color = Ink.Sub, modifier = Modifier.weight(1f),
                            )
                            Text("연속 ${streak}일", color = Ink.Sub)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    when {
                        auto != null -> AutoActions(auto, byId, remaining)
                        current != null -> RunningBlock(current, active, byId.keys)
                        remaining > 0 && running == null -> PrimaryButton(
                            "출석 시작",
                            onClick = { lifecycleScope.launch { startNext() } },
                            modifier = Modifier.fillMaxWidth(),
                            trailing = LineIcons.ArrowRight,
                        )
                    }
                }
            }
            item { AlertSetup(Modifier.padding(top = 16.dp)) }
            if (active.isNotEmpty()) {
                item { SectionTitle("출석 목록", Modifier.padding(top = 24.dp, bottom = 4.dp)) }
                items(active, key = { it.id }) { place ->
                    val rec = byId[place.id]
                    TodayRow(
                        place = place,
                        status = rec?.status,
                        isNext = place.id == nextId,
                        inProgress = place.id == running && rec == null,
                        onOpen = { openPlace(place) },
                        onUndo = { scope.launch { repo.unmark(place.id) } },
                    )
                }
            }
        }
    }

    @Composable
    private fun StatusLine(text: String, icon: ImageVector? = null) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            if (icon != null) {
                Icon(icon, null, tint = Ink.Blue, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(text, color = Ink.Sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }

    @Composable
    private fun EmptySummary(hasPlaces: Boolean, streak: Int, onAdd: () -> Unit) {
        Text(
            "출석할 곳을 등록하세요", fontSize = 22.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (hasPlaces) SubText("장소 탭에서 다시 켤 수 있어요.", Modifier.padding(top = 4.dp))
        SubText("연속 ${streak}일", Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(16.dp))
        PrimaryButton("출석 화면 추가", onClick = onAdd, modifier = Modifier.fillMaxWidth(), leading = LineIcons.Plus)
    }

    /** 돌아온 직후: 같은 자리에 "3초 뒤 ○○", 멈춘 뒤에는 남은 곳. */
    @Composable
    private fun AutoSummary(auto: AutoNext, places: List<Place>, byId: Map<Long, CheckRecord>, remaining: Int) {
        val doneName = places.firstOrNull { it.id == auto.doneId }?.let { shownName(it) } ?: "방금 연 곳"
        val status = byId[auto.doneId]?.status
        val next = auto.next
        val counting = !auto.paused && next != null
        val result = when (status) {
            Repo.STATUS_DONE -> "$doneName 완료로 기록"
            Repo.STATUS_SKIPPED -> "$doneName 건너뜀으로 고침"
            else -> "$doneName 남음으로 되돌림"
        }
        StatusLine(
            if (counting || remaining == 0) result else "멈췄어요 · $result",
            icon = if (status == Repo.STATUS_DONE) LineIcons.Check else null,
        )
        when {
            counting && next != null -> Figure("${auto.secs}", "초 뒤 ${shownName(next)}")
            remaining == 0 -> Figure("0", "곳 · 오늘 출석 끝")
            else -> Figure("$remaining", "곳 남음")
        }
    }

    @Composable
    private fun AutoActions(auto: AutoNext, byId: Map<Long, CheckRecord>, remaining: Int) {
        val scope = rememberCoroutineScope()
        val status = byId[auto.doneId]?.status
        if (!auto.paused && auto.next != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("멈춤", onClick = { pauseCountdown() }, modifier = Modifier.weight(1f), leading = LineIcons.Pause)
                SecondaryButton("지금 열기", onClick = { lifecycleScope.launch { startNext() } }, modifier = Modifier.weight(1f))
            }
            ReopenAfterLogin(auto.doneId)
        } else {
            if (status == Repo.STATUS_DONE) ReopenAfterLogin(auto.doneId)
            if (remaining > 0 || status == Repo.STATUS_DONE) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (remaining > 0) {
                        PrimaryButton("계속", onClick = { lifecycleScope.launch { startNext() } }, modifier = Modifier.weight(1f))
                    }
                    if (status == Repo.STATUS_DONE) {
                        SecondaryButton(
                            "건너뜀으로",
                            onClick = { scope.launch { repo.markSkippedInstead(auto.doneId) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                if (status != null) {
                    TextAction("되돌리기", onClick = { scope.launch { repo.unmark(auto.doneId) } }, color = Ink.Sub)
                }
                TextAction("닫기", onClick = { stopRoute() }, color = Ink.Navy)
            }
        }
    }

    /** 방금 연 곳에서 로그인만 하고 돌아왔을 때 출석 화면을 다시 여는 버튼. */
    @Composable
    private fun ReopenAfterLogin(id: Long) {
        // 누르면 이 카드가 사라져 카드의 scope가 취소되므로 화면(lifecycleScope)에서 실행한다
        // (2026-12-15 노트9: 기록만 되돌리고 다시 열지 않던 원인).
        TextAction(
            "로그인만 하고 왔어요 · 출석 화면 다시 열기",
            onClick = { lifecycleScope.launch { reopenAfterLogin(id) } },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }

    /** 출석 화면을 열어 둔 동안(또는 바로 돌아왔을 때) 고르는 조작. */
    @Composable
    private fun RunningBlock(place: Place, active: List<Place>, recorded: Set<Long>) {
        val index = active.indexOfFirst { it.id == place.id } + 1
        Column(Modifier.fillMaxWidth()) {
            Line()
            Text(
                "진행 중 ${index}/${active.size}", color = Ink.Blue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 16.dp),
            )
            Text(
                shownName(place), fontSize = 22.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (place.memo.isNotBlank()) Text(place.memo, modifier = Modifier.padding(top = 4.dp))
            SubText(
                "출석하고 돌아오면 완료로 기록하고 다음 곳을 열어요. 바로 돌아왔거나 열리지 않았으면 아래에서 고르세요.",
                Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    "완료하고 다음",
                    onClick = { lifecycleScope.launch { repo.mark(place.id, Repo.STATUS_DONE); startNext() } },
                    modifier = Modifier.weight(1f),
                    enabled = place.id !in recorded,
                )
                SecondaryButton(
                    "건너뛰기",
                    onClick = { lifecycleScope.launch { repo.mark(place.id, Repo.STATUS_SKIPPED); startNext() } },
                    modifier = Modifier.weight(1f),
                    enabled = place.id !in recorded,
                )
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                TextAction("다시 열기", onClick = { openRoute(place) })
                TextAction("그만하기", onClick = { stopRoute() }, color = Ink.Sub)
            }
        }
    }

    @Composable
    private fun TodayRow(
        place: Place,
        status: String?,
        isNext: Boolean,
        inProgress: Boolean,
        onOpen: () -> Unit,
        onUndo: () -> Unit,
    ) {
        val name = shownName(place)
        val mark = when (status) {
            Repo.STATUS_DONE -> Mark.DONE
            Repo.STATUS_SKIPPED -> Mark.SKIPPED
            else -> if (isNext) Mark.NEXT else Mark.WAITING
        }
        val state = when (mark) {
            Mark.DONE -> "완료"
            Mark.SKIPPED -> "건너뜀"
            Mark.NEXT -> if (inProgress) "진행 중" else "다음 장소"
            Mark.WAITING -> "남음"
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = Dim.Row).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).semantics(mergeDescendants = true) { stateDescription = state },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusMark(mark)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        name,
                        fontSize = 17.sp,
                        fontWeight = when (mark) {
                            Mark.NEXT -> FontWeight.Bold
                            Mark.WAITING -> FontWeight.Medium
                            else -> FontWeight.Normal
                        },
                        color = if (status == null) Ink.Navy else Ink.Sub,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (mark == Mark.SKIPPED) SubText("건너뜀")
                    if (inProgress) SubText("진행 중", color = Ink.Blue)
                }
            }
            if (status == null) {
                TextAction("열기", onClick = onOpen, description = "$name 열기")
            } else {
                TextAction("되돌리기", onClick = onUndo, color = Ink.Sub, description = "$name 되돌리기")
            }
        }
        Line()
    }

    // ───────────────────────── 장소 ─────────────────────────

    @Composable
    private fun PlacesTab(places: List<Place>, onEdit: (Draft) -> Unit, onAdd: () -> Unit) {
        val scope = rememberCoroutineScope()
        var deleting by remember { mutableStateOf<Place?>(null) }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Dim.Screen, end = Dim.Screen, top = 8.dp, bottom = 24.dp),
        ) {
            item {
                Column {
                    PrimaryButton("출석 화면 추가", onClick = onAdd, modifier = Modifier.fillMaxWidth(), leading = LineIcons.Plus)
                    SubText(
                        "출석 화면에서 공유 → 출석 루트를 누르세요. 화면이 바뀌면 다시 공유하세요.",
                        Modifier.padding(top = 12.dp),
                    )
                }
            }
            if (places.isNotEmpty()) {
                item {
                    Column {
                        SectionTitle("등록한 장소", Modifier.padding(top = 24.dp, bottom = 8.dp))
                        Line()
                    }
                }
            }
            items(places, key = { it.id }) { place ->
                PlaceRow(
                    place,
                    onEdit = { onEdit(Draft.of(place)) },
                    onToggle = { on -> scope.launch { repo.setEnabled(place, on) } },
                    onUp = { scope.launch { repo.move(place.id, -1) } },
                    onDown = { scope.launch { repo.move(place.id, 1) } },
                    onDelete = { deleting = place },
                )
            }
        }
        deleting?.let { p ->
            AppDialog(
                title = "삭제할까요?",
                onDismiss = { deleting = null },
                actions = {
                    DialogActions {
                        TextAction("취소", onClick = { deleting = null }, color = Ink.Sub)
                        PrimaryButton(
                            "삭제",
                            onClick = { scope.launch { repo.remove(p.id) }; deleting = null },
                            color = Ink.Red,
                        )
                    }
                },
            ) {
                Text("‘${shownName(p)}’ 장소와 출석 기록을 지웁니다.")
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun PlaceRow(
        place: Place,
        onEdit: () -> Unit,
        onToggle: (Boolean) -> Unit,
        onUp: () -> Unit,
        onDown: () -> Unit,
        onDelete: () -> Unit,
    ) {
        val name = shownName(place)
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = "수정", onClick = onEdit)
                .padding(top = 14.dp, bottom = 4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        name, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = if (place.enabled) Ink.Navy else Ink.Sub,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    SubText(
                        (if (place.url.isBlank()) "앱 첫 화면" else "출석 화면 바로") +
                            if (place.enabled) "" else " · 꺼 둠",
                    )
                }
                AppSwitch(place.enabled, onToggle, "$name 켜기")
            }
            // 위로·아래로 | 열어 보기·수정·삭제 두 묶음. 좁거나 글씨가 크면 묶음 단위로 줄을 바꾼다.
            FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconAction(LineIcons.ArrowUp, "$name 위로", onUp)
                    VBar()
                    IconAction(LineIcons.ArrowDown, "$name 아래로", onDown)
                    VBar()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextAction("열어 보기", onClick = { openPlace(place) }, description = "$name 열어 보기", horizontalPadding = 10.dp)
                    VBar()
                    TextAction("수정", onClick = onEdit, description = "$name 수정", horizontalPadding = 10.dp)
                    VBar()
                    TextAction("삭제", onClick = onDelete, color = Ink.Red, description = "$name 삭제", horizontalPadding = 10.dp)
                }
            }
        }
        Line()
    }

    private enum class Field { NAME, URL }

    @Composable
    private fun PlaceDialog(draft: Draft, onDismiss: () -> Unit) {
        val scope = rememberCoroutineScope()
        var name by remember { mutableStateOf(draft.name) }
        var url by remember { mutableStateOf(draft.url) }
        var memo by remember { mutableStateOf(draft.memo) }
        var pkg by remember { mutableStateOf(draft.targetPackage) }
        var picking by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        var errorAt by remember { mutableStateOf<Field?>(null) }
        var saving by remember { mutableStateOf(false) }
        AppDialog(
            title = if (draft.id == null) "출석할 곳 추가" else "출석할 곳 수정",
            onDismiss = onDismiss,
            actions = {
                DialogActions {
                    TextAction("취소", onClick = onDismiss, color = Ink.Sub)
                    PrimaryButton("저장", onClick = {
                        // 두 번 누르면 같은 곳이 두 번 저장되던 것을 막는다.
                        if (saving) return@PrimaryButton
                        saving = true
                        scope.launch {
                            val result = try {
                                repo.savePlace(draft.id, name, url, memo, pkg)
                            } finally {
                                saving = false
                            }
                            when (result) {
                                Repo.SaveResult.Ok -> onDismiss()
                                Repo.SaveResult.BadUrl -> { error = "주소 형식을 확인하세요."; errorAt = Field.URL }
                                Repo.SaveResult.Duplicate -> { error = "이미 등록한 주소예요."; errorAt = Field.URL }
                                Repo.SaveResult.EmptyName -> { error = "이름을 입력하세요."; errorAt = Field.NAME }
                            }
                        }
                    })
                }
            },
        ) {
            OutlinedTextField(
                name, { name = it },
                label = { Text("이름") }, singleLine = true,
                isError = errorAt == Field.NAME,
                supportingText = if (errorAt == Field.NAME) ({ Text(error.orEmpty()) }) else null,
                shape = FieldShape, colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                url, { url = it },
                label = { Text("출석 화면 주소") }, singleLine = true,
                isError = errorAt == Field.URL,
                supportingText = when {
                    errorAt == Field.URL -> ({ Text(error.orEmpty()) })
                    pkg != null -> ({ Text("비우면 앱 첫 화면을 열어요.") })
                    else -> null
                },
                shape = FieldShape, colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                memo, { memo = it },
                label = { Text("메모(선택)") }, singleLine = true,
                shape = FieldShape, colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("열 앱", fontWeight = FontWeight.SemiBold)
                    SubText(pkg?.let { appLabel(it) } ?: "자동(주소에 맞는 앱, 없으면 앱 안 브라우저)")
                }
                TextAction("바꾸기", onClick = { picking = true }, description = "열 앱 바꾸기")
            }
        }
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

    /** [＋ 출석 화면 추가]: 두 줄 안내와 [앱 고르기]·[사이트 열기](2026-12-15 사용자: 짧게, 버튼 둘만). */
    @Composable
    private fun AddGuideDialog(
        places: List<Place>,
        onPickApp: () -> Unit,
        onBrowser: () -> Unit,
        onDismiss: () -> Unit,
    ) {
        AppDialog(
            title = "출석 화면 등록",
            onDismiss = onDismiss,
            actions = { DialogActions { TextAction("닫기", onClick = onDismiss, color = Ink.Navy) } },
        ) {
            Row {
                Text("1.", modifier = Modifier.width(24.dp))
                Text("출석할 앱이나 사이트에서 출석 화면까지 들어가세요.")
            }
            Row {
                Text("2.", modifier = Modifier.width(24.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            LineIcons.Share, contentDescription = "공유 아이콘", tint = Ink.Blue,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(" 공유 → ‘출석 루트에 등록’")
                    }
                    SubText("안 보이면 ⋮ 메뉴 안에 있어요.")
                }
            }
            Spacer(Modifier.height(4.dp))
            PrimaryButton("앱 고르기", onClick = onPickApp, modifier = Modifier.fillMaxWidth())
            SecondaryButton("사이트 열기", onClick = onBrowser, modifier = Modifier.fillMaxWidth())
            SubText("두 버튼으로 열면 화면에 [등록] 버튼이 떠서 공유 없이도 등록돼요.")
        }
    }

    /** 앱 아이콘 격자. 한 번 누르면 고른다. */
    @Composable
    private fun AppGrid(onDismiss: () -> Unit, onPick: (String, String) -> Unit) {
        val apps = remember {
            val pm = packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .filter { it.activityInfo.packageName != packageName }
                .distinctBy { it.activityInfo.packageName }
                .map { it to it.loadLabel(pm).toString() }
                .sortedBy { it.second }
        }
        var query by remember { mutableStateOf("") }
        val shown = remember(query, apps) { apps.filter { Rules.matchesApp(it.second, it.first.activityInfo.packageName, query) } }
        AppDialog(
            title = "어느 앱에서 출석하세요?",
            onDismiss = onDismiss,
            scroll = false,
            actions = { DialogActions { TextAction("닫기", onClick = onDismiss, color = Ink.Navy) } },
        ) {
            SubText("앱이 열리면 출석 화면까지 들어가서 공유 → 출석 루트, 공유가 없으면 화면의 [등록]을 누르세요.")
            AppSearchField(query) { query = it }
            if (shown.isEmpty()) SubText("‘$query’ 앱을 찾지 못했어요.")
            LazyVerticalGrid(GridCells.Fixed(4), modifier = Modifier.heightIn(max = 420.dp)) {
                items(shown.size, key = { shown[it].first.activityInfo.packageName }) { i ->
                    val (info, label) = shown[i]
                    val icon = remember(info) {
                        info.loadIcon(packageManager).toBitmap(96, 96).asImageBitmap()
                    }
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(Dim.Radius))
                            .clickable { onPick(info.activityInfo.packageName, label) }
                            .heightIn(min = Dim.Touch)
                            .padding(vertical = 8.dp, horizontal = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(icon, contentDescription = null, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            label, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    /** 공유로 등록한 뒤: 등록했어요 / 이미 있어요 / 바꿀까요? */
    @Composable
    private fun ShareOutcomeDialog(o: Repo.ShareResult, onRename: (Place) -> Unit) {
        val close = { shareOutcome.value = null }
        when (o) {
            is Repo.ShareResult.Added -> {
                // 등록 창에서 바로 이름을 고친다(페이지 제목이 알아보기 어려울 때가 많다).
                var name by remember(o.place.id) { mutableStateOf(shownName(o.place)) }
                val save = {
                    val p = o.place
                    val n = name
                    lifecycleScope.launch { repo.rename(p, n) }
                    close()
                }
                AppDialog(
                    title = "등록했어요",
                    titleIcon = LineIcons.CheckCircle,
                    onDismiss = save,
                    actions = {
                        DialogActions {
                            TextAction("더 고치기", onClick = { close(); onRename(o.place) })
                            PrimaryButton("확인", onClick = save)
                        }
                    },
                ) {
                    OutlinedTextField(
                        name, { name = it },
                        label = { Text("이름") }, singleLine = true,
                        supportingText = { Text("알아보기 쉬운 이름으로 바꿔도 돼요. 예: 네이버 출석") },
                        shape = FieldShape, colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
                    )
                    val suggest = Rules.siteWord(o.place.url) + " 출석"
                    if (!name.contains("출석") && o.place.url.isNotBlank()) {
                        TextAction("‘$suggest’(으)로", onClick = { name = suggest })
                    }
                    val note by shareNote.collectAsState()
                    when (note) {
                        ShareNote.ERROR -> Text(
                            "페이지가 열리기 전에 공유했어요. [열어 보기]로 출석 화면이 맞는지 확인해 주세요.", color = Ink.Sub,
                        )
                        ShareNote.LOGIN -> Text(
                            "로그인 화면이 등록됐어요. 먼저 로그인한 뒤 출석 화면에서 다시 공유해 주세요.", color = Ink.Sub,
                        )
                        ShareNote.HOME -> Text(
                            "사이트 첫 화면이 등록됐어요. 출석 화면까지 들어가서 다시 [등록]하거나 공유하면 그 화면이 바로 열려요.",
                            color = Ink.Sub,
                        )
                        ShareNote.APP_HOME -> Text(
                            "앱 첫 화면으로 등록됐어요. 출석 화면까지는 직접 들어가야 해요. " +
                                "공유 버튼이 있는 앱이면 출석 화면에서 공유하면 바로 열려요.",
                            color = Ink.Sub,
                        )
                        ShareNote.NONE -> Text("다음부터 이 출석 화면이 바로 열려요.")
                    }
                }
            }
            is Repo.ShareResult.Exists -> AppDialog(
                title = "이미 등록돼 있어요",
                onDismiss = close,
                actions = { DialogActions { PrimaryButton("확인", onClick = close) } },
            ) {
                Text("${shownName(o.place)}의 출석 화면과 같아요.")
            }
            is Repo.ShareResult.SameSite -> AppDialog(
                title = "출석 화면을 바꿀까요?",
                onDismiss = close,
                actions = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton(
                            "바꾸기",
                            onClick = {
                                lifecycleScope.launch { repo.replaceUrl(o.old, o.url, o.pkg, o.browser) }
                                Toast.makeText(this@MainActivity, "바꿨어요", Toast.LENGTH_SHORT).show()
                                close()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SecondaryButton(
                            "따로 추가",
                            onClick = {
                                lifecycleScope.launch { repo.addPlace(o.name, o.url, o.pkg, browser = o.browser) }
                                close()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextAction("취소", onClick = close, modifier = Modifier.fillMaxWidth(), color = Ink.Navy)
                    }
                },
            ) {
                Text("${shownName(o.old)}에 등록된 화면을 방금 공유한 화면으로 바꿔요.")
            }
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
        var query by remember { mutableStateOf("") }
        val shown = remember(query, apps) { apps.filter { Rules.matchesApp(it.second, it.first, query) } }
        AppDialog(
            title = "열 앱 고르기",
            onDismiss = onDismiss,
            scroll = false,
            actions = { DialogActions { TextAction("닫기", onClick = onDismiss, color = Ink.Navy) } },
        ) {
            AppSearchField(query) { query = it }
            LazyColumn(Modifier.fillMaxWidth()) {
                if (query.isBlank()) item { PickerRow("자동(주소에 맞는 앱, 없으면 앱 안 브라우저)", strong = true) { onPick(null) } }
                items(shown, key = { it.first }) { (pkgName, label) ->
                    PickerRow(label) { onPick(pkgName) }
                }
            }
        }
    }

    /** 앱 목록 검색 칸. 앱 이름(초성 아님)이나 패키지 이름 일부로 찾는다. */
    @Composable
    private fun AppSearchField(query: String, onChange: (String) -> Unit) {
        OutlinedTextField(
            query, onChange,
            label = { Text("앱 검색") }, singleLine = true,
            placeholder = { Text("예: 갤럭시, 원스토어, 네이버") },
            shape = FieldShape, colors = fieldColors(), modifier = Modifier.fillMaxWidth(),
        )
    }

    @Composable
    private fun PickerRow(label: String, strong: Boolean = false, onClick: () -> Unit) {
        Text(
            label,
            fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
            color = if (strong) Ink.Blue else Ink.Navy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Dim.Touch)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 12.dp),
        )
        Line()
    }

    private fun appLabel(pkg: String?): String {
        if (pkg == null) return "자동"
        return runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault("설치되지 않은 앱")
    }

    /**
     * 화면에 보일 이름. 공유 제목이 없어 이름 자체가 주소(도메인)로 저장된 경우
     * 앱 이름이나 '출석 화면'으로 대신 보인다. 저장된 이름은 바꾸지 않는다.
     */
    private fun shownName(p: Place): String {
        val n = p.name.trim()
        if (!HOST_LIKE.matches(n)) return n
        return p.targetPackage?.let { pkg ->
            runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            }.getOrNull()
        } ?: Rules.siteLabel(n)
    }

    // ───────────────────────── 설정 ─────────────────────────

    @Composable
    private fun SettingsTab() {
        val s = repo.settings
        var notify by remember { mutableStateOf(s.notifyTime) }
        var hourly by remember { mutableStateOf(s.hourlyRepeat) }
        var vibrate by remember { mutableStateOf(s.vibrate) }
        fun pick(initial: LocalTime, onPick: (LocalTime) -> Unit) {
            TimePickerDialog(this, { _, h, m -> onPick(LocalTime.of(h, m)) }, initial.hour, initial.minute, false).show()
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = Dim.Screen, end = Dim.Screen, top = 8.dp, bottom = 24.dp),
        ) {
            AlertSetup(Modifier.padding(bottom = 16.dp))
            // notify·hourly가 바뀌면 다시 그려지면서 다음 알림도 다시 계산된다.
            val next = remember(notify, hourly) { Alarms.nextAlarm(this@MainActivity) }
            Text("다음 알림", color = Ink.Sub, modifier = Modifier.padding(top = 4.dp))
            Text(
                (if (next.toLocalDate() == LocalDate.now()) "오늘 " else "내일 ") +
                    Rules.ampm(next.toLocalTime()),
                fontWeight = FontWeight.ExtraBold, color = Ink.Navy,
                style = TextStyle(fontSize = 40.sp, lineHeight = 48.sp, fontFeatureSettings = "tnum"),
            )
            Spacer(Modifier.height(16.dp))
            Line()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("매일 알림", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(Rules.ampm(notify), color = Ink.Sub, style = TextStyle(fontSize = 16.sp, fontFeatureSettings = "tnum"))
                TextAction("변경", onClick = {
                    pick(notify) { notify = it; s.notifyTime = it; Alarms.scheduleAll(this@MainActivity) }
                }, description = "매일 알림 시각 변경")
            }
            Line()
            SwitchRow(
                "남았으면 1시간마다 다시 알림",
                if (hourly) "자정 전까지 (예: ${hourLabel(notify.hour)} → ${hourLabel((notify.hour + 1) % 24)} → …)" else "끔",
                hourly,
            ) { on ->
                hourly = on
                s.hourlyRepeat = on
                Alarms.scheduleAll(this@MainActivity)
            }
            Line()
            SwitchRow("진동", if (vibrate) "알림이 올 때 짧게 한 번" else "끔 · 알림만 위에 떠요", vibrate) { on ->
                vibrate = on
                s.vibrate = on
                refreshAlertState()
            }
            Line()
        }
    }

    /** 21 → "오후 9시". */
    private fun hourLabel(h: Int) = Rules.ampm(LocalTime.of(h, 0)).removeSuffix(":00") + "시"

    @Composable
    private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                SubText(sub)
            }
            AppSwitch(checked, onChange, title)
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
        private const val KEY_TAB = "tab"
        /** 앱 아이콘 메뉴의 '출석 루트에 등록': 장소 탭을 연다. */
        const val ACTION_PLACES = "app.attendroute.action.PLACES"
        /** 브라우저 탭의 [등록] 버튼. 브라우저가 지금 주소를 data로 채워 보낸다. */
        const val ACTION_REGISTER_URL = "app.attendroute.action.REGISTER_URL"
        private const val REQ_REGISTER_URL = 41
        private const val EXTRA_TOKEN = "app.attendroute.extra.TOKEN"
        private const val DOUBLE_TAP_MS = 1500L
        private const val CHROME = "com.android.chrome"
        private const val START_PAGE = "https://www.google.com"

        /** 하단 탭: 오늘·장소·설정. */
        private val TABS = listOf(
            "오늘" to LineIcons.Today,
            "장소" to LineIcons.Places,
            "설정" to LineIcons.Settings,
        )

        /** 'example.com', 'https://m.example.co.kr/x'처럼 이름이 주소 모양인지. */
        private val HOST_LIKE = Regex("^(https?://)?[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+(/\\S*)?$")
    }
}
