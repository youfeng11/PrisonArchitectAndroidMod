# 原生启动校验

`guard.c` 在库构造阶段检查已安装的单 APK，失败时直接通过 `exit_group` 退出。`NativeGuard.kt` 生成证书与最终 APK 条目的摘要表，编译为 ARMv7 库，并将其作为游戏引擎的动态依赖打包。

新增依赖时，同时更新程序头的 `PT_DYNAMIC` 和节头中的动态表、字符串表地址及大小。Android 链接器从节头读取依赖，并核对动态表与程序头一致；仅修改程序头会产生加载失败。

校验支持本项目生成的非 ZIP64 APK，要求 v2 签名存在，并核对同时存在的 v3/v3.1 证书。运行时不信任 Java 签名对象；APK 签名的密码学验证由 Android 安装器完成。受保护内容包括全部 DEX、AndroidManifest.xml 和 libmain.so，读取时使用固定大小缓冲区。

编译时定义 `PA_GUARD_TEST` 可生成命令行检查器，参数是 APK 路径。返回值为 0（通过）、1（无法读取或 ZIP 无效）、2（签名块或证书不符）、3（受保护内容不符）。正式库不输出这些诊断。

`sha256/` 来自 Brad Conte 的 [crypto-algorithms](https://github.com/B-Con/crypto-algorithms)，采用上游声明的公有领域授权，保留原始作者信息及免责声明。
