# OplusShortcutNoAnim (快捷方式无动画)

基于 `libxposed:api:102.0.0` 的 Xposed 模块，用于屏蔽一加 / ColorOS 系统桌面（`OplusLauncher` / `com.android.launcher`）在点击桌面快捷方式时的图标放大与闪屏过渡动画。

## 实现原理

通过 `Application.onCreate()` 延迟获取 `com.android.common.LauncherApplication` 的 `ClassLoader` 后，对以下桌面链路进行 Hook：

1. `com.android.launcher.Launcher.startActivitySafely(View, Intent, ItemInfo)`：识别 `WorkspaceItemInfo` 且 `itemType` 为 `1`（传统快捷方式）或 `6`（Deep Shortcut）的启动请求，置位 `ThreadLocal` 标记（不误伤 `itemType == 0` 的普通 App 图标）。
2. `com.android.launcher3.BaseQuickstepLauncher.getActivityLaunchOptions(View, ItemInfo, Bundle)`：命中标记时替换为 `ActivityOptions.makeCustomAnimation(ctx, 0, 0)`，绕开 `RemoteAnimationAdapter` / `RemoteTransition` 图标放大过渡。
3. `com.android.launcher3.anim.engine.factory.AppLaunchAnimRunner.preLoadIcon(View)`：命中标记时短路跳过图标表面预加载。
4. `startAppOrShortcutWithExecutor`、`Activity.startActivity(Intent, Bundle)` 与 `LauncherApps.startShortcut(...)`：剥离 `android:activity.mZoomLaunchFlags` 与 `android.activity.splashScreenStyle`，并注入无动画选项。

## 本地离线构建与安装

```bash
# 离线编译 Release APK 并校验签名与 Xposed 元数据
make all

# 安装到已连接的 ADB 设备
make install
```

## 使用方式

1. 安装 `app/build/outputs/apk/release/app-release.apk`。
2. 在 LSPosed 管理器中启用 **快捷方式无动画**，确认作用域勾选「系统桌面」（`com.android.launcher`）。
3. 重启系统桌面生效：`adb shell am force-stop com.android.launcher`。
