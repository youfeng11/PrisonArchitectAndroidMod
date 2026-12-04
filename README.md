# Prison Architect Android Mod

为《监狱建筑师》Android 版添加模组支持与模组管理器，基于原版 2.0.9（v49）。

## 功能

- 在应用内浏览、搜索和安装 Steam 创意工坊模组。
- 导入本地模组，支持 ZIP、RAR、7z、TAR 等压缩格式及 `.mod` 后缀。
- 启用、停用、删除模组，长按拖动调整加载顺序；上方模组优先。
- 查看模组说明、图片、前置模组和 DLC 需求。
- 加载模组贴图、语言、音效、Lua 脚本与新增定义，扩展精灵索引。
- 使用可拖动的研究树查看新增研究。

## 下载与使用

从 [Releases](https://github.com/youfeng11/PrisonArchitectAndroidMod/releases) 下载并安装 `PrisonArchitect.apk`。

打开「PA 模组管理」，在创意工坊中安装模组，或点「导入模组」选择本地文件。启用并调整顺序后，点击底部按钮进入游戏；模组变更在游戏重新启动后生效。

安装包包含游戏所需的 OBB。设备需要支持 ARMv7（32 位）应用，或提供相应的系统兼容模式。

电脑版模组的兼容程度取决于所用功能，详见[模组兼容性记录](game/mod-compatibility.md)。前置模组需自行安装，DLC 需求提示不代表移动版具备对应 DLC 功能。

## 从源码构建

准备原版 APK、OBB 和本地签名配置后，在项目根目录执行：

```powershell
./gradlew.bat buildGame
```

输出文件为 `build/PrisonArchitect.apk`。环境配置、签名和开发入口见[开发说明](game/README.md)，模组文件支持范围见[模组开发说明](game/modding.md)。

## 许可证

项目自有源码采用 [GPL-3.0-or-later](LICENSE)，第三方组件见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。原版游戏资源与第三方模组适用各自的授权。本项目为社区项目。
