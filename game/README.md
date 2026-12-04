# v49 游戏补丁开发说明

在项目根目录打开 Gradle 工程。构建目标为 Android 2.0.9（49）的 ARMv7，输出包名为 `com.paradoxplaza.prisonarchitect.mod`。Java 和 JNI 类名继续使用原有命名空间；Manifest 的 `packageName` 元数据让原引擎的资源反射继续查找原有 `R` 类。

## 源码导航

| 子系统 | 入口 |
| --- | --- |
| 构建入口与工具检查 | `build-logic` 中的 `GameBuildPlugin` |
| ELF、ARM 指令与 NDK 构建 | `NativePatcher`、`Binary`、`V49Profile` |
| APK、资源表与 Manifest | `ApkBuilder`、`ResourceTables`、`ManifestPatcher` |
| 离线 DEX 处理 | `OfflineDex` |
| 回归编排 | `GameChecks` 调用 [checks/](checks/) 中的验证入口；`verifyModStore` 执行 JVM 存储回归 |
| 引擎挂钩与共享 ARMv7 数据布局 | [hooks.S](native/hooks.S)、[engine.h](native/engine.h) |
| 启用顺序、路径解析与资源读取 | [mod_files.c](native/mod_files.c) |
| 语言、字体与音效 | [mod_languages.c](native/mod_languages.c)、[mod_sounds.c](native/mod_sounds.c) |
| 事件、任务、生产、快速搭建与员工行为 | [mod_definitions.c](native/mod_definitions.c)、[mod_staff.c](native/mod_staff.c) |
| 贴图解码、颜色量化、整图覆盖与精灵变体 | [sprite_images.c](native/sprite_images.c)、[sprite_pixels.h](native/sprite_pixels.h)、[mod_atlases.c](native/mod_atlases.c)、[sprite_replacements.c](native/sprite_replacements.c) |
| 工具栏与应急图标 | [toolbar_icons.c](native/toolbar_icons.c) |
| Lua 接口兼容 | [mod_lua.c](native/mod_lua.c) |
| 方案列表和研究页 | [program_list.c](native/program_list.c)、[desktop_research.c](native/desktop_research.c) |
| 版本定义 | [profiles/v49.json](profiles/v49.json)，Python 回归经 [patch_profile.py](checks/patch_profile.py) 读取 |
| 本地模组安装、覆盖与恢复 | [NativeModStore.kt](../android/mod-manager/src/main/java/com/paradoxplaza/prisonarchitect/patools/NativeModStore.kt) 负责安装事务和启用顺序，`ModArchive.kt` 读取压缩包 |
| 材料兼容处理 | [ModMaterials.kt](../android/mod-manager/src/main/java/com/paradoxplaza/prisonarchitect/patools/ModMaterials.kt) 在导入和检查已装模组时复用同一流程，调用 `MaterialDefinitionRepair` 和 `MobileCallouts` |
| Steam 创意工坊 | [workshop/](../android/mod-manager/src/main/java/com/paradoxplaza/prisonarchitect/patools/workshop/) 包含浏览和详情页面、列表状态、Steam 客户端及 Watt、DNS 线路 |

模组页是 `:mod-manager` 子工程。界面和安装逻辑位于 [android/mod-manager/src/main/java](../android/mod-manager/src/main/java/com/paradoxplaza/prisonarchitect/patools/)，存储回归用例位于该模块的 `src/test/java/`。单独运行 `./gradlew.bat verifyModStore` 可用 Android 模块编译出的 Kotlin 类验证模组导入、覆盖和故障恢复。材料修复用例在独立的 64 MiB JVM 中运行，完整 `checkGame` 会执行这两组检查。

- `GameApplication` 是 Hilt 入口。管理器模块清单和最终游戏的 `ManifestPatcher` 都声明该类。各进程独立创建依赖图，模组管理进程按需创建 `ModImportDiagnostics` 和 `ModStorageModule` 提供的 `NativeModStore`。
- `NativeModsActivity` 通过 `viewModels()` 取得 Hilt 注入的两个 ViewModel，处理文件选择、外部打开和游戏启动。
- `NativeModsUiState.kt` 定义管理器的界面状态与提示，`NativeModsActions.kt` 定义 View 向上传递的操作。`NativeModsViewModel` 发布只读状态，协调安装确认、优先级与重启提示；它依赖 `ModRepository` 接口，不持有存储实现或暂存目录。错误翻译、日志与退出诊断由 `ModOperationErrors` 统一处理。
- `ModModels.kt` 提供已安装模组快照及不暴露文件操作的导入句柄。模型构造不读磁盘；依赖记录由存储层读取后传入。`FileModRepository` 实现安装、覆盖、取消清理和暂存资源释放，`ModImports` 将本地文件与工坊流交给 `NativeModStore`，`GameSessions` 负责游戏进程和重启状态。
- `WorkshopModels.kt` 定义工坊条目、详情、列表与查询模型。`WorkshopViewModel` 依赖 `WorkshopRepository` 接口，通过 `SavedStateHandle` 保存查询条件、排序和页码；`SteamWorkshopRepository` 在 IO 调度器调用网络客户端。主页面的两个标签由 `HorizontalPager` 切换，工坊数据和各标签滚动位置在切换和详情返回时保留。
- `ModStorageModule` 使用 Hilt 绑定两个仓库实现，`AppCoroutines` 提供可替换的 IO 调度器和进程级清理作用域。页面销毁后的暂存清理继续运行，不再为每个清理任务创建独立协程作用域。
- `NativeModsRoute` 按生命周期收集只读 `StateFlow`，并在界面处于 STARTED 时消费启动游戏事件。`NativeModsScreen` 协调 Navigation 3 返回栈和弹窗，`NativeModsHome` 组织共享顶部栏、Pager 和启动栏。`WorkshopUiState.kt` 定义工坊列表与详情状态，`WorkshopViewModel` 分别通过 `uiState` 和 `detailsState` 发布，列表请求与详情请求各自管理取消和错误。Compose 页面处理输入、滚动和拖动。
- `NativeModCard`、`NativeModsDialogs`、`ModThumbnail` 绘制卡片、弹窗和缩略图。
- 游戏任务结束（例如从最近任务中划掉游戏卡片）时，`GameSessionTracker` 在 SDL 销毁回调完成后释放会话并结束游戏主进程，让下一次进入重新初始化原生引擎；管理器的 `:patools_mods` 进程独立保留。普通切后台和配置变化不会触发这项进程回收。
- `ManagerComponents` 统一 Material 3 的主操作栏、信息分区、状态标签与空状态。卡片在窄屏或大字体下将启用开关移至下一行；置顶、详情和删除使用操作菜单。工坊封面、截图和缩略图由 `WorkshopImage` 处理，成功加载透明图片后移除占位图。

`preview` 变体使用独立包名 `com.paradoxplaza.prisonarchitect.patools.preview` 和样例数据，提供手机、窄屏大字体、平板及深浅色的 Compose 预览。可用 `./gradlew.bat :mod-manager:assemblePreview` 构建后，在测试设备安装 `android/mod-manager/build/outputs/apk/preview/mod-manager-preview.apk`，通过 `adb shell am start -n com.paradoxplaza.prisonarchitect.patools.preview/com.paradoxplaza.prisonarchitect.patools.DesignPreviewActivity --es screen workshop` 打开样例。`screen` 支持 `installed`（默认）、`workshop`、`details`、`empty`、`loading`、`install`、`mod-details`、`error`、`workshop-error` 和 `workshop-empty`。`navigation` 使用完整导航栈，可从工坊卡片测试共享元素展开和返回。预览入口不访问游戏服务，不包含在正式游戏使用的 `debug` 变体中。

依赖方向为 View → ViewModel → Repository 接口 → 文件／网络实现，UI 模型独立于具体客户端。新增页面数据应先定义模型和仓库操作，再由 ViewModel 转换为只读 UI 状态；Compose 内仅保留输入、导航、动画和滚动状态。工坊页面通过 `WorkshopActions` 上报事件，通过 `WorkshopUiState` 接收查询结果和可用筛选条件；事件在 Route 层绑定到所属 ViewModel。运行 `./gradlew.bat :mod-manager:testDebugUnitTest` 可验证搜索取消、详情局部失败、筛选保存、缓存保留与失败重试；存储事务继续使用 `verifyModStore`。

Material 3 1.5.0 的 `ChildSemanticsNode.applySemantics` 可能在节点分离后收到待处理的语义回调，随后遍历祖先并抛出 `visitAncestors called on an unattached node`。管理器通过 AGP instrumentation 对该类的这个方法插入 `isAttached` 检查，忽略分离节点的回调；正常节点、原生 Floating Toolbar 和无障碍功能继续使用库实现。修复位于 `build-logic/src/main/kotlin/pa/android/Material3SemanticsGuard.kt`，同时应用于正式和预览变体；升级 Material 3 时应复查该补丁及对应的生命周期回归测试。

预览入口的 `screen=semantics` 会直接对真实 Material 3 依赖的未挂载节点执行回调检查，成功后显示已安装模组样例，并输出 `PASemanticsRegression` 日志。主机回归测试同时检查挂载和重新挂载后的正常回调仍会执行。

原生补丁位于 `game/native/`。新增功能时，将 C 文件直接放在该目录，构建器按文件名排序编译，并将生成的对象一起链接。共享头文件也参与 Gradle 增量检查。需要接入新的引擎调用点时，在 `profiles/v49.json` 登记原指令和目标符号；需要转交寄存器参数时，在 `native/hooks.S` 加入对应入口。

模组加载的回归入口是 [verify_native_mod_scan.py](checks/verify_native_mod_scan.py)，路径、资源、语言、声音和定义合并的场景在 [mod_loading/](checks/mod_loading/) 中。多个检查共用的模组数据解析、坐标和像素计算位于 [support/](checks/support/)。Gradle 在 `ModFixtures.kt` 中为样本命名，在 `GameChecks.kt` 中为每项检查选择样本。

## 工具与构建参数

### Android 17 兼容范围

管理器与桥接代码使用 Android 17（API 37）编译。最终 APK 仍沿用 v49 的 `targetSdkVersion=26`，因此编译 SDK 37 不代表已启用目标 SDK 37 的行为变更；本次适配没有修改目标 SDK。官方分别列出了[影响所有应用的变更](https://developer.android.com/about/versions/17/behavior-changes-all)与[仅影响目标 SDK 37 的变更](https://developer.android.com/about/versions/17/behavior-changes-17)。

Android 17 的应用内存限制可能以 `REASON_OTHER` 和 `MemoryLimiter:AnonSwap` 描述终止进程。管理器会识别该标记，即使最后记录的导入阶段为 IDLE，也会在下次打开时显示内存退出原因；详情同时记录设备 API 和 APK 实际目标 SDK。该诊断不阻止系统结束进程。

游戏引擎和最终打包的原生库仅有 ARMv7。设备必须支持 ARMv7 应用，或提供可用的厂商兼容层；只有 ARM64 的标准系统无法运行本项目的旧引擎。编译 SDK、ZIP 对齐或修改目标 SDK 都不能生成缺失的 ARM64 引擎。[NDK 文档](https://android.googlesource.com/platform/ndk/+/HEAD/docs/BuildSystemMaintainers.md#page-sizes)说明 16 KiB 页支持针对 64 位 ABI；ARMv7 继续使用 4 KiB 页对齐。

目前尚未在 Android 17 设备上验证游戏运行、模组导入和返回流程，不将离线构建通过视为完整运行兼容。

Gradle Wrapper 使用 Gradle 9.6.0，构建工具使用 Build Tools 36.1.0 和 NDK 29.0.13113456。Android 插件、模组管理器依赖、smali／baksmali 和构建测试依赖的版本统一维护在 [Gradle 版本目录](../gradle/libs.versions.toml)。

| 参数 | 默认值或用途 |
| --- | --- |
| `game.sourceApk` | 根目录的 `com.paradoxplaza.prisonarchitect.apk` |
| `game.obb` | 根目录包名目录中的 v49 OBB |
| `game.sdkDir` | 构建工具 SDK 路径，依次回退到 `sdk.dir`、`ANDROID_HOME`、`ANDROID_SDK_ROOT` |
| `game.signingProperties` | 本地签名配置，默认 `signing/signing.properties` |
| `game.keystore` | 可选的密钥路径覆盖，默认读取签名配置的 `storeFile` |
| `game.checkApk` | 验证目标，默认为 `build/PrisonArchitect.apk` |
| `game.checks` | `full`，可选 `smoke` |
| `game.python` | Windows 为 `python`，Linux 为 `python3` |
| `game.device` | 安装时明确指定的 ADB 序列号 |
| `game.launch` | 安装后启动游戏，默认 `false` |
| `game.smaliDir` | 可选的本地 smali 依赖 JAR 目录 |

SDK 同时需要供 Android 子工程发现，使用 `ANDROID_HOME` 或根目录本地 `local.properties` 的 `sdk.dir`。属性参数在 PowerShell 中使用引号。

```powershell
./gradlew.bat buildGame
./gradlew.bat checkGame "-Pgame.checks=smoke"
./gradlew.bat installGame "-Pgame.device=<序列号>"
```

所有构建固定输出到 `build/PrisonArchitect.apk`。构建器在临时目录完成修改、对齐、签名和检查，成功后原子替换产物。失败工具日志保存在 `build/diagnostics/tool-failures/`。

项目版本统一定义在根目录 `gradle.properties` 的 `version`。构建时在原 APK 的版本名后追加该项目版本，目前为 `2.0.9-0.2.0`；版本代码保持 49。

新包名使用独立的存档和模组目录。内置 OBB 首次启动时写入 `Android/obb/com.paradoxplaza.prisonarchitect.mod/main.49.com.paradoxplaza.prisonarchitect.mod.obb`；构建输入仍使用原 APK 和原 OBB 文件名。

## APK 签名

游戏使用项目专用签名。本地 `signing/signing.properties` 配置如下，`storeFile` 相对项目根目录解析：

```properties
storeFile=signing/prisonarchitect.p12
keyAlias=prisonarchitect
storePassword=<本地密钥库密码>
keyPassword=<本地私钥密码>
```

首次自行构建时，创建 `signing/`，用 JDK 的 `keytool` 生成密钥，然后填写上述配置：

```text
keytool -genkeypair -keystore signing/prisonarchitect.p12 -storetype PKCS12 -alias prisonarchitect -keyalg RSA -keysize 3072 -validity 9125
```

密钥和密码文件均保存在已忽略的 `signing/` 目录，不提交到公开仓库；构建时也不把密码放进命令行参数。请备份该目录，后续更新需继续使用同一密钥。更换签名的 APK 无法直接覆盖旧签名版本，安装前需另行处理旧版存档和迁移。

## 验证与预览

先运行 `python -m pip install -r requirements.txt`，按 [模组样本说明](../fixtures/mods/README.md) 准备本地样本。需要生成精灵坐标时执行 `./gradlew.bat generateNativeRegions`。

```powershell
./gradlew.bat :build-logic:test
./gradlew.bat buildGame checkGame
./gradlew.bat :mod-manager:assemblePreview
```

`checkGame` 要求安装包包含内置 OBB，并检查资源内容与启动补丁。完整回归包含贴图、字体、脚本、材料、生产和导入。Linux 的 Java 可执行文件名与类路径分隔符由运行器处理，实际 Linux 验收暂缓。

在 Android Studio 选择 `:mod-manager` 的 `preview` 变体，打开 `NativeModsPreviews.kt` 可查看空列表、多模组和同名覆盖。

## 游戏内模组管理

管理器和游戏的各进程启动时加载独立的 `libpaguard.so`。它从自身加载路径定位 APK，使用原生文件操作读取 APK v2/v3 签名块，核对签名证书的 SHA-256，并流式核对所有 DEX、清单与最终 `libmain.so` 的 SHA-256。新增 DEX、重复的受保护条目、缺失条目或校验失败都会直接结束进程，不显示原因。校验不依赖 PackageManager 返回的签名对象。

构建器为 `libmain.so` 增加对校验库的 `DT_NEEDED` 依赖，保留原有代码、符号与重定位地址。删除 Java 加载调用后，引擎加载时仍会执行校验。证书摘要和受保护条目摘要在最终打包时编译进校验库。

受信任公开证书保存在源码的 `android/mod-manager/src/main/assets/trusted-release.der`，构建器核对它与配置的签名密钥一致，最终游戏 APK 不保留该独立资产。私钥继续保存在本地 `signing/`。自行更换签名密钥时需要同时更新 DER 编码公开证书。Android 安装器负责验证 APK 签名的密码学有效性，校验库负责读取实际签名块中的证书及核对受保护内容，不另行实现 RSA/ECDSA 验签。本机制增加通用签名伪造和 DEX 注入的成本，仍可被针对性的原生代码修改绕过。

游戏 APK 在启动器中的「PA 模组管理」入口使用 Jetpack Compose。可导入带 `manifest.txt` 的 ZIP、RAR（RAR4 或 RAR5）、7z、TAR、TAR.GZ、TAR.BZ2 和 TAR.XZ。导入按压缩包内容识别格式，这些压缩包也可以使用 `.mod` 后缀。请使用单卷、无密码的压缩包。模组可直接启停、调整顺序或删除。改动在下次启动游戏时生效。改动时的游戏界面仍在前台或后台时，模组页会在重启前提醒保存；游戏已经关闭或没有待应用的改动时，点「进入游戏」会直接打开或返回游戏。

也可以在文件管理器选中压缩包，通过「打开方式」选择「PA 模组管理」，然后确认导入。

管理器顶部使用「已安装」和「创意工坊」两个标签。已安装页提供本地导入、启停、顺序调整及进入游戏。工坊页支持按名称或编号搜索、排序和翻页，点击搜索结果进入详情后下载。清单提供 FileID 的本地模组会在工坊卡片上标记「已安装」。

管理器初始显示已安装页，标签与返回栈沿用 Compose 的状态恢复；旋转屏幕、从文件选择器和模组详情返回时保留页面位置。工坊按需布局，搜索框仅在工坊为当前页时启用；焦点状态不跨页面重建保存。

工坊详情提供封面和截图切换、完整说明、标签、文件大小、日期与作者主页。下载完成后显示安装确认、同名覆盖提示和检测到的 DLC 依赖；确认安装成功后返回已安装列表。下载需要 Steam 为条目提供公开的文件直链。

查询 Steam 条目信息或连接文件服务器发生短暂网络故障时，管理器会自动重试一次。文件传输中断时会清理未完成的下载；可在错误弹窗点「重新下载」沿用原编号，也可切换网络或从本地导入原包。

工坊列表和公开条目查询优先使用 Watt 的社区和 API 转发规则。管理器从 [Watt 官方客户端使用的规则接口](https://github.com/BeyondDimension/WTTS.MicroServices.ClientSDK/blob/c0cd81d24209cf50b254860a5341c3d784b5cbfd/src/BD.WTTS.MicroServices.ClientSDK/Services/Implementation/MicroServiceClientBase.Clients.cs#L342-L352) 更新这两个域名的转发目标。无法获取配置时沿用进程内最近一次结果或内置快照。请求连接到规则指定的转发目标，TLS 按规则的服务器名验证证书，HTTP Host 保留 Steam 域名。管理器只转发公开列表和条目查询，无需安装 Watt 或启动 VPN。

原包、封面以及转发失败后的请求使用常规 Steam 线路。连接或解析失败时，管理器通过 DNSPod 和阿里 DNS 的 HTTPS 接口查询候选地址。

浏览列表访问的是 `steamcommunity.com`。该域名连接失败时，管理器还会尝试 Google DNS（无结果时尝试 Cloudflare）提供的地址，再用原域名建立 HTTPS 连接。

管理页会在安装或覆盖前检查 DLC 依赖。模组作者可在根清单中写入 `RequiredDLC "Going Green; Island Bound"`，这是本管理器约定的可选字段。管理页也识别说明里的常见中英文依赖声明。仅发现 `data/materials_dlc.txt`、`data/objects_d11_2.png` 或 `data/prefabs_dlc.txt` 时，卡片会提示「可能依赖 DLC」，详情列出对应文件。

工坊详情从 Steam 页面的「所需 DLC」和「所需模组」区域分别读取明确声明。从工坊下载安装时会重新核对页面，并将声明保存到该次安装的本地记录，供安装确认、卡片和已安装详情显示。DLC 警告标明其来自工坊，前置模组单独显示名称与编号，不会自动安装。查询失败时提示尚未核对依赖，并继续保留包内检查结果。本地压缩包导入仍按包内证据判断；之前未保存工坊记录的模组，可通过工坊重新下载安装后补充声明。

有警告时可以取消或继续导入。取消会丢弃暂存内容，原有模组和启用顺序保持不变。安装后，警告也会显示在模组卡片和详情中。

已启用的模组按覆盖优先级显示。长按卡片可拖动排序，上面的模组会覆盖下面的模组。导入同名模组时可确认覆盖，覆盖后会保留启用状态和顺序。详情中可查看模组清单提供的作者、版本、日期和说明。

`data/events.txt`、`data/jobs.txt` 和 `data/prefabs.txt` 支持添加新定义。桌面模组中的 `data/prefabs_dlc.txt` 会在同一模组的 `prefabs.txt` 之后读取。后加载的同名定义保留已有编号，用于随机事件、工作和快速搭建模板。

加工配方既可放在 `data/production.txt`，也可放在独立的 `data/processors.txt`，两处均使用 `BEGIN Processor` 定义。游戏先读原版生产表，再按优先级从低到高读取各模组。同一模组同时提供两份文件时，先读 `production.txt`。

新增对象同时声明 `Properties Entity`、`Properties Staff` 和 `Properties DefaultBehaviour` 时，可使用移动版 Worker 的找工作、执行任务和闲置行为。`HangOutRoom` 按房间名称解析；`StaffNeeds` 接入移动版已有的疲劳和休息逻辑，并不提供桌面版完整的员工需求系统。带 `Properties Scripted` 的对象继续由脚本控制。规则来自模组定义，不依赖具体对象名称或编号；重新加载材料时会清理旧配置。

Workshop Laborers（劳动者）是这条路径的回归样本，包含四套外观和四条加工配方。`Processor` 中重复的 `Worker` 字段由移动版原生生产加载器读取，决定可操作该配方的角色；`ProductionRule` 中的同名字段没有对应注册项，不应依靠它限制搬运人员。

Lua 对象模块提供 `Object.CancelJob(object, jobName)`，按对象的完整唯一编号和任务名取消自定义任务。也支持对象全局名称及省略对象时的当前对象；与其他对象、其他任务名或普通建造任务匹配的条目保持原状。Manufactury 4.0 的种植控制器和作物回调使用此接口。

v49 原生 `ObjectId(index, unique)` 的内存布局是唯一编号在前、索引在后。Lua 取消任务回归通过执行安装包里的原生构造函数生成目标编号，覆盖反向编号、零编号、重复任务和不同长度的任务名，避免测试数据与适配层共享同一种布局错误。

行政入口现在打开安装包中保留的电脑版 `ResearchWindow`，沿用原生研究节点、前置连线、研究状态和画布拖动。画布范围按当前有效研究的宽屏／窄屏坐标扩展，不再把新增节点挤进移动版单页布局。关闭按钮复用移动版原有的 `CloseButton` 控件及父布局，保留字体、按压状态、声音和点击判定；旧版 X 的绘制与隐藏热区一起移除。触摸消费适配使旧画布能够收到事件，关闭时清理悬浮信息并恢复地图模式。

`verify_desktop_research.py` 执行 APK 中的 ARM 代码，检查入口解锁条件、窗口构造、宽窄屏画布边界、双轴拖动、说明文字换行和关闭控件。25060RK16C 真机测试中，将两个相互依赖的模组研究放在原画布右下方以外，拖动后能看到两者及其连线。连续点选第一个节点可开始研究，完成后第二个节点解锁，两者最终均显示“已批准”。显示悬浮信息时，移动版关闭按钮仍能返回地图，系统返回键也可关闭研究页。

完整回归使用 Manufactury、Mailroom 和 CTM 的真实研究定义，执行桌面画布的宽窄屏边界计算和价格读取路径。模组优先级、已有研究覆盖和编号保持由原生加载回归检查。样本来源与覆盖范围见 [模组兼容性记录](mod-compatibility.md)。

「新方案」左侧条目会将拖动事件传给原生滚动容器，避免新增方案超出视口后无法访问。条目按钮和未解锁提示仍沿用原生逻辑；`verify_native_program_scroll.py` 检查工厂调用、输入传递及临时引用释放。

本地 Manufactury 4.0 样本还有两处引用笔误：补助父名称 `Grant_M4_Cotton_Production` 应为 `Grant_M4_CottonProduction`，作物回调中的任务名 `M4_RemoveStruckGardenPlant` 应为 `M4_RemoveStruckCottonPlant`。可生成单独的修正版，保留原 ZIP 和所有贴图：

```text
python game/tools/build_manufactury_update.py fixtures/mods/mods_Manufactury_4_0.zip build/mods_Manufactury_4_0_compatible.zip
```

`sprites.png` 高度不必是 32 的倍数。打包器把占位矩形补齐到整格，并按原生 Blit 的底边对齐方式放置 PNG；顶部的空行参与精灵坐标。例如劳动者的 300 像素图集占 320 像素高，顶部保留 20 像素，避免截断头部或取到相邻变体。

模组精灵和覆盖图集仍使用 RGBA4444，但 RGB 采用 8×8 有序抖动量化，减少渐变和低对比纹理被压成大色块。三个颜色通道使用同一阈值，灰色不会产生彩色噪点；透明度独立舍入，透明色键保持清空。已有的 17 倍数颜色精确保留，未被模组覆盖的原版像素不重新量化。`verify_native_quantization.py` 从实际 ARM Blit 入口检查平均颜色、灰阶层次、透明边缘和写入边界。

游戏读取顶点和片元着色器时，优先使用已启用模组中同路径的文件。例如 `data/shaders/gles/lightmap.vs` 和 `data/shaders/gles/lightmap.fs`。提供的着色器须符合移动版的 GLES 接口。

引擎按 `BEGIN`/`END` 嵌套解析 `data/materials.txt`。桌面版模组常在同一个 Sprite 里重复写 `BEGIN Sprite` 而不先闭合，导致其后的对象定义全部变成该 Sprite 的子项而被丢弃——2010s 中国风监狱模组就是这样。导入时会把重复声明合并成单个 Sprite 块并补上 `END`；已经装好的模组在下次打开模组页时也会被整理。只合并字段完全一致的重复声明，字段冲突时保持文件原样。修复结果先写入同目录临时文件，再原子替换材料文件。

导入模组或打开模组管理页时，管理器会从 `data/materials_dlc.txt` 读取使用移动版原有车辆、人员和调遣参数的简单 `Callout`，补入该模组安装目录的 `data/materials.txt`。基础文件已有的同名增援优先。桌面 `SpriteBank` 图标由移动版已有的单位预览代替。其他 DLC 定义仍保留在原文件中。例如，中国风监狱模组的武装警卫和训犬员增援符合这些条件，依赖 `EliteOps` 的增援则跳过。

`data/objects_d11_2.png`、`data/staffnames.txt` 和 `D11Logo.png`/`PDXLogo.png` 属于尚未接入的桌面版或 DLC 内容。`data/materials.txt`、`data/objects.png`、`data/people.png`、`data/special-entities.png`、`data/sprites.png`、`data/PAlogo.png`、`data/effects.bmp`、`data/sounds.txt` 和语言目录会按前面各节的方式应用。

位图字体按模组优先级查找。同一模组提供同名字体的 FNT 和 BMP 时，先尝试 FNT。FNT 引用的字形图片应与字体文件一同放入模组。没有可用的模组字体时，读取游戏自带的字体。

与 Android v49 原版布局一致的 2048×2048 `data/objects.png`、`data/people.png` 和 `data/special-entities.png` 会应用到对应的合成图区域。每层只覆盖相对原版 PNG 有变化的像素；原图的其余 RGBA4444 像素保留。

与原版布局一致的 512×512 `data/effects.bmp` 会覆盖移动版特效图集，保留未修改像素和特效帧的位置。

只有 `data/language/manifest.txt` 的语言包也能导入。管理器会从语言清单生成供游戏扫描的根清单，并保留原语言目录。

游戏内可在「设置 → 语言」选择「简体中文」。APK 提供语言入口，翻译和字库来自 v49 OBB。构建检查会验证语言入口、三份简体中文翻译表和菜单字形。

## 游戏内置 OBB 服务

构建为游戏增加了签名权限和独立 OBB 服务。PATools 客户端可使用该服务读取、安装和恢复游戏 OBB。游戏构建所需的 AIDL 已包含在 [obb-bridge/aidl](obb-bridge/aidl/)。

客户端与游戏必须使用相同签名才能调用该服务。小米 HyperOS 上若系统阻止绑定服务，可在后台自启动设置里允许监狱建筑师。

服务组件为 `com.paradoxplaza.prisonarchitect.mod/com.paradoxplaza.prisonarchitect.patools.ObbBridgeService`，所需签名权限为 `com.paradoxplaza.prisonarchitect.mod.permission.PATOOLS_OBB`。
