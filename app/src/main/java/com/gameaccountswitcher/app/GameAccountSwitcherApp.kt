package com.gameaccountswitcher.app

import android.app.Application
import com.topjohnwu.superuser.Shell

/**
 * 应用入口：按任务书要求在此初始化 libsu 的全局 Shell Builder。
 *
 * - [Shell.FLAG_REDIRECT_STDERR]：把 stderr 重定向到 stdout，方便统一收集命令输出与报错信息。
 * - 之后所有 Root 命令都通过 `Shell.cmd(...)` 执行（见 root/RootAccountSwitcher.kt），
 *   严禁使用 Runtime.exec("su")。
 */
class GameAccountSwitcherApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                // FLAG_MOUNT_MASTER：以 `su --mount-master` 启动根 shell，切到全局挂载命名空间，
                // 否则 App 自己的 mount namespace 里看不到其它应用的 /data/data/<pkg> 目录。
                .setFlags(Shell.FLAG_REDIRECT_STDERR or Shell.FLAG_MOUNT_MASTER)
                .setTimeout(15)
        )
    }
}