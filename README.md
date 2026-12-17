# OplusShortcutNoAnim（快捷方式无动画）

基于 [libxposed](https://repo.maven.apache.org/maven2/io/github/libxposed/) API 102 的 Xposed 模块，用于屏蔽一加 / ColorOS 系统桌面（`OplusLauncher` / `com.android.launcher`）点击桌面快捷方式时的图标放大与闪屏过渡动画，同时保留普通应用图标的正常启动动画。

[![Xposed Modules Repo Downloads](https://img.shields.io/github/downloads/Xposed-Modules-Repo/com.zhangnew.oplusshortcutnoanim/total?logo=android&label=Xposed%20Modules%20Repo%20Downloads&color=F48FB1)](https://github.com/Xposed-Modules-Repo/com.zhangnew.oplusshortcutnoanim)
[![Source Code Repo Downloads](https://img.shields.io/github/downloads/zhangnew/OplusShortcutNoAnim/total?logo=android&label=Source%20Code%20Repo%20Downloads&color=F48FB1)](https://github.com/zhangnew/OplusShortcutNoAnim)

## 功能特点

- **精准识别快捷方式**：仅对桌面快捷方式（`WorkspaceItemInfo` 且 `itemType` 为 `1` 传统快捷方式或 `6` Deep Shortcut）生效，例如 Tasker 快捷方式、微信/支付宝扫一扫、浏览器桌面书签等；
- **不影响正常应用**：普通桌面图标（`itemType == 0`）仍保留 ColorOS 原生启动缩放动画；
- **兼容异步启动**：处理了 `OplusLauncher` 内部 `startAppOrShortcutWithExecutor` 的异步调度，确保无动画参数稳定生效。

## 适用环境

- **系统桌面**：一加 / ColorOS 系统桌面（`com.android.launcher`，已于 ColorOS 17 / `OplusLauncher 17.6.3` 验证）
- **Android 版本**：Android 8.0+（`minSdk 26`）
- **Xposed 框架**：LSPosed（支持 Modern Xposed API 102）

## 使用方法

1. 从 [Releases](https://github.com/zhangnew/OplusShortcutNoAnim/releases) 或 [LSPosed Repo](https://modules.lsposed.org/module/com.zhangnew.oplusshortcutnoanim) 下载并安装 APK。
2. 打开 **LSPosed 管理器 → 模块**，启用「**快捷方式无动画**」，确认作用域已勾选「系统桌面」（`com.android.launcher`）。
3. 强停并重启系统桌面使模块生效（或重启手机）：
   ```bash
   adb shell am force-stop com.android.launcher
   ```

## 实现原理

通过 `Application.onCreate()` 延迟获取 `com.android.common.LauncherApplication` 的 `ClassLoader` 后，对 `OplusLauncher` 启动链路进行如下拦截：

1. `com.android.launcher.Launcher.startActivitySafely(View, Intent, ItemInfo)`：识别 `WorkspaceItemInfo` 快捷方式启动并置位 `ThreadLocal` 标记（保留 `view` 非空以绕过桌面空指针拦截）。
2. `com.android.launcher3.BaseQuickstepLauncher.getActivityLaunchOptions(View, ItemInfo, Bundle)`：替换为 `ActivityOptions.makeCustomAnimation(ctx, 0, 0)`，绕开 `RemoteAnimationAdapter` / `RemoteTransition` 图标放大过渡。
3. `com.android.launcher3.anim.engine.factory.AppLaunchAnimRunner.preLoadIcon(View)`：命中标记时短路跳过图标表面预加载。
4. `startAppOrShortcutWithExecutor`、`Activity.startActivity(Intent, Bundle)` 与 `LauncherApps.startShortcut(...)`：剥离 `android:activity.mZoomLaunchFlags` 与 `android.activity.splashScreenStyle`，并注入无动画选项。

## 本地构建

```bash
# 编译 Release APK 并校验签名与 Xposed 元数据
make all

# 安装到已连接的 ADB 设备
make install
```

## 更新日志

### 2026.12.17（1.0.1）更新应用图标与 Fastlane 元数据
- 替换专属矢量应用图标（`ic_launcher.xml`），移除原复用图标。
- 新增 `fastlane/metadata/android/en-US/` 商店元数据及 `512x512` `icon.png`，支持 F-Droid、IzzyOnDroid、Komi Store 等第三方商店识别图标与简介。

### 2026.12.17（1.0.0）首次发布
- 基于 `libxposed:api:102.0.0` 实现对 ColorOS / 一加桌面（`OplusLauncher`）快捷方式启动动画的通用屏蔽，不影响普通应用图标启动动画。
