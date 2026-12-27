package com.weartak.plugin.hail.service

import android.content.Context
import android.os.Binder
import android.os.Bundle
import android.util.Log
import com.weartak.plugin.hail.BuildConfig
import com.weartak.plugin.hail.HailHostVerifier
import com.weartak.plugin.hail.HailRuntime
import com.weartak.plugin.hail.R
import com.weartak.plugin.sdk.WearTakPluginContract
import com.weartak.plugin.sdk.aidl.IWearTakHostCallback
import com.weartak.plugin.sdk.aidl.IWearTakPlugin
import com.weartak.plugin.sdk.aidl.IWearTakPluginControl
import com.weartak.plugin.sdk.binder.PluginHostNotifier
import com.weartak.plugin.sdk.lifecycle.PluginLifecycleEvent
import com.weartak.plugin.sdk.lifecycle.PluginLifecycleMachine
import com.weartak.plugin.sdk.lifecycle.PluginLifecycleTransition
import com.weartak.plugin.sdk.model.HostSettingsParcel
import com.weartak.plugin.sdk.model.PluginCapabilitiesParcel
import com.weartak.plugin.sdk.model.PluginInfoParcel
import com.weartak.plugin.sdk.model.PluginInitParcel
import com.weartak.plugin.sdk.model.PluginLifecycleState
import com.weartak.plugin.sdk.model.PluginMainUiSchemaParcel
import com.weartak.plugin.sdk.model.PluginStatusParcel
import com.weartak.plugin.sdk.model.SettingsApplyMode
import com.weartak.plugin.sdk.model.SettingsApplyResultParcel
import com.weartak.plugin.sdk.model.SettingsFieldParcel
import com.weartak.plugin.sdk.model.SettingsFieldTypes
import com.weartak.plugin.sdk.model.SettingsSchemaParcel
import com.weartak.plugin.sdk.model.SettingsValidationErrorParcel
import com.weartak.plugin.sdk.pli.v1.PliDetailContractV1
import com.weartak.plugin.sdk.v2.aidl.IWearTakPluginHostControlV2
import com.weartak.plugin.sdk.v3.aidl.IWearTakPluginHostControlV3
import com.weartak.plugin.sdk.validation.SettingsApplyValidator

internal class HailPluginBinder(
    context: Context,
    private val lifecycle: PluginLifecycleMachine,
    private val runtime: HailRuntime,
    private val verifier: HailHostVerifier = HailHostVerifier(context.packageManager),
) : IWearTakPlugin.Stub() {
    private val displayName = context.getString(R.string.app_name)
    @Volatile private var host: HailHostVerifier.Host? = null
    @Volatile private var callback: IWearTakHostCallback? = null
    @Volatile private var hostSettings: HostSettingsParcel? = null
    @Volatile private var pliEnabled = false
    private val schema = SettingsSchemaParcel(
        title = "Hail",
        fields = listOf(
            SettingsFieldParcel(
                fieldId = ENABLE_HAIL,
                label = "Enable Hail",
                fieldType = SettingsFieldTypes.TOGGLE,
                required = true,
                defaultValueLiteral = "false",
            ),
        ),
    )
    private val settingsLock = Any()
    private var observedEnabled: Boolean? = null
    private val observer: (HailRuntime.Snapshot) -> Unit = { snapshot ->
        val settingsChanged = synchronized(settingsLock) {
            val changed = observedEnabled != null && observedEnabled != snapshot.enabled
            observedEnabled = snapshot.enabled
            changed
        }
        if (settingsChanged) PluginHostNotifier.settingsValuesChanged(TAG, callback)
        PluginHostNotifier.statusChanged(TAG, callback, status())
    }

    init {
        runtime.addObserver(observer)
    }

    override fun getPluginInfo(): PluginInfoParcel {
        requireApprovedCaller()
        return PluginInfoParcel(
            pluginId = BuildConfig.APPLICATION_ID,
            displayName = displayName,
            versionName = BuildConfig.VERSION_NAME,
            packageName = BuildConfig.APPLICATION_ID,
            description = "Hail licensing and position detail",
        )
    }

    override fun getApiVersion(): Int {
        requireApprovedCaller()
        return WearTakPluginContract.CONTRACT_API_VERSION
    }

    override fun initializePlugin(init: PluginInitParcel?, control: IWearTakPluginControl?) {
        initializePluginV2(init, control, null)
    }

    override fun initializePluginV2(
        init: PluginInitParcel?,
        control: IWearTakPluginControl?,
        controlV2: IWearTakPluginHostControlV2?,
    ) {
        val verified = verifier.verify(init, Binder.getCallingUid())
            ?: throw SecurityException("WearTAK host verification failed")
        val checkedInit = requireNotNull(init)
        require(checkedInit.pluginIdExpected == BuildConfig.APPLICATION_ID) { "Plugin ID mismatch" }
        transition(PluginLifecycleEvent.INITIALIZED)
        host = verified
        pliEnabled = PliDetailContractV1.hostSupportsPliDetails(checkedInit.hostExtras)
        try {
            runtime.attachHost(control)
        } catch (error: RuntimeException) {
            pliEnabled = false
            host = null
            runtime.detachHost()
            Log.e(TAG, "Hail initialization failed")
            throw error
        }
    }

    override fun initializePluginV3(
        init: PluginInitParcel?,
        control: IWearTakPluginControl?,
        controlV2: IWearTakPluginHostControlV2?,
        controlV3: IWearTakPluginHostControlV3?,
    ) = initializePluginV2(init, control, controlV2)

    override fun getCapabilities(): PluginCapabilitiesParcel {
        requireHost()
        return PluginCapabilitiesParcel(hostedSettingsUi = true, externalMainActivity = true)
    }

    override fun getStatus(): PluginStatusParcel {
        requireHost()
        return status()
    }

    override fun startPlugin() {
        requireHost()
        transition(PluginLifecycleEvent.HOST_STARTED)
    }

    override fun stopPlugin() {
        requireHost()
        transition(PluginLifecycleEvent.HOST_STOPPED)
    }

    override fun shutdownPlugin() {
        requireHost()
        transition(PluginLifecycleEvent.HOST_SHUTDOWN)
        callback = null
        hostSettings = null
        pliEnabled = false
        host = null
        runtime.detachHost()
    }

    override fun registerHostCallback(callback: IWearTakHostCallback?) {
        requireHost()
        this.callback = callback
        transition(PluginLifecycleEvent.HOST_CALLBACK_REGISTERED)
    }

    override fun unregisterHostCallback(callback: IWearTakHostCallback?) {
        requireHost()
        if (this.callback?.asBinder() == callback?.asBinder()) this.callback = null
    }

    override fun getSettingsSchema(): SettingsSchemaParcel {
        requireHost()
        return schema
    }

    override fun getSettingsValues(): Bundle {
        requireHost()
        return settingsValues()
    }

    override fun onHostSettingsChanged(hostSettings: HostSettingsParcel?) {
        requireHost()
        this.hostSettings = hostSettings
    }

    override fun applySettingsWithResult(values: Bundle?, applyMode: Int): SettingsApplyResultParcel {
        requireHost()
        val previous = settingsValues()
        val result = SettingsApplyValidator.applySettingsWithResult(schema, previous, values, hostSettings, applyMode)
        if (!result.success) return result
        val writesEnabled = values?.containsKey(ENABLE_HAIL) == true
        if (writesEnabled && !runtime.setEnabled(result.values.getBoolean(ENABLE_HAIL))) {
            return SettingsApplyResultParcel(
                success = false,
                applyMode = applyMode,
                values = previous,
                errors = listOf(SettingsValidationErrorParcel(
                    fieldId = ENABLE_HAIL,
                    code = "storage",
                    message = "Could not save Hail setting",
                )),
            )
        }
        return result
    }

    override fun applySettings(values: Bundle?) {
        applySettingsWithResult(values, SettingsApplyMode.PARTIAL_PATCH)
    }

    override fun getMainUiSchema(): PluginMainUiSchemaParcel {
        requireHost()
        return PluginMainUiSchemaParcel()
    }

    override fun getMainUiState(): Bundle {
        requireHost()
        return Bundle()
    }

    override fun invokeMainUiAction(actionId: String?, args: Bundle?) {
        requireHost()
        Log.w(TAG, "Hosted main UI actions are not supported")
    }

    override fun buildPliDetails(snapshot: Bundle?): Bundle {
        requireHost()
        if (!pliEnabled || lifecycle.snapshot() != PluginLifecycleState.RUNNING) {
            return PliDetailContractV1.providerResult(PliDetailContractV1.DISABLED)
        }
        return runtime.buildPliDetails(snapshot)
    }

    fun dispose() {
        callback = null
        host = null
        runtime.removeObserver(observer)
        runtime.detachHost()
    }

    private fun settingsValues() = Bundle().apply {
        putBoolean(ENABLE_HAIL, runtime.preferences.settings().enabled ?: false)
    }

    private fun status() = PluginStatusParcel(lifecycle.snapshot(), message = runtime.snapshot().message)

    private fun requireApprovedCaller() {
        if (!verifier.isApprovedCaller(Binder.getCallingUid())) throw SecurityException("Untrusted WearTAK caller")
    }

    private fun requireHost() {
        val verified = host
        if (verified == null || !verifier.isCaller(verified, Binder.getCallingUid())) {
            throw SecurityException("WearTAK host is not initialized")
        }
    }

    private fun transition(event: PluginLifecycleEvent) {
        val result = lifecycle.dispatch(event)
        check(result !is PluginLifecycleTransition.Rejected) { "Invalid Hail plugin lifecycle transition" }
    }

    companion object {
        private const val TAG = "HailPluginBinder"
        private const val ENABLE_HAIL = "enable_hail"
    }
}
