// SPDX-License-Identifier: GPL-3.0-only
package com.hongguotv.nativeapp.phone

// 剧集详情：封面、简介、收藏、继续观看，以及全部分集网格。

import android.app.AlertDialog
import android.widget.Toast
import com.hongguotv.core.RelatedWork
import com.hongguotv.core.RelatedWorks
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.hongguotv.core.Detail
import com.hongguotv.core.Series

internal class DetailPage(host: PhoneActivity, private val series: Series) : PhonePage(host) {
    private var detail: Detail? = null
    private val body = host.column()
    private val frameRoot = FrameLayout(host)
    override val view: View =
        frameRoot.apply {
            setBackgroundColor(PhoneStyle.background)
            isClickable = true
            addView(host.column().apply {
                addView(header(host, series.title) { host.pop(this@DetailPage) })
                addView(body, lp(-1, 0).apply { weight = 1f })
            }, frame())
        }
    private var related: List<RelatedWork>? = null
    private val relatedButton = host.pill("其他季与相关作品") { showRelated() }
    private val accountButton = host.pill("账号收藏") { changeFavorite() }
    private var favoriteScope = -1
    private var comments: CommentSheet? = null
    private var playButton: TextView? = null
    private var grid: EpisodeGrid? = null

    init {
        load()
    }

    private fun load() {
        body.removeAllViews()
        body.addView(host.label("正在加载剧集…", 15f, PhoneStyle.muted).apply { gravity = Gravity.CENTER }, lp(-1, -1))
        work.run(
            {
                val data = host.repository.detail(series.id)
                if (data.series.title.isBlank()) data.copy(series = series) else data
            },
            { result ->
                detail = result
                render(result)
            },
            { problem ->
                body.removeAllViews()
                body.addView(
                    host.label("${friendlyError(problem)}\n点击重试", 15f, PhoneStyle.muted).apply {
                        gravity = Gravity.CENTER
                        setOnClickListener { load() }
                    },
                    lp(-1, -1),
                )
            },
        )
    }

    private fun render(data: Detail) {
        body.removeAllViews()
        body.setPadding(host.dp(16), host.dp(8), host.dp(16), 0)
        val info = data.series
        val hero = host.row().apply { gravity = Gravity.TOP }
        val cover = ImageView(host).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = host.rounded(PhoneStyle.surface, 8)
            clipToOutline = true
        }
        hero.addView(cover, lp(host.dp(110), host.dp(157)).apply { rightMargin = host.dp(14) })
        host.artwork.load(cover, series.cover.ifBlank { info.cover })
        val text = host.column()
        text.addView(host.label(series.title.ifBlank { info.title }, 19f, bold = true, lines = 2))
        text.addView(
            host.label("共 ${data.episodes.size} 集" + info.tags.ifBlank { series.tags }.let { if (it.isBlank()) "" else "  ·  $it" }, 13f, PhoneStyle.muted, lines = 2),
            lp().apply { topMargin = host.dp(8) },
        )
        val intro = host.label(info.description.ifBlank { series.description }.ifBlank { "暂无简介" }, 13f, PhoneStyle.muted, lines = 4)
        intro.setOnClickListener { intro.maxLines = if (intro.maxLines == 4) 30 else 4 }
        text.addView(intro, lp().apply { topMargin = host.dp(8) })
        hero.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        body.addView(hero)

        val actions = host.row().apply { setPadding(0, host.dp(14), 0, host.dp(14)) }
        val play = host.pill("", selected = true) { host.play(series, data) }
        playButton = play
        actions.addView(play, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = host.dp(10) })
        lateinit var favorite: TextView
        favorite =
            host.pill(if (host.library.isLoaded && host.library.favorite(series.id)) "已收藏" else "收藏") {
                if (!host.library.isLoaded) return@pill
                val added = host.library.toggle(series)
                if (added) host.library.observeFavorite(series.id, data.episodes.size, System.currentTimeMillis(), acknowledge = true)
                favorite.text = if (added) "已收藏" else "收藏"
            }
        actions.addView(favorite, lp(host.dp(80), -2).apply { rightMargin = host.dp(10) })
        actions.addView(host.pill("评论") { showComments(data) }, lp(host.dp(80), -2))
        body.addView(actions)
        body.addView(host.row().apply {
            addView(relatedButton, lp(0).apply { weight = 1f; rightMargin = host.dp(8) })
            addView(accountButton, lp(-2))
        }, lp().apply { bottomMargin = host.dp(12) })
        refreshAccount()
        loadRelated()
        body.addView(host.label("选集", 16f, bold = true))
        val episodes = EpisodeGrid(host, data.episodes.size, currentEpisode(data)) { index -> host.play(series, data, index) }
        grid = episodes
        body.addView(episodes.view, lp(-1, 0).apply {
            weight = 1f
            topMargin = host.dp(8)
        })
        refreshResume()
    }

    private fun loadRelated() {
        relatedButton.isEnabled = false
        relatedButton.text = "正在查找其他季…"
        val current = detail?.series ?: series
        work.run({
            RelatedWorks.ordered(current, host.repository.related(current.id).filter { it.series.id != current.id })
        }, { rows ->
            related = rows
            relatedButton.isEnabled = rows.isNotEmpty()
            relatedButton.text = if (rows.isEmpty()) "暂无相关作品" else "其他季与相关作品 · ${rows.size}"
        }, {
            relatedButton.isEnabled = true
            relatedButton.text = "相关作品加载失败，重试"
        })
    }

    private fun showRelated() {
        val rows = related ?: return loadRelated()
        val labels = rows.map { row ->
            listOf(row.series.title, row.season, if (row.upcoming) "待上线" else "")
                .filter(String::isNotBlank).joinToString(" · ")
        }
        AlertDialog.Builder(host).setTitle("其他季与相关作品")
            .setItems(labels.toTypedArray()) { _, index ->
                val row = rows[index]
                if (row.upcoming) Toast.makeText(host, "这部作品尚未上线", Toast.LENGTH_SHORT).show()
                else host.openDetail(row.series)
            }.show()
    }

    private fun changeFavorite() {
        val account = host.account
        if (!account.signedIn) return account.show()
        if (!account.favoriteState().loaded || account.favoriteNeedsRefresh(series.id)) return account.refreshFavorites()
        val add = !account.accountFavorite(series.id)
        account.changeFavorite(series, add) feedback@{ result ->
            if (host.isDestroyed || host.isFinishing || host.visiblePage() !== this) return@feedback
            if (account.favoriteNeedsRefresh(series.id) || account.accountFavorite(series.id) != add) {
                AlertDialog.Builder(host).setTitle("账号收藏未确认").setMessage(result)
                    .setPositiveButton("刷新列表") { _, _ -> account.refreshFavorites() }
                    .setNegativeButton("关闭", null).show()
            } else {
                Toast.makeText(host, result, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun refreshAccount() {
        val account = host.account
        if (account.signedIn && favoriteScope != account.historyScope) {
            favoriteScope = account.historyScope
            if (!account.favoriteState().loaded) account.refreshFavorites()
        }
        val state = account.favoriteState()
        accountButton.isEnabled = !state.loading
        accountButton.text = when {
            !account.signedIn -> "登录后收藏"
            state.loading -> "读取中…"
            !state.loaded || account.favoriteNeedsRefresh(series.id) -> "刷新账号收藏"
            account.accountFavorite(series.id) -> "取消账号收藏"
            else -> "加入账号收藏"
        }
    }

    private fun currentEpisode(data: Detail): Int {
        if (data.episodes.isEmpty()) return -1
        val resume = host.resume(data, ResumeSource.LATEST)
        return if (resume.progress == null) -1 else resume.target.index
    }

    private fun refreshResume() {
        val data = detail ?: return
        val index = currentEpisode(data)
        playButton?.text = if (index >= 0) "▶ 继续看第 ${index + 1} 集" else "▶ 开始播放"
        grid?.mark(index)
    }

    /** Comments for the episode the viewer would continue from (first episode when not started). */
    private fun showComments(data: Detail) {
        closeComments()
        val index = currentEpisode(data).coerceAtLeast(0)
        val id = data.episodes.getOrNull(index) ?: return
        val sheet = CommentSheet(host, series.id, id, "第 ${index + 1} 集") { closeComments() }
        comments = sheet
        frameRoot.addBottomSheet(host, sheet.view)
    }

    private fun closeComments() {
        comments?.let {
            it.dispose()
            frameRoot.removeView(it.view)
        }
        comments = null
    }

    override fun onBack(): Boolean {
        if (comments == null) return false
        closeComments()
        return true
    }

    override fun onLibraryChanged() {
        refreshAccount()
        refreshResume()
    }

    override fun onShow() = onLibraryChanged()

    override fun destroy() {
        super.destroy()
        closeComments()
    }
}

/** Top bar with a back arrow and a title, shared by pushed pages. */
internal fun header(host: PhoneActivity, title: String, onBack: () -> Unit): View =
    FrameLayout(host).apply {
        setBackgroundColor(PhoneStyle.background)
        addView(host.label("‹", 30f).apply {
            gravity = Gravity.CENTER
            setPadding(host.dp(14), 0, host.dp(14), host.dp(4))
            setOnClickListener { onBack() }
        }, frame(-2, host.dp(52), Gravity.START or Gravity.CENTER_VERTICAL))
        addView(host.label(title, 17f, bold = true, lines = 1).apply {
            gravity = Gravity.CENTER
            setPadding(host.dp(56), 0, host.dp(56), 0)
        }, frame(-1, host.dp(52), Gravity.CENTER))
    }
