# 青页阅读 Greenleaf

开源 Android 英语精读应用。Java 17，最低 Android 8.0（API 26），目标 API 35。无需注册，无广告、付费功能或统计 SDK。应用代码、四篇示例文章及内置插图采用 [MIT 许可](LICENSE)。Gradle Wrapper 等构建工具沿用各自的许可。

<img src="docs/home.png" width="31%" alt="悬浮导航与首页"> <img src="docs/reader.png" width="31%" alt="英文精读"> <img src="docs/notes.png" width="31%" alt="段落翻译与词卡">

- 首页展示文章列表第一篇作为今日精读。通过「发现」搜索标题、主题，按级别筛选或查看收藏。
- 点正文标注词或「精讲卡」查看释义、用法和例句，可加入生词本。顶部「译」「精」可批量展开。点「Aa」进入字体与界面设置。耳机和喇叭调用设备的 Android TTS 英语引擎，能否离线发音取决于安装的引擎与语音包。
- 文末答题并点击「完成阅读」记录当天阅读。进度、收藏、生词和统计保存在本机。卸载应用会移除这些数据。

## 字体与界面

从「我的 → 设置」或阅读页「Aa」进入。预览会随设置更新，退出时自动保存。点「恢复默认」可切回 Lora、20 sp、标准行距和液态玻璃。

<img src="docs/settings.png" width="31%" alt="设置与字体预览"> <img src="docs/frost.png" width="31%" alt="毛玻璃样式">

- 液态玻璃和毛玻璃在悬浮栏下方取样、模糊并绘制背景。液态玻璃带边缘折射和高光。暖纸和经典采用实色导航。
- 英文标题用 Source Serif 4 Bold。英文正文可选 19 款内置字体和 4 个系统选项，字号从 15 到 30 sp，行距分紧凑、标准和宽松三档。中文译文使用系统字体。
- 「导入字体」支持单个不超过 32 MiB 的 TTF、OTF 文件。长按本地字体可移除应用内副本，原文件保留。
- 内置字体来自 [Google Fonts](https://github.com/google/fonts)，通过 [Expo Google Fonts](https://github.com/expo/google-fonts) 获取。字体采用 SIL Open Font License 1.1，版权声明与许可全文随各字体保存在 [assets/fonts](app/src/main/assets/fonts) 中。

## 构建和 ADB 运行

准备 JDK 17 或 21 和 Android SDK，安装 platform-tools、platforms;android-35、build-tools;35.0.0。Gradle Wrapper 随仓库提供。SDK 非默认位置时设置 ANDROID_HOME。首次构建需要下载依赖。

```sh
# macOS 默认 SDK 位置
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
adb devices -l
# 存在多个设备时，先设置 ANDROID_SERIAL 为目标序列号
./scripts/run.sh
```

脚本构建并覆盖安装同签名调试包，保留应用数据。也可直接执行下列命令。

```sh
./gradlew assembleDebug lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n org.greenleaf.reader/.MainActivity
```

运行 `./gradlew assembleRelease` 生成未签名发布包。仓库不提供发布密钥。

## 文章接口

默认从 [articles.json](app/src/main/assets/articles.json) 读取原创样文。进入「我的 → 文章来源」填写 HTTPS 地址。客户端向该地址发送 GET，请直接返回 HTTP 200 和 UTF-8 JSON 数组，无需登录、无重定向。启用后每次启动拉取一次，也可手动同步。当前未实现服务器主动推送。

- 整包最多 2 MiB，包含 1 至 100 篇。按返回顺序展示。使用稳定且全局唯一的 id（1 至 64 位英文字母、数字、下划线或连字符），避免不同来源的收藏和进度冲突。
- 每篇必填 id、title、subtitle、level、topic、intro、cover、paragraphs、quiz。cover 可用 lake、coffee、stars、train，未知值显示湖面。
- 每篇有 1 至 50 个段落。每段必填 en、zh、word、ipa、meaning、note、example。word 必须是 en 中大小写一致的连续片段，标注第一次出现的位置。
- 每篇有 1 至 20 道单选题。每题必填 question、options（2 至 6 个非空字符串）、answer（从 0 开始的整数下标）、why（中文解析）。
- 拉取成功会整体替换当前列表，缓存最近一次有效结果。同步失败时保留原列表，冷启动时若无对应缓存则用内置文章。收藏列表只展示当前来源仍提供的文章，已存生词可以独立查看。
- 后续 AI 生成放在服务端，按上述结构生成并校验，通过同一接口发布。客户端当前不调用模型。不要把模型密钥写入 APK、文章地址或仓库。

## 内容后台

[server/](server) 提供文章接口服务和网页管理后台（草稿/发布、排序、合集、批量导入导出与校验），详见 [server/README.md](server/README.md)。

## 本地联调

在项目根目录运行以下命令，浏览文章时保持 HTTP 服务运行。

```sh
adb reverse tcp:8765 tcp:8765
python3 -m http.server 8765 --bind 127.0.0.1 --directory app/src/main/assets
```

在调试包的「文章来源」填写 `http://127.0.0.1:8765/articles.json`。调试结束后可切回「使用内置」，停止服务并运行 `adb reverse --remove tcp:8765`。只有调试包允许对 127.0.0.1 发起明文请求。

集成测试使用专用模拟器，先安装调试包并切回内置文章，保持屏幕解锁。执行 `python3 scripts/test_feed.py`。脚本通过 ADB 操作界面，启动临时本机 HTTP 服务，检查成功拉取、无效响应回退、断网重启和切回内置文章。测试会重启应用并覆盖文章缓存。
