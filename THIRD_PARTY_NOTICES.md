# 第三方声明

## Google Material Symbols

`android/mod-manager/src/main/res/drawable/ms_*.xml` 使用 Google Material Symbols Outlined 的 24px 图标，采用 Apache License 2.0。Android VectorDrawable 文件保留了来源声明。

- [上游项目](https://github.com/google/material-design-icons)
- [随本项目提供的许可证文本](licenses/Material-Symbols-Apache-2.0.txt)

## GitHub Octicons

模组页的 GitHub 按钮使用 [Octicons 的 mark-github-24](https://github.com/primer/octicons/blob/v19.22.0/icons/mark-github-24.svg)，采用 [MIT 许可证](licenses/Octicons-MIT.txt)。

## Gradle Wrapper

根目录的 Gradle Wrapper 脚本及 JAR 来自 Gradle 9.6.0，随附 [许可证](licenses/Gradle-LICENSE.txt) 和 [NOTICE](licenses/Gradle-NOTICE.txt)。分发包校验值固定在 Wrapper 配置中。

## 构建依赖

Material 3 语义节点兼容修复使用 [ASM](https://asm.ow2.io/) 在构建期处理字节码，采用 BSD-3-Clause 许可证；该工具库不打包进游戏。

原生签名校验库中的 `game/signature-guard/sha256/sha256.c` 和 `sha256.h` 来自 Brad Conte 的 [crypto-algorithms](https://github.com/B-Con/crypto-algorithms)。上游将代码声明为公有领域（public domain），源文件保留作者和免责声明；仅用于计算公开文件与证书的 SHA-256。

工坊依赖区域通过 [jsoup](https://jsoup.org/) 解析，采用 MIT 许可证。

工坊下载使用 [OkHttp 和 DNS over HTTPS 模块](https://github.com/square/okhttp)（Apache-2.0）。备用 DNS 服务地址参考 [Watt Toolkit 的解析器预设](https://github.com/BeyondDimension/SteamTools/blob/8a4a2b32831b8e16c0d6f4ca83fafb344d955669/src/BD.WTTS.Client.Plugins.Accelerator.ReverseProxy/Services/Net/IDnsAnalysisService.Constants.cs)。

模组导入使用 [libarchive-android](https://github.com/zhanghai/libarchive-android)（Apache-2.0）及其中的 [libarchive 和解码库](https://github.com/zhanghai/libarchive-android#libarchive-android)。

Gradle、Android 工具链、AndroidX、smali 以及 Python 测试依赖由各自渠道获取，并适用各自的许可证。版本和依赖项见 [构建说明](game/README.md)、Compose 的构建文件及 [requirements.txt](requirements.txt)。
