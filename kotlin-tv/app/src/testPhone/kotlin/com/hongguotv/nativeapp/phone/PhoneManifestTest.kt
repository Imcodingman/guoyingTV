// SPDX-License-Identifier: GPL-3.0-only
package com.hongguotv.nativeapp.phone

import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23, 26])
class PhoneManifestTest {
    @Test
    fun phoneLaunchesInPortraitWithoutTvInstaller() {
        val app = RuntimeEnvironment.getApplication()
        val pm = app.packageManager
        val pkg = app.packageName
        val launch = requireNotNull(pm.getLaunchIntentForPackage(pkg)?.component)
        assertEquals(PhoneActivity::class.java.name, launch.className)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, pm.getActivityInfo(launch, 0).screenOrientation)
        assertNull(pm.getLeanbackLaunchIntentForPackage(pkg))
        val info = pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES or PackageManager.GET_PERMISSIONS)
        assertFalse(info.requestedPermissions.orEmpty().contains("android.permission.REQUEST_INSTALL_PACKAGES"))
        assertFalse(info.activities.orEmpty().any { it.name.endsWith(".UpdateInstallResultActivity") })
        assertNull(pm.resolveContentProvider("$pkg.updates", 0))
    }
}
