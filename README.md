# 汽水手表（Qishui Watch）— 阶段 1 v3：Wear Compose Material 3 Expressive + 新图标

面向三星 Galaxy Watch 7（480×480 圆屏、Wear OS、纯 32 位 `armeabi-v7a`）的独立汽水音乐客户端工程。

## v3 升级内容

1. **全面切换至 Wear Compose Material 3 Expressive (`1.6.0`)**：
   - 彻底移除旧版 Material 2.5 (`compose-material`)。
   - 启用 `AppScaffold` + `ScreenScaffold` + `TransformingLazyColumn` + `SurfaceTransformation` + 圆屏底部贴边弧形 `EdgeButton`。
   - 定制 AMOLED 纯黑底色的汽水薄荷/冰蓝 MD3 `ColorScheme`。
2. **重新设计标准 Wear OS 自适应图标（Adaptive Icon）**：
   - 使用 `108dp × 108dp` 背景层 + 前景层 + 单色层，光学重心精准对齐 `(54, 54)`，最大半径位于圆表安全区内，彻底修复旧版图标偏移与锯齿问题。
3. **沿用同一把永久固定签名（免卸载覆盖升级）**：
   - 保留 `app/signing/qishui-watch.jks`（SHA-256 前缀：`9E0895216A7D`），`versionCode` 升级为 `2`，可直接覆盖安装阶段 1 v2 版本，无需卸载。
