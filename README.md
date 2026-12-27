# androidgameaccountmanager（安卓游戏账号管理器）

运行在已 Root 安卓模拟器中的多游戏 Root 切号工具：Kotlin + Jetpack Compose + Material3 原生 App。
通过 libsu（`com.github.topjohnwu.libsu:core:5.2.2`）以 root shell 备份 / 还原游戏账号数据文件，实现多账号一键切换。

- 包名 / applicationId：`com.gameaccountswitcher.app`
- minSdk 24，targetSdk 34，默认暗色主题

> 本仓库只包含源码与构建配置，不包含任何账号数据、登录票据、设备快照或测试截图；所有备份快照都保存在手机/模拟器的 App 私有目录 `files/backups/` 中，卸载 App 即清除。

## 功能概览

| 页面 | 功能 |
| --- | --- |
| 首页「账号切换台」 | 顶部游戏芯片切换 + Root 状态点；按备注名搜索；分组筛选标签；账号卡片（备注名 / 分组 / 上次使用时间 / 「当前生效」高亮 / 今日已完成开关 / 切换按钮 loading）；⋮ 菜单（重命名与编辑分组、重新覆盖保存当前账号到此槽位、删除槽位）；「保存当前账号」按钮 |
| 游戏管理 | 游戏列表增删改；表单只需「从已安装应用选择」一个游戏——**App 会自动识别账号数据文件并勾选好，不用了解或填写目标路径**。手动输入路径、Root 文件浏览器（默认 `/data/data/<pkg>/` 逐级点进勾选）和三个开关（切号前回写当前账号、切号时清空缓存、切号后自动启动）都折叠在「高级设置」里 |
| 设置 | Root 检测 / 重新申请；一键重置所有账号「今日已完成」；快照占用空间统计与刷新 |

**横屏适配**：当可用宽度 ≥ 600dp 且为横屏（例如 1280×720 的模拟器，横屏可用区域 640×336dp）时，底部导航自动换成左侧 `NavigationRail`，各页改用紧凑标题栏，首页游戏芯片与搜索框并排、空槽位提示改为横向排布、「保存当前账号」从右下角 FAB 移到右上角按钮，避免顶栏 + 底栏 + FAB 把内容区挤没；竖屏保持原来的底部导航布局。

## 工程结构

```
app/src/main/java/com/gameaccountswitcher/app/
├── GameAccountSwitcherApp.kt      # Application：初始化 libsu Shell Builder（FLAG_REDIRECT_STDERR | FLAG_MOUNT_MASTER）
├── MainActivity.kt                # 单 Activity：竖屏底部 NavigationBar，横屏左侧 NavigationRail
├── data/                          # Room：GameProfile / AccountSlot / Converters / DAO / AppDatabase
├── root/
│   ├── RootAccountSwitcher.kt     # checkRoot / saveAccount / switchAccount(6 步) / deleteBackupsDir / shellQuote 等
│   ├── AccountPathDetector.kt     # 账号数据路径自动识别（内置规则 + 关键词 + 噪声过滤，只读扫描）
│   └── RootFileBrowser.kt         # Root 列目录（供文件浏览器弹窗）
└── ui/
    ├── theme/                     # 暗色 Color / Theme
    ├── components/Common.kt       # 公共组件
    ├── home/                      # HomeViewModel / HomeScreen
    ├── games/                     # GamesViewModel / GamesScreen（列表）/ GameEditorScreen（新增编辑表单）/ AppPickerDialog / RootFilePickerDialog
    └── settings/                  # SettingsViewModel / SettingsScreen
```

## 数据模型与路径规则

- `GameProfile`（表 `game_profiles`）：`id` 自增、`name`、`packageName`（唯一索引）、`targetPathsJson`、`backupBeforeSwitch=true`、`clearCache=false`、`autoLaunch=true`、`activeSlotId` 可空。
- `AccountSlot`（表 `account_slots`）：`id`、`gameId` 外键（CASCADE）、`alias`、`groupName` 默认「默认分组」、`isDoneToday=false`、`backupDir = <filesDir>/backups/<gameId>/<slotId>`、`lastUsedTime`。
- 目标路径：以 `/` 开头为绝对路径，否则相对 `/data/data/<pkg>/`；快照路径为 `backupDir + "/" + targetPath.trimStart('/')`；含空格 / 特殊字符的路径统一双引号转义。

## 切号逻辑（Root，全部走 libsu `Shell.cmd`）

`saveAccount(game, backupDir)`：`am force-stop` → 清理旧快照并 `mkdir -p` → 对存在的源路径 `mkdir -p` 父目录后 `cp -af` 到快照。

`switchAccount(game, targetSlot, currentActiveSlot)` 严格 6 步：

1. `am force-stop` 强杀游戏进程；
2. 若 `backupBeforeSwitch` 且存在当前生效槽位且与目标不同，先把设备上当前账号回写到旧槽位快照；
3. `rm -rf` 各目标真实路径；`clearCache` 时清空 `cache/*` 与 `code_cache/*`；
4. 快照存在时 `mkdir -p` 父目录并 `cp -af` 恢复；
5. 用 `packageManager.getApplicationInfo(pkg, 0).uid` 对恢复的目标 `chown -R uid:uid`、`restorecon -RF … || true`，`/data/data` 下目录 700、文件 660（新建的父目录也一并修正）；
6. `autoLaunch` 时用 `getLaunchIntentForPackage` 启动，失败则兜底 `monkey -p <pkg> -c android.intent.category.LAUNCHER 1`。

每一步失败都会带步骤码中断并把原因提示到 UI。

> **关键点：`FLAG_MOUNT_MASTER`**。Android 10+ 每个 App 有自己的 mount namespace，普通 root shell 在 App 的 namespace 里看不到其它应用的 `/data/data/<pkg>`。`GameAccountSwitcherApp` 中已为 libsu Builder 设置 `FLAG_MOUNT_MASTER`（`su --mount-master`，切到全局 mount namespace），不可去掉。

删除槽位 / 删除游戏时，快照目录由 root 创建（属主 root），App uid 的 `File.deleteRecursively()` 无法删除，因此统一通过 `RootAccountSwitcher.deleteBackupsDir()` 走 root 的 `rm -rf`（删除前做 canonicalPath 校验，确保只删 `filesDir/backups` 内的目录）。

## 构建

要求：JDK 17、Android SDK（`platforms;android-34`、`build-tools;34.0.0`）、Gradle 8.9（工程自带 wrapper）。

```bash
# Linux / macOS
./gradlew :app:assembleDebug --console=plain --no-daemon

# Windows PowerShell
.\gradlew.bat :app:assembleDebug --console=plain --no-daemon
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。

> `gradle.properties` 中已开启 `android.overridePathCheck=true`：项目位于含中文的路径时，AGP 默认会拒绝非 ASCII 路径，该选项可放行（会打印一条 experimental 提示，不影响编译）。
> 依赖仓库在 `settings.gradle.kts` 中配置为阿里云镜像 + google + mavenCentral + jitpack。

## 安装与首次授权（KernelSU）

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.gameaccountswitcher.app/.MainActivity
```

在带 KernelSU 的模拟器上首次使用时：

1. 打开 App，首页右上角会显示 Root 状态；首次请求 su 后，KernelSU 管理器会把「游戏账号管理器」加入「超级用户」列表，但**该条目的「超级用户」开关默认是关闭的**。
2. 打开 KernelSU 管理器（`me.weishu.kernelsu`）→ 左侧「超级用户」→ 点「游戏账号管理器」→ 打开右上角「超级用户」开关。
3. 彻底关闭并重新打开 App，右上角应显示绿色「Root 已授权」。

> libsu 在首次 `su` 失败后会缓存一个非 root 的 `sh`，同一进程内不会再重试 `su`，因此授权开关打开后需要重启 App（或重装 / 设置页重新申请）。

MuMu 模拟器开启 Root 的方法：`adb shell setprop persist.nemu.root_state open`（重启后生效）。

## 使用流程

1. **游戏管理 → 新增游戏 → 从已安装应用选择**：点选要切号的游戏即可。App 会用 Root 只读扫描该游戏的数据目录，自动找出账号数据并默认勾选，直接点「保存游戏」完成。
2. **切号页**：游戏当前登录某账号后，点「保存当前账号」，填备注名 / 分组 → 生成槽位并标记「当前生效」。
3. 在游戏中切换到另一账号，再「保存当前账号」，得到第二个槽位。
4. 点任意槽位的「切换」：自动强杀 → 回写旧号 → 清旧文件 / 缓存 → 恢复快照 → 修复属主 / SELinux 上下文 / 权限 → 自动启动游戏。
5. ⋮ 菜单可重命名 / 编辑分组、用当前账号重新覆盖该槽位快照、删除槽位；搜索框按备注名过滤；分组标签筛选。

> 自动识别不放心时，展开「高级设置」可逐个勾选/取消候选、手动添加路径、用 Root 文件浏览器挑选，或修改三个切号开关。

## 账号数据自动识别（AccountPathDetector）

实现位于 `root/AccountPathDetector.kt`，纯只读扫描（`ls / stat / grep`），不会改动游戏数据。扫描 `/data/data/<pkg>/` 的 `shared_prefs`、`databases`、`files` 三处后按以下顺序给出候选：

1. **内置规则**（`PRESETS`）：已确认过的游戏直接给路径，命中后不再叠加通用扫描结果；目前收录：
   - 明日方舟（`com.hypergryph.arknights`）：`shared_prefs/HypergryphSdkPreferences.xml`、`shared_prefs/com.hypergryph.arknights.v2.playerprefs.xml`
   - 第七史诗（国际服，`com.stove.epic7.google`）：`shared_prefs/com.stove.auth.xml`（STOVE 登录态：accessToken / user / recentLogin / gameProfile；`Cocos2dxPrefsFile.xml` 是本地设置，facebook / google / singular 等为 SDK 噪声）
   - 第七史诗（国服，`com.zlongame.cn.epicseven`）：`shared_prefs/pdsdk_logininfo_sp_file.xml`、`shared_prefs/pdsdk_userinfo_sp.xml`、`databases/1611630374326_new.db`。第三个是紫龙 PDSDK 的账号列表数据库（`pd_acc` 表：`state=1` 且 `time_stamp` 最新的那一行是当前账号）；**只换前两个 XML 不够**——游戏启动时 PDSDK 会按数据库里的当前账号/最近登录账号覆盖登录信息，导致切完还是旧账号。
   - 内置规则支持 `shared_prefs/...`、`databases/...`、`files/...` 三类路径（按文件实际存在才加入）。
2. **通用关键词规则**：`shared_prefs` 下文件内容命中 `token/uid/account/userid/user_id/user_name/username/login/session/openid/passport/credential`（去掉了过于宽泛的裸 `user`，避免 `user.region` / `user.language` 误报），或文件名命中 `account/user/login/auth/token/session/uid/openid/passport/playerprefs`（去掉了 `sdk`）；同时过滤推送 / 统计 / 崩溃 / 日志 / 第三方 SDK 等噪声词（jpush、crash、eventlog、analytics、google、gms、facebook、singular、firebase、crashlytics、admob、funding、measurement、datatransport、appevents、sdk_log、log_database、iap、bugly、emas、exoplayer、pri_tencent、analysis、tdpref、platformproperty、lebian、cocos2dxprefs 等）。内容命中 ≥ 2 处，或文件名命中且内容 ≥ 1 处的文件默认勾选；文件名命中但内容 0 命中的列为「其他可选」；仅内容命中 1 处且文件名无特征的直接忽略。
3. **兜底**：若没有明确命中，默认勾选整个 `shared_prefs` 目录、非噪声的数据库文件（≤100MB）以及文件名与账号相关的 `files` 文件（≤5MB）。
4. 什么都扫不到时，会在表单里提示未识别到账号数据，引导展开「高级设置」手动选择（常见位置 `shared_prefs`、`databases`、`files`）。

目标路径支持文件也支持目录（如 `shared_prefs`），`saveAccount` / `switchAccount` 用 `cp -af` / `rm -rf` 天然支持整目录备份与还原。编辑已有游戏时默认保留原路径，点「自动识别账号数据 / 重新自动识别」才会用识别结果替换。

## 实测验证摘要

- **端到端切号**：使用独立测试 App（数据写在 `shared_prefs/data.xml` 与 `files/acc.txt`）验证 6 步切号、回写旧槽位、权限 / SELinux 恢复、清缓存、删除槽位与删除游戏；测试数据已清理。
- **自动识别**：在模拟器中识别出明日方舟 2 项、第七史诗国际服 1 项、第七史诗国服 3 项（含 `databases/1611630374326_new.db`），没有把推送 / 统计 / 第三方 SDK 噪声混入。
- **横屏 UI**：在 1280×720（640×336dp）横屏模拟器上验证首页、游戏列表、新增/编辑页、应用选择弹窗、设置页与保存槽位对话框的紧凑布局。
- **国服真实切号**：在已 Root 模拟器中创建第七史诗（国服）的三个槽位，双向切换后 `pdsdk_logininfo_sp_file.xml` 与 `pd_acc.state` 均随槽位变化，游戏自动登录并进入游戏；旧槽位回写后仍保留各自最新的登录态。

> 注意：切号本质是恢复上次离开该账号时保存的登录票据（PDSDK token / STOVE accessToken 等），票据会过期或被服务器刷新、被其它设备登录顶掉；如果切回旧槽位提示「登录失效，请重新登录」，用游戏自带的切换账号重新登录一次后用「保存当前账号」覆盖该槽位即可。另外，升级前保存的旧槽位快照若缺少新加入的目标路径（例如第七史诗国服的 `databases/1611630374326_new.db`），需要在编辑页重新点「自动识别账号数据」并重新保存各槽位。

## 已知限制

- 需要在已 Root（能 `su` 到 uid 0）的模拟器/设备上运行；libsu 已设置 `FLAG_MOUNT_MASTER`，不支持 `--mount-master` 的 su 实现可能提示 `unrecognized option`，但部分环境下仍可正常读取与切号。
- 内置预设收录「明日方舟」「第七史诗（国际服）」「第七史诗（国服）」；其中第七史诗（国服）已完成双向切换实测，其余两条规则的路径按实机文件内容确认，未做跨账号实际切换验证。其他游戏走通用关键词规则 + 兜底（整个 shared_prefs / databases / files），若某游戏把账号存在非常规位置，需要展开「高级设置」用 Root 文件浏览器手动勾选一次。
- 自动识别依赖 Root 权限；未授权时表单会提示无法扫描，请先在 KernelSU 授予权限并重启 App。
- 自动启动兜底依赖 `monkey` 命令；若系统不提供且 `getLaunchIntentForPackage` 返回空，会提示「账号文件已切换成功，但自动启动游戏失败」。
- 快照保存在 App 私有目录 `files/backups/<gameId>/<slotId>`，卸载 App 会一并丢失。
- 切号过程中会强杀游戏，请确认游戏数据已同步完成再操作；请遵守各游戏的用户协议。