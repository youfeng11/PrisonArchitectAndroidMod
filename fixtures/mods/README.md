# 本地模组回归样本

完整兼容性回归从本目录读取以下 ZIP。用你有权使用的副本，文件名保持一致。归档中的版本差异可能影响基于内容的断言。

- `mods_Office_Chair.zip`
- `mods_Additional_Guard_Sprites.zip`
- `mods_Additional_Staff_Sprites.zip`
- `mods_2010s_Chinese_style_Prison_Mod.zip`
- `mods_clearer_needs_icons.zip`
- `batman-callout.zip`
- `super-grants.zip`
- `log-export-fix.zip`
- `劳动者mod.zip`（Workshop Laborers，FileID F2129789082）
- `mods_Manufactury_4_0.zip`（Manufactury 4.0 棉花种植园）
- `PA-CarpentryMod-upstream.zip`（Carpentry Mod v2.0，[上游原包](https://codeload.github.com/originalfoo/PA-CarpentryMod/zip/refs/heads/master)）
- `MailRoom-upstream.zip`（Mailroom Mod，[上游原包](https://codeload.github.com/saintsasius/MailRoom/zip/refs/heads/master)）
- `The-Creative-Grant-Mod-upstream.zip`（CTM 4.8，[上游原包](https://codeload.github.com/Dubpubber/The-Creative-Grant-Mod/zip/refs/heads/master)）
- `prison-architect-auto-staff-replacement-mod-upstream.zip`（Auto Staff Replacement 1.7.0，[上游原包](https://codeload.github.com/Johnende/prison-architect-auto-staff-replacement-mod/zip/refs/heads/main)）

上游原包按上述文件名保存，不重新打包或修改 Lua。完整回归检查导入后的 Lua 与原包逐字节一致；样本 ZIP 继续由 Git 忽略。上游后续版本需要重新验收，不能只凭文件名判定兼容。各样本的验证范围和限制见 [兼容性记录](../../game/mod-compatibility.md)。

没有这些样本时，可运行 `./gradlew.bat buildGame checkGame "-Pgame.checks=smoke"` 检查构建。

单独复测 Steam 原包时，将创意工坊原始下载保存为 `workshop-<创意工坊编号>.mod`。可用重复的 `--archive` 参数指定本次导入的样本。例如：

```powershell
./gradlew.bat verifyModStore --archive fixtures/mods/workshop-208612813.mod --archive fixtures/mods/workshop-1916494892.mod
```

`mods_2010s_Chinese_style_Prison_Mod.zip` 的 `data/materials.txt` 在同一个 Sprite 里重复写了四次 `BEGIN Sprite`。导入回归使用上游原包，检查重复声明是否合并、后续的 `ArmedGuard` 和 `Guard` 定义是否保留。`game/tools/build_chinese_style_update.py` 可单独生成带材料修复和中英文标语名称的 ZIP。
