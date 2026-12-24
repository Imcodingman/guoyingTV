// SPDX-License-Identifier: GPL-3.0-only
package com.hongguotv.nativeapp.phone

import android.app.AlertDialog
import android.view.View
import com.hongguotv.core.Series
import com.hongguotv.nativeapp.HistoryFilter
import com.hongguotv.nativeapp.ViewingHint

internal enum class Shelf(val title: String) {
    LOCAL("本机历史"), CLOUD("账号历史"), FAVORITES("账号收藏")
}

internal class LibraryPage(host: PhoneActivity, private val shelf: Shelf) : PhonePage(host) {
    private val account get() = host.account
    private val library get() = host.library
    private val filters = host.row()
    private val more = host.pill("加载更多") { append() }
    private var filter = HistoryFilter.ALL
    private var hints = emptyMap<String, ViewingHint>()
    private var loadingMore = false
    private var initialized = false
    private val grid = PosterGrid(host, onClick = ::open, onEnd = ::append,
        badge = { hints[it.id]?.badge ?: it.badge }, onLongClick = ::manage)

    override val view = host.column().apply {
        setBackgroundColor(PhoneStyle.background)
        isClickable = true
        addView(header(host, shelf.title) { host.pop(this@LibraryPage) })
        addView(filters, lp())
        addView(grid.view, lp(-1, 0).apply { weight = 1f })
        addView(more, lp())
    }

    override fun onShow() {
        if (!initialized) {
            initialized = true
            if (shelf == Shelf.FAVORITES) account.refreshFavorites()
            if (shelf == Shelf.CLOUD && !account.historyReady) account.refreshHistory()
        }
        render()
    }

    override fun onLibraryChanged() = render()

    private fun render() {
        filters.removeAllViews()
        if (shelf != Shelf.LOCAL && !account.signedIn) {
            grid.submit(emptyList(), "请先登录红果账号")
            more.visibility = View.GONE
            filters.addView(host.pill("登录") { account.show() })
            return
        }
        if (shelf != Shelf.FAVORITES) {
            HistoryFilter.entries.forEach { item ->
                filters.addView(host.pill(item.label, filter == item) {
                    filter = item
                    render()
                    grid.scrollTop()
                }, lp(0).apply { weight = 1f })
            }
        }
        if (shelf != Shelf.LOCAL) {
            filters.addView(host.pill("刷新") {
                if (shelf == Shelf.CLOUD) account.refreshHistory() else account.refreshFavorites()
            })
        }
        more.visibility = if (shelf == Shelf.CLOUD && account.historyAvailable) View.VISIBLE else View.GONE
        more.text = if (loadingMore) "加载中…" else "加载更多账号历史"
        if (shelf == Shelf.FAVORITES) {
            val state = account.favoriteState()
            grid.submit(state.rows.map { it.series }, state.message)
            return
        }
        val rows = if (shelf == Shelf.LOCAL) {
            library.history().map { ViewingHint.local(it, library.watched(it.series.id)) }
        } else account.historyRows().map(ViewingHint::cloud)
        hints = rows.associateBy { it.series.id }
        val shown = rows.filter { filter.accepts(it.finished) }.map { it.series }
        val status = when {
            shelf == Shelf.CLOUD && (!account.historyReady || account.historyLoading) -> account.historyStatus
            shown.isEmpty() -> "暂无符合条件的记录"
            shelf == Shelf.LOCAL -> "共 ${shown.size} 部 · 长按管理记录"
            else -> "已显示 ${shown.size} 部 · ${account.historyStatus}"
        }
        grid.submit(shown, status)
    }

    private fun append() {
        if (shelf != Shelf.CLOUD || loadingMore || !account.historyAvailable) return
        loadingMore = true
        more.text = "加载中…"
        account.appendHistory { error ->
            loadingMore = false
            if (host.visiblePage() === this) {
                render()
                if (error != null) more.text = "加载失败，点击重试"
            }
        }
    }

    private fun open(series: Series) {
        when (shelf) {
            Shelf.LOCAL -> host.play(series, source = ResumeSource.LOCAL)
            Shelf.CLOUD -> host.play(series, source = ResumeSource.ACCOUNT)
            Shelf.FAVORITES -> host.openDetail(series)
        }
    }

    private fun manage(series: Series) {
        if (shelf != Shelf.LOCAL) {
            host.openDetail(series)
            return
        }
        val watched = library.watched(series.id)
        AlertDialog.Builder(host).setTitle(series.title)
            .setItems(arrayOf("查看详情", if (watched) "恢复未看状态" else "标记整剧已看", "删除这条记录")) { _, action ->
                when (action) {
                    0 -> host.openDetail(series)
                    1 -> library.setWatched(series.id, !watched)
                    2 -> library.removeHistory(series.id)
                }
                render()
            }.show()
    }
}
