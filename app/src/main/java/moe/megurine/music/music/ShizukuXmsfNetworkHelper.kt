package moe.megurine.music.music

import android.content.Context
import android.os.ParcelFileDescriptor
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.FileInputStream
import java.io.InputStreamReader
import java.lang.reflect.Method

/**
 * 临时切断小米推送服务（com.xiaomi.xmsf）的网络，让 SystemUI 的焦点通知鉴权请求
 * 发不出去，从而使本地焦点通知（超级岛）不被 `-300 scope mismatch` 降级为普通通知。
 *
 * 澎湃 OS 4 采用 FIREWALL_CHAIN_OEM_DENY_3（chain 3），并通过
 * `cmd connectivity set-package-networking-enabled` 暴露调试入口。之前的写法在 app
 * 进程内直调 IConnectivityManager.setFirewallChainEnabled，被 hiddenapi 以
 * `domain=app ... denied` 拦截，从未真正生效。这里改为经 Shizuku 以 shell 身份执行
 * 系统开放的 connectivity 命令，并保留旧设备的 binder 反射作为兜底。
 */
internal object ShizukuXmsfNetworkHelper {
    private const val TAG = "XmsfNetwork"
    private const val XMSF_PACKAGE = "com.xiaomi.xmsf"

    // 新版（澎湃 OS 4 / Android 15+）system connectivity 调试命令
    private const val CONNECTIVITY_SERVICE = "connectivity"

    // 旧版 binder 防火墙参数：OEM_DENY chain
    private const val OEM_DENY_CHAIN = 9
    private const val RULE_DEFAULT = 0
    private const val RULE_DENY = 2

    private var shizukuService: Any? = null
    private var newProcessMethod: Method? = null
    private var newProcessMethodResolved = false

    suspend fun setXmsfNetworkingEnabled(context: Context, enabled: Boolean): Boolean {
        if (!ShizukuPermissionHelper.ensurePermission(requestPermission = false)) return false
        return withContext(Dispatchers.IO) {
            // 优先走 shell 命令（这条路径已在真机验证可让鉴权失败、焦点通知保留）
            if (setNetworkingViaShell(enabled)) return@withContext true
            // 兜底：旧设备 binder 反射
            setNetworkingViaBinder(context, enabled)
        }
    }

    /**
     * 通过 Shizuku 的 IShizukuService.newProcess 以 shell 身份执行：
     *   cmd connectivity set-package-networking-enabled [true|false] com.xiaomi.xmsf
     */
    private fun setNetworkingViaShell(enabled: Boolean): Boolean {
        return try {
            val command = arrayOf(
                "cmd", CONNECTIVITY_SERVICE,
                "set-package-networking-enabled",
                if (enabled) "true" else "false",
                XMSF_PACKAGE,
            )
            val exitCode = runShellCommand(command) ?: return false
            if (exitCode != 0) {
                Log.e(TAG, "set-package-networking-enabled exit=$exitCode")
                return false
            }

            // 二次确认状态确实切换成功
            val state = queryNetworkingViaShell() ?: return false
            val expected = if (enabled) "allow" else "deny"
            state.equals(expected, ignoreCase = true)
        } catch (t: Throwable) {
            Log.e(TAG, "shell xmsf switch failed", t)
            false
        }
    }

    private fun queryNetworkingViaShell(): String? {
        return try {
            val command = arrayOf(
                "cmd", CONNECTIVITY_SERVICE,
                "get-package-networking-enabled", XMSF_PACKAGE,
            )
            val remote = execRemote(command) ?: return null
            val pfd = invokeRemoteParcelFileDescriptor(remote, "getInputStream") ?: return null
            val output = pfd.use { fd ->
                BufferedReader(InputStreamReader(FileInputStream(fd.fileDescriptor))).useLines { lines ->
                    lines.firstOrNull()?.trim()
                }
            }
            // 形如 "com.xiaomi.xmsf:deny"
            output?.let { if (it.contains(':')) it.substringAfter(':').trim() else it.trim() }
        } catch (t: Throwable) {
            Log.e(TAG, "query xmsf state failed", t)
            null
        }
    }

    private fun runShellCommand(command: Array<String>): Int? {
        val remote = execRemote(command) ?: return null
        return invokeRemoteInt(remote, "waitFor", -1)
    }

    /** 通过 IShizukuService.newProcess 以 shell 身份创建进程。 */
    private fun execRemote(command: Array<String>): Any? {
        val (service, method) = resolveNewProcess() ?: return null
        return method.invoke(service, command, null, null)
    }

    /** 反射拿到 IShizukuService 实例与它的 newProcess(String[], String[], String) 方法。 */
    private fun resolveNewProcess(): Pair<Any, Method>? {
        if (newProcessMethodResolved) {
            val service = shizukuService ?: return null
            val method = newProcessMethod ?: return null
            return service to method
        }
        newProcessMethodResolved = true
        // 路径一：公开的 Shizuku.getBinder() + IShizukuService$Stub.asInterface
        resolveByBinder()?.let { pair ->
            shizukuService = pair.first
            newProcessMethod = pair.second
            return pair
        }
        // 路径二：反射 protected 的 requireService()
        return try {
            val shizukuClass = Class.forName("rikka.shizuku.Shizuku")
            val requireService = shizukuClass.getDeclaredMethod("requireService").apply {
                isAccessible = true
            }
            val service = requireService.invoke(null) ?: return null
            val method = service.javaClass.methods.firstOrNull {
                it.name == "newProcess" && it.parameterCount == 3
            } ?: return null
            method.isAccessible = true
            shizukuService = service
            newProcessMethod = method
            service to method
        } catch (t: Throwable) {
            Log.e(TAG, "resolve newProcess failed", t)
            null
        }
    }

    private fun resolveByBinder(): Pair<Any, Method>? = try {
        val binder = Shizuku.getBinder() ?: return null
        val stubClass = Class.forName("moe.shizuku.server.IShizukuService\$Stub")
        val asInterface = stubClass.getMethod("asInterface", android.os.IBinder::class.java)
        val service = asInterface.invoke(null, binder) ?: return null
        val method = service.javaClass.methods.firstOrNull {
            it.name == "newProcess" && it.parameterCount == 3
        } ?: return null
        method.isAccessible = true
        service to method
    } catch (t: Throwable) {
        Log.e(TAG, "resolve by binder failed", t)
        null
    }

    private fun invokeRemoteInt(remote: Any, name: String, default: Int): Int = try {
        val m = remote.javaClass.methods.first { it.name == name && it.parameterCount == 0 }
        (m.invoke(remote) as? Int) ?: default
    } catch (_: Throwable) {
        default
    }

    private fun invokeRemoteParcelFileDescriptor(remote: Any, name: String): ParcelFileDescriptor? = try {
        val m = remote.javaClass.methods.first { it.name == name && it.parameterCount == 0 }
        m.invoke(remote) as? ParcelFileDescriptor
    } catch (_: Throwable) {
        null
    }

    /**
     * 旧设备兜底：经 ShizukuBinderWrapper 包装 connectivity binder，反射调用
     * setFirewallChainEnabled / setUidFirewallRule。open denied 时返回 false。
     */
    private fun setNetworkingViaBinder(context: Context, enabled: Boolean): Boolean {
        return try {
            val uid = context.packageManager.getPackageUid(XMSF_PACKAGE, 0)
            val rawBinder = rikka.shizuku.SystemServiceHelper.getSystemService(CONNECTIVITY_SERVICE)
                ?: return false
            val wrapped = rikka.shizuku.ShizukuBinderWrapper(rawBinder)
            val stubClass = Class.forName("android.net.IConnectivityManager\$Stub")
            val asInterface = stubClass.getMethod("asInterface", android.os.IBinder::class.java)
            val service = asInterface.invoke(null, wrapped) ?: return false

            val rule = if (enabled) RULE_DEFAULT else RULE_DENY
            if (!enabled) {
                invokeBinder(service, "setFirewallChainEnabled", arrayOf(Int::class.java, Boolean::class.java), OEM_DENY_CHAIN, true)
            }
            invokeBinder(service, "setUidFirewallRule", arrayOf(Int::class.java, Int::class.java, Int::class.java), OEM_DENY_CHAIN, uid, rule)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun invokeBinder(service: Any, name: String, paramTypes: Array<Class<*>>, vararg args: Any) {
        val method = service.javaClass.methods.firstOrNull {
            it.name == name && it.parameterTypes.contentEquals(paramTypes)
        } ?: error("No method $name(${paramTypes.joinToString()})")
        method.isAccessible = true
        method.invoke(service, *args)
    }
}
