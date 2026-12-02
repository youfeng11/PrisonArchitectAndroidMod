# 模组兼容性记录

## 适配原则

修复移动版已有机制的加载、索引、Lua 接口和界面数据绑定。运行时代码不按模组名称、FileID 或专用对象名选择行为；不通过改写某个模组的 Lua 来伪造兼容。

模组自身的错误单独记录。依赖桌面版特有操作、缺失的 DLC 系统或作者尚未完成的功能，不承诺完整运行。本轮不使用仓库中已有的模组专用修正版生成脚本。

## 2026-12-02 上游样本

原包来自作者或维护者的公开 GitHub 仓库，保存于被 Git 忽略的 `fixtures/mods/`。下载位置及规定文件名见 [样本说明](../fixtures/mods/README.md)。本轮按用户要求进行离线验证。

| 原始模组 | 来源 | 离线覆盖 | 当前边界 |
| --- | --- | --- | --- |
| Carpentry Mod v2.0 | [originalfoo/PA-CarpentryMod](https://github.com/originalfoo/PA-CarpentryMod) | 导入、原始 Lua 保留、原生图集打包和方向帧 | `Foreman.lua` 木材分支将 `logs`、`convertLogs` 写在本应处理木材的位置，后续 `wood`、`convertWood` 不会按预期更新。原包问题保留，不能据此宣称完整业务流程可用 |
| Mailroom Mod | [saintsasius/MailRoom](https://github.com/saintsasius/MailRoom) | 导入、原始 Lua 保留、图集、`PrisonMail` 研究显示与编号 | 邮件生成、搬运、加工、囚犯使用及需求变化尚未在真实世界状态下运行验证 |
| CTM 4.8 | [Dubpubber/The-Creative-Grant-Mod](https://github.com/Dubpubber/The-Creative-Grant-Mod) | 导入、原始 Lua 保留、图集、有效命名的已有研究价格覆盖 | 原包含空研究块；部分脚本自己注明未完成。涉及桌面头像操作或上游缺陷的功能未纳入完整支持 |
| Auto Staff Replacement 1.7.0 | [Johnende/prison-architect-auto-staff-replacement-mod](https://github.com/Johnende/prison-architect-auto-staff-replacement-mod) | 导入、原始 Lua 保留、基础对象 API 与脚本调用方式核对 | 真实员工死亡、唯一编号跟踪和替补生成流程未作实机验证。作者说明启用后需重新雇用 Chief，且辞退员工也可能触发补员 |

“导入通过”不等同于“全部内容生效”。图集回归执行 APK 内的实际 ARM 打包和坐标代码；研究回归执行实际 ARM 界面补充代码，并向其提供解析后的研究记录。它们不替代完整游戏的 Lua、AI、工作调度和存档流程测试。

## 本轮通用修复

### 对象编号与任务取消

原适配层把 `ObjectId` 的索引和唯一编号顺序写反。旧测试按同样顺序构造目标，未能发现错误。现在由 APK 自带的 `ObjectId(index, unique)` 构造函数生成回归目标，再检查取消结果。

匹配同时比较对象索引、唯一编号、自定义任务类型与任务名。交换编号、其他对象、其他名字及普通建造任务不会被误取消。此修复适用于所有调用 `Object.CancelJob` 的脚本。

### 原有研究的价格显示

移动版页面原先直接使用固定 JSON 的价格，覆盖已有研究费用的模组可能出现显示与有效定义不一致。现在按稳定研究编号同步有效费用，新增节点继续沿用现有排布。回归覆盖没有新增节点时的覆盖、有新增节点时的覆盖，以及原版价格、位置、编号和其他元数据的保持。

## 重现离线检查

准备原 APK、OBB、原始样本和本地签名配置后：

```powershell
./gradlew.bat buildGame
./gradlew.bat checkGame "-Pgame.checks=full"
```

完整回归会检验原始脚本保留、图集、研究、任务取消及既有兼容能力。后续实机验收应使用独立测试监狱，分别验证功能、模组顺序、保存与重新加载；目前不将这些未执行的步骤标为通过。

本轮构建及上述完整回归已通过，共 19 项检查。其中导入检查覆盖原有九个样本和新增四个上游原包，并逐字节核对导入后的 Lua；新增三个图集组合打包为 4096×4384，检查了 15 个方向帧坐标且原版 RGBA4444 像素保持不变。研究测试覆盖 Mailroom 的一个新增节点、Manufactury 的两个新增节点，以及 CTM 对已有命名研究费用的覆盖。

两个修复均先由加强后的测试在旧 APK 上复现失败，再在修复 APK 上通过。任务取消测试直接调用 v49 原生对象编号构造函数，避免仅检查适配层自定义数据布局；研究价格测试比较生成的页面 JSON 与当前研究记录，同时检查位置、编号和其他元数据。
