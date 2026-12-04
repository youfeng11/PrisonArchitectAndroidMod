# 开发说明

补丁针对 Prison Architect Android 2.0.9（v49）的 ARMv7 引擎，输出包名为 `com.paradoxplaza.prisonarchitect.mod`。

## 构建环境

- JDK 17 或更新版本。
- Android SDK Platform 37.2（`platforms;android-37.2`）。
- Build Tools 36.1.0、NDK 29.0.13113456。
- SDK 路径通过 `ANDROID_HOME` 或本地 `local.properties` 的 `sdk.dir` 配置。

Gradle 使用仓库内的 Wrapper，依赖版本集中在 [libs.versions.toml](../gradle/libs.versions.toml)。管理器与桥接代码的编译 SDK 不改变原引擎的 ABI；最终 APK 沿用 `targetSdkVersion=26`。

## 构建输入

将本地游戏文件放在以下位置：

```text
com.paradoxplaza.prisonarchitect.apk
com.paradoxplaza.prisonarchitect/main.49.com.paradoxplaza.prisonarchitect.obb
signing/prisonarchitect.p12
signing/signing.properties
```

原版游戏、签名密钥、模组样本和构建产物均不纳入 Git。

### 签名配置

`signing/signing.properties` 中的 `storeFile` 相对项目根目录解析：

```properties
storeFile=signing/prisonarchitect.p12
keyAlias=prisonarchitect
storePassword=<密钥库密码>
keyPassword=<私钥密码>
```

自行构建时，创建自己的密钥，并将对应公开证书导出到管理器的受信任证书位置：

```text
keytool -genkeypair -keystore signing/prisonarchitect.p12 -storetype PKCS12 -alias prisonarchitect -keyalg RSA -keysize 3072 -validity 9125
keytool -exportcert -keystore signing/prisonarchitect.p12 -alias prisonarchitect -file android/mod-manager/src/main/assets/trusted-release.der
```

构建器要求证书与签名配置一致。后续更新使用同一密钥才能覆盖安装；启动校验的实现见 [signature-guard/README.md](signature-guard/README.md)。

### 构建命令

在项目根目录执行：

```powershell
./gradlew.bat buildGame
```

Linux 使用 `./gradlew buildGame`，首次运行前执行 `chmod +x gradlew`。

输出固定为 `build/PrisonArchitect.apk`，包含内置 OBB。项目版本在根目录 `gradle.properties` 的 `version` 定义，构建时追加到原游戏版本名后；版本代码保持 49。

工具失败日志位于 `build/diagnostics/tool-failures/`。

## 源码结构

| 目录 | 职责 |
| --- | --- |
| [build-logic/](../build-logic/) | Kotlin 构建插件、ELF 与 APK 修改、打包和验证编排 |
| [android/mod-manager/](../android/mod-manager/) | Compose 模组管理界面、本地安装与工坊客户端 |
| [native/](native/) | 引擎加载、贴图、Lua、研究页等运行时补丁 |
| [profiles/v49.json](profiles/v49.json) | v49 引擎地址、原指令和挂钩定义 |
| [signature-guard/](signature-guard/) | 原生启动校验 |
| [obb-bridge/](obb-bridge/) | 内置资源初始化与 OBB 服务 |
| [checks/](checks/) | 原生代码及 APK 验证 |
| [tools/](tools/) | 精灵坐标生成与上游模组修正版工具 |

管理器采用 View → ViewModel → Repository 的依赖方向，Hilt 提供依赖。`NativeModsViewModel` 管理已安装模组，`WorkshopViewModel` 管理工坊查询和详情；Compose 负责输入、导航与动画。管理器运行在独立的 `:patools_mods` 进程，游戏进程的生命周期由 `GameSessionTracker` 协调。

新增原生 C 文件直接放入 `native/`，构建器自动编译链接。新增调用点在 `profiles/v49.json` 登记原指令和目标符号，需要调整寄存器参数时在 `native/hooks.S` 添加入口。

Material 3 的分离节点语义回调修复位于 `build-logic/src/main/kotlin/pa/android/Material3SemanticsGuard.kt`，升级该依赖时需复查对应补丁及测试。

## 验证与界面预览

```powershell
python -m pip install -r requirements.txt
./gradlew.bat :build-logic:test
./gradlew.bat :mod-manager:testDebugUnitTest
./gradlew.bat checkGame "-Pgame.checks=smoke"
```

`checkGame` 检查已有 APK。完整检查使用 `./gradlew.bat checkGame`，需要先按[样本说明](../fixtures/mods/README.md)准备本地模组；`verifyModStore` 可单独检查导入、覆盖和故障恢复。

独立界面预览：

```powershell
./gradlew.bat :mod-manager:assemblePreview
```

预览 APK 位于 `android/mod-manager/build/outputs/apk/preview/`。Android Studio 中可打开 `NativeModsPreviews.kt` 查看界面样例；预览变体使用独立包名，不连接游戏服务。

## 常用构建参数

通过 `-P参数=值` 传入，路径含空格时给整个参数加引号。

| 参数 | 用途 |
| --- | --- |
| `game.sourceApk`、`game.obb` | 覆盖原版 APK、OBB 输入路径 |
| `game.sdkDir` | 覆盖构建工具的 SDK 路径 |
| `game.signingProperties`、`game.keystore` | 覆盖签名配置与密钥库路径 |
| `game.checkApk` | 指定验证 APK，默认使用构建产物 |
| `game.checks` | `full`（默认）或 `smoke` |
| `game.python` | 指定验证所用的 Python 可执行文件 |
| `game.device` | 安装目标的 ADB 序列号 |
| `game.launch` | 安装后启动游戏，默认 `false` |
| `game.smaliDir` | 使用本地 smali 依赖 JAR 目录 |

```powershell
./gradlew.bat installGame "-Pgame.device=<序列号>"
```

`installGame` 会先构建并验证安装包，然后检查目标设备的游戏进程是否已退出。

模组文件格式与支持范围见[模组开发说明](modding.md)，具体样本的验证结果见[模组兼容性记录](mod-compatibility.md)。
