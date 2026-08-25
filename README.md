# MotoKeyMapper

自定义摩托罗拉 pstar（edge 30 Pro）机身左侧「一键触达键」的 LSPosed 模块。
适用于 LineageOS / 类原生 Android 13+ ROM（该键默认映射为 Google 助手/搜索键）。

## 功能

按 **短按 / 长按(≥550ms) / 双击(320ms 窗口)** 三种手势分别触发：

- 启动任意已安装应用（系统 + 用户应用）
- 手电筒开关
- 媒体控制（播放/暂停、下一首、上一首）
- 无操作（保留系统默认）

## 安装

1. 安装 APK
2. LSPosed 启用模块，作用域勾选 **「系统框架 (android)」**
3. 重启手机
4. 打开 MotoKeyMapper 配置手势

## 架构

```
按键 KEY_SEARCH(84) [gpio-keys]
  → system_server: PhoneWindowManager.interceptKeyBeforeQueueing/Dispatching (Xposed hook)
      手势分类（短按/长按/双击）
      ├─ 启动应用：system_server 直接 startActivity（绕过后台启动限制 BAL）
      └─ 手电筒/媒体：explicit 广播 → App 进程 ActionReceiver 执行
  → 配置读取：XSharedPreferences → ContentProvider Binder 调用 → sdcard 文件（三级兜底）
```

## 构建

```
ANDROID_HOME=$HOME/android-sdk gradle assembleDebug --no-daemon
```

需要 JDK 17、Android SDK 35、Xposed API 82（api.xposed.info）。

---

# MotoKeyMapper (English)

An LSPosed module that customizes the one-touch side key on the Motorola pstar
(edge 30 Pro). Works on LineageOS / near-AOSP Android 13+ ROMs, where the key
defaults to launching the Google Assistant / search.

## Features

Trigger different actions with **short press / long press (≥550ms) / double tap (320ms window)**:

- Launch any installed app (system + user apps)
- Toggle flashlight
- Media controls (play/pause, next, previous)
- No action (keep system default)

## Installation

1. Install the APK
2. Enable the module in LSPosed and check **"System Framework (android)"** in its scope
3. Reboot
4. Open MotoKeyMapper and configure the gestures

## Architecture

```
Key KEY_SEARCH(84) [gpio-keys]
  → system_server: PhoneWindowManager.interceptKeyBeforeQueueing/Dispatching (Xposed hook)
      Gesture classification (short / long / double)
      ├─ App launch: startActivity directly from system_server (bypasses background-activity-launch restrictions)
      └─ Flashlight / media: explicit broadcast → ActionReceiver in the app process
  → Config read: XSharedPreferences → ContentProvider Binder call → sdcard file (three-level fallback)
```

## Build

```
ANDROID_HOME=$HOME/android-sdk gradle assembleDebug --no-daemon
```

Requires JDK 17, Android SDK 35, Xposed API 82 (api.xposed.info).
