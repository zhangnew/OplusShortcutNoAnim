package com.zhangnew.oplusshortcutnoanim;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.UserHandle;
import android.util.Log;
import android.view.View;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * Xposed module entry that disables icon zoom and splash/flash transition
 * animations when launching shortcuts on OplusLauncher (ColorOS / OnePlus).
 */
public class XposedMain extends XposedModule {

    private static final String TAG = "OplusShortcutNoAnim";
    private static final String TARGET_PACKAGE = "com.android.launcher";
    private static final String LAUNCHER_APP_CLASS = "com.android.common.LauncherApplication";

    private static final int ITEM_TYPE_SHORTCUT = 1;
    private static final int ITEM_TYPE_DEEP_SHORTCUT = 6;

    private static final String KEY_SPLASH_SCREEN_STYLE = "android.activity.splashScreenStyle";
    private static final String KEY_ZOOM_LAUNCH_FLAGS = "android:activity.mZoomLaunchFlags";

    private static final ThreadLocal<Boolean> sInShortcutLaunch = new ThreadLocal<>();
    private static volatile boolean sHooksInstalled = false;

    private void logInfo(String msg) {
        log(Log.INFO, TAG, msg);
    }

    private void logErr(String msg, Throwable t) {
        log(Log.ERROR, TAG, msg, t);
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        if (!TARGET_PACKAGE.equals(param.getPackageName())) {
            return;
        }
        try {
            Method onCreate = Application.class.getDeclaredMethod("onCreate");
            hook(onCreate).intercept(chain -> {
                Object app = chain.getThisObject();
                if (app != null && LAUNCHER_APP_CLASS.equals(app.getClass().getName()) && !sHooksInstalled) {
                    sHooksInstalled = true;
                    installLauncherHooks(app.getClass().getClassLoader());
                }
                return chain.proceed();
            });
        } catch (Throwable t) {
            logErr("Failed to hook Application.onCreate", t);
        }
    }

    private void installLauncherHooks(ClassLoader cl) {
        hookStartActivitySafely(cl);
        hookGetActivityLaunchOptions(cl);
        hookPreLoadIcon(cl);
        hookStartAppOrShortcutWithExecutor(cl);
        hookStartCalls();
    }

    private void hookStartActivitySafely(ClassLoader cl) {
        try {
            Class<?> launcherCls = cl.loadClass("com.android.launcher.Launcher");
            Class<?> itemInfoCls = cl.loadClass("com.android.launcher3.model.data.ItemInfo");
            Class<?> workspaceItemCls = cl.loadClass("com.android.launcher3.model.data.WorkspaceItemInfo");
            Field itemTypeField = itemInfoCls.getField("itemType");

            Method m = launcherCls.getDeclaredMethod("startActivitySafely", View.class, Intent.class, itemInfoCls);
            m.setAccessible(true);

            hook(m).intercept(chain -> {
                Object itemInfo = chain.getArg(2);
                if (!isShortcutItem(itemInfo, workspaceItemCls, itemTypeField)) {
                    return chain.proceed();
                }
                Boolean prev = sInShortcutLaunch.get();
                sInShortcutLaunch.set(Boolean.TRUE);
                try {
                    return chain.proceed();
                } finally {
                    if (prev == null) {
                        sInShortcutLaunch.remove();
                    } else {
                        sInShortcutLaunch.set(prev);
                    }
                }
            });
            logInfo("Hooked Launcher.startActivitySafely");
        } catch (Throwable t) {
            logErr("Failed to hook startActivitySafely", t);
        }
    }

    private void hookGetActivityLaunchOptions(ClassLoader cl) {
        try {
            Class<?> baseQuickstepCls = cl.loadClass("com.android.launcher3.BaseQuickstepLauncher");
            Class<?> itemInfoCls = cl.loadClass("com.android.launcher3.model.data.ItemInfo");
            Class<?> wrapperCls = cl.loadClass("com.android.launcher3.util.ActivityOptionsWrapper");
            Constructor<?> wrapperCtor = wrapperCls.getDeclaredConstructors()[0];
            wrapperCtor.setAccessible(true);
            Class<?> callbackCls = wrapperCtor.getParameterTypes()[1];
            Constructor<?> callbackCtor = callbackCls.getDeclaredConstructor();
            callbackCtor.setAccessible(true);

            Method m = baseQuickstepCls.getDeclaredMethod("getActivityLaunchOptions", View.class, itemInfoCls, Bundle.class);
            m.setAccessible(true);

            hook(m).intercept(chain -> {
                if (!Boolean.TRUE.equals(sInShortcutLaunch.get())) {
                    return chain.proceed();
                }
                Object launcher = chain.getThisObject();
                ActivityOptions options = (launcher instanceof Context)
                        ? ActivityOptions.makeCustomAnimation((Context) launcher, 0, 0)
                        : ActivityOptions.makeBasic();
                Object onEndCallback = callbackCtor.newInstance();
                return wrapperCtor.newInstance(options, onEndCallback, null);
            });
            logInfo("Hooked BaseQuickstepLauncher.getActivityLaunchOptions");
        } catch (Throwable t) {
            logErr("Failed to hook getActivityLaunchOptions", t);
        }
    }

    private void hookPreLoadIcon(ClassLoader cl) {
        try {
            Class<?> runnerCls = cl.loadClass("com.android.launcher3.anim.engine.factory.AppLaunchAnimRunner");
            Method m = runnerCls.getDeclaredMethod("preLoadIcon", View.class);
            m.setAccessible(true);
            hook(m).intercept(chain -> {
                if (Boolean.TRUE.equals(sInShortcutLaunch.get())) {
                    return null;
                }
                return chain.proceed();
            });
            logInfo("Hooked AppLaunchAnimRunner.preLoadIcon");
        } catch (Throwable t) {
            logErr("Failed to hook preLoadIcon", t);
        }
    }

    private void hookStartAppOrShortcutWithExecutor(ClassLoader cl) {
        try {
            Class<?> launcherCls = cl.loadClass("com.android.launcher.Launcher");
            Class<?> itemInfoCls = cl.loadClass("com.android.launcher3.model.data.ItemInfo");
            Class<?> workspaceItemCls = cl.loadClass("com.android.launcher3.model.data.WorkspaceItemInfo");
            Field itemTypeField = itemInfoCls.getField("itemType");

            Method m = findMethodInHierarchy(launcherCls, "startAppOrShortcutWithExecutor",
                    View.class, Intent.class, Bundle.class, itemInfoCls, Runnable.class);
            if (m == null) {
                logInfo("Method startAppOrShortcutWithExecutor not found");
                return;
            }
            m.setAccessible(true);

            hook(m).intercept(chain -> {
                Object itemInfo = chain.getArg(3);
                if (isShortcutItem(itemInfo, workspaceItemCls, itemTypeField)) {
                    Bundle bundle = (Bundle) chain.getArg(2);
                    Object self = chain.getThisObject();
                    Context ctx = (self instanceof Context) ? (Context) self : null;
                    if (bundle != null) {
                        stripAnimExtrasInPlace(ctx, bundle);
                    }
                }
                return chain.proceed();
            });
            logInfo("Hooked startAppOrShortcutWithExecutor");
        } catch (Throwable t) {
            logErr("Failed to hook startAppOrShortcutWithExecutor", t);
        }
    }

    private static Method findMethodInHierarchy(Class<?> cls, String name, Class<?>... paramTypes) {
        for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
            try {
                return c.getDeclaredMethod(name, paramTypes);
            } catch (NoSuchMethodException ignored) {
            }
            for (Class<?> iface : c.getInterfaces()) {
                try {
                    return iface.getDeclaredMethod(name, paramTypes);
                } catch (NoSuchMethodException ignored) {
                }
            }
        }
        return null;
    }

    private static void stripAnimExtrasInPlace(Context context, Bundle bundle) {
        bundle.remove(KEY_SPLASH_SCREEN_STYLE);
        bundle.remove(KEY_ZOOM_LAUNCH_FLAGS);
        if (context != null) {
            Bundle noAnim = ActivityOptions.makeCustomAnimation(context, 0, 0).toBundle();
            if (noAnim != null) {
                bundle.putAll(noAnim);
            }
        }
    }

    private void hookStartCalls() {
        try {
            Method startActivity = Activity.class.getDeclaredMethod("startActivity", Intent.class, Bundle.class);
            hook(startActivity).intercept(chain -> {
                if (Boolean.TRUE.equals(sInShortcutLaunch.get())) {
                    Object self = chain.getThisObject();
                    Bundle cleaned = cleanLaunchBundle(
                            (self instanceof Context) ? (Context) self : null,
                            (Bundle) chain.getArg(1));
                    Object[] args = new Object[]{chain.getArg(0), cleaned};
                    return chain.proceed(args);
                }
                return chain.proceed();
            });
            logInfo("Hooked Activity.startActivity(Intent, Bundle)");
        } catch (Throwable t) {
            logErr("Failed to hook Activity.startActivity", t);
        }

        try {
            Method startShortcut = LauncherApps.class.getDeclaredMethod(
                    "startShortcut", String.class, String.class, Rect.class, Bundle.class, UserHandle.class);
            hook(startShortcut).intercept(chain -> {
                if (Boolean.TRUE.equals(sInShortcutLaunch.get())) {
                    Bundle cleaned = cleanLaunchBundle(null, (Bundle) chain.getArg(3));
                    Object[] args = new Object[]{
                            chain.getArg(0), chain.getArg(1), chain.getArg(2), cleaned, chain.getArg(4)
                    };
                    return chain.proceed(args);
                }
                return chain.proceed();
            });
            logInfo("Hooked LauncherApps.startShortcut");
        } catch (Throwable t) {
            logErr("Failed to hook LauncherApps.startShortcut", t);
        }
    }

    private static Bundle cleanLaunchBundle(Context context, Bundle original) {
        Bundle result = (original != null) ? new Bundle(original) : new Bundle();
        stripAnimExtrasInPlace(context, result);
        return result;
    }

    private static boolean isShortcutItem(Object itemInfo, Class<?> workspaceItemCls, Field itemTypeField) {
        if (itemInfo == null || !workspaceItemCls.isInstance(itemInfo)) {
            return false;
        }
        try {
            int itemType = itemTypeField.getInt(itemInfo);
            return itemType == ITEM_TYPE_SHORTCUT || itemType == ITEM_TYPE_DEEP_SHORTCUT;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
