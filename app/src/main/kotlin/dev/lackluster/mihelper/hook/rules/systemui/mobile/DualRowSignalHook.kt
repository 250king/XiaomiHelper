package dev.lackluster.mihelper.hook.rules.systemui.mobile

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PorterDuff
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.telephony.SubscriptionManager
import android.util.Log
import android.util.SparseArray
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.highcapable.kavaref.KavaRef.Companion.resolve
import dev.lackluster.mihelper.BuildConfig
import dev.lackluster.mihelper.data.preference.Preferences
import dev.lackluster.mihelper.hook.base.BaseHooker
import dev.lackluster.mihelper.hook.rules.systemui.compat.FlowCompat
import dev.lackluster.mihelper.hook.rules.systemui.compat.FlowCompat.collectFlow
import dev.lackluster.mihelper.hook.rules.systemui.compat.ReadonlyStateFlowCompat
import dev.lackluster.mihelper.hook.rules.systemui.compat.TripleCompat
import dev.lackluster.mihelper.hook.utils.RemotePreferences.observe
import dev.lackluster.mihelper.hook.utils.e
import dev.lackluster.mihelper.hook.utils.w
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Dual-row (top / bottom) cellular signal icons.
 *
 * Adapted from HyperCeiler's DualRowSignalHookV, rewritten for this project's lifecycle:
 * persistent capture hooks live in onInit, while all view mutation is gated by isRunning.
 */
object DualRowSignalHook : BaseHooker() {
    override val supportsHotReload: Boolean = true
    override val supportsRuntimeToggle: Boolean = true

    private const val SYSTEMUI_PKG = "com.android.systemui"
    private const val TAG = "DualRowSignalHook"

    private data class DarkInfo(
        val isUseTint: Boolean = false,
        val isLight: Boolean = true,
        val color: Int? = null,
    )

    private class ViewRecord(val rootView: ViewGroup, @Volatile var subId: Int) {
        @Volatile var everAttached: Boolean = rootView.isAttachedToWindow
        var dualContainer: FrameLayout? = null
        var slot1: ImageView? = null
        var slot2: ImageView? = null
        var dualApplied = false

        var mobileGroup: LinearLayout? = null
        var signalContainer: ViewGroup? = null
        var mobileSignal: ImageView? = null

        var originalRootVisibility: Int? = null
        var originalRootLayoutWidth: Int? = null
        var hidRootForSecondary = false
        var secondaryGroup: View? = null
        var originalSecondaryGroupVisibility: Int? = null
        var originalMobileSignalVisibility: Int? = null
        var originalGroupPadding: IntArray? = null

        var mobileTypeView: ImageView? = null
        var mobileTypeEndToStart: Int? = null
        var mobileTypeTopToTop: Int? = null

        var inoutView: ImageView? = null
        var inoutEndToStart: Int? = null
        var inoutBottomToBottom: Int? = null
        var inoutTopToTop: Int? = null
    }

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val viewCache = ConcurrentHashMap<Int, ViewRecord>()
    private val viewDarkState = ConcurrentHashMap<Int, DarkInfo>()
    private val darkFlows = Collections.synchronizedMap(WeakHashMap<ViewGroup, Any>())

    private val dualSignalResMap = ConcurrentHashMap<String, Bitmap>()
    private val simSignalLevels = ConcurrentHashMap<Int, Int>()
    private val simDataSimState = ConcurrentHashMap<Int, Boolean>()
    private val simSlotIndices = ConcurrentHashMap<Int, Int>()

    private val fieldCache = ConcurrentHashMap<String, Field>()
    private val methodCache = ConcurrentHashMap<String, Method>()

    private val renderLevels = IntArray(2)
    private val originalTopMargins = Collections.synchronizedMap(WeakHashMap<ImageView, Int>())
    private val appliedTopMarginTargets = Collections.synchronizedMap(WeakHashMap<ImageView, Int>())

    @Volatile private var dualRowEnabled = false
    @Volatile private var iconSize = 100
    @Volatile private var leftMargin = 8
    @Volatile private var rightMargin = 8
    @Volatile private var verticalOffset = 40
    @Volatile private var selectedIconStyle = ""

    @Volatile private var networkControllerInstance: Any? = null
    @Volatile private var cachedModuleRes: Resources? = null
    @Volatile private var mobileTypeLayoutHooked = false
    @Volatile private var lastActiveControllerCount = -1

    private val dualContainerId by lazy { View.generateViewId() }
    private val signalSlot1Id by lazy { View.generateViewId() }
    private val signalSlot2Id by lazy { View.generateViewId() }

    @Volatile private var idMobileGroup = 0
    @Volatile private var idSignalContainer = 0
    @Volatile private var idMobileSignal = 0
    @Volatile private var idMobileType = 0
    @Volatile private var idMobileInout = 0
    @Volatile private var idsResolved = false

    override fun onInit() {
        registerDisposeCleanup(
            Preferences.SystemUI.StatusBar.DualRowSignal.ENABLED.observe { value ->
                dualRowEnabled = value
                updateDualState()
            }
        )
        registerDisposeCleanup(
            Preferences.SystemUI.StatusBar.DualRowSignal.ICON_SIZE.observe { value ->
                iconSize = value
                scheduleRefresh()
            }
        )
        registerDisposeCleanup(
            Preferences.SystemUI.StatusBar.DualRowSignal.LEFT_MARGIN.observe { value ->
                leftMargin = value
                scheduleRefresh()
            }
        )
        registerDisposeCleanup(
            Preferences.SystemUI.StatusBar.DualRowSignal.RIGHT_MARGIN.observe { value ->
                rightMargin = value
                scheduleRefresh()
            }
        )
        registerDisposeCleanup(
            Preferences.SystemUI.StatusBar.DualRowSignal.VERTICAL_OFFSET.observe { value ->
                verticalOffset = value
                scheduleRefresh()
            }
        )
        registerDisposeCleanup(
            Preferences.SystemUI.StatusBar.DualRowSignal.ICON_STYLE.observe { value ->
                selectedIconStyle = value
                scheduleRefresh()
            }
        )

        hookConstructAndBind()
        hookDarkMode()
        listenMobileSignal()
        mobileTypeLayoutHooked = hookMobileTypeLayoutParams()
        if (!mobileTypeLayoutHooked) {
            hookLegacyDensityFallback()
        }
    }

    private fun updateDualState() {
        updateSelfState(dualRowEnabled)
    }

    override fun onStart() {
        Log.d(TAG, "onStart")
        scheduleRefresh()
    }

    override fun onStop() {
        Log.d(TAG, "onStop")
        postOnMain { restoreAllCachedViews() }
    }

    override fun onDispose() {
        Log.d(TAG, "onDispose")
        mainHandler.post {
            restoreAllCachedViews()
            clearCaches()
        }
    }

    private fun scheduleRefresh() {
        postOnMain {
            if (isActive && isRunning) {
                refreshAllCachedViews()
            }
        }
    }

    private fun postOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun clearCaches() {
        viewCache.clear()
        viewDarkState.clear()
        synchronized(darkFlows) { darkFlows.clear() }
        dualSignalResMap.clear()
        synchronized(originalTopMargins) { originalTopMargins.clear() }
        synchronized(appliedTopMarginTargets) { appliedTopMarginTargets.clear() }
    }

    // ==================== Hooks ====================

    private fun hookConstructAndBind() {
        "com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView"
            .toClassOrNull()
            ?.resolve()
            ?.firstMethodOrNull { name = "constructAndBind" }
            ?.hook {
                val original = proceed()
                val rootView = original as? ViewGroup ?: return@hook result(original)
                runCatching {
                    val subId = readSubId(rootView)
                    val record = cacheView(rootView, subId)
                    val active = getActiveMobileControllerCount()
                    Log.d(TAG, "constructAndBind root=${System.identityHashCode(rootView)} subId=$subId slot=${SubscriptionManager.getSlotIndex(subId)} active=$active running=$isRunning activeFlag=$isActive")
                    if (isActive && isRunning && record != null) {
                        if (active > 1) {
                            applyDual(record)
                            refreshRecord(record)
                        }
                    }
                }.onFailure { e(it) { "constructAndBind hook failed" } }
                result(original)
            }
    }

    private fun hookDarkMode() {
        "com.android.systemui.statusbar.pipeline.mobile.ui.binder.MiuiMobileIconBinder"
            .toClassOrNull()
            ?.resolve()
            ?.firstMethodOrNull { name = "bind" }
            ?.hook {
                val original = proceed()
                if (!isActive) return@hook result(original)
                val container = args.firstOrNull() as? ViewGroup ?: return@hook result(original)
                val binding = original ?: return@hook result(original)
                runCatching {
                    val flow = findTintLightColorFlow(binding) ?: return@runCatching
                    if (darkFlows[container] === flow) return@runCatching
                    darkFlows[container] = flow
                    val flowCompat = ReadonlyStateFlowCompat<Any>().of(flow)
                    container.collectFlow(flowCompat, FlowCompat.MainDispatcher) { triple ->
                        runCatching {
                            val info = extractDarkInfo(triple)
                            viewDarkState[System.identityHashCode(container)] = info
                            if (isActive && isRunning) {
                                scheduleRefresh()
                            }
                        }.onFailure { e(it) { "Dark mode flow update failed" } }
                    }
                }.onFailure { e(it) { "bind hook failed" } }
                if (isActive && isRunning) {
                    runCatching {
                        val record = viewCache[System.identityHashCode(container)]
                        if (record != null && record.rootView === container) {
                            if (getActiveMobileControllerCount() > 1) {
                                applyDual(record)
                                refreshRecord(record)
                            } else {
                                restoreView(record)
                            }
                        }
                    }.onFailure { e(it) { "bind reapply failed" } }
                }
                result(original)
            }
    }

    private fun hookMobileTypeLayoutParams(): Boolean {
        val binderClass = "com.android.systemui.statusbar.pipeline.mobile.ui.binder.MiuiMobileIconBinder"
            .toClassOrNull() ?: return false
        val method = binderClass.declaredMethods.firstOrNull {
            it.name == "updateMobileTypeLayoutParams" && it.parameterCount == 3
        } ?: return false
        return runCatching {
            method.isAccessible = true
            method.hook {
                val original = proceed()
                if (isActive && isRunning && getActiveMobileControllerCount() > 1) {
                    runCatching {
                        val drawable = args.getOrNull(0) ?: return@runCatching
                        val imageView = args.getOrNull(2) as? ImageView ?: return@runCatching
                        val height = getCachedIntField(drawable, "mHeight", -1)
                        applyMobileTypeTopMargin(imageView, height)
                    }.onFailure { e(it) { "updateMobileTypeLayoutParams hook failed" } }
                }
                result(original)
            }
            true
        }.getOrDefault(false)
    }

    private fun applyMobileTypeTopMargin(imageView: ImageView, drawableHeight: Int = -1) {
        val lp = imageView.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val height = if (drawableHeight >= 0) drawableHeight else lp.height
        if (height <= 0) return
        val target = dp2px(imageView.context, 3f) - (height / 2)
        if (lp.topMargin == target) return
        synchronized(originalTopMargins) {
            if (!originalTopMargins.containsKey(imageView)) {
                originalTopMargins[imageView] = lp.topMargin
            }
        }
        appliedTopMarginTargets[imageView] = target
        lp.topMargin = target
        imageView.layoutParams = lp
    }

    private fun hookLegacyDensityFallback() {
        val replacements = mapOf(
            "$SYSTEMUI_PKG:dimen/status_bar_mobile_type_half_to_top_distance" to 3f,
            "$SYSTEMUI_PKG:dimen/status_bar_mobile_left_inout_over_strength" to 0f,
            "$SYSTEMUI_PKG:dimen/status_bar_mobile_type_middle_to_strength_start" to -0.4f,
        )
        val resClass = Resources::class.java
        listOf("getDimensionPixelSize", "getDimensionPixelOffset", "getDimension").forEach { name ->
            runCatching {
                val method = resClass.getDeclaredMethod(name, Int::class.javaPrimitiveType)
                method.isAccessible = true
                method.hook {
                    val original = proceed()
                    if (!isActive || !isRunning || mobileTypeLayoutHooked) return@hook result(original)
                    val res = thisObject as? Resources ?: return@hook result(original)
                    val id = args.getOrNull(0) as? Int ?: return@hook result(original)
                    val resourceName = runCatching { res.getResourceName(id) }.getOrNull()
                        ?: return@hook result(original)
                    val replacement = replacements[resourceName] ?: return@hook result(original)
                    val px = replacement * res.displayMetrics.density
                    result(
                        when (method.returnType) {
                            Float::class.javaPrimitiveType -> px
                            Int::class.javaPrimitiveType -> {
                                if (name == "getDimensionPixelSize") {
                                    if (px >= 0f) (px + 0.5f).toInt() else (px - 0.5f).toInt()
                                } else {
                                    px.toInt()
                                }
                            }
                            else -> original
                        }
                    )
                }
            }.onFailure { e(it) { "Failed to install density fallback for $name" } }
        }
    }

    private fun listenMobileSignal() {
        "com.android.systemui.statusbar.connectivity.MobileSignalController"
            .toClassOrNull()
            ?.resolve()
            ?.firstMethodOrNull { name = "notifyListeners" }
            ?.hook {
                val original = proceed()
                if (!isActive) return@hook result(original)
                runCatching {
                    val signalController = thisObject ?: return@runCatching
                    getCachedObjectField(signalController, "mNetworkController")?.let {
                        networkControllerInstance = it
                    }
                    val subscriptionInfo = getCachedObjectField(signalController, "mSubscriptionInfo")
                        ?: return@runCatching
                    val subscriptionId = callCachedIntMethod(subscriptionInfo, "getSubscriptionId", -1)
                    if (subscriptionId == -1) return@runCatching
                    val slotIndex = callCachedIntMethod(
                        subscriptionInfo,
                        "getSimSlotIndex",
                        SubscriptionManager.getSlotIndex(subscriptionId),
                    )
                    val currentState = getCachedObjectField(signalController, "mCurrentState")
                        ?: return@runCatching

                    val dataSim = getCachedBooleanField(currentState, "dataSim", false)
                    val connected = getCachedBooleanField(currentState, "connected", false)
                    val enabled = getCachedBooleanField(currentState, "enabled", true)
                    val signalStrength = getCachedObjectField(currentState, "signalStrength")
                    val rawLevel = if (!connected) {
                        0
                    } else {
                        val miuiLevel = if (signalStrength != null) {
                            callCachedIntMethod(signalStrength, "getMiuiLevel", Int.MIN_VALUE)
                        } else {
                            Int.MIN_VALUE
                        }
                        if (miuiLevel != Int.MIN_VALUE) miuiLevel
                        else getCachedIntField(currentState, "level", 0)
                    }
                    val mappedLevel = if (rawLevel >= 2) rawLevel + 1 else rawLevel
                    val previousLevel = simSignalLevels[subscriptionId] ?: 0
                    val level = if (!connected && enabled && mappedLevel == 0 && previousLevel > 0) {
                        previousLevel
                    } else {
                        mappedLevel
                    }
                    val oldLevel = simSignalLevels.put(subscriptionId, level)
                    val oldDataSim = simDataSimState.put(subscriptionId, dataSim)
                    val oldSlotIndex = simSlotIndices.put(subscriptionId, slotIndex)
                    val activeCount = getActiveMobileControllerCount()
                    val countChanged = activeCount != lastActiveControllerCount
                    lastActiveControllerCount = activeCount

                    if (oldLevel == level && oldDataSim == dataSim && oldSlotIndex == slotIndex && !countChanged) {
                        return@runCatching
                    }
                    if (isRunning) scheduleRefresh()
                }.onFailure { e(it) { "notifyListeners hook failed" } }
                result(original)
            }

        "com.android.systemui.statusbar.connectivity.NetworkControllerImpl"
            .toClassOrNull()
            ?.resolve()
            ?.firstMethodOrNull { name = "setCurrentSubscriptionsLocked" }
            ?.hook {
                val original = proceed()
                if (!isActive) return@hook result(original)
                runCatching {
                    val controller = thisObject ?: return@runCatching
                    networkControllerInstance = controller
                    val subList = args.getOrNull(0) as? List<*> ?: return@runCatching
                    val currentSubscriptions = getCachedObjectField(controller, "mCurrentSubscriptions") as? List<*>
                    val newSubIds = subList.filterNotNull().mapNotNull { info ->
                        runCatching { callCachedIntMethod(info, "getSubscriptionId", -1) }
                            .getOrNull()
                            ?.takeIf { it != -1 }
                    }.toSet()
                    val newSlotIndices = LinkedHashMap<Int, Int>()
                    for (info in subList) {
                        if (info == null) continue
                        val subId = callCachedIntMethod(info, "getSubscriptionId", -1)
                        if (subId == -1) continue
                        val slot = callCachedIntMethod(info, "getSimSlotIndex", -1)
                            .takeIf { it >= 0 }
                            ?: runCatching { SubscriptionManager.getSlotIndex(subId) }.getOrDefault(-1)
                        if (slot >= 0) newSlotIndices[subId] = slot
                    }
                    if (currentSubscriptions == null || currentSubscriptions.size != subList.size) {
                        simSignalLevels.clear()
                        simDataSimState.clear()
                        simSlotIndices.clear()
                    } else if (newSubIds.isNotEmpty()) {
                        val staleKeys = simSignalLevels.keys.filter { it !in newSubIds }
                        for (key in staleKeys) {
                            val staleLevel = simSignalLevels[key]
                            val staleSlot = simSlotIndices[key]
                            val replacementSubId = staleSlot?.let { slot ->
                                newSlotIndices.entries.firstOrNull { (subId, newSlot) ->
                                    newSlot == slot && subId != key
                                }?.key
                            }
                            if (replacementSubId != null && staleLevel != null && staleLevel > 0) {
                                val currentLevel = simSignalLevels[replacementSubId] ?: 0
                                if (currentLevel <= 0) {
                                    simSignalLevels[replacementSubId] = staleLevel
                                    simDataSimState[replacementSubId] = simDataSimState[key] == true
                                    simSlotIndices[replacementSubId] = staleSlot
                                }
                            }
                            simSignalLevels.remove(key)
                            simDataSimState.remove(key)
                            simSlotIndices.remove(key)
                        }
                    }
                    lastActiveControllerCount = getActiveMobileControllerCount()
                    if (isRunning) scheduleRefresh()
                }.onFailure { e(it) { "setCurrentSubscriptionsLocked hook failed" } }
                result(original)
            }
    }

    // ==================== View application / restore ====================

    private fun cacheView(rootView: ViewGroup, subId: Int): ViewRecord? {
        if (!isActive) return null
        val key = System.identityHashCode(rootView)
        val existing = viewCache[key]
        if (existing != null && existing.rootView === rootView) {
            existing.subId = subId
            return existing
        }
        val record = ViewRecord(rootView, subId)
        viewCache[key] = record
        return record
    }

    private fun resolveIds(context: Context) {
        if (idsResolved) return
        val res = context.resources
        idMobileGroup = res.getIdentifier("mobile_group", "id", SYSTEMUI_PKG)
        idSignalContainer = res.getIdentifier("mobile_signal_container", "id", SYSTEMUI_PKG)
        idMobileSignal = res.getIdentifier("mobile_signal", "id", SYSTEMUI_PKG)
        idMobileType = res.getIdentifier("mobile_type", "id", SYSTEMUI_PKG)
        idMobileInout = res.getIdentifier("mobile_left_mobile_inout", "id", SYSTEMUI_PKG)
        if (idMobileGroup != 0 && idSignalContainer != 0 && idMobileSignal != 0) {
            idsResolved = true
        }
    }

    private fun applyDual(record: ViewRecord) {
        val rootView = record.rootView
        val context = rootView.context
        resolveIds(context)
        val mobileGroup = rootView.findViewById<View>(idMobileGroup) as? LinearLayout ?: return
        val signalContainer = rootView.findViewById<View>(idSignalContainer) as? ViewGroup ?: return
        val mobileSignal = rootView.findViewById<View>(idMobileSignal) as? ImageView ?: return

        val slotIndex = runCatching { SubscriptionManager.getSlotIndex(record.subId) }.getOrDefault(-1)
        Log.d(TAG, "applyDual root=${System.identityHashCode(rootView)} subId=${record.subId} slot=$slotIndex dualApplied=${record.dualApplied}")
        if (slotIndex > 0) {
            if (record.dualApplied) restoreView(record)
            // The host may still leave a freshly constructed view GONE until bind() runs.
            // Only remember a real non-GONE visibility so disabling can restore the SIM view.
            if (rootView.visibility != View.GONE && record.originalRootVisibility == null) {
                record.originalRootVisibility = rootView.visibility
            }
            if (rootView.visibility != View.GONE) rootView.visibility = View.GONE
            // MiuiStatusIconContainer measures every child whose binding is visible even when
            // the view is GONE, so collapse the secondary SIM view's measured width to zero.
            val lp = rootView.layoutParams
            if (lp != null) {
                if (record.originalRootLayoutWidth == null) {
                    record.originalRootLayoutWidth = lp.width
                }
                if (lp.width != 0) {
                    lp.width = 0
                    rootView.layoutParams = lp
                }
            }
            // MiuiStatusIconContainer's animation pass may set the secondary root back to
            // VISIBLE even though its width is zero. Hide its content too so the old signal
            // icon cannot overflow the zero-width root and draw over following icons.
            val secondaryGroup = if (idMobileGroup != 0) {
                rootView.findViewById<View>(idMobileGroup)
            } else null
            if (secondaryGroup != null) {
                if (record.originalSecondaryGroupVisibility == null &&
                    secondaryGroup.visibility != View.GONE
                ) {
                    record.originalSecondaryGroupVisibility = secondaryGroup.visibility
                }
                record.secondaryGroup = secondaryGroup
                if (secondaryGroup.visibility != View.GONE) {
                    secondaryGroup.visibility = View.GONE
                }
            }
            record.hidRootForSecondary = true
            return
        }
        if (record.hidRootForSecondary) restoreView(record)

        if (record.dualApplied && record.dualContainer != null) {
            updateDualLayout(record, mobileGroup, signalContainer, mobileSignal)
            refreshRecord(record)
            return
        }

        record.mobileGroup = mobileGroup
        record.signalContainer = signalContainer
        record.mobileSignal = mobileSignal
        record.originalMobileSignalVisibility = mobileSignal.visibility
        record.originalGroupPadding = intArrayOf(
            mobileGroup.paddingLeft,
            mobileGroup.paddingTop,
            mobileGroup.paddingRight,
            mobileGroup.paddingBottom,
        )

        val dualContainer = FrameLayout(context).apply {
            id = dualContainerId
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        val slot1 = ImageView(context).apply {
            id = signalSlot1Id
            adjustViewBounds = true
        }
        val slot2 = ImageView(context).apply {
            id = signalSlot2Id
            adjustViewBounds = true
        }
        val slotHeight = getSlotHeight(context)
        dualContainer.addView(
            slot1,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, slotHeight),
        )
        dualContainer.addView(
            slot2,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, slotHeight),
        )
        signalContainer.addView(dualContainer)
        setConstraint(dualContainer.layoutParams, "endToEnd", 0)
        setConstraint(dualContainer.layoutParams, "topToTop", 0)
        setConstraint(dualContainer.layoutParams, "bottomToBottom", 0)
        dualContainer.requestLayout()

        record.dualContainer = dualContainer
        record.slot1 = slot1
        record.slot2 = slot2
        record.dualApplied = true

        val mobileType = if (idMobileType != 0) {
            signalContainer.findViewById<View>(idMobileType) as? ImageView
        } else null
        if (mobileType != null) {
            val lp = mobileType.layoutParams
            record.mobileTypeView = mobileType
            record.mobileTypeEndToStart = getConstraint(lp, "endToStart")
            record.mobileTypeTopToTop = getConstraint(lp, "topToTop")
            setConstraint(lp, "endToStart", dualContainerId)
            setConstraint(lp, "topToTop", dualContainerId)
            mobileType.layoutParams = lp
        }
        val inout = if (idMobileInout != 0) {
            signalContainer.findViewById<View>(idMobileInout) as? ImageView
        } else null
        if (inout != null) {
            val lp = inout.layoutParams
            record.inoutView = inout
            record.inoutEndToStart = getConstraint(lp, "endToStart")
            record.inoutBottomToBottom = getConstraint(lp, "bottomToBottom")
            record.inoutTopToTop = getConstraint(lp, "topToTop")
            setConstraint(lp, "endToStart", dualContainerId)
            setConstraint(lp, "bottomToBottom", dualContainerId)
            setConstraint(lp, "topToTop", -1)
            inout.layoutParams = lp
        }

        updateDualLayout(record, mobileGroup, signalContainer, mobileSignal)
        refreshRecord(record)
    }

    private fun updateDualLayout(
        record: ViewRecord,
        mobileGroup: LinearLayout,
        signalContainer: ViewGroup,
        mobileSignal: ImageView,
    ) {
        val context = mobileGroup.context
        val dualContainer = record.dualContainer ?: return
        mobileGroup.setPadding(
            dp2px(context, leftMargin * 0.5f),
            0,
            dp2px(context, rightMargin * 0.5f),
            0,
        )
        val slot1 = record.slot1 ?: return
        val slot2 = record.slot2 ?: return
        val slotHeight = getSlotHeight(context)
        for (slot in listOf(slot1, slot2)) {
            val lp = slot.layoutParams ?: continue
            if (lp.width != ViewGroup.LayoutParams.WRAP_CONTENT || lp.height != slotHeight) {
                lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                lp.height = slotHeight
                slot.layoutParams = lp
            }
        }
        dualContainer.translationY =
            if (verticalOffset != 40) dp2px(context, (verticalOffset - 40) * 0.1f).toFloat()
            else 0f
        dualContainer.visibility = View.VISIBLE
        mobileSignal.visibility = View.GONE
        // Re-apply even when the hook is enabled at runtime without a SystemUI restart:
        // updateMobileTypeLayoutParams only runs on the next telephony bind.
        record.mobileTypeView?.let { applyMobileTypeTopMargin(it) }
    }

    private fun getSlotHeight(context: Context): Int {
        return if (iconSize != 100) dp2px(context, iconSize / 10f * 2.0f)
        else ViewGroup.LayoutParams.MATCH_PARENT
    }

    private fun restoreView(record: ViewRecord) {
        val rootView = record.rootView
        record.dualContainer?.let { container ->
            (container.parent as? ViewGroup)?.removeView(container)
        }
        record.dualContainer = null
        record.slot1 = null
        record.slot2 = null
        record.dualApplied = false

        record.mobileSignal?.let { signal ->
            record.originalMobileSignalVisibility?.let { visibility ->
                if (signal.visibility != visibility) signal.visibility = visibility
            }
        }
        record.mobileTypeView?.let { view ->
            val lp = view.layoutParams
            record.mobileTypeEndToStart?.let { setConstraint(lp, "endToStart", it) }
            record.mobileTypeTopToTop?.let { setConstraint(lp, "topToTop", it) }
            view.layoutParams = lp
        }
        record.inoutView?.let { view ->
            val lp = view.layoutParams
            record.inoutEndToStart?.let { setConstraint(lp, "endToStart", it) }
            record.inoutBottomToBottom?.let { setConstraint(lp, "bottomToBottom", it) }
            record.inoutTopToTop?.let { setConstraint(lp, "topToTop", it) }
            view.layoutParams = lp
        }
        record.originalGroupPadding?.let { padding ->
            record.mobileGroup?.setPadding(padding[0], padding[1], padding[2], padding[3])
        }
        if (record.hidRootForSecondary) {
            val targetRootVisibility = record.originalRootVisibility ?: View.VISIBLE
            if (rootView.visibility != targetRootVisibility) rootView.visibility = targetRootVisibility
            record.originalRootLayoutWidth?.let { originalWidth ->
                val lp = rootView.layoutParams
                if (lp != null && lp.width != originalWidth) {
                    lp.width = originalWidth
                    rootView.layoutParams = lp
                }
            }
            record.originalRootLayoutWidth = null
            record.hidRootForSecondary = false
            record.originalRootVisibility = null
        }
        record.secondaryGroup?.let { group ->
            record.originalSecondaryGroupVisibility?.let { visibility ->
                if (group.visibility != visibility) group.visibility = visibility
            }
        }
        record.secondaryGroup = null
        record.originalSecondaryGroupVisibility = null

        record.mobileGroup = null
        record.signalContainer = null
        record.mobileSignal = null
        record.originalMobileSignalVisibility = null
        record.originalGroupPadding = null
        record.mobileTypeView = null
        record.mobileTypeEndToStart = null
        record.mobileTypeTopToTop = null
        record.inoutView = null
        record.inoutEndToStart = null
        record.inoutBottomToBottom = null
        record.inoutTopToTop = null
    }

    private fun refreshAllCachedViews() {
        restoreOriginalTopMargins(onlyWhenStopped = false)
        if (!isActive || !isRunning) return
        val active = getActiveMobileControllerCount()
        Log.d(TAG, "refreshAll active=$active running=$isRunning cache=${viewCache.size}")
        val iterator = viewCache.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val record = entry.value
            val rootView = record.rootView
            val slotIndex = runCatching { SubscriptionManager.getSlotIndex(record.subId) }.getOrDefault(-1)
            Log.d(TAG, "refreshAll record root=${System.identityHashCode(rootView)} subId=${record.subId} slot=$slotIndex attached=${rootView.isAttachedToWindow} ever=${record.everAttached} dual=${record.dualApplied} vis=${rootView.visibility}")
            if (rootView.isAttachedToWindow) {
                record.everAttached = true
            } else if (record.everAttached) {
                // The host discarded a previously attached view; restore and forget it.
                restoreView(record)
                viewDarkState.remove(entry.key)
                synchronized(darkFlows) { darkFlows.remove(rootView) }
                iterator.remove()
                continue
            }
            // Freshly constructed views are cached before they are attached to the window.
            if (active > 1) {
                applyDual(record)
            } else {
                restoreView(record)
            }
        }
        if (active <= 1) {
            restoreOriginalTopMargins(onlyWhenStopped = true)
        }
    }

    private fun refreshRecord(record: ViewRecord) {
        if (!isActive || !isRunning) return
        if (getActiveMobileControllerCount() <= 1) return
        if (!record.dualApplied) return
        val dark = viewDarkState[System.identityHashCode(record.rootView)] ?: DarkInfo()
        refreshDualIcons(record, dark)
    }

    private fun restoreAllCachedViews() {
        Log.d(TAG, "restoreAll cache=${viewCache.size}")
        for (record in viewCache.values) {
            val rootView = record.rootView
            Log.d(TAG, "restoreAll record root=${System.identityHashCode(rootView)} subId=${record.subId} attached=${rootView.isAttachedToWindow} ever=${record.everAttached} dual=${record.dualApplied} vis=${rootView.visibility}")
            restoreView(record)
        }
        restoreOriginalTopMargins(onlyWhenStopped = true)
        // Drop detached records after restoring them; attached (and freshly constructed) views
        // stay cached so a later re-enable can immediately re-apply dual-row without waiting
        // for a host rebind.
        val iterator = viewCache.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val rootView = entry.value.rootView
            if (rootView.isAttachedToWindow) {
                entry.value.everAttached = true
            } else if (entry.value.everAttached) {
                viewDarkState.remove(entry.key)
                synchronized(darkFlows) { darkFlows.remove(rootView) }
                iterator.remove()
            }
        }
    }

    private fun restoreOriginalTopMargins(onlyWhenStopped: Boolean) {
        if (!onlyWhenStopped) return
        synchronized(originalTopMargins) {
            for ((imageView, original) in originalTopMargins) {
                val lp = imageView.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
                val target = appliedTopMarginTargets[imageView]
                if (target == null || lp.topMargin == target) {
                    lp.topMargin = original
                    imageView.layoutParams = lp
                }
            }
            originalTopMargins.clear()
            appliedTopMarginTargets.clear()
        }
    }

    private fun refreshDualIcons(record: ViewRecord, dark: DarkInfo) {
        val dualContainer = record.dualContainer ?: return
        if (dualContainer.visibility != View.VISIBLE) return
        val slot1 = record.slot1 ?: return
        val slot2 = record.slot2 ?: return

        getSignalLevelsForRender(renderLevels)
        val slot1Name = getSignalIconResName(1, renderLevels[0], dark.isUseTint, dark.isLight)
        val slot2Name = getSignalIconResName(2, renderLevels[1], dark.isUseTint, dark.isLight)
        val bitmap1 = getOrLoadDualSignalBitmap(record.rootView.context, slot1Name)
        val bitmap2 = getOrLoadDualSignalBitmap(record.rootView.context, slot2Name)
        if (bitmap1 == null || bitmap2 == null) {
            w { "Dual signal bitmap not found: $slot1Name / $slot2Name" }
            return
        }
        slot1.setImageBitmap(bitmap1)
        slot2.setImageBitmap(bitmap2)
        val needsTint = dark.isUseTint && selectedIconStyle != "theme"
        val color = dark.color
        if (needsTint && color != null) {
            slot1.setColorFilter(color, PorterDuff.Mode.SRC_IN)
            slot2.setColorFilter(color, PorterDuff.Mode.SRC_IN)
        } else {
            slot1.clearColorFilter()
            slot2.clearColorFilter()
        }
    }

    private fun getSignalLevelsForRender(out: IntArray) {
        out[0] = 0
        out[1] = 0
        val orderedSubIds = simSignalLevels.keys.sortedWith(
            compareBy(
                {
                    when {
                        simDataSimState[it] == true -> 0
                        it == SubscriptionManager.getDefaultDataSubscriptionId() -> 1
                        else -> 2
                    }
                },
                { simSlotIndices[it] ?: Int.MAX_VALUE },
                { it },
            )
        )
        orderedSubIds.getOrNull(0)?.let { out[0] = simSignalLevels[it] ?: 0 }
        orderedSubIds.getOrNull(1)?.let { out[1] = simSignalLevels[it] ?: 0 }
    }

    private fun getSignalIconResName(slot: Int, level: Int, isUseTint: Boolean, isLight: Boolean): String {
        val iconStyle = if (selectedIconStyle.isNotEmpty()) "_$selectedIconStyle" else ""
        val colorMode = if (!isUseTint || selectedIconStyle == "theme") {
            if (!isLight) "_dark" else ""
        } else {
            "_tint"
        }
        return "statusbar_signal_${slot}_$level$colorMode$iconStyle"
    }

    private fun getOrLoadDualSignalBitmap(context: Context, resName: String): Bitmap? {
        dualSignalResMap[resName]?.let { return it }
        val modRes = cachedModuleRes ?: loadModuleResources(context)?.also {
            cachedModuleRes = it
        } ?: return null
        val resId = modRes.getIdentifier(resName, "drawable", BuildConfig.APPLICATION_ID)
        if (resId == 0) return null
        val drawable = runCatching { modRes.getDrawable(resId, null) }.getOrNull() ?: return null
        val bitmap = drawableToBitmap(drawable)
        dualSignalResMap.putIfAbsent(resName, bitmap)
        return dualSignalResMap[resName] ?: bitmap
    }

    @Suppress("DEPRECATION")
    private fun loadModuleResources(context: Context): Resources? {
        return runCatching {
            val hostApp = context.applicationContext ?: context
            val moduleContext = hostApp.createPackageContext(
                BuildConfig.APPLICATION_ID,
                Context.CONTEXT_IGNORE_SECURITY,
            )
            val base = moduleContext.resources
            val host = hostApp.resources
            Resources(
                base.assets,
                host.displayMetrics,
                Configuration(host.configuration),
            )
        }.onFailure { e(it) { "Failed to load module resources" } }.getOrNull()
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 1
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 1
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        return bitmap
    }

    // ==================== Dark mode flow ====================

    private fun findTintLightColorFlow(binding: Any): Any? {
        for (field in binding.javaClass.declaredFields) {
            runCatching {
                field.isAccessible = true
                val value = field.get(binding) ?: return@runCatching
                if (value.javaClass.simpleName == "StateFlowImpl") {
                    val current = value.javaClass.getMethod("getValue").invoke(value) ?: return@runCatching
                    if (current.javaClass.simpleName == "Triple") {
                        return value
                    }
                }
            }
        }
        return null
    }

    private fun extractDarkInfo(triple: Any): DarkInfo {
        val isUseTint = TripleCompat.getFirst(triple) as? Boolean ?: false
        val isLight = TripleCompat.getSecond(triple) as? Boolean ?: true
        val color = TripleCompat.getThird(triple) as? Int
        return DarkInfo(isUseTint = isUseTint, isLight = isLight, color = color)
    }

    // ==================== Reflection helpers ====================

    private fun readSubId(rootView: View): Int {
        runCatching {
            val field = findFieldCached(rootView.javaClass, "subId")
            if (field != null) return field.getInt(rootView)
        }
        return runCatching {
            rootView.javaClass.getMethod("getSubId").invoke(rootView) as? Int ?: -1
        }.getOrDefault(-1)
    }

    private fun findFieldCached(clazz: Class<*>, fieldName: String): Field? {
        val key = "${clazz.name}#$fieldName"
        fieldCache[key]?.let { return it }
        var current: Class<*>? = clazz
        while (current != null) {
            try {
                val field = current.getDeclaredField(fieldName)
                field.isAccessible = true
                fieldCache[key] = field
                return field
            } catch (_: NoSuchFieldException) {
                current = current.superclass
            }
        }
        return null
    }

    private fun findNoArgMethodCached(clazz: Class<*>, methodName: String): Method? {
        val key = "${clazz.name}#$methodName"
        methodCache[key]?.let { return it }
        var current: Class<*>? = clazz
        while (current != null) {
            try {
                val method = current.getDeclaredMethod(methodName)
                method.isAccessible = true
                methodCache[key] = method
                return method
            } catch (_: NoSuchMethodException) {
                current = current.superclass
            }
        }
        return null
    }

    private fun getCachedObjectField(target: Any, fieldName: String): Any? {
        val field = findFieldCached(target.javaClass, fieldName) ?: return null
        return runCatching { field.get(target) }.getOrNull()
    }

    private fun getCachedBooleanField(target: Any, fieldName: String, defaultValue: Boolean): Boolean {
        val field = findFieldCached(target.javaClass, fieldName) ?: return defaultValue
        return runCatching { field.getBoolean(target) }.getOrDefault(defaultValue)
    }

    private fun getCachedIntField(target: Any, fieldName: String, defaultValue: Int): Int {
        val field = findFieldCached(target.javaClass, fieldName) ?: return defaultValue
        return runCatching { field.getInt(target) }.getOrDefault(defaultValue)
    }

    private fun callCachedIntMethod(target: Any, methodName: String, defaultValue: Int): Int {
        val method = findNoArgMethodCached(target.javaClass, methodName) ?: return defaultValue
        return runCatching { (method.invoke(target) as? Int) ?: defaultValue }.getOrDefault(defaultValue)
    }

    private fun getActiveMobileControllerCount(): Int {
        val controller = networkControllerInstance ?: return 0
        return runCatching {
            (getCachedObjectField(controller, "mMobileSignalControllers") as? SparseArray<*>)?.size() ?: 0
        }.getOrDefault(0)
    }

    private fun getConstraint(lp: ViewGroup.LayoutParams?, fieldName: String): Int? {
        lp ?: return null
        return runCatching { lp.javaClass.getField(fieldName).getInt(lp) }.getOrNull()
    }

    private fun setConstraint(lp: ViewGroup.LayoutParams?, fieldName: String, value: Int): Boolean {
        lp ?: return false
        return runCatching {
            lp.javaClass.getField(fieldName).setInt(lp, value)
            true
        }.getOrDefault(false)
    }

    private fun dp2px(context: Context, dp: Float): Int {
        return (dp * context.resources.displayMetrics.density + 0.5f).toInt()
    }
}
