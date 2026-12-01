# GameShell 代码审查、兼容矩阵与安全审计报告

> 日期：2026-11-28
> 基线：`main` / `7daaec5` / 568 次提交；开工前 `git status --porcelain` 为空。
> 范围：引擎识别、角色/容器路由、导入完整性、兼容矩阵自检、导入/执行/下载安全、`app/ci/scripts/tools` 结构。
> 约束：未 push、未提交、未删除或修改用户数据、未下载模型权重、未伪造 UI 或截图、未执行游戏或 Android 真机。

## 0. 执行摘要

- **未发现已确证 P0**；确认 **5 项 P1、8 项 P2** 功能/健壮性问题，另有 6 项安全风险，其中 4 项为高影响但都有明确利用前提。
- 当前真实口径是 **18 种非 `UNKNOWN` 指纹，第 19 个枚举为 `UNKNOWN`**，不是“19 种已支持引擎”，证据 `app/src/main/java/com/winlator/galgame/EngineDetector.java:23-42`。
- 兼容矩阵采用影响面最小的 **A 方案：独立纯 JVM CLI**，复用真实 `EngineDetector`，新增 `tools/run_compat_matrix.sh` 与 `tools/compat-matrix/CompatibilityMatrix.java`；未改 app、CI workflow、依赖或上游零改文件。
- 最终验证通过：JVM 回归 **36 + 19 + 33 = 88 项**、存档演练 **13 条断言**、CI 等价类型门禁、热点清单、许可证扫描、矩阵 5 类正负控、`javac -Xlint:all`。
- **边界**：矩阵 `READY` 只表示静态检测与最小结构通过；本轮没有构建 APK、启动 Wine/Box64/原生引擎、唤起外部播放器或做真机画面验收。

## 1. 基线、口径与方法

### 1.1 仓库基线

| 项目 | 实测 |
|---|---|
| 分支 / HEAD | `main` / `7daaec5` |
| 提交数 | `git rev-list --count HEAD` = 568 |
| Git 跟踪文件 | `git ls-files | wc -l` = 2741 |
| 工作树 | 开工前干净；本次只有本报告所列新增/修改 |
| 本机工具 | OpenJDK 21.0.13、Python 3.12.10、adb 37.0.0 |

口述“3172 文件”与 Git 跟踪口径不一致；排除 `.git` 后工作树文件更多（含 build/local/ignored）。本报告统一使用 **Git 跟踪文件**与**本次新增文件**两种口径，不混用。

### 1.2 审查方法

1. 先读根 `AGENTS.md`、`local/README.internal.md`、`README.md`、`ARCHITECTURE.md`、`ci/README.md` 与文档索引。
2. 从消费者倒推：导入 UI → `ImportFlow` → `EngineDetector` → `GameLauncher` / `GameEngineRegistry` / 原生与容器实现。
3. 安全链按 Android 可达性分层：正常 SAF、应用私有目录、恶意 DocumentsProvider、MANAGE_EXTERNAL_STORAGE、用户主动安装包、游戏进程同 UID。
4. 子代理只做只读线索，本报告每条关键结论均由主代理复读源码/行号；测试结果均来自本会话实际命令。

## 2. 代码审查

严重度口径：P0＝普通路径已确证重大破坏/代码执行；P1＝真实导入或启动路径会产生不可用成品/错误成功；P2＝边界、兼容性或健壮性缺陷。

### 2.1 P1

#### P1-1 深扫升级丢失命中目录，原生启动失败后不回容器

- **位置**：`app/src/main/java/com/winlator/galgame/EngineDetector.java:269-290`；`app/src/main/java/com/winlator/galgame/GameLauncher.java:223-235,301-316`；`app/src/main/java/com/winlator/galgame/engine/RenPyEngine.java:69-73`；`app/src/main/java/com/winlator/galgame/engine/KrkrEngine.java:70-72,122-145`。
- **原因**：`detectDeep()` 只返回枚举，不返回命中的子目录；`GameLauncher` 仍把原 `gamePath` 放进请求。Ren'Py 只检查传入根，Kirikiri 只在传入根找入口。`engine.launch()` 返回 false 后也没有容器回退。
- **触发**：游戏内容位于多层子目录，导入时浅扫为 `UNKNOWN`，启动时深扫升级为原生引擎。
- **影响**：Ren'Py 结构校验失败、Kirikiri 扫错目录；原本可走的 Wine 容器被跳过。
- **修法**：检测结果改为 `{engine, hitRoot}`；启动前验证并传 `hitRoot`；原生启动 false 时回退容器，而不是直接报错。

#### P1-2 A 路由可在没有有效启动器时完成导入

- **位置**：`app/src/main/java/com/winlator/galgame/ImportFlow.java:187,521-570`；`app/src/main/java/com/winlator/GalgameImportActivity.java:497-501`。
- **原因**：`findExecutable()` 对所有候选评分，即使全是工具 exe/负分也返回 best；`stageGameFiles()` 不把 `gameExe == null` 当失败；UI 只显示 warning，仍调用 `done()`。
- **触发**：空目录、无 exe、只有 setup/uninstall、零字节或非 PE exe。
- **影响**：生成点不开的卡片，用户误以为导入成功。
- **修法**：A 路由在创建容器前 fail-fast；拒绝工具/负分候选；校验 PE 与引擎必要资源；失败回滚容器和暂存。

#### P1-3 半成品原生收纳被 `isStored()` 当作成品并遮住旧源

- **位置**：`app/src/main/java/com/winlator/galgame/GalgameNativeStore.java:62-85,126-129`；`app/src/main/java/com/winlator/galgame/ui/GalgameLibraryAdapter.java:128-133`。
- **原因**：`store()` 已用 `.galgame-store.complete` 做完整性，但 `isStored()` 仍只判断“目录非空”；列表适配器用 `isStored()` 决定是否优先选收纳目录。
- **触发**：复制时 ENOSPC、进程被杀、权限中途被收，留下非空半成品。
- **影响**：有效 `sourcePath` 被半成品遮蔽，重试/迁移入口消失。
- **修法**：`isStored()` 统一委托 `isComplete()`；列表在不完整时回退源目录；采用临时目录 + 完整性标记 + 原子发布。

#### P1-4 外部播放器复制失败被忽略，且 GB 级复制在主线程

- **位置**：`app/src/main/java/com/winlator/GalgameImportActivity.java:531-537`；`app/src/main/java/com/winlator/galgame/NativeRouteLauncher.java:245-274`。
- **原因**：调用方不检查 `prepareScanDir()` 返回值，也不检查 `launch()` 返回值就提示“已交由外部播放器启动”；`prepareScanDir()` 内部同步递归复制。
- **触发**：未授权所有文件访问、目标不可写、空间不足、播放器未安装/无法启动。
- **影响**：空目录或复制不完整仍报成功；大文件复制可能造成 ANR。
- **修法**：后台复制并检查文件数/字节；只在 `startActivity` 成功后提示；外部固定目录逐步改 SAF/授权后写入。

#### P1-5 overlay 写失败被吞掉，导入仍报完成

- **位置**：`app/src/main/java/com/winlator/galgame/ImportFlow.java:202-209,659-663`。
- **原因**：`writeOverlay()` 捕获所有异常后继续，`stageGameFiles()` 不感知失败。
- **触发**：复制成功后磁盘满、目录权限变化、进程中断。
- **影响**：容器缺少 `galgame_overlay.json`，可能无法按游戏入口启动，甚至落入 Wine 桌面。
- **修法**：临时文件写入 + fsync + 原子 rename + 回读；失败抛异常并回滚容器。

### 2.2 P2

#### P2-1 ONScripter 的 `.nsa` 分支不可达，`0.txt` 又容易误判

- **位置**：`app/src/main/java/com/winlator/galgame/EngineDetector.java:193-201`。
- **原因**：Tyrano 分支先匹配 `.nsa`，ONScripter 后面的 `.nsa` 条件永远不可达；`0.txt` / `00.txt` 单独出现即判 ONScripter。
- **影响**：路由到错误外部播放器，或普通目录误判。
- **修法**：用强特征组合区分 Tyrano/ONScripter；补 `.nsa`、`0.txt` 正负控。

#### P2-2 混合指纹优先级、扫描预算与大小写不稳定

- **位置**：`app/src/main/java/com/winlator/galgame/EngineDetector.java:168-175,232-248,269-290`；多处 `toLowerCase()` 未指定 Locale，例如 `:99,117,148`。
- **原因**：根级 `.xp3` 与 `.rpa` 在同一个 `listFiles()` 循环里竞争，顺序不保证；跨子目录 DFS 也依赖目录顺序；4000 预算只约束递归条目，不约束每层 `detect()` 的读取。
- **影响**：同内容不同文件系统顺序可能得到不同引擎；超大目录扫描超预算；土耳其语等 Locale 下大小写转换不稳定。
- **修法**：字节级两阶段优先级、稳定排序、全局预算、统一 `Locale.ROOT`。

#### P2-3 套娃归一根未贯穿 B 路由

- **位置**：`app/src/main/java/com/winlator/galgame/EngineDetector.java:131-153`；`app/src/main/java/com/winlator/galgame/ImportFlow.java:85-89`；`app/src/main/java/com/winlator/GalgameImportActivity.java:454`。
- **原因**：`run()` 只把归一结果保存在局部变量，`ImportResult` 不携带；原生收纳仍传原始 `source`。任意名为 `game` 的目录也会阻止继续剥离。
- **影响**：套娃 Ren'Py 被复制外层，内置引擎找不到结构。
- **修法**：`ImportResult.gameRoot` 统一传递；只有含 Ren'Py 内容时才把 `game` 当强标记。

#### P2-4 Kirikiri 社区变体缺少包可见性声明

- **位置**：`app/src/main/java/com/winlator/galgame/NativeRouteLauncher.java:60-68`；`app/src/main/AndroidManifest.xml:24-31`。
- **原因**：播放器支持 5 个包名，Manifest 只声明官方 `org.tvp.kirikiri2`。
- **影响**：仅安装社区变体时可能误报未安装。
- **修法**：补齐 4 个社区包到 `<queries>`，并加 PackageManager 正负控。

#### P2-5 加密检测只看当前目录

- **位置**：`app/src/main/java/com/winlator/galgame/EngineDetector.java:297-310`。
- **原因**：`encryptionMarkers()` 不递归；ARC 常位于 `game/`。
- **影响**：漏提示并写入 `encrypted=false`。
- **修法**：沿有界、NOFOLLOW 的安全遍历器扫描；保持“只提示不破解”的 A5 边界。

#### P2-6 完整性只比文件数/字节，空间预检固定 128MB

- **位置**：`app/src/main/java/com/winlator/galgame/ImportFlow.java:447-459`；`app/src/main/java/com/winlator/galgame/SafStager.java:121-125`。
- **原因**：同长度内容损坏无法发现；128MB 只是最低余量，不是游戏所需空间；异常回滚存在，但进程被杀没有完整事务恢复。
- **影响**：半拷贝/内容损坏可能漏检；大游戏在复制后段失败。
- **修法**：源清单（相对路径、长度、可选哈希）+ 目标回读；按源大小预留空间；暂存目录原子提交。

#### P2-7 PSP 文件直启能力未接入导入回退

- **位置**：`app/src/main/java/com/winlator/galgame/NativeRouteLauncher.java:215-238`；`app/src/main/java/com/winlator/GalgameImportActivity.java:531-537`。
- **原因**：已有 `launchFile()`，但外部回退统一调用 `launch()`；PPSSPP 的 `.cso/.pbp` 只会打开 App。
- **影响**：用户还需在 PPSSPP 内手动选文件。
- **修法**：文件型 target 使用 `launchFile()`，并显式校验文件存在与 MIME。

#### P2-8 重复导入只按同名提示

- **位置**：`app/src/main/java/com/winlator/GalgameImportActivity.java:358-374`。
- **原因**：只比较规范化 gameId，不做来源/内容身份。
- **影响**：改名或套娃会重复占用数 GB；这是明确取舍，不是数据损坏。
- **修法**：可选记录来源 URI/内容清单哈希；低优先级，不必阻断当前导入。

### 2.3 现有测试与缺口

- E01–E36 覆盖 18 个非 UNKNOWN 引擎、Ren'Py `game/`、XP3 优先级与两层套娃，见 `tools/detect-test/DetectTest.java:74-224`。
- `tools/run_detect_test.sh:45-85` 还覆盖 Language、Filter/ID/Icon 与 SaveBackupDrill。
- 未覆盖：`detectDeep` 命中路径、混合指纹、`.nsa`/`0.txt`、Locale、符号链接、无 exe、ENOSPC/中断、overlay 写失败、外部播放器复制/启动失败、原生失败回退、Manifest 社区包。CI 类型门禁只覆盖 galgame 子树与热点清单，不覆盖 `ImportFlow`/`SafStager`/`NativeRouteLauncher` 的运行语义，见 `ci/README.md:22-32,87-93`。

## 3. 功能开发：兼容矩阵自检

### 3.1 三个方案与取舍

| 方案 | 做法 | 影响面 | 取舍 |
|---|---|---|---|
| **A（推荐，已落地）** | 独立纯 JVM CLI，编译真实 `EngineDetector`，输出静态可运行性报告 | 2 个新工具文件；不改 app/CI/SDK | 最贴近真实检测且影响最小；不能验证 Android/Wine/GPU |
| B | 扩展 `DetectTest` 与 `run_detect_test.sh`，并接入 CI | 测试 harness + workflow | 自动回归更及时；耦合测试与门禁，仍非真运行 |
| C | Gradle 单测/仪器测试或应用内诊断 | app 测试接线 + SDK/设备 CI | 最接近真实运行；影响面最大，本轮不采用 |

### 3.2 已落地实现

- `tools/run_compat_matrix.sh:4-36`：从脚本位置推导仓库根，查找 JDK，临时编译并清理 class。
- `tools/compat-matrix/CompatibilityMatrix.java:44-58`：参数、Markdown 报告与退出码。
- `tools/compat-matrix/CompatibilityMatrix.java:60-128`：目录、归一套娃、真实检测、A/B 路由、PE、加密与结论。
- `tools/compat-matrix/CompatibilityMatrix.java:130-158`：有界深扫并返回命中根，跳过符号链接。
- `tools/compat-matrix/CompatibilityMatrix.java:160-198`：A 路由顶层 PE 启动器检查。
- `tools/compat-matrix/CompatibilityMatrix.java:200-224`：报告与汇总。

判定口径：

- `READY`：直接命中 Ren'Py/Kirikiri，最小结构通过；不是真机保证。
- `CONDITIONAL`：A 路由有 PE、B 路由依赖外部播放器、深扫命中或加密标记。
- `NOT_READY`：空/不可读/未识别，或 A 路由缺顶层 PE。

### 3.3 自测命令与结果

```bash
bash tools/run_compat_matrix.sh tools/renpy-testgame
bash tools/run_detect_test.sh
sh ci/pre-push
bash ci/check-hotspot-sync.sh
PYTHONIOENCODING=utf-8 python scripts/check_licenses.py gradle/libs.versions.toml
```

| 用例 | 结果 |
|---|---|
| `tools/renpy-testgame` | `RENPY / B / READY`，退出 0 |
| 带空格的 Ren'Py 目录副本 | `READY`，退出 0 |
| 空目录 | `UNKNOWN / NOT_READY`，退出 1 |
| 仅 `Game.exe`（MZ 占位） | `UNKNOWN / NOT_READY`，退出 1 |
| 多层 Ren'Py | 命中根 `sub`，`CONDITIONAL`，退出 0 |
| Siglus + 最小合法 PE | `SIGLUS / A / CONDITIONAL`，退出 0 |
| `javac -Xlint:all` | 无警告、退出 0 |
| `bash -n tools/run_compat_matrix.sh` | 通过 |

### 3.4 功能边界

矩阵不调用 `ImportFlow.findExecutable()`、不解析 Android assets、不检查 PackageManager、不验证原生库/GPU/Wine，也不执行游戏。它用于**导入前结构体检和回归夹具报告**，不能替代真机验收。

## 4. 安全审计

### 4.1 可达性前提

- 正常游戏导入走 SAF → 应用私有暂存，内容流不会把源 symlink/reparse point 复制成目标链接，见 `app/src/main/java/com/winlator/GalgameImportActivity.java:336-348` 与 `app/src/main/java/com/winlator/galgame/SafStager.java:85-136`。
- 路径穿越在应用私有目录仍可达；恶意 DocumentsProvider、File 调试后门、同 UID 预置链或 MANAGE_EXTERNAL_STORAGE 会扩大面，但不能访问其他 App 私有目录或取得 root。

### 4.2 风险清单

#### S-1 高：压缩包路径穿越与符号链接逃逸

- **证据**：`app/src/main/java/com/winlator/core/TarCompressorUtils.java:155-176`；`app/src/main/java/com/winlator/core/ZipUtils.java:78-95`。直接拼接 entry 名、创建 symlink、无 canonical 包含检查、无条目数/总大小限制。
- **入口**：Wine 包 `app/src/main/java/com/winlator/core/WineInstaller.java:82-89`；Adreno 驱动 `app/src/main/java/com/winlator/core/GeneralComponents.java:297-305`。
- **利用条件**：用户安装恶意/被攻陷的 Wine、驱动或组件包；不是普通 SAF 游戏目录复制。
- **影响**：覆盖 App UID 可达文件；有 MANAGE 权限时涉及共享存储。
- **加固**：拒绝绝对路径、`.`/`..`、symlink/hardlink；逐级 realpath 边界与 NOFOLLOW；限制深度、条目数、字节数；失败清理。

#### S-2 高：Wine 包未验证即执行，安装确认在版本探测之后

- **证据**：`app/src/main/java/com/winlator/core/WineInstaller.java:138-174` 只检查 64 位 ELF 就以 `--version` 启动；调用方 `app/src/main/java/com/winlator/GalgameSettingsFragment.java:412-421` 在探测后才弹安装确认。
- **利用条件**：用户选择伪装 Wine 包，即可以 App UID 执行任意代码；Box64/W^X 不是安全沙箱。
- **加固**：固定来源；签名/包内二进制摘要验证后再执行；验证后明确确认；失败彻底清理。

#### S-3 中：导入名称、gameId 与复制边界缺少点段/真实路径约束

- **证据**：`app/src/main/java/com/winlator/galgame/SafStager.java:152-154` 只替换非法字符，不拒绝 `.`/`..`；`app/src/main/java/com/winlator/galgame/GalgameIds.java:24-38` 允许点段；`app/src/main/java/com/winlator/galgame/ImportFlow.java:462-475` 复制跟随链接且无 canonical 边界。
- **利用条件**：恶意 Provider 返回点段、debug File 路径、同 UID 预置链或损坏私有树；正常系统 Provider 不产生这些名字。
- **加固**：名称限单段白名单；ID 禁点段；NOFOLLOW + canonical 包含校验；全新暂存目录后原子提交。

#### S-4 高（设计边界）：游戏进程与宿主同 UID，Z: 映射可写运行环境

- **证据**：`app/src/main/java/com/winlator/core/WineUtils.java:29-51` 将 `z:` 指向上级目录并映射可写盘；`app/src/main/java/com/winlator/xenvironment/components/GuestProgramLauncherComponent.java:126-136` 通过 `ProcessHelper.exec` 启动，无独立 UID/namespace/seccomp。
- **利用条件**：启动恶意导入游戏；EXE/DLL/脚本可读写其他游戏、存档、下载组件；有 MANAGE 时可写共享存储。
- **加固**：明确“游戏＝不可信代码”；移除宽 Z:/可写运行时映射；采用独立 UID/沙箱；文档不得把 Wine 容器宣传为安全隔离。

#### S-5 高/中：外部下载缺真实性校验、重定向约束与原子落盘

- **证据**：`app/src/main/java/com/winlator/core/GeneralComponents.java:32,235-244` 从可变 `main` 下载；`app/src/main/java/com/winlator/core/HttpUtils.java:43-67` 直写目标、无超时/大小/摘要/签名；`app/src/main/java/org/cocos2dx/lib/Cocos2dxDownloader.java:240-248,300-348` 接受 native URL/路径，虽用临时文件，但无目标约束、HTTPS 限制、校验和及 206/Content-Range 校验。
- **利用条件**：上游账号/仓库被攻陷，或用户信任恶意 CA/代理；普通有效 HTTPS 不足以直接利用。
- **加固**：版本化 release URL；签名清单/摘要；URL 与最终重定向白名单、禁 HTTPS 降级；同目录唯一临时文件、fsync、原子替换、限额与失败清理。

#### S-6 中：可执行权限过宽且 chmod 失败被吞

- **证据**：`app/src/main/java/com/winlator/core/TarCompressorUtils.java:176`、`app/src/main/java/com/winlator/core/ZipUtils.java:95` 统一 `chmod(0771)`；`app/src/main/java/com/winlator/core/FileUtils.java:264-268` 捕获 `ErrnoException` 后不报错。未发现 `setuid`/`suid` 或 `setExecutable` 调用。
- **影响**：不是提权，但所有解压文件都可执行、可写；对 symlink chmod 还可能跟随链接。
- **加固**：目录 0755、普通文件 0644、确需可执行文件 0755；禁止对链接 chmod；权限失败 fail-closed。

### 4.3 依赖升级影响

- 上述修复**不需要升级压缩库**；Commons Compress 不会代做目标边界校验。
- 当前 `zstd-jni=1.5.2-3`，仓库已登记 1.5.7-14+ 修复线与 compileSdk 37/AGP 兼容冲突，见 `gradle/libs.versions.toml:8-25`。若升级，需同步验证：压缩流 API、arm64-v8a 与 x86_64 调试 ABI、APK 体积、锁文件与离线 CI 缓存、许可证清单；1.5.7-13+ 的 AAR metadata 还与当前 compileSdk 35 不兼容。**本轮不升级。**
- Commons Compress 当前 1.28.0，见 `gradle/libs.versions.toml:27-30`；路径穿越加固应在调用层实现，不应以升级替代。

## 5. 结构梳理

### 5.1 目录职责树

```text
GameShell/
├── app/                              Android 应用与内嵌 Winlator/引擎
│   ├── src/main/java/com/winlator/galgame/
│   │   ├── EngineDetector.java       18 指纹 + UNKNOWN、归一套娃、深扫、加密标记
│   │   ├── ImportFlow.java           导入分析、容器 data、复制校验、overlay
│   │   ├── GameLauncher.java         统一启动裁决与回退
│   │   ├── NativeRouteLauncher.java  外部播放器计划/唤起/固定目录复制
│   │   ├── GalgameNativeStore.java   原生游戏私有收纳
│   │   └── engine/                   内置 Ren'Py/Kirikiri 与 Winlator 注册表
│   ├── src/main/assets/              引擎预设、字体配置、运行时资产
│   └── src/main/jniLibs/             ARM64 原生库
├── ci/                               无 SDK 门禁与桩
│   ├── stubs/                        javac 类型门禁桩
│   ├── check-zero-mod.sh             三个上游核心文件零改
│   ├── check-dco.sh                  提交签署
│   ├── check-hotspot-sync.sh         热点清单唯一性
│   ├── hotspot-entries.txt           热点入口唯一来源
│   └── pre-push                      本地类型门禁
├── scripts/                          许可证、R 桩、设备修复、上游并入
├── tools/                            JVM/adb 验证、样例、Box64、兼容矩阵
├── docs/                             入库技术文档与审计记录
└── .github/workflows/                CI、密钥扫描、SCA、Release
```

按 Git 跟踪口径：`app/` 2514、`ci/` 144、`scripts/` 4、`tools/` 20；计入本次新增后 `tools/` 22、`docs/` 24 + 2 = 26。根目录 tracked 文件 20，`.github/` 7，`gradle/` 3。

### 5.2 关键入口

| 入口 | 证据 |
|---|---|
| Android Launcher | `app/src/main/AndroidManifest.xml:48-58` |
| 引擎检测 | `app/src/main/java/com/winlator/galgame/EngineDetector.java:162-260` |
| 导入分析 | `app/src/main/java/com/winlator/galgame/ImportFlow.java:64-130` |
| 容器文件落地 | `app/src/main/java/com/winlator/galgame/ImportFlow.java:151-209` |
| 统一启动裁决 | `app/src/main/java/com/winlator/galgame/GameLauncher.java:188-236` |
| 最终引擎注册表 | `app/src/main/java/com/winlator/galgame/engine/GameEngineRegistry.java:40-56` |
| CI 两 job | `.github/workflows/ci.yml:21-112` |
| JVM 回归入口 | `tools/run_detect_test.sh:45-85` |
| 兼容矩阵入口 | `tools/run_compat_matrix.sh:4-36` |

### 5.3 构建 / 运行 / 测试命令

```bash
# 补齐 Wine 侧资产后构建
./gradlew assembleDebug

# 仅 UI 调试，Wine/Box64 不可用
./gradlew assembleDebug -PgalgameUiAbi=x86_64

# 无 SDK 门禁
sh ci/pre-push
bash ci/check-hotspot-sync.sh
PYTHONIOENCODING=utf-8 python scripts/check_licenses.py gradle/libs.versions.toml

# JVM 与矩阵
bash tools/run_detect_test.sh
bash tools/run_compat_matrix.sh tools/renpy-testgame

# 真机最低限冒烟
bash tools/smoke_e2e_adb.sh app/build/outputs/apk/debug/app-debug.apk
```

运行时资产补齐边界见 `README.md:78-100`；设备要求见 `README.md:126-137`。

## 6. 文档与改动清单

### 6.1 新增

- `tools/compat-matrix/CompatibilityMatrix.java`：真实检测 + 静态结构报告。
- `tools/run_compat_matrix.sh`：临时编译、运行、清理。
- `docs/engine-compatibility.md`：引擎矩阵、命令、目录职责与排障。
- `docs/gameshell-review-2026-11-28.md`：本报告。

### 6.2 修改

- `docs/README.md`、`docs/INDEX.md`：登记新文档并刷新口径。
- `ARCHITECTURE.md`：刷新目录计数与工具入口。
- `README.md`：增加兼容性与审计报告入口。
- `local/agents/GOTCHAS.md`：记录 Windows Python/Git Bash 与 UTF-8 输出坑。

### 6.3 明确未改

- 未改 `app/`、`.github/workflows/`、`gradle/libs.versions.toml`、三个上游零改文件。
- 未升级依赖、未提交、未 push、未修改平台设置、未触碰用户游戏/存档。

## 7. 最终验证

| 检查 | 结果 |
|---|---|
| `bash tools/run_detect_test.sh` | Engine 36/36、Language 19/19、Filter/ID/Icon 33/33；Save 13/13 |
| `sh ci/pre-push` | galgame 全树 + 8 个热点 `-Xlint:all` 通过 |
| `bash ci/check-hotspot-sync.sh` | clean，清单 8 条且唯一 |
| `python scripts/check_licenses.py gradle/libs.versions.toml` | 7 个直接依赖，待评审 0 |
| `javac -Xlint:all`（矩阵工具） | 通过，无警告 |
| 矩阵正负控 | 5/5 通过；退出码与状态均符合预期 |
| `git diff --check` | 通过 |

### 未执行 / 不能据此宣称

- 未运行 `assembleDebug`，未生成 APK。
- 未启动 Android 模拟器、真机、Wine、Box64、Ren'Py、Kirikiri、PPSSPP 或外部播放器。
- 未访问外部下载站点，未验证下载包真实性。
- 未做 UI 截图或画面验收；因此本报告不宣称“真实游戏可运行率”。

## 8. 建议修复顺序

1. **先修 P1-1 / P1-2 / P1-3**：命中根、启动器 fail-fast、完整性 API 一致性；这三项直接决定“导入完成是否可玩”。
2. **再修 P1-4 / P1-5**：外部复制与 overlay 原子提交，消除假成功。
3. **安全优先 S-1 / S-2 / S-5**：解压边界、Wine 包验证、下载签名/摘要；S-4 作为架构边界单独立项。
4. P2 按兼容性影响排序：ONScripter、混合指纹、套娃、Manifest、加密深扫、完整性清单、PSP 直启、重复导入。
5. 每次修 P1 都补对应 JVM/仪器回归；涉及真实游戏时再按 Adreno/Mali 真机手册复测。
