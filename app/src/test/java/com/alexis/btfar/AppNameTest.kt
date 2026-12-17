package com.alexis.btfar

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppNameTest {
    /** Whatever the name, the launcher always finds exactly one entry, and it opens the app. */
    @Test fun launcherShowsTheChosenNameOnly() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        fun entry() = ctx.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(ctx.packageName), 0,
        ).single()
        fun label() = entry().loadLabel(ctx.packageManager).toString()

        assertEquals("Orbite", label())
        for (name in AppName.entries + AppName.ORBITE) {
            name.apply(ctx)
            assertEquals(name.label, label())
            assertEquals(AppActivity::class.java.name, entry().activityInfo.targetActivity)
        }
    }
}
