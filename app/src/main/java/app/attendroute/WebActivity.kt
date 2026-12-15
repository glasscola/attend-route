package app.attendroute

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.attendroute.logic.Rules
import app.attendroute.ui.Ink

/**
 * 출석 루트 안의 브라우저 화면(2026-12-15 사용자 선택: 로그인 뒤 출석 화면으로 자동 이동).
 * 삼성 인터넷·Chrome 탭은 지금 주소를 알려 주지 않아 로그인 뒤 자동 이동을 할 수 없어서, 사이트는 여기서 연다.
 * 로그인 정보(쿠키)는 이 화면에 따로 남는다(처음 한 번 로그인하면 계속 유지).
 *
 * - 출석 모드: 로그인 화면(주소 또는 보이는 비밀번호 칸)을 지나 다른 화면에 오면 등록한 출석 화면으로 보낸다.
 * - 등록 모드: 위의 [등록]을 누르면 지금 주소와 제목을 출석 루트에 넘긴다.
 */
class WebActivity : ComponentActivity() {
    private var web: WebView? = null
    private lateinit var title: TextView
    private lateinit var hint: TextView
    private lateinit var progress: ProgressBar
    private var target = ""
    private var registerMode = false
    private var loginSeen = false
    private var moves = 0

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.WHITE, Color.BLACK),
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.BLACK),
        )
        super.onCreate(savedInstanceState)
        val start = intent.getStringExtra(EXTRA_URL)
        if (start == null) { finish(); return }
        target = start
        registerMode = intent.getBooleanExtra(EXTRA_REGISTER, false)

        val view = try {
            WebView(this)
        } catch (e: Exception) {
            // WebView가 꺼져 있는 기기: 기본 브라우저로 연다.
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(start))) }
            finish()
            return
        }
        web = view
        setContentView(layout(view))

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportMultipleWindows(false)
        }
        view.webViewClient = Client()
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) {
                progress.progress = p
                progress.visibility = if (p < 100) View.VISIBLE else View.GONE
            }

            override fun onReceivedTitle(v: WebView, t: String?) {
                title.text = t?.takeIf { it.isNotBlank() } ?: Rules.siteLabel(v.url ?: target)
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (view.canGoBack()) view.goBack() else finish()
            }
        })
        if (savedInstanceState != null) view.restoreState(savedInstanceState) else view.loadUrl(start)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web?.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        web?.destroy()
        web = null
        super.onDestroy()
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            if (uri.scheme == "http" || uri.scheme == "https") return false
            openOutside(view, uri.toString())
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            hint.visibility = View.GONE
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (url == null || registerMode) return
            view.evaluateJavascript(PASSWORD_VISIBLE) { result ->
                val isLogin = result == "true" || Rules.isLoginUrl(url)
                val (seen, move) = Rules.afterPage(loginSeen, isLogin, url, target, moves)
                loginSeen = seen
                if (isLogin) {
                    hint.text = "로그인하면 출석 화면으로 바로 이동해요. ‘로그인 상태 유지’를 켜 두면 다음부터는 바로 들어가요."
                    hint.visibility = View.VISIBLE
                }
                if (move) {
                    moves++
                    Toast.makeText(this@WebActivity, "출석 화면으로 이동해요", Toast.LENGTH_SHORT).show()
                    view.loadUrl(target)
                }
            }
        }
    }

    /** 사이트가 다른 앱(카카오톡·스토어 등)을 부르면 그 앱으로 넘긴다. 이 앱 안의 화면은 열지 않는다. */
    private fun openOutside(view: WebView, url: String) {
        val intent = if (url.startsWith("intent:")) {
            runCatching { Intent.parseUri(url, Intent.URI_INTENT_SCHEME) }.getOrNull()?.apply {
                component = null
                selector = null
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        } ?: return
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            intent.getStringExtra("browser_fallback_url")
                ?.takeIf { it.startsWith("http") }
                ?.let { view.loadUrl(it) }
                ?: Toast.makeText(this, "이 화면을 열 앱이 없어요.", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
        }
    }

    private fun register() {
        val v = web ?: return
        val url = v.url ?: return
        startActivity(
            Intent(this, MainActivity::class.java)
                .setAction(MainActivity.ACTION_REGISTER_URL)
                .setData(Uri.parse(url))
                .putExtra(Intent.EXTRA_SUBJECT, v.title),
        )
        finish()
    }

    private fun layout(view: WebView): View {
        val navy = Ink.Navy.toArgb()
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(dp(4), 0, dp(8), 0)
        }
        val close = TextView(this).apply {
            text = "✕"
            setTextColor(navy)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            contentDescription = "닫기"
            setOnClickListener { finish() }
        }
        bar.addView(close, LinearLayout.LayoutParams(dp(48), dp(56)))
        title = TextView(this).apply {
            text = Rules.siteLabel(target)
            setTextColor(navy)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (registerMode) {
            val reg = ImageView(this).apply {
                setImageResource(R.drawable.register_bubble)
                contentDescription = "지금 화면을 출석 루트에 등록"
                setOnClickListener { register() }
            }
            bar.addView(reg, LinearLayout.LayoutParams(dp(48), dp(48)))
        } else {
            val again = TextView(this).apply {
                text = "출석 화면"
                setTextColor(Ink.Blue.toArgb())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                setPadding(dp(10), 0, dp(10), 0)
                contentDescription = "등록한 출석 화면 다시 열기"
                setOnClickListener { web?.loadUrl(target) }
            }
            bar.addView(again, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        hint = TextView(this).apply {
            setBackgroundColor(0xFFEAF0FB.toInt())
            setTextColor(navy)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            visibility = View.GONE
            setOnClickListener { visibility = View.GONE }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))
            addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)))
            addView(hint, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        // Android 15는 화면을 상태 표시줄 밑까지 그리므로 그만큼 띄운다. 키보드가 올라오면 그 위까지만.
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            WindowInsetsCompat.CONSUMED
        }
        return root
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val EXTRA_URL = "app.attendroute.web.URL"
        private const val EXTRA_REGISTER = "app.attendroute.web.REGISTER"

        /** 화면에 보이는 비밀번호 칸이 있으면 로그인 화면으로 본다. */
        private const val PASSWORD_VISIBLE =
            "(function(){var a=document.querySelectorAll('input[type=password]');" +
                "for(var i=0;i<a.length;i++){if(a[i].offsetParent!==null)return true;}return false;})()"

        fun intent(context: Context, url: String, register: Boolean = false): Intent =
            Intent(context, WebActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_REGISTER, register)
    }
}
