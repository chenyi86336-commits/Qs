# 汽水手表（Qishui Watch）— v8（汽水生态 + 落雪自定义 `.js` 音源双引擎）

面向三星 Galaxy Watch 7（480×480 圆屏、Wear OS、纯 32 位 `armeabi-v7a`）的独立双引擎音乐客户端。

## v8 核心升级

1. **内置 32 位 QuickJS 落雪自定义音源引擎（`wang.harlon.quickjs:wrapper-android:3.2.3`）**：
   - 完整实现落雪音乐 v2.x 预加载桥接（`assets/script/user-api-preload.js`），兼容 `globalThis.lx`、`EVENT_NAMES`、`on`/`send`/`request`、`lx.utils.buffer`/`crypto`/`zlib`、`setTimeout` 与日志捕获。
   - 支持同时导入并启用多个 `.js` 音源，支持置顶排序、按优先级故障转移以及 `flac24bit → flac → 320k → 128k` 自动音质降级链。
2. **主屏左页双引擎搜索（右滑直达落雪多平台搜歌）**：
   - 主页向右滑动直接进入左页搜索屏，支持在 `落雪聚合`、`汽水`、`QQ (tx)`、`网易 (wy)`、`酷我 (kw)`、`酷狗 (kg)`、`咪咕 (mg)` 之间自由切换。
   - 落雪搜到的曲目点击直播并支持抓取封面驱动 6 色流体背景、解析逐行/逐字歌词以及一键离线下载。
3. **软件内置手表本地文件管理器 + 手机扫码推源双通道**：
   - 内置适配 480×480 圆屏的文件管理器，提供 `Download` / `Documents` / `Music` / `专属目录` / `根目录` 快捷书签、仅显示 `.js` 过滤、单点校验导入以及 **「当前目录一键批量去重导入」**。
   - 同步提供局域网扫码网页上传作为补充导入通道。
4. **汽水 VIP 自动换源与统一离线库**：
   - 听汽水歌单或私人漫游遇到 VIP 30 秒试听或取流失败时，自动按 100 分制跨平台匹配原版曲目走落雪音源播放完整版（播放页第 3 屏支持「换版本」在 Top-3 候选中切换）。
   - Rust 通用透传代理透明解决 `http://` 明文限制，离线下载库同时支持汽水与落雪曲目断网听歌看歌词。
5. **固定签名无缝覆盖升级**：保留仓库原有 `.github/workflows/build-watch-32bit.yml` 与 `app/signing/qishui-watch.jks`（SHA-256 前缀 `9E0895216A7D`），`versionCode = 10`（`0.8.0-lx`）。
