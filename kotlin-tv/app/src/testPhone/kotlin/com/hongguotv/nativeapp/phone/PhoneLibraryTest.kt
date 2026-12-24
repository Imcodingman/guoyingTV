// SPDX-License-Identifier: GPL-3.0-only
package com.hongguotv.nativeapp.phone

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.hongguotv.core.*
import com.hongguotv.nativeapp.AccountController
import com.hongguotv.nativeapp.Library
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23, 26], qualifiers = "w360dp-h640dp-port")
@LooperMode(LooperMode.Mode.PAUSED)
class PhoneLibraryTest {
    @Test fun emptyAccountShelfRequiresExplicitSuccessAndNull() {
        fun parse(raw: String) = CloudAccountClient.parseFavorites(org.json.JSONObject(raw))
        assertTrue(parse("""{"code":0,"data":null}""").isEmpty())
        for (invalid in listOf("""{"code":0}""", """{"data":null}""", """{"code":1,"data":null}""", """{"code":0,"data":{}}""")) {
            assertThrows(java.io.IOException::class.java) { parse(invalid) }
        }
    }

    private fun View.descendants(): Sequence<View> = sequence {
        yield(this@descendants)
        if (this@descendants is ViewGroup) {
            for (i in 0 until childCount) yieldAll(getChildAt(i).descendants())
        }
    }

    private fun View.tap(label: String) {
        val text = descendants().filterIsInstance<TextView>().first { it.text.toString() == label }
        assertTrue((if (text.isClickable) text else text.parent as View).performClick())
    }

    private fun withPhone(check: (PhoneActivity) -> Unit) {
        val host = Robolectric.buildActivity(PhoneActivity::class.java).get()
        host.library = Library(host)
        host.account = AccountController(host) {}
        val data = BackupData(emptyList(), emptyList(), emptySet(), emptyList(), BackupSettings())
        Library::class.java.getDeclaredField("index").apply { isAccessible = true }.set(host.library, LibraryIndex(data))
        try {
            check(host)
        } finally {
            host.account.destroy()
            host.library.close()
            host.io.shutdownNow()
        }
    }

    @Test fun historyBeyondPreviewAndFinishedFilter() = withPhone { host ->
        repeat(42) { i ->
            host.library.save(BackupProgress(Series("$i", "测试$i"), "a", 0, 200, 300, false, i.toLong()))
        }
        host.library.setWatched("1", true)
        val page = LibraryPage(host, Shelf.LOCAL)
        page.onShow()
        val grid = page.view.descendants().filterIsInstance<RecyclerView>().single()
        fun count() = grid.adapter!!.itemCount - 1
        assertEquals(42, count())
        page.view.tap("已看完")
        assertEquals(1, count())
        page.view.tap("未看完")
        assertEquals(41, count())
        page.view.tap("全部")
        assertEquals(42, count())
    }

    @Test fun accountAndLocalResumeAreIndependent() = withPhone { host ->
        val series = Series("1", "剧集")
        val detail = Detail(series, listOf("a", "b"))
        val remote = CloudProgress(series, "other", 1, 4200L, 20000L, 100L)
        fun field(name: String, value: Any?) {
            AccountController::class.java.getDeclaredField(name).apply { isAccessible = true }.set(host.account, value)
        }
        field("credentials", AccountCredentials("test-only"))
        field("history", listOf(remote))
        host.library.save(BackupProgress(series, "a", 0, 1100L, 20000L, false, 90L))
        assertEquals(ResumeTarget(0, 1100L), host.resume(detail, ResumeSource.LOCAL).target)
        assertEquals(ResumeTarget(1, 4200L), host.resume(detail, ResumeSource.LATEST).target)
        host.library.save(BackupProgress(series, "a", 0, 3100L, 20000L, false, 110L))
        assertEquals(ResumeTarget(0, 3100L), host.resume(detail, ResumeSource.LATEST).target)
        assertEquals(ResumeTarget(1, 4200L), host.resume(detail, ResumeSource.ACCOUNT).target)
        field("credentials", null)
        assertEquals(ResumeTarget(0, 3100L), host.resume(detail, ResumeSource.ACCOUNT).target)
    }

    @Test fun seasonContinuationRequiresForegroundAndBothSwitches() {
        assertEquals(EndAction.STOP, endAction(false, true, false, true))
        assertEquals(EndAction.STOP, endAction(true, false, false, true))
        assertEquals(EndAction.STOP, endAction(true, true, false, false))
        assertEquals(EndAction.NEXT_EPISODE, endAction(true, true, true, true))
        assertEquals(EndAction.NEXT_SEASON, endAction(true, true, false, true))
        val current = Series("1", "山海第一季")
        val next = RelatedWork(Series("2", "山海第二季"), "第二季", false, 2)
        assertEquals(next, RelatedWorks.nextSeason(current, listOf(next)))
        assertNull(RelatedWorks.nextSeason(current, listOf(next.copy(upcoming = true))))
        assertNull(RelatedWorks.nextSeason(current, listOf(next, next.copy(series = Series("3", "山海第二季")))))
    }

    @Test fun playbackPreferencesUseSharedLibrary() = withPhone { host ->
        val page = SettingsPage(host)
        page.onShow()
        assertTrue(host.library.autoNext)
        assertFalse(host.library.seasonAutoplay)
        page.view.tap("跨季自动连播")
        assertTrue(host.library.seasonAutoplay)
        page.view.tap("自动连播")
        assertFalse(host.library.autoNext)
    }
}
