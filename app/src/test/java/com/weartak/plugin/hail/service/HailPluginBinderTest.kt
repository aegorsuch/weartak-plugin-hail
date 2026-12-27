package com.weartak.plugin.hail.service

import android.content.ComponentName
import android.content.Context
import android.os.Binder
import android.os.Bundle
import com.weartak.plugin.hail.BuildConfig
import com.weartak.plugin.hail.HailHostVerifier
import com.weartak.plugin.hail.HailRuntime
import com.weartak.plugin.hail.MainActivity
import com.weartak.plugin.sdk.aidl.IWearTakHostCallback
import com.weartak.plugin.sdk.lifecycle.PluginLifecycleEvent
import com.weartak.plugin.sdk.lifecycle.PluginLifecycleMachine
import com.weartak.plugin.sdk.model.CotReadyEventParcel
import com.weartak.plugin.sdk.model.PluginErrorParcel
import com.weartak.plugin.sdk.model.PluginInitParcel
import com.weartak.plugin.sdk.model.PluginStatusParcel
import com.weartak.plugin.sdk.model.SensorEventParcel
import com.weartak.plugin.sdk.model.SettingsApplyMode
import com.weartak.plugin.sdk.model.SharedBufferParcel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HailPluginBinderTest {
    @Test
    fun applicationAndLauncherUsePluginLabel() {
        val context = RuntimeEnvironment.getApplication()
        val packageManager = context.packageManager
        val activity = packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
        val suffix = if (BuildConfig.BUILD_TYPE == "dev") " Dev" else ""
        assertEquals("Hail$suffix", context.applicationInfo.loadLabel(packageManager).toString())
        assertEquals("WearTAK Plugin Hail$suffix", activity.loadLabel(packageManager).toString())
    }

    @Test
    fun localAndHostedChangesNotifyHostAfterLegacyInitialization() {
        val context = RuntimeEnvironment.getApplication()
        assertTrue(context.getSharedPreferences("hail", Context.MODE_PRIVATE).edit().clear().commit())
        val runtime = HailRuntime.get(context)
        val lifecycle = PluginLifecycleMachine()
        lifecycle.dispatch(PluginLifecycleEvent.BIND_ATTACHED)
        val digest = (if (BuildConfig.BUILD_TYPE == "dev") {
            "a3ed63aa088d53fcd0b5e3f2dabeda4cf06775bbaa0b5d29e4d4a286a16d4830"
        } else {
            "1579b600cd84e619e76a91c2db6b031938c999bc2aad926b9a51ec2b166d348d"
        })
            .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val verifier = HailHostVerifier { uid, _ ->
            HailHostVerifier.CallerIdentity(uid, true, listOf(digest))
        }
        val binder = HailPluginBinder(context, lifecycle, runtime, verifier)
        try {
            val pluginName = if (BuildConfig.BUILD_TYPE == "dev") "Hail Dev" else "Hail"
            assertEquals(pluginName, binder.getPluginInfo().displayName)
            binder.initializePlugin(
                PluginInitParcel(
                    if (BuildConfig.BUILD_TYPE == "dev") "com.weartak.wearos.dev" else "com.aitech.weartak_civ",
                    Binder.getCallingUid(),
                    BuildConfig.APPLICATION_ID,
                ),
                null,
            )
            assertTrue(binder.getCapabilities().hostedSettingsUi)
            val callback = RecordingHostCallback()
            binder.registerHostCallback(callback)

            assertTrue(runtime.setEnabled(true))
            assertEquals(1, callback.settingsValuesCalls)
            assertTrue(runtime.setEnabled(true))
            assertEquals(1, callback.settingsValuesCalls)
            assertTrue(runtime.setEnabled(false))
            assertEquals(2, callback.settingsValuesCalls)

            val result = binder.applySettingsWithResult(
                Bundle().apply { putBoolean("enable_hail", true) },
                SettingsApplyMode.PARTIAL_PATCH,
            )
            assertTrue(result.success)
            assertEquals(3, callback.settingsValuesCalls)
        } finally {
            binder.dispose()
        }
    }

    private class RecordingHostCallback : IWearTakHostCallback.Stub() {
        var settingsValuesCalls = 0
        override fun onSensorEvent(event: SensorEventParcel?) = Unit
        override fun onSensorBatchEvent(events: MutableList<SensorEventParcel>?) = Unit
        override fun onCotReadyEvent(event: CotReadyEventParcel?) = Unit
        override fun onPluginSettingsSchemaChanged() = Unit
        override fun onPluginSettingsValuesChanged() { settingsValuesCalls++ }
        override fun onPluginMainUiSchemaChanged() = Unit
        override fun onPluginMainUiStateChanged() = Unit
        override fun onPluginStatusChanged(status: PluginStatusParcel?) = Unit
        override fun onPluginError(error: PluginErrorParcel?) = Unit
        override fun onSharedBufferAvailable(buffer: SharedBufferParcel?) = Unit
    }
}
