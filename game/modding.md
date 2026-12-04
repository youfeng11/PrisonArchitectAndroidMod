# 模组开发说明

本项目扩展 Android v49 引擎的模组加载。以下为已接入的文件与行为，具体模组的验证结果见[兼容性记录](mod-compatibility.md)。

## 安装与优先级

模组通常包含根目录 `manifest.txt` 和 `data/`。也支持只有 `data/language/manifest.txt` 的语言包，管理器会补充供游戏扫描的根清单。

已启用模组按管理器列表从上到下排列，上方覆盖下方。同名模组确认覆盖后保留启用状态和顺序。

## 定义与脚本

- `data/materials.txt` 使用原生 `BEGIN` / `END` 嵌套格式。
- `data/events.txt`、`data/jobs.txt`、`data/prefabs.txt` 支持新增定义。同名定义覆盖时保留已有编号。
- `data/prefabs_dlc.txt` 在同一模组的 `prefabs.txt` 之后读取；文件能被读取不代表对应 DLC 系统可用。
- 加工配方可放在 `data/production.txt` 或独立的 `data/processors.txt`，均使用 `BEGIN Processor`。同一模组先读 `production.txt`，模组之间按优先级从低到高读取。
- `Processor` 中的 `Worker` 字段指定可操作配方的角色；`ProductionRule` 的同名字段没有对应加载接口。

新增对象声明 `Properties Entity`、`Properties Staff` 和 `Properties DefaultBehaviour` 时，可使用移动版 Worker 的找工作、执行任务及闲置行为。`HangOutRoom` 按房间名称解析；`StaffNeeds` 接入疲劳与休息逻辑。声明 `Properties Scripted` 的对象由脚本控制。

Lua 提供 `Object.CancelJob(object, jobName)`，按完整对象编号和任务名取消自定义任务。对象参数也可使用全局名称，省略时使用当前对象。

## 图像与字体

- 支持 `data/sprites.png`、`objects.png`、`people.png`、`special-entities.png`、`PAlogo.png` 和 `effects.bmp`。
- `sprites.png` 的高度不必是 32 的倍数。打包器补齐到整格并按底边对齐，顶部补齐部分参与坐标计算。
- 与 v49 原版布局一致的 2048×2048 对象、人物和特殊实体整图应用到对应合成图区域；仅覆盖相对原版发生变化的像素。
- 与原版布局一致的 512×512 `effects.bmp` 覆盖特效图集，保留帧位置。
- 模组图片使用 RGBA4444，RGB 采用有序抖动量化，透明度独立舍入；未被覆盖的原版像素保留原值。
- 位图字体按模组优先级查找，同名 FNT 优先于 BMP。FNT 引用的图片需随字体提供。
- 模组可覆盖 `data/shaders/gles/` 下的同路径着色器，文件须符合移动版 GLES 接口。

语言目录与 `data/sounds.txt` 按模组优先级加载。简体中文入口使用游戏 OBB 提供的翻译与字库。

## DLC 与前置模组

从工坊安装时，管理器读取 Steam 页面声明的所需 DLC 和前置模组，并保存到本地安装记录。前置模组不会自动安装。

根清单可使用本管理器的可选字段，例如：

```text
RequiredDLC "Going Green; Island Bound"
```

本地导入也会检查说明中的常见依赖声明，以及 `materials_dlc.txt`、`objects_d11_2.png`、`prefabs_dlc.txt` 等文件。仅发现相关文件时提示“可能依赖 DLC”。

`materials_dlc.txt` 中只使用移动版已有车辆、人员和调遣参数的简单 `Callout` 会补入安装目录的 `materials.txt`。基础文件已有的同名增援优先。其他 DLC 定义保留在原文件中。

`objects_d11_2.png`、`staffnames.txt`、`D11Logo.png` 和 `PDXLogo.png` 等桌面内容尚未接入。

## 独立修正版

模组自身的错误以独立补丁或修正版处理，不按模组名称或编号改变运行时行为。

[Ozone SWAT 便携修正补丁](mod-patches/ozone-swat-portable.patch)将固定装备编号改为按名称选择。

Manufactury 4.0 的引用笔误可通过以下命令生成独立修正版，原 ZIP 保留：

```text
python game/tools/build_manufactury_update.py fixtures/mods/mods_Manufactury_4_0.zip build/mods_Manufactury_4_0_compatible.zip
```
