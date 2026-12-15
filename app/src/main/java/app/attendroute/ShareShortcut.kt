package app.attendroute

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * 공유 창 위쪽 줄(직접 공유)에 '출석 루트에 등록'을 올린다.
 * 그 줄은 시스템이 고르므로 항상 보장되지는 않는다. 아래 앱 목록의 '출석 루트에 등록'은 그대로 있다.
 */
object ShareShortcut {
    private const val ID = "share_register"
    const val CATEGORY = "app.attendroute.category.SHARE_TARGET"

    fun publish(context: Context) {
        val label = context.getString(R.string.share_label)
        val shortcut = ShortcutInfoCompat.Builder(context, ID)
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            // 앱 아이콘을 길게 눌러 이 메뉴를 누르면 장소 탭을 연다.
            .setIntent(Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_PLACES))
            .setCategories(setOf(CATEGORY))
            .setLongLived(true)
            // 런처에서 숨기면(setExcludedFromSurfaces) Android 12 이하는 시스템에 올라가지 않아 공유 창에도 안 뜬다
            // (2026-12-15 노트9 확인). 그래서 앱 아이콘 메뉴에도 보이게 둔다.
            .build()
        runCatching { ShortcutManagerCompat.pushDynamicShortcut(context, shortcut) }
    }
}
