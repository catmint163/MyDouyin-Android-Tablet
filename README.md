# MyDouyin Android 平板版

面向 Android 平板的原生多源视频客户端。项目基于 MyDouyin-Android，横屏播放和导航参考桌面版 MyDouyin，界面使用 Jetpack Compose 与液态玻璃效果。

## 下载与安装

- 从 [GitHub Releases](https://github.com/catmint163/MyDouyin-Android-Tablet/releases) 下载 `MyDouyin-Tablet-Preview.apk`。适用于 **Android 8.0（API 26）及以上的 ARM64（arm64-v8a）设备**。
- 预览 APK 使用调试签名，应用 ID 为 `dev.margbug.mydouyin.android.tabletpreview`。可以与原项目的应用并存，验证和安装均无需 root。
- 在设备上打开 APK 安装，或运行 `adb install -r MyDouyin-Tablet-Preview.apk`。跨机器生成的调试 APK 可能使用不同签名，更新已有安装时需要签名一致。

## 平板界面和播放

- 横屏采用浮动顶栏与可收起的侧边导航。竖屏同样从左上角切换视频源，栏目位于顶部。右上角显示当前来源的账号入口。
- 播放控件、快捷操作和评论浮层使用半透明玻璃，提供浅色、深色和跟随系统主题。可在设置中调节应用界面缩放，也可关闭玻璃模糊。
- 自动隐藏开启后，单击视频显示控件，双击暂停或继续。关闭后，控件常驻，单击暂停或继续。
- 默认按原始宽高比播放。可在设置中开启「拉伸视频填满屏幕」，横屏抖音也提供当条视频的「去黑边」操作。系统状态栏可叠在视频上方。
- 抖音和红果支持竖向连续浏览。抖音作者头像通往对应主页，关注由官方页面处理。抖音评论在横屏从右侧叠在视频上，竖屏显示底部评论面板。
- B 站横屏点播左侧保留画面、信息和播放控制，右侧提供可收起的选集、评论、相关推荐和弹幕。右栏显示评论总数，有下一页游标时滚动继续加载。支持点赞、投币、收藏、一键三连和稍后再看。
- 支持播放进度、画质与倍速切换、弹幕控制和观看历史。画质、登录和互动能力依来源及当前账号而定。

## 视频来源

「引力场」按当前选择的来源搜索。各来源的推荐、分类、直播、订阅和个人功能取决于平台及可用接口。

| 来源 | 内容与入口 | 账号与配置 |
| --- | --- | --- |
| 抖音 | 推荐、精选、直播、搜索、弹幕和评论 | 右上角网页授权，可保存扫码图片并打开抖音 |
| 红果短剧 | 短剧推荐、搜索、分集、弹幕和评论 | 红果 App 扫码，个人页可查看账号侧的追剧内容 |
| TikTok | 推荐、搜索和可用的直播内容 | 网页授权，可配置来源网络代理 |
| 哔哩哔哩 | 推荐、分区、热门、排行、直播、搜索及横屏分栏点播 | 哔哩哔哩 App 扫码，部分画质和互动需要登录 |
| YouTube | 公开内容浏览、搜索和点播 | 设备授权码登录，访问和授权取决于网络环境 |
| 人人视频 | 剧集浏览、搜索、分集和追剧内容 | 人人视频 App 扫码 |
| TVBox | 添加与切换订阅、浏览片源和按当前来源搜索 | 使用右上角订阅管理，个别订阅服务可能另有认证 |

## 已知限制

- 这是平板预览版，第三方可用性取决于平台接口、账号状态、网络、地区及内容授权。部分账号相关路径仍待登录实测。
- B 站评论总数来自视频详情，包含楼中楼。游客只能看到平台开放的主评论，受限时可在评论列表登录并刷新。
- 抖音内嵌作者主页的作品列表可能受到平台限制，可在页面内使用「在抖音中打开」。
- YouTube 设备授权在此前平板测试的网络环境中未完成。可使用应用内对应来源的「代理设置」配置已有代理。

## 从源码构建

使用 JDK 21、Gradle 8.11.1、Android SDK（compileSdk 35）、NDK 27.2.12479018、Rust 的 `aarch64-linux-android` 目标与 Go。构建需要把以下 ARM64 原生库放入 `app/src/main/jniLibs/arm64-v8a/`。

| 原生库 | 来源 |
| --- | --- |
| `libmydouyin_rust.so` | 本仓库的 [Rust 共享内核](rust-core) |
| `libhg_bridge.so` | 本仓库的 [红果 Go 桥接](hg-bridge) |
| `libmydouyin_core.so` | [桌面上游 v0.2.80 的 Android TV 发行包](https://github.com/margbug01/MyDouyin/releases/tag/v0.2.80)，构建工作流校验 SHA-256 后提取 |

[Android 构建工作流](.github/workflows/android-build.yml) 包含原生库构建、Gradle 打包和 Actions 制品发布步骤。准备好原生库后，运行 `gradle -I gradle/tablet-preview.init.gradle :app:assembleDebug :app:lintDebug`。输出位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 致谢与许可

- [065021/MyDouyin-Android](https://github.com/065021/MyDouyin-Android) 提供 Android 客户端及协议实现基础。
- [margbug01/MyDouyin](https://github.com/margbug01/MyDouyin) 提供桌面布局参考、平台图标和多源核心。
- 本仓库保留 [Apache-2.0 许可](LICENSE)。这是非官方客户端，平台商标与内容由各权利人持有。
