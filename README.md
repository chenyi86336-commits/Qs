# 汽水手表（Qishui Watch）— 阶段 2：扫码登录 + 个人歌单 + 多配色动态取色

面向三星 Galaxy Watch 7（480×480 圆屏、Wear OS、纯 32 位 `armeabi-v7a`）的独立汽水音乐客户端。

## 阶段 2 新增能力

1. **接入纯血 Rust 内核 `sodahub-org/libresoda`**：
   - 无 WebView 原生二维码扫码登录（ZXing 居中绘制，适配圆屏安全区，自动轮询状态）。
   - 登录态 Cookie 与 `QrDevice` 持久化写入手表私有目录，杀后台/重启免重扫。
   - 自动读取账号昵称、VIP 状态、我的歌单（含游标分页与兜底拉取）及歌单曲目分页缓存。
2. **多套 AMOLED 配色 + 动态取色（Wear Compose Material 3 Expressive 1.6.0）**：
   - 内置 **封面动态取色**（进入歌单/选中曲目自动提取封面主色并平滑过渡）与 **系统表盘动态取色**（Android 12+）。
   - 额外提供 **6 套精选配色**：汽水薄荷、电音紫韵、落日橘汽、深海星蓝、樱花绯红、琥珀黑金。
3. **固定签名无损覆盖升级**：
   - 保持同一固定签名 `app/signing/qishui-watch.jks`（SHA-256 前缀 `9E0895216A7D`），`versionCode = 3`，直接覆盖升级免卸载。
