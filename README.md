# SendspinDroid 简体中文版（非官方）

本仓库是 [chrisuthe/SendspinDroid](https://github.com/chrisuthe/SendspinDroid) 的简体中文本地化衍生项目，与上游官方没有隶属关系，也不是官方发行渠道。

- 上游基线：`v2.0.1`，提交 `67b9dac07c052ae319d5b22b01f235ab0ab0c7e3`。
- 原作者及贡献者版权保留，项目按 [MIT License](LICENSE) 分发；原始说明见 [README.upstream.md](README.upstream.md)。
- 本仓库初始化默认分支仅包含说明与许可证；完整源码和构建工作流在 `build/zh-cloud-20030` 分支。后续构建请查看对应的新构建分支。
- 版本：`2.0.1-zh.4` / `20030`，包名 `com.sendspindroid`，minSdk 26、targetSdk 36。API 28 位于声明支持范围内，但未经实机测试。

## 翻译范围

`values-zh-rCN/strings.xml` 包含 311 条简体中文资源，覆盖首次引导、设置、配对、连接向导、服务器列表、播放状态、无障碍提示、统计与 Android Auto 浏览树。287 条原有资源全部翻译，另提取 24 条显示文本；保留品牌、编解码器名、地址示例、单位、日志、协议值、服务器诊断原文和用户内容。系统语言为简体中文时自动选用中文资源。

Kotlin 变更限于显示层资源引用和车载标签传递，不修改音频、网络、配对协议或连接实现。版本名按上游既有行为随握手上报。

## 构建

使用 Java 21、Android SDK Platform 36/37、Build Tools 36.0.0 和上游 Gradle Wrapper 9.4.1：

```sh
python3 validate-localization.py
cd android
chmod +x gradlew
./gradlew :app:assembleDebug --no-daemon --max-workers=2
```

唯一工作流 `.github/workflows/zh-build.yml` 仅在构建分支 push 或手动触发时运行，使用标准 GitHub-hosted Ubuntu runner，权限仅 `contents: read`，上传 APK、SHA256、签名与包信息验证结果到 Actions Artifact，不创建 Release、不推送 tag、不部署设备。Artifacts 保留 30 天。

## 签名与安装限制

本项目使用独立的持久调试签名密钥，私钥只存于维护者本地私有目录和仓库 Actions Secret `ZH_DEBUG_KEYSTORE_BASE64`，绝不提交或上传为 artifact。构建只在 runner 临时目录解码，结束即删除；若缺少该 Secret，构建直接失败而不是退回临时签名。调试密钥默认 Android 调试口令不是安全凭据；私钥文件本身才需要保密。此 APK 是可调试测试版本，不是正式生产发行版。

签名不同于官方 APK，通常不能覆盖已安装官方版本；versionCode 增加不会绕过签名校验。本项目不会自动卸载、安装或改变设备。后续更新需要继续使用同一私钥；丢失私钥将无法覆盖同签名旧版。

源码/静态 APK 检查不等于设备兼容性测试；ARM32/API28 的最终运行效果仍需在相应设备另行验证。
