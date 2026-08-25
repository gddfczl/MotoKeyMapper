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

## 关键经验（踩坑实录）

- pstar 左侧键上报的是 **KEY_SEARCH(84)**，不是 KEYCODE_ASSIST
- 该键驱动 **不产生 repeat 事件**，长按必须在 ACTION_UP 按时长判定
- system_server 读不了 /data/local/tmp 和 /sdcard（SELinux），配置传递用
  ContentProvider Binder 调用最可靠
- system_server 里取 Context 用 `ActivityThread.currentActivityThread().getSystemContext()`
  （不能调 systemMain()，Binder 线程无 Looper 会崩）
- 后台 App 无法 startActivity（BAL 限制），启动应用必须由 system_server 执行
- `XposedBridge.log()` 输出在 LSPosed 管理器日志里，不在普通 logcat

## 构建

```
ANDROID_HOME=$HOME/android-sdk gradle assembleDebug --no-daemon
```

需要 JDK 17、Android SDK 35、Xposed API 82（api.xposed.info）。
