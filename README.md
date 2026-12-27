# 汽水手表（Qishui Watch）— 阶段 3（全功能版）：解密播歌 + 圆屏滚动歌词 + VIP 双公共签名

面向三星 Galaxy Watch 7（480×480 圆屏、Wear OS、纯 32 位 `armeabi-v7a`）的独立汽水音乐客户端。

## 本阶段核心能力

1. **本地解密播歌与息屏后台保活**：
   - Rust 层基于 `libresoda::soda::download::download_with_info` 自动取流并在手表本地完成 `spade`/CENC 解密，内置 40MB 自动 LRU 缓存清理，秒切、秒拖进度条。
   - Android 层接入 `Media3 ExoPlayer` + `MediaSessionService` 前台保活服务，息屏不断播，自动联动三星 One UI Watch 媒体控制条与蓝牙耳机切歌，蓝牙断开自动暂停。
2. **VIP 会员整曲双公共签名与无感降级（零自建服务器）**：
   - 内置主备两套公共 HTTPS 签名节点（`FallbackSignatureProvider`），自动故障切换，会员账号可直接拉取 VIP 整曲与高音质；签名节点波动时自动回退试听且界面给出明确提示，绝不闪退。
3. **圆屏双态播放页 + 滚动歌词**：
   - 主控态：外圈弧形进度环、跑马灯歌名、音质/VIP/试听徽标、上一首/播停/下一首、循环模式、触控表圈调音量、底部单行实时歌词条。
   - 全屏歌词态：点击底部歌词条秒切，当前句锚定屏幕正中，上下 20% 纯黑渐变遮罩防圆边切字，支持触控表圈上下翻词（松手 3 秒自动回弹）与点击任意一句跳播（Tap-to-Seek）；息屏自动暂停刷新，零额外耗电。
4. **Wear Compose Material 3 Expressive (`1.6.0`) + 动态取色**：
   - 切歌时自动提取当前播放曲目封面主色驱动全局 MD3 动态主题平滑过渡。
   - 沿用同一把永久固定签名 `app/signing/qishui-watch.jks`（SHA-256 前缀 `9E0895216A7D`），`versionCode = 4`，无线 ADB 直接覆盖升级免卸载。
