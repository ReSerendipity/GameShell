# 引擎兼容性与排障

> 核对日期：2026-11-28。本文描述当前源码与静态自检能力，不替代 Android 真机验证。

## 1. 能力边界

- 当前是 **18 种非 `UNKNOWN` 引擎指纹，第 19 个枚举为 `UNKNOWN`**，见 `app/src/main/java/com/winlator/galgame/EngineDetector.java:23-42`。
- `EngineDetector.Route` 只保留检测语义，最终分发由 `GameEngineRegistry` 决定：Kirikiri / Ren'Py 走内置引擎，A 类走 Winlator，其余 B 类由外部播放器处理，见 `app/src/main/java/com/winlator/galgame/engine/GameEngineRegistry.java:21-23,40-56`。
- 兼容矩阵只做目录、指纹、最小启动结构与加密标记检查；**不启动游戏、Wine、Box64、原生库或外部 App，不下载任何内容**。
- `READY` 是“静态结构就绪”，不是“该设备一定可运行”。GPU、Vulkan、ABI、Wine 版本、字体、编解码器与真实游戏内容仍需设备验证。

## 2. 兼容矩阵自检

### 2.1 命令

```bash
# 仓内完整 Ren'Py 样例
bash tools/run_compat_matrix.sh tools/renpy-testgame

# 一次检查多个目录
bash tools/run_compat_matrix.sh <游戏目录1> <游戏目录2>
```

退出码：

| 退出码 | 含义 |
|---:|---|
| 0 | 没有 `NOT_READY` 样例 |
| 1 | 至少一个 `NOT_READY`，报告仍会完整输出 |
| 2 | 参数或 JDK 环境错误 |

工具在临时目录编译真实 `EngineDetector.java` 与矩阵入口，结束后清理 class 文件，不写入游戏目录。

### 2.2 结论口径

| 结论 | 判定 |
|---|---|
| `READY` | 直接命中 Ren'Py / Kirikiri，且无深扫、加密等降级条件 |
| `CONDITIONAL` | A 路由已有顶层 PE 启动器；或 B 路由依赖外部播放器；或深扫/加密需要额外验证 |
| `NOT_READY` | 空目录、不可读、未识别引擎，或 A 路由缺少顶层 PE 启动器 |

矩阵的有界深扫会返回命中根，且跳过符号链接；生产 `detectDeep()` 当前只返回枚举、不返回命中目录，见 `app/src/main/java/com/winlator/galgame/EngineDetector.java:269-290`。因此深扫命中一律降为 `CONDITIONAL`，不能当作启动路径已修复。

### 2.3 正负控自测

```bash
# 正样例：应退出 0，RENPY / B / READY
bash tools/run_compat_matrix.sh tools/renpy-testgame

# 负样例：应退出 1，两个 NOT_READY
tmp="$(mktemp -d)"
mkdir -p "$tmp/empty" "$tmp/exe-only"
printf 'MZ' > "$tmp/exe-only/Game.exe"
set +e
bash tools/run_compat_matrix.sh "$tmp/empty" "$tmp/exe-only"
rc=$?
set -e
rm -rf "$tmp"
test "$rc" -eq 1
```

Windows 原生 Python 通过 `subprocess` 调脚本时，`bash` 可能解析到 WSL；应显式使用 Git Bash 安装目录下的 `bin/bash.exe`（例如 `%ProgramFiles%/Git/bin/bash.exe`），不要据此判定仓库脚本失败。

## 3. 引擎矩阵

| 引擎 | 检测路由 | 当前消费方 | 导入/启动最小条件 | JVM 夹具 |
|---|---|---|---|---|
| Kirikiri | B | 内置 `KrkrEngine` | 根级 XP3 魔数；深扫需命中根 | E09 / E10 |
| Ren'Py | B | 内置 `RenPyEngine` | `game/` 内有脚本/归档，或根级 Ren'Py 内容 | E01–E08 |
| TyranoScript | B | 外部 Tyranor | `tyrano/` 等布局；播放器需安装并放行 Tier-2 | E22 |
| ONScripter | B | 外部 ONScripter | `nscript.dat` 等；扫描目录与字体由播放器要求 | E23 |
| RPG Maker 2000/2003 | B | 外部 EasyRPG | `RPG_RT.exe` / `RPG_RT.ldb` | E24 |
| RPG Maker XP/VX/VX Ace | B | 外部 JoiPlay | `.rgssad` / `.rgss2a` / `.rgss3a` / `.rvdata2` | E25 |
| RPG Maker MV/MZ | B | 外部 JoiPlay | `www/data/` | E26 |
| Wolf RPG | B | 外部 JoiPlay | 根级 `.wolf`；`Data/*.wolf` 当前不在指纹内 | E27 |
| PSP | B | 外部 PPSSPP | `PSP_GAME/` 或 `.cso` / `.pbp` | E28 / E29 |
| Siglus | A | Winlator | `SiglusEngine.exe` + 顶层 PE 启动器 | E14 |
| YU-RIS | A | Winlator | `.ypf` / `YurisEngine.exe` + 顶层 PE 启动器 | E30 |
| Artemis | A | Winlator 注册表；外部 Tyranor 为可选回退 | `REALLIVE.exe` + 顶层 PE 启动器 | E31 |
| CatSystem2 | A | Winlator | `CatSystem2.exe` + 顶层 PE 启动器 | E32 |
| AdvHD | A | Winlator | 可执行名含 `advhd` + 顶层 PE 启动器 | E33 |
| SystemNNN | A | Winlator | `nnnconfig*` / `SystemNNN.exe` + 顶层 PE 启动器 | E34 |
| BGI | A | Winlator | `BGI.exe` / `bgi_tsk.exe` / `bhvc.exe` + 顶层 PE 启动器 | E35 |
| CMVS | A | Winlator | `cmvs*.exe` + 顶层 PE 启动器 | E36 |
| Unity | A | Winlator | `UnityPlayer.dll` 或 `<Game>_Data/globalgamemanagers` + 顶层 PE 启动器 | E15–E21 |
| UNKNOWN | A | 有容器时 Winlator 兜底 | 顶层 PE 启动器；无指纹时运行成功率不保证 | E11–E13 |

夹具定义见 `tools/detect-test/DetectTest.java:74-224`。完整样例目录是 `tools/renpy-testgame/`，其脚本见 `tools/renpy-testgame/game/script.rpy:1-13`；E01–E36 是测试运行时临时生成的合成夹具，不是随仓库分发的完整游戏。

A 路由预设键映射见 `app/src/main/java/com/winlator/galgame/ImportFlow.java:359-385`。外部播放器包名与 Tier 见 `app/src/main/java/com/winlator/galgame/NativeRouteLauncher.java:60-101`；Manifest 当前只声明 6 个包，Kirikiri 的 4 个社区变体尚未全部进入 `<queries>`，见 `app/src/main/AndroidManifest.xml:24-31`。

## 4. 目录职责

```text
app/
  src/main/java/com/winlator/galgame/  识别、导入、路由、库 UI、诊断与存档增量层
  src/main/java/com/winlator/          内嵌 Winlator / Android 宿主与模拟层
  src/main/assets/                     引擎预设、字体配置与运行时资产
  src/main/jniLibs/                    随包分发的 ARM64 原生库
ci/
  stubs/                               无 Android SDK 的 javac 类型门禁桩
  check-*.sh / pre-push                 零改、DCO、热点清单一致性与本地门禁
  hotspot-entries.txt                  热点入口唯一来源
scripts/
  check_licenses.py                    直接依赖许可证策略
  gen_galgame_stubs.py                 生成 R 桩
  galgame-fix-prefix.sh                 设备侧 Wine prefix 修复
  seed_and_merge.sh                    增量层并入上游克隆
tools/
  run_detect_test.sh                   Engine / Language / Filter / Save 回归
  run_compat_matrix.sh                 样例目录兼容矩阵
  compat-matrix/                      真实 EngineDetector 的静态报告入口
  smoke_e2e_adb.sh                     真机安装、授权、前台冒烟
  renpy-testgame/                      完整 Ren'Py 样例
  box64/                               Box64 构建与运行时准备脚本
```

## 5. 构建、运行与测试

```bash
# 补齐 README 所述 Wine 侧资产后构建完整 APK
./gradlew assembleDebug

# 仅 UI 调试：跳过原生编译，Wine/Box64 不可用
./gradlew assembleDebug -PgalgameUiAbi=x86_64

# 无 SDK 的 CI 等价类型门禁
sh ci/pre-push

# 现有纯 JVM 回归
bash tools/run_detect_test.sh

# 兼容矩阵
bash tools/run_compat_matrix.sh tools/renpy-testgame

# 热点清单与许可证
bash ci/check-hotspot-sync.sh
python3 scripts/check_licenses.py gradle/libs.versions.toml

# 真机/模拟器最低限冒烟
bash tools/smoke_e2e_adb.sh app/build/outputs/apk/debug/app-debug.apk
```

设备要求见 `README.md:126-137`：Android 11+、ARM64、Vulkan 1.1+；x86_64 构建只用于 UI 调试。Wine 侧资源补齐步骤见 `README.md:78-100`。

## 6. 排障

| 现象 | 优先检查 | 处理边界 |
|---|---|---|
| `UNKNOWN / NOT_READY` | 顶层是否有强指纹；是否选中外层套娃；是否只有通用 `0.txt` / `.nsa` | 先跑 `DetectTest`；不要仅靠改目录名碰运气 |
| `A 路由缺少顶层 PE 启动器` | 启动器是否在顶层、是否为合法 PE、是否只有 setup/uninstall | 当前导入 UI 会警告仍完成，属于已知缺陷；导入前先确认完整源 |
| `CONDITIONAL：深扫命中` | 报告中的“命中根” | 当前生产启动仍传原目录；改成非套娃布局或等待修复，不能宣称已可运行 |
| `CONDITIONAL：外部播放器` | App 是否安装、Tier-2 是否放行、Manifest 包可见性 | 外部 App 的目录/字体/插件要求需另行满足 |
| 加密标记 | ARC-3.0、`.sgd`、`.yrg`、`.cst`、`xp3filter.tjs` | 应用只提示，不破解；矩阵会降为 `CONDITIONAL` |
| 构建缺 `rootfs.tzst` / `wincomponents` | 是否按 README 精确 restore Wine 侧资产 | 不要整目录 restore，避免覆盖已跟踪二进制 |
| SAF 导入正常但仍提示权限 | 正常导入走 SAF，不应依赖“所有文件访问” | 仅 File 调试后门或外部播放器固定目录可能需要额外权限 |
| Wine/Box64 启动失败 | GPU/Vulkan、Wine 版本、ABI、日志 | 用 `GalgameLogs` 与 adb 冒烟收集证据；静态矩阵无法定位运行期故障 |
| 中文输出乱码 | 是否经 Windows Python 捕获后再打印 | 直接运行 Bash；Python 包装时设 `PYTHONIOENCODING=utf-8` 并显式调用 Git Bash |

## 7. 已知未覆盖项

- 未执行真实 Android 设备、Wine、Box64、外部播放器或游戏内容；因此本文不宣称真机兼容率。
- 未验证导入中断/ENOSPC 回滚、半成品原生收纳、外部播放器复制失败、overlay 写失败；这些是本次审计发现，详见 `docs/gameshell-review-2026-11-28.md`。
- 压缩包路径穿越、下载摘要/签名、Wine 包安装前执行属于安全审计范围；在加固前不要安装来源不明的 Wine/驱动/组件包。
