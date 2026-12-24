// SPDX-License-Identifier: GPL-3.0-only
package com.hongguotv.nativeapp.phone

import android.app.AlertDialog
import android.widget.ScrollView
import com.hongguotv.core.PlaybackQuality
import com.hongguotv.core.PlaybackSpeed

internal class SettingsPage(host: PhoneActivity) : PhonePage(host) {
    private val body = host.column().apply { setPadding(host.dp(16), 0, host.dp(16), host.dp(24)) }
    override val view = host.column().apply {
        setBackgroundColor(PhoneStyle.background)
        isClickable = true
        addView(header(host, "设置") { host.pop(this@SettingsPage) })
        addView(ScrollView(host).apply { addView(body) }, lp(-1, -1))
    }

    override fun onShow() = render()
    override fun onLibraryChanged() = render()

    private fun render() {
        val library = host.library
        body.removeAllViews()
        section("账号与同步")
        option("红果账号", host.account.accountLabel) { host.account.show() }
        section("本机和账号记录分开保存。登录后播放进度会尝试上传，账号收藏需在详情页单独添加。")
        section("播放偏好")
        val quality = PlaybackQuality.options
        option("最高清晰度", "${library.maxQuality}P") {
            choose("最高清晰度", quality.map { "${it}P" }, quality.indexOf(library.maxQuality)) {
                library.maxQuality = quality[it]
            }
        }
        val speed = PlaybackSpeed.options
        option("默认倍速", PlaybackSpeed.label(library.playbackSpeed)) {
            choose("默认倍速", speed.map(PlaybackSpeed::label), speed.indexOf(library.playbackSpeed)) {
                library.playbackSpeed = speed[it]
            }
        }
        option("自动连播", if (library.autoNext) "开启" else "关闭") {
            library.autoNext = !library.autoNext
        }
        option("跨季自动连播", if (library.seasonAutoplay) "开启" else "关闭") {
            library.seasonAutoplay = !library.seasonAutoplay
        }
        section("跨季连播需同时开启自动连播。仅在确认下一季已上线时从第一集开始。")
    }

    private fun section(text: String) {
        body.addView(host.label(text, 13f, PhoneStyle.muted).apply {
            setPadding(0, host.dp(18), 0, host.dp(10))
        })
    }

    private fun option(name: String, value: String, action: () -> Unit) {
        body.addView(host.row().apply {
            background = host.rounded(PhoneStyle.surface)
            setPadding(host.dp(16), host.dp(16), host.dp(16), host.dp(16))
            addView(host.label(name, 15f), lp(0).apply { weight = 1f })
            addView(host.label("$value  ›", 14f, PhoneStyle.accent, lines = 1))
            setOnClickListener { action(); render() }
        }, lp().apply { bottomMargin = host.dp(6) })
    }

    private fun choose(name: String, labels: List<String>, current: Int, save: (Int) -> Unit) {
        AlertDialog.Builder(host).setTitle(name)
            .setSingleChoiceItems(labels.toTypedArray(), current) { dialog, index ->
                save(index)
                dialog.dismiss()
                render()
            }.show()
    }
}
