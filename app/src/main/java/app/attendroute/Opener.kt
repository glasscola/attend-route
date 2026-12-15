package app.attendroute

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.browser.customtabs.CustomTabsIntent
import app.attendroute.data.Place
import app.attendroute.logic.Rules

/**
 * 출석 화면을 연다.
 * 1) 지정한 앱이 있으면 그 앱으로 주소를 연다.
 * 2) 주소를 받는 전용 앱이 있으면 그 앱 안의 화면으로 연다(브라우저 제외).
 * 3) 둘 다 아니면 Custom Tab(브라우저 로그인 상태 유지)으로 연다. 공유해 준 브라우저가 있으면 그 브라우저로.
 * 화면에서 열 때는 새 작업(NEW_TASK)으로 열지 않는다: 연 화면이 출석 루트 위에 쌓여
 * 뒤로 가기로 돌아올 수 있게 한다(새 작업이면 갤럭시 스토어 안에서 뒤로 가기가 멈췄다, 2026-12-13).
 */
object Opener {
    private fun newTask(context: Context) = if (context is Activity) 0 else Intent.FLAG_ACTIVITY_NEW_TASK

    enum class How { TARGET_APP, NATIVE_APP, CUSTOM_TAB, FAILED }

    private fun nativeApp(context: Context, uri: Uri): String? {
        val pm = context.packageManager
        val browsers = pm.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
            PackageManager.MATCH_ALL,
        ).map { it.activityInfo.packageName }.toSet()
        val handlers = pm.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE),
            PackageManager.MATCH_ALL,
        ).map { it.activityInfo.packageName }.toSet()
        return Rules.soleNativeApp(handlers, browsers, context.packageName)
    }

    fun open(context: Context, place: Place): How {
        if (place.url.isBlank()) {
            // 주소 없이 앱만 등록한 곳: 그 앱의 첫 화면을 연다.
            val launch = place.targetPackage?.let { context.packageManager.getLaunchIntentForPackage(it) }
                ?: return How.FAILED
            context.startActivity(launch.addFlags(newTask(context)))
            return How.TARGET_APP
        }
        val uri = Uri.parse(place.url)
        place.targetPackage?.let { pkg ->
            val intent = Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(newTask(context))
            try {
                context.startActivity(intent)
                return How.TARGET_APP
            } catch (_: ActivityNotFoundException) {
                // 앱이 없으면 아래 방식으로 넘어간다.
            }
        }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    flags = newTask(context) or
                        Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER or
                        Intent.FLAG_ACTIVITY_REQUIRE_DEFAULT
                }
                context.startActivity(intent)
                return How.NATIVE_APP
            } catch (_: ActivityNotFoundException) {
                // 브라우저만 받을 수 있는 주소.
            }
        } else {
            // Android 10 이하는 위 플래그가 없어 브라우저까지 잡혀 "연결 프로그램" 창이 떴다(2026-12-15 노트9).
            // 이 주소를 받는 앱 중 브라우저가 아닌 앱이 하나뿐일 때만 그 앱으로 연다.
            nativeApp(context, uri)?.let { pkg ->
                try {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
                            .setPackage(pkg).addFlags(newTask(context)),
                    )
                    return How.NATIVE_APP
                } catch (_: ActivityNotFoundException) {
                    // 아래 브라우저 탭으로.
                }
            }
        }
        // 공유해 준 브라우저가 있으면 그 브라우저 탭으로(로그인이 그 브라우저에 있다). 지워졌으면 기본 브라우저.
        place.browserPackage?.let { browser ->
            try {
                CustomTabsIntent.Builder().setShowTitle(true).build()
                    .apply { intent.setPackage(browser) }
                    .launchUrl(context, uri)
                return How.CUSTOM_TAB
            } catch (_: ActivityNotFoundException) {
                // 아래 기본 브라우저로.
            }
        }
        return try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri)
            How.CUSTOM_TAB
        } catch (_: ActivityNotFoundException) {
            How.FAILED
        }
    }
}
