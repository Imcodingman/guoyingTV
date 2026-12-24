// SPDX-License-Identifier: GPL-3.0-only
package com.hongguotv.nativeapp.phone

// 手机版入口：底部四个标签（推荐、找剧、排行、我的），搜索、详情、播放页按栈叠加。

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.hongguotv.core.ContentRepository
import com.hongguotv.core.Detail
import com.hongguotv.nativeapp.AccountController
import com.hongguotv.nativeapp.DetailResume
import com.hongguotv.core.PlaybackDeviceSession
import com.hongguotv.core.Series
import com.hongguotv.nativeapp.ArtworkLoader
import com.hongguotv.nativeapp.CodecCapabilities
import com.hongguotv.nativeapp.Library
import java.util.concurrent.Executors

internal abstract class PhonePage(val host: PhoneActivity) {
    val work = PageWork(host)
    abstract val view: View

    // 只通知当前页面，避免刷新账号时重新启动播放。
    open fun onLibraryChanged() {}

    open fun onShow() {}

    /** Page was covered, left, or the activity paused. */
    open fun onHide() {}

    /** Return true when the page consumed the back press itself. */
    open fun onBack(): Boolean = false

    open fun destroy() = work.cancel()
}

class PhoneActivity : Activity() {
    internal val main = Handler(Looper.getMainLooper())
    internal val io = Executors.newFixedThreadPool(4) { task -> Thread(task, "guoying-phone-io") }
    internal val repository = ContentRepository(playbackSession = PlaybackDeviceSession.shared)
    internal lateinit var account: AccountController
    internal lateinit var library: Library
    internal lateinit var artwork: ArtworkLoader

    private lateinit var root: FrameLayout
    private lateinit var tabContent: FrameLayout
    private val tabButtons = mutableListOf<TextView>()
    private val tabs = arrayOfNulls<PhonePage>(4)
    private var tab = 0
    private val stack = mutableListOf<PhonePage>()
    private var foreground = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        CodecCapabilities.init(this)
        account = AccountController(this) { play(it.series, source = ResumeSource.ACCOUNT) }
        account.onHistoryChanged = { visiblePage()?.onLibraryChanged() }
        library = Library(this)
        artwork = ArtworkLoader(this)
        root = FrameLayout(this).apply { setBackgroundColor(PhoneStyle.background) }
        val shell = column()
        tabContent = FrameLayout(this)
        shell.addView(tabContent, lp(-1, 0).apply { weight = 1f })
        shell.addView(bottomBar(), lp(-1, dp(56)))
        root.addView(shell, frame())
        setContentView(root)
        // targetSdk 35+ 在 Android 15 起强制全面屏：统一让内容延伸到系统栏下，再按系统栏实际尺寸留边，
        // 各版本表现一致；播放页隐藏系统栏时尺寸为 0，画面即可铺满。
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        WindowCompat.getInsetsController(window, root).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        library.loadAsync { if (!isDestroyed) visiblePage()?.onLibraryChanged() }
        switchTab(0)
    }

    private fun bottomBar(): View {
        val bar = row().apply { setBackgroundColor(PhoneStyle.surface) }
        listOf("推荐", "找剧", "排行", "我的").forEachIndexed { index, name ->
            val button =
                label(name, 15f, PhoneStyle.muted).apply {
                    gravity = Gravity.CENTER
                    setOnClickListener { if (index == tab) (tabs[index] as? FeedPage)?.refreshFromTab() else switchTab(index) }
                }
            tabButtons += button
            bar.addView(button, LinearLayout.LayoutParams(0, -1, 1f))
        }
        return bar
    }

    private fun createTab(index: Int): PhonePage =
        when (index) {
            0 -> FeedPage(this)
            1 -> DiscoverPage(this)
            2 -> RankPage(this)
            else -> MinePage(this)
        }

    private fun switchTab(index: Int) {
        val previous = tabs[tab]
        if (stack.isEmpty() && previous != null && index != tab) previous.onHide()
        tab = index
        tabButtons.forEachIndexed { i, button ->
            button.setTextColor(if (i == index) PhoneStyle.text else PhoneStyle.muted)
            button.setTypeface(null, if (i == index) Typeface.BOLD else Typeface.NORMAL)
        }
        val page = tabs[index] ?: createTab(index).also { tabs[index] = it }
        tabContent.removeAllViews()
        tabContent.addView(page.view, frame())
        if (stack.isEmpty() && foreground) page.onShow()
    }

    internal fun visiblePage(): PhonePage? = stack.lastOrNull() ?: tabs[tab]

    internal fun push(page: PhonePage) {
        if (foreground) visiblePage()?.onHide()
        stack += page
        root.addView(page.view, frame())
        if (foreground) page.onShow()
    }

    internal fun pop(page: PhonePage) {
        if (!stack.remove(page)) return
        page.onHide()
        page.destroy()
        root.removeView(page.view)
        if (foreground) visiblePage()?.onShow()
    }

    internal fun openSearch() = push(SearchPage(this))

    internal fun openDetail(series: Series) = push(DetailPage(this, series))

    internal fun play(series: Series, detail: Detail? = null, episode: Int? = null,
                      source: ResumeSource = ResumeSource.LATEST) =
        push(PlayerPage(this, series, detail, episode, source))

    internal fun resume(data: Detail, source: ResumeSource): DetailResume.Decision {
        val local = if (library.isLoaded) library.progress(data.series.id) else null
        val snapshot = DetailResume().apply {
            scope = account.historyScope
            if (source != ResumeSource.LOCAL) cloud = account.progress(data.series.id)
        }
        return snapshot.resolve(data, local, account.signedIn, account.historyScope, source == ResumeSource.ACCOUNT)
    }

    @Deprecated("Phone back navigation is handled by the page stack")
    override fun onBackPressed() {
        val top = stack.lastOrNull()
        when {
            top != null -> if (!top.onBack()) pop(top)
            tabs[tab]?.onBack() == true -> Unit
            tab != 0 -> switchTab(0)
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        visiblePage()?.onShow()
    }

    override fun onPause() {
        foreground = false
        visiblePage()?.onHide()
        if (library.isLoaded) library.flush()
        super.onPause()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        artwork.trimMemory(level)
    }

    override fun onDestroy() {
        stack.toList().forEach { it.destroy() }
        stack.clear()
        tabs.forEach { it?.destroy() }
        account.onHistoryChanged = null
        account.destroy()
        library.close()
        artwork.close()
        main.removeCallbacksAndMessages(null)
        io.shutdownNow()
        val http = repository.http
        Thread({ http.dispatcher.cancelAll(); http.connectionPool.evictAll() }, "guoying-phone-cleanup").start()
        super.onDestroy()
    }
}

internal enum class ResumeSource { LOCAL, ACCOUNT, LATEST }
