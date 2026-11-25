package com.weartak.plugin.hail.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.weartak.plugin.hail.HailRuntime
import com.weartak.plugin.sdk.lifecycle.PluginLifecycleEvent
import com.weartak.plugin.sdk.lifecycle.PluginLifecycleMachine

class HailPluginService : Service() {
    private val lifecycle = PluginLifecycleMachine()
    private val binder by lazy { HailPluginBinder(this, lifecycle, HailRuntime.get(this)) }

    override fun onBind(intent: Intent?): IBinder {
        lifecycle.dispatch(PluginLifecycleEvent.BIND_ATTACHED)
        return binder
    }

    override fun onDestroy() {
        binder.dispose()
        lifecycle.dispatch(PluginLifecycleEvent.RESET)
        super.onDestroy()
    }
}
