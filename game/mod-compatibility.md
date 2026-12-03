# 模组兼容性记录

## 适配原则

修复移动版已有机制的加载、索引、Lua 接口和界面数据绑定。运行时代码不按模组名称、FileID 或专用对象名选择行为；不通过改写某个模组的 Lua 来伪造兼容。

模组自身的错误单独记录。依赖桌面版特有操作、缺失的 DLC 系统或作者尚未完成的功能，不承诺完整运行。

## Ozone’s SWAT Teams v0.19_beta

[Steam 原包](https://steamcommunity.com/sharedfiles/filedetails/?id=3580630559) 提供独立 SWAT 增援。作者同时列出 Ozone’s Fixes & Qol All-In-One 为依赖，并要求 SWAT 位于其上方。本轮单独验证 SWAT 原包及用户同意制作的便携修正版。

现有 v49 兼容层可以导入原包、加载新增增援和角色，原生图集检查通过 40 个方向帧坐标。25060RK16C 的独立空监狱能呼叫价值 2300 的 SWAT 增援，生成车辆和四名队员，并接受队员移动指令。

原包的 RiotGuard 脚本使用桌面装备数字编号。便携修正版将其改为 Shotgun、AssaultRifle、Tazer、Baton 和 StunBaton 名称，并让机枪手直接使用 MachineGun，移除遍历装备编号的初始化。v49 Lua 测试覆盖固定装备选择、战斗换枪、队长电击枪费用和防暴盾变体；使用模拟载员执行原始 Limo.lua，得到三名步枪手、一名霰弹枪手以及第 4 号车载槽位中的机枪手编号。模拟载员检查尚不能证明真实战斗流程。

修正版还删除材料文件的整行注释，解决移动版解析这些行时报告的 Unexpected EOL 错误。PNG、音效和其余 Lua 保留原始字节，清单版本标为 v0.19_beta-portable1。该包已在测试机导入并重新加载，完整战斗、机枪射击、催泪瓦斯和作者要求的依赖组合尚未实测。

这次按用户确认提供独立便携修正版，补丁见 [ozone-swat-portable.patch](mod-patches/ozone-swat-portable.patch)。补丁应用于将 CRCRLF/CRLF 统一为 LF 后的原包文本文件。原压缩包、图像和音效只保存在本地样本与构建输出中。

## AllInOne2025 V3.0.0

[中文豪华版2025 原包](https://steamcommunity.com/sharedfiles/filedetails/?id=3151283978) 的 `sprites.png` 为 1920×1920。以 8192 为纹理尺寸上限运行 v49 原生打包器，结果为 4096×6016；177 个不同的方向帧坐标通过检查。`RotateType 6` 的帧计算会调用 Android 的 `acosf` 和 `fmodf`，离线验证器需提供这两个函数。

需求气泡图为 2688×256，每行有 21 格。按 v49 原版精灵表定位时，已命名的 16 项需求都在第一行。原包第一行的可见图案与游戏原图相同，第二行的四个图案没有随包提供名称映射。读取多行图片只影响现有需求的显示，不会注册新的需求类型。

原包的 42 份 Lua 均通过 v49 Lua 编译。用模拟的附近囚犯执行原始 `Cctv.lua` 的 `Update`，在摄像头触发且已启用保护分拣时，脚本将告密者的类别设为 4 并增加计数，保留普通囚犯的类别。真实监狱中的摄像头触发、对象属性读写和帮派分区仍待验证。

## 2026-12-03 Steam 创意工坊样本

六个原包均通过导入，包中的 Lua 脚本在安装后与原文件逐字节一致。以下结果来自 v49 游戏代码的离线检查。

| 原包 | 离线结果 |
| --- | --- |
| [Grants Mod](https://steamcommunity.com/sharedfiles/filedetails/?id=208612813) | 游戏 Lua 虚拟机执行原脚本，记录到 69 次补助注册。与 AGC 同时启用时，列表靠上的模组决定同名补助的预付款。 |
| [AGC Grants+](https://steamcommunity.com/sharedfiles/filedetails/?id=1916494892) | 记录到 65 次注册。AGC 置顶时，洗衣房补助 `Grant_laundromat` 的预付款为 3000；将 Grants Mod 移到上方后为 1000。 |
| [Extra Starting money](https://steamcommunity.com/sharedfiles/filedetails/?id=361351693) | 记录到 2 次注册。免费资金补助的预付款为 0，建成储藏室后的奖励配置为 70000。实际结算需在监狱内验证。 |
| [Functional Objects](https://steamcommunity.com/sharedfiles/filedetails/?id=484009454) | 书架和沙发的 8 条需求配置所用字段、对象与需求名称均能在 v49 中找到。囚犯寻路、使用家具和需求变化仍需在监狱内验证。 |
| [Expanded Quick Build](https://steamcommunity.com/sharedfiles/filedetails/?id=642989893) | 两份预制清单共 21 个模板。10 个模板仅使用读取器支持的子块且对象和房间引用可匹配。其余 11 个涉及未读取的 Material、Zone 或缺失的定义，照搬到手机版会丢失内容。未验证实际放置。 |
| [Better Clock Mod + Skip Hour](https://steamcommunity.com/sharedfiles/filedetails/?id=535446957) | 加速和跳过一小时按钮定义在桌面版时钟布局中。手机版使用独立的 TimeControls 布局，导入原包后，这些按钮没有接入移动界面。 |

旧版按低优先级先注册补助，而游戏会保留首个同名定义。修复后，模组按管理页从上到下注册，原版排在最后。通过实际 ARM 调用点检查了顺序，并交换两个原包的优先级核对预付款。三个原脚本共发出 136 次注册，原生注册函数按名称去重后保留 128 项。该检查覆盖注册阶段，未模拟目标推进或奖励发放。

## 2026-12-02 上游样本

原包来自作者或维护者的公开 GitHub 仓库，保存于被 Git 忽略的 `fixtures/mods/`。下载位置及规定文件名见 [样本说明](../fixtures/mods/README.md)。本轮按用户要求进行离线验证。

| 原始模组 | 来源 | 离线覆盖 | 当前边界 |
| --- | --- | --- | --- |
| Carpentry Mod v2.0 | [originalfoo/PA-CarpentryMod](https://github.com/originalfoo/PA-CarpentryMod) | 导入、原始 Lua 保留、原生图集打包和方向帧 | `Foreman.lua` 木材分支将 `logs`、`convertLogs` 写在本应处理木材的位置，后续 `wood`、`convertWood` 不会按预期更新。原包问题保留，不能据此宣称完整业务流程可用 |
| Mailroom Mod | [saintsasius/MailRoom](https://github.com/saintsasius/MailRoom) | 导入、原始 Lua 保留、图集、`PrisonMail` 的画布坐标与费用 | 邮件生成、搬运、加工、囚犯使用及需求变化尚未在真实世界状态下运行验证 |
| CTM 4.8 | [Dubpubber/The-Creative-Grant-Mod](https://github.com/Dubpubber/The-Creative-Grant-Mod) | 导入、原始 Lua 保留、图集、已命名研究的有效费用读取 | 原包含空研究块；部分脚本自己注明未完成。涉及桌面头像操作或上游缺陷的功能未纳入完整支持 |
| Auto Staff Replacement 1.7.0 | [Johnende/prison-architect-auto-staff-replacement-mod](https://github.com/Johnende/prison-architect-auto-staff-replacement-mod) | 导入、原始 Lua 保留、基础对象 API 与脚本调用方式核对 | 真实员工死亡、唯一编号跟踪和替补生成流程未作实机验证。作者说明启用后需重新雇用 Chief，且辞退员工也可能触发补员 |

“导入通过”不等同于“全部内容生效”。图集回归执行 APK 内的实际 ARM 打包和坐标代码；研究回归向 APK 中的 ARM 代码提供从样本解析的研究记录，检查桌面画布的边界和价格读取。它们不替代完整游戏的 Lua、AI、工作调度和存档流程测试。

## 本轮通用修复

### 对象编号与任务取消

原适配层把 `ObjectId` 的索引和唯一编号顺序写反。旧测试按同样顺序构造目标，未能发现错误。现在由 APK 自带的 `ObjectId(index, unique)` 构造函数生成回归目标，再检查取消结果。

匹配同时比较对象索引、唯一编号、自定义任务类型与任务名。交换编号、其他对象、其他名字及普通建造任务不会被误取消。此修复适用于所有调用 `Object.CancelJob` 的脚本。

### 原有研究的价格显示

桌面研究窗口按有效定义读取研究费用。原生合并回归验证同名覆盖沿用已有编号并更新费用和前置条件，桌面回归使用 CTM 的已命名研究记录验证价格格式化时传入的金额。

## 重现离线检查

准备原 APK、OBB、原始样本和本地签名配置后：

```powershell
./gradlew.bat buildGame
./gradlew.bat checkGame "-Pgame.checks=full"
```

完整回归会检验原始脚本保留、图集、研究、任务取消及既有兼容能力。后续实机验收应使用独立测试监狱，分别验证功能、模组顺序、保存与重新加载；目前不将这些未执行的步骤标为通过。

导入检查逐字节核对导入后的 Lua。图集回归核对精灵方向帧的坐标及未被覆盖的原版像素，研究回归使用 Mailroom 的一个新增节点、Manufactury 的两个新增节点和 CTM 覆盖的研究。
