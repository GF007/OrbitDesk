package com.orbitdesk.app.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.orbitdesk.app.NativeRdp
import com.orbitdesk.app.data.Computers
import com.orbitdesk.app.data.LocalDeskPreferences
import com.orbitdesk.app.data.PasswordVault
import com.orbitdesk.app.domain.Computer
import com.orbitdesk.app.domain.DisplayPlan
import com.orbitdesk.app.domain.InputOwner
import com.orbitdesk.app.domain.Workspace
import com.orbitdesk.app.domain.WindowSize
import com.orbitdesk.app.domain.PinState
import com.orbitdesk.app.domain.Pixel
import com.orbitdesk.app.domain.RemoteInput
import com.orbitdesk.app.domain.QuickShortcut
import com.orbitdesk.app.domain.OfficeGeometry
import com.orbitdesk.app.domain.comparePin
import com.orbitdesk.app.platform.DemoDesktop
import com.orbitdesk.app.platform.DisplayBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

enum class Page { LOGIN, CONNECTING, CERTIFICATE, DESKTOP, CLOSING, ERROR }

class Certificate(
    val subject: String, val issuer: String, val fingerprint: String, val previous: String?
) {
    private val latch = CountDownLatch(1)
    private var accepted = false

    fun answer(allow: Boolean) {
        accepted = allow && previous == null
        latch.countDown()
    }

    fun await() = latch.await(90, TimeUnit.SECONDS) && accepted
}

class DeskController(context: Context) {
    private val storage = Computers(context.applicationContext)
    private val controls = DeskViewModel(LocalDeskPreferences(context.applicationContext))
    val reverseWheel get() = controls.state.preferences.reverseWheel
    val showPointer get() = controls.state.preferences.showPointer
    val mouseOnly get() = controls.state.mouseOnly
    internal val quickShortcuts get() = controls.state.preferences.shortcuts
    internal fun saveShortcuts(items: List<QuickShortcut>) = controls.dispatch(DeskEvent.Shortcuts(items))
    var geometry by mutableStateOf(OfficeGeometry())
    var stageRequested by mutableStateOf(false)
    var stageActive by mutableStateOf(false)
    var followHead by mutableStateOf(false)
    var recenterId by mutableIntStateOf(0)
    var activePanel by mutableIntStateOf(0)
    var suppressStage by mutableStateOf(false)
    fun enterSpace(follow: Boolean = false) {
        if (page != Page.DESKTOP || hidden || changing) return
        owner.clear()
        split(false)
        readingCenter = null
        followHead = follow
        suppressStage = false
        activePanel = if (display.screens == 3) 1 else 0
        stageRequested = true
    }

    fun leaveSpace() {
        owner.clear()
        followHead = false
        suppressStage = true
        stageRequested = false
    }
    private val passwords = PasswordVault(context.applicationContext)
    private var pendingPassword: String? = null // Encrypted, committed only after the first desktop frame.
    private val main = Handler(Looper.getMainLooper())
    private var original: Computer? = null
    private var native: NativeRdp? = null
    private var demo: DemoDesktop? = null
    private var generation = 0
    private var timer: Runnable? = null
    private var started = 0L
    @Volatile private var cancelling = false
    private var terminalReason: String? = null
    var profiles by mutableStateOf(storage.read())
        private set
    var profile by mutableStateOf(Computer())
        private set
    var rememberProfile by mutableStateOf(true)
        private set
    var rememberPassword by mutableStateOf(false)
        private set
    var hasPassword by mutableStateOf(false)
        private set
    var hidden by mutableStateOf(false)
    var readingCenter by mutableStateOf<Pixel?>(null)
    var page by mutableStateOf(Page.LOGIN)
        private set
    var notice by mutableStateOf("")
        private set
    var status by mutableStateOf("")
        private set
    var challenge by mutableStateOf<Certificate?>(null)
        private set
    var remoteSize by mutableStateOf(1920 to 1080)
        private set
    var input: RemoteInput? = null
        private set
    var surface: DisplayBuffer? = null
        private set
    val owner = InputOwner { input?.releaseAll() }

    fun changeWheel(reverse: Boolean) {
        controls.dispatch(DeskEvent.Wheel(reverse))
        input?.reverseWheel = reverse
    }

    fun changePointer(visible: Boolean) {
        controls.dispatch(DeskEvent.Pointer(visible))
    }

    fun toggleMouseOnly() {
        if (page != Page.DESKTOP || hidden || changing) return
        owner.clear()
        controls.dispatch(DeskEvent.Focus(!mouseOnly))
        message(if (mouseOnly) "键鼠专注 · 点击桌面开始输入" else "已恢复手势与键鼠")
    }
    var display by mutableStateOf(DisplayPlan())
        private set
    var separate by mutableStateOf(false)
        private set
    var sideAttached = false
    var mainSize: WindowSize? = null
    var sideSize: WindowSize? = null
    var sizing by mutableStateOf<Workspace?>(null)
        private set
    var restoreId by mutableIntStateOf(0)
        private set
    var reattach by mutableStateOf(false)
        private set

    fun sideClosed() {
        sideAttached = false
        if (reattach) reattach = false else split(false)
    }
    var saved by mutableStateOf<Workspace?>(null)
        private set
    var dynamic by mutableStateOf(false)
        private set
    var changing by mutableStateOf(false)
        private set
    var feedback by mutableStateOf("")
        private set
    private var messageTimer: Runnable? = null
    private var displayTimer: Runnable? = null
    private var reported: DisplayPlan? = null
    private var requested: Workspace? = null
    private var initial = DisplayPlan()
    private var firstLayout = true
    private val visible = mutableSetOf<Any>()

    fun visibility(window: Any, active: Boolean) {
        if (active) visible.add(window) else {
            owner.drop(window)
            visible.remove(window)
            if (visible.isEmpty() && page == Page.DESKTOP && !(stageRequested && !stageActive)) hideDesktop()
        }
    }

    fun message(value: String) {
        messageTimer?.let { main.removeCallbacks(it) }
        feedback = value
        messageTimer = Runnable { feedback = "" }.also { main.postDelayed(it, 4200) }
    }

    fun split(value: Boolean) {
        if (value && page != Page.DESKTOP && page != Page.CONNECTING) return
        if (separate == value || (value && display.screens != 2)) return
        owner.clear()
        readingCenter = null
        if (!value) reattach = false
        sizing = null
        separate = value
    }

    private fun applyView(layout: Workspace) {
        geometry = layout.geometry
        if (layout.separate && stageRequested) leaveSpace()
        if (layout == saved && !layout.separate) {
            if (layout.spatial) {
                if (!stageActive) {
                    stageRequested = true
                    suppressStage = false
                }
            } else {
                suppressStage = true
                if (stageRequested) leaveSpace()
            }
        }
        if (layout.separate && separate && sideAttached) reattach = true
        split(layout.separate)
        sizing = layout
        restoreId++
        readingCenter = layout.center
    }

    fun saveLayout() {
        if (changing || page != Page.DESKTOP || !display.valid) return
        val layout = Workspace(display, separate, readingCenter, mainSize, if (separate) sideSize else null,
            geometry, spatial = stageActive && !separate)
        saved = layout
        if (isDemo || rememberProfile) {
            storage.rememberLayout(if (isDemo) null else profile, layout)
            rememberDisplay(display)
            message("已保存布局")
        } else message("已保存至本次连接")
    }

    private fun rememberDisplay(plan: DisplayPlan) {
        if (isDemo || !plan.valid) return
        profile = profile.copy(display = plan)
        if (rememberProfile) {
            profiles = profiles.map { if (it.id == profile.id) profile else it }
            storage.write(profiles)
        }
    }

    private fun stopResize() {
        displayTimer?.let { main.removeCallbacks(it) }
        displayTimer = null
        requested = null
        changing = false
    }

    fun arrange(layout: Workspace) {
        if (changing || page != Page.DESKTOP || hidden) return
        val plan = layout.display
        if (!plan.valid) return message("当前分辨率超出可用范围")
        if (plan == display) {
            applyView(layout)
            message("已恢复布局")
            return
        }
        if (!dynamic) {
            rememberDisplay(plan)
            message("已设为下次连接使用，当前桌面保持不变")
            return
        }
        owner.clear()
        requested = layout
        changing = true
        displayTimer = Runnable {
            stopResize()
            message("未收到新布局确认，请核对远端显示设置")
        }.also { main.postDelayed(it, 8000) }
        val local = demo
        if (local != null) {
            reported = plan
            local.setScreens(plan.screens)
        } else if (native?.resize(plan.width, plan.height, plan.screens) != true) {
            stopResize()
            dynamic = false
            message("主机未接受调整，可在下次连接时应用")
        }
    }

    // Validate topology against the bitmap. Server notifications can arrive before the first frame.
    private fun updateDisplay(width: Int, height: Int) {
        val confirmed = reported?.takeIf { it.span == width && it.height == height }
        val actual = confirmed ?: DisplayPlan(width, height)
        val pending = requested
        val first = firstLayout
        if (first || remoteSize != (width to height) || actual != display) {
            owner.clear()
            readingCenter = null
            remoteSize = width to height
            display = actual
            activePanel = if (actual.screens == 3) 1 else 0
            if (actual.screens != 2) split(false)
        }
        if (pending != null && actual == pending.display) {
            stopResize()
            rememberDisplay(actual)
            applyView(pending)
            message(actual.screenLabel + "已就绪")
        } else if (first) {
            firstLayout = false
            if (initial.screens > 1 && confirmed?.screens != initial.screens) {
                message("主机未确认${initial.screenLabel}，显示完整画面")
            } else {
                if (actual.valid && initial != actual) rememberDisplay(actual)
                saved?.takeIf { it.display == actual }?.let(::applyView)
            }
        }
    }
    val selected get() = original?.id
    val isDemo get() = demo != null

    init {
        select(profiles.firstOrNull())
    }

    fun select(item: Computer?) {
        original = item
        profile = item ?: Computer()
        rememberProfile = true
        hasPassword = item != null && passwords.contains(item)
        rememberPassword = hasPassword
        notice = ""
    }

    fun edit(item: Computer) {
        if (hasPassword && item.clean().id != profile.clean().id) {
            hasPassword = false
            rememberPassword = false
        }
        profile = item
        notice = ""
    }

    fun keepPassword(enabled: Boolean) {
        notice = ""
        if (enabled) rememberProfile = true
        if (!enabled && hasPassword) {
            passwords.forget(profile.clean())
            hasPassword = false
            notice = "已删除这台头显上的密码"
        }
        rememberPassword = enabled
    }

    fun keepProfile(enabled: Boolean) {
        if (!enabled) keepPassword(false)
        rememberProfile = enabled
    }

    fun connectUnavailable() {
        notice = "无法打开 PICO 互联，请确认已安装并启用"
    }

    fun invalidPort() {
        notice = "端口应在 1 到 65535 之间"
    }

    fun remove() {
        val entry = original ?: return
        passwords.forget(entry)
        profiles = profiles.filterNot { it.id == entry.id }
        storage.write(profiles)
        storage.forgetLayout(entry)
        if (profiles.none { it.address.equals(entry.address, true) }) storage.forgetPin(entry)
        select(profiles.firstOrNull())
    }

    fun save(replaceSelected: Boolean = true): Boolean {
        val clean = profile.clean()
        val problem = clean.problem()
        if (problem != null) {
            notice = problem
            return false
        }
        val old = original.takeIf { replaceSelected }
        profiles = listOf(clean) + profiles.filterNot { it.id == old?.id || it.id == clean.id }
        storage.write(profiles)
        if (old != null && old.id != clean.id) {
            passwords.forget(old)
            storage.forgetLayout(old)
        }
        if (old != null && profiles.none { it.address.equals(old.address, true) }) storage.forgetPin(old)
        val optedIn = rememberPassword
        select(clean)
        if (optedIn) rememberPassword = true
        notice = "已保存连接资料"
        return true
    }

    private fun cancelTimer() {
        timer?.let { main.removeCallbacks(it) }
        timer = null
    }

    private fun startTimer() {
        cancelTimer()
        timer = Runnable {
            if (page == Page.CONNECTING) {
                terminalReason = "连接超时，请检查网络、远程桌面服务和端口。"
                disconnect()
            }
        }.also { main.postDelayed(it, 30000) }
    }

    private fun prepare(local: Boolean = false): DisplayBuffer {
        val token = ++generation
        controls.dispatch(DeskEvent.Focus(false))
        stageRequested = false
        stageActive = false
        followHead = false
        suppressStage = false
        geometry = OfficeGeometry()
        stopResize()
        messageTimer?.let { main.removeCallbacks(it) }
        feedback = ""
        dynamic = local
        separate = false
        reattach = false
        sizing = null
        saved = if (local) storage.layout(null) else if (rememberProfile) storage.layout(profile) else null
        initial = if (local) saved?.display ?: DisplayPlan() else profile.display
        reported = if (local) initial else null
        firstLayout = true
        display = DisplayPlan(initial.span, initial.height)
        readingCenter = null
        hidden = false
        started = SystemClock.elapsedRealtime()
        cancelling = false
        terminalReason = null
        page = Page.CONNECTING
        status = "正在建立安全连接…"
        remoteSize = initial.span to initial.height
        return DisplayBuffer { width, height ->
            if (token == generation && !cancelling) {
                if (firstLayout || remoteSize.first != width || remoteSize.second != height || changing)
                    updateDisplay(width, height)
                if (page == Page.CONNECTING) {
                    cancelTimer()
                    if (native != null && rememberProfile) {
                        pendingPassword?.let { passwords.store(profile, it) }
                        pendingPassword = null
                        save(replaceSelected = false)
                    }
                    page = Page.DESKTOP
                    status = "首帧 " + (SystemClock.elapsedRealtime() - started) + " ms"
                }
            }
        }.also { surface = it }
    }

    fun preview() {
        if (page != Page.LOGIN) return
        val buffer = prepare(local = true)
        val desktop = DemoDesktop(initial.width, initial.height, buffer::publish)
        demo = desktop
        input = RemoteInput(desktop).also { it.reverseWheel = reverseWheel }
        desktop.setScreens(initial.screens)
        desktop.start()
    }

    fun connect(password: String): Boolean {
        if (page != Page.LOGIN || native != null) return false
        val current = profile.clean()
        val reuse = rememberPassword && hasPassword && selected == current.id && password.isEmpty()
        val persist = rememberProfile && rememberPassword && !reuse
        notice = current.problem() ?: when {
            password.isEmpty() && !reuse -> "请输入 Windows 账户密码，不是设备 PIN"
            password.contains('\u0000') -> "密码包含不支持的字符"
            !NativeRdp.available -> "当前安装包未找到匹配的远程桌面组件，请检查设备架构"
            else -> ""
        }
        if (notice.isNotEmpty()) return false
        profile = current
        val buffer = prepare()
        val token = generation
        val client = NativeRdp(buffer::publish, { subject, issuer, fingerprint ->
            val pin = storage.pin(current)
            when (comparePin(pin, fingerprint)) {
                PinState.INVALID -> false
                PinState.TRUSTED -> true
                else -> {
                    val request = Certificate(subject, issuer, fingerprint, pin)
                    main.post {
                        if (token != generation || cancelling) request.answer(false)
                        else {
                            cancelTimer()
                            challenge = request
                            page = Page.CERTIFICATE
                        }
                    }
                    request.await()
                }
            }
        }, {
            main.post {
                if (token == generation && !cancelling && page == Page.CONNECTING)
                    status = "已建立会话，等待第一帧…"
            }
        }, { rectangles ->
            val plan = DisplayPlan.fromServer(rectangles)
            main.post {
                if (token == generation && !cancelling) {
                    reported = plan
                    if (!firstLayout) updateDisplay(remoteSize.first, remoteSize.second)
                }
            }
        }, { ready ->
            main.post { if (token == generation && !cancelling) dynamic = ready }
        })
        native = client
        input = RemoteInput(client).also { it.reverseWheel = reverseWheel }
        startTimer()
        val supplied = password.toByteArray(Charsets.UTF_8)
        thread(name = "Orbit-RDP") {
            val secret = if (reuse) try {
                passwords.read(current)
            } catch (_: Exception) { null } else supplied
            val result = try {
                if (secret == null) -902 else {
                    val sealed = if (persist) try {
                        passwords.seal(current, secret)
                    } catch (_: Exception) { null } else null
                    if (sealed != null) main.post {
                        if (generation == token && !cancelling) pendingPassword = sealed
                    }
                    when {
                        cancelling -> 0
                        persist && sealed == null -> -903
                        else -> client.run(current.host, current.port.toInt(), current.login,
                            current.domain, secret, current.width, current.height, current.display.screens,
                            current.desktopScale)
                    }
                }
            } catch (_: UnsatisfiedLinkError) {
                -900
            } catch (_: Exception) {
                -901
            } finally {
                secret?.fill(0)
            }
            main.post {
                if (token == generation) {
                    if (!cancelling && reuse && result == -902) keepPassword(false)
                    val reason = terminalReason ?: when {
                        cancelling -> null
                        page == Page.CERTIFICATE -> "证书确认超时，连接已取消。"
                        else -> errorMessage(result)
                    }
                    finish(reason)
                }
            }
        }
        return true
    }

    fun trust(save: Boolean) {
        val request = challenge ?: return
        if (request.previous != null) return
        if (save) storage.rememberPin(profile, request.fingerprint)
        challenge = null
        status = "正在验证 Windows 账户…"
        page = Page.CONNECTING
        startTimer()
        request.answer(true)
    }

    fun hideDesktop() {
        owner.clear()
        input?.releaseAll()
        hidden = true
    }

    fun disconnect() {
        if (cancelling) return
        cancelling = true
        cancelTimer()
        stopResize()
        split(false)
        owner.clear()
        input?.releaseAll()
        challenge?.answer(false)
        challenge = null
        surface?.close()
        page = Page.CLOSING
        val client = native
        if (client == null) finish(null)
        else {
            client.stop()
            main.postDelayed({ if (cancelling && native === client) client.stop() }, 250)
        }
    }

    fun back() {
        notice = ""
        page = Page.LOGIN
    }

    private fun finish(reason: String?) {
        generation++
        pendingPassword = null
        cancelTimer()
        stopResize()
        split(false)
        owner.clear()
        saved = null
        demo?.close()
        demo = null
        surface?.close()
        surface = null
        input = null
        native = null
        challenge = null
        notice = reason.orEmpty()
        page = if (reason == null) Page.LOGIN else Page.ERROR
    }

    private fun errorMessage(code: Int): String {
        val detail = when (code) {
            -900 -> "安装包的原生组件不完整。"
            -902 -> "已保存的密码无法解密，请重新输入。未发起登录。"
            -903 -> "头显无法加密密码，请关闭「记住密码」后重试。未发起登录。"
            0 -> "对方已结束会话，或网络连接已中断。"
            0x20004, 0x20005 -> "无法解析电脑名称，请检查主机名或改用 IP 地址。"
            0x20008 -> "安全连接失败，请核对主机证书和 TLS 设置。"
            0x2000c, 0x2001e, 0x2001f -> "安全协商失败。请检查主机的网络级别身份验证及登录策略。"
            -1008 -> "无法显示这台电脑的桌面。请尝试 720p 分辨率。"
            -1010 -> "键鼠输入中断，请重新连接。"
            -1001 -> "上一个会话正在关闭，请稍后再连接。"
            0x2000d -> "网络连接已中断。请检查电脑和头显的网络连接。"
            0x20018 -> "账户已锁定。请等待解锁或联系管理员，不要继续尝试。"
            0x20009, 0x2000a, in 0x2000e..0x20017, in 0x20019..0x2001b ->
                "登录未通过。请检查用户名、密码及远程登录权限，不会自动重试。"
            else -> "无法连接到这台电脑，请检查网络、端口和远程桌面设置。"
        }
        return if (code == 0) detail else detail + "  ·  0x" + code.toUInt().toString(16).uppercase()
    }
}
