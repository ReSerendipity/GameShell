# 架构 — GameShell

> 治理定位：`delivery=tool`、`lifecycle=active`（`governance/desired-state.json`）。
> 本文按 2027-01-01 的实际目录结构复核（基线 `4cb00455`，共 2763 个 Git 跟踪文件）；文件数按 Git 跟踪口径。数据流与边界须由维护者在实现变更时同步复核。

## 1. 定位

**Galgame 的 Android 运行器 —— 导入即玩，自动识别引擎并路由到原生或模拟层。**

代码落点：GameShell 新增层在 `app/src/main/java/com/winlator/galgame/`（子树外的热点入口清单见 `ci/hotspot-entries.txt`）；内嵌的 Winlator 组件在 `app/src/main/java/com/winlator/` 其余包；原生运行时在 `app/src/main/jniLibs/arm64-v8a/` 与 `app/src/main/assets/renpy-engine/`、`app/src/main/assets/box64/`；构建配置见 `app/build.gradle`、`gradle/libs.versions.toml`。

## 2. 组件与依赖方向

```text
应用层：app/ (2530)
工具层：tools/ (22)、scripts/ (4)
支撑层：docs/ (26)、.github/ (8)
其他层：ci/ (144)、gradle/ (3)
归档与本地：_archive/ (3)、local/ (2)
根级层：根级文件 (21)
```

| 组件 | 目录 | 文件数 | 代表文件 |
|---|---|---|---|
| `app` | `app/` | 2530 | `app/.gitignore`, `app/build.gradle`, `app/proguard-rules.pro` |
| `ci` | `ci/` | 144 | `ci/README.md`, `ci/check-dco.sh`, `ci/check-hotspot-sync.sh` |
| `docs` | `docs/` | 26 | `docs/engine-compatibility.md`, `docs/gameshell-review-2026-11-28.md`, `docs/CONTRIBUTING.md` |
| 根级文件 | `/` | 21 | `.editorconfig`, `.gitattributes`, `.gitignore` |
| `tools` | `tools/` | 22 | `tools/run_compat_matrix.sh`, `tools/compat-matrix/CompatibilityMatrix.java`, `tools/run_detect_test.sh` |
| `scripts` | `scripts/` | 4 | `scripts/check_licenses.py`, `scripts/galgame-fix-prefix.sh`, `scripts/gen_galgame_stubs.py` |
| `gradle` | `gradle/` | 3 | `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties` |
| `.github` | `.github/` | 8 | `.github/workflows/ci.yml`, `.github/workflows/automerge.yml`, `.github/dependabot.yml`, `.github/CODEOWNERS` |
| `_archive` | `_archive/` | 3 | `_archive/INDEX.md`, `_archive/执行记录/2026-11/plan-engine-equivalence-ui.md` |
| `local` | `local/` | 2 | `local/agents/GOTCHAS.md`, `local/agents/REVISION_LOG.md` |

依赖方向：入口层（应用 / 页面）调用领域层（业务模块），领域层依赖基础设施层（脚本、配置、模型资产）；反向引用不允许。

## 3. 数据流

导入游戏包 → 引擎识别 → 路由到原生或模拟层 → 启动运行时。

| 阶段 | 代码落点（仓内真实路径） |
|---|---|
| 导入 | `app/src/main/java/com/winlator/galgame/`（导入与收纳）；步骤说明见根目录 `README.md`「快速开始」 |
| 引擎识别 | `app/src/main/java/com/winlator/galgame/EngineDetector.java`（18 种指纹 + `UNKNOWN` 兜底）、`app/src/main/java/com/winlator/galgame/GalgameLanguageDetector.java` |
| 路由 / 启动 | 原生（B 路由）：`app/src/main/assets/renpy-engine/`、`app/src/main/jniLibs/arm64-v8a/librenpython.so`、`app/src/main/jniLibs/arm64-v8a/libgame.so`；模拟层（A 路由）：`app/src/main/assets/box64/` 与 `app/src/main/java/com/winlator/` 下的 Winlator 组件 |

## 4. 外部依赖

| 依赖 | 用途 | 仓内落点 | 不可用时 |
|---|---|---|---|
| Gradle / Android SDK | 构建 APK | `gradle/libs.versions.toml`、`gradle/wrapper/gradle-wrapper.properties`、`app/build.gradle`、`app/gradle.lockfile`、`settings-gradle.lockfile` | 无法出包 |
| 内置模拟层运行时 | 路由与兼容 | `app/src/main/assets/box64/`、`app/src/main/jniLibs/arm64-v8a/`（已跟踪 7 个二进制；Wine 侧 `rootfs*.tzst` 与 `wincomponents/` 未跟踪，补齐步骤见 `README.md`） | 仅剩原生路径 |

## 5. 边界与非目标

- 不做长期在线服务；离线即可完成主要工作。
- 不引入与工具体积不匹配的重型运行时。
- 不入库：密钥 / token / 口令 / 连接串、本机绝对路径、`local/` 与 `AGENTS.md`、构建产物。
- 治理正文只在 `ReSerendipity/.github/governance`，本仓不复制规则正文。

## 6. 变更影响面

| 改什么 | 必须同步 | 由谁校验 |
|---|---|---|
| 目录结构 / 入口 | 本文「组件与依赖方向」与「数据流」 | 维护者 |
| CI 与门禁 | 本仓 `README.md` 的测试命令；治理仓 §20 远端载体口径 | `audit-drift.py` |
| 依赖清单 | 锁文件与 `.github/dependabot.yml` 的生态段 | Dependabot / `lock-consistency` |
| README 展示图 | §8.1 真实性红线（图必须来自真实运行） | 治理仓 `readme-image-provenance` |
