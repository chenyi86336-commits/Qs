# 汽水手表（Qishui Watch）— v9.0（LX Compose 原生手表 UI × 落雪 OkHttp 直连 × 汽水 32 位双引擎）

面向 Wear OS 圆屏手表（纯 32 位 `armeabi-v7a`）的独立双引擎音乐客户端。

## v9.0 核心升级

1. **1:1 对齐 `lx-music-compose` 的落雪直连引擎（根治 HTTP 522）**：
   - 移植原版 `user-api-preload.js`（原生 `Uint8Array` Buffer、`lx_setup` / `__lx_native__` 双向桥接）并补齐 `musicInfo` 全平台 `hash` 字段。
   - `lx.request` 切换为 **OkHttp 4.12**（HTTP/2、跨协议 301/302 自动跳转、透明 GZIP 解压、支持系统代理）；90 秒空闲自动释放 QuickJS 运行时内存。
   - 落雪音轨改为 **Media3 `DefaultHttpDataSource` 原生直连**（告别 Rust `ureq` 转发导致的 Cloudflare 522），同时继续保持默认禁用高危 `AudioOffload` 与扬声器放行防静音。
2. **1:1 复刻 `lx-music-compose` Wear OS Material 3 Expressive 全站界面**：
   - **顶层三屏 Pager（默认落点中页播控）**：左页「浏览主菜单」（整合发现搜歌、汽水歌单、私人漫游、离线库、队列、自定义音源、本地文件、设置） / 中页「横向弹性挤压播控主屏」（底栏：音量 / 播放模式 / 更多） / 右页「共享流体背景沉浸歌词屏」。
   - **统一 `WearTrackRow` + 左滑快捷操作**：当前播放行柔和 `primaryContainer` 高亮 + 封面动态 3 柱均衡器 + 状态点 + 紧凑平台标；支持左滑「下一首播放 / 移除 / 删除」。
   - **独立「歌词显示设置」与清爽音源/文件页**：支持逐字高亮风格、景深模糊、居中/左对齐、字号与轻点跳转，音源页支持本地/URL/扫码三通道导入与一键释放 JS 引擎内存。
3. **固定签名无痛覆盖升级**：保留仓库原有 `.github/workflows/build-watch-32bit.yml` 与 `app/signing/qishui-watch.jks`，`versionCode = 14`（`0.9.0-lx-direct`）。
