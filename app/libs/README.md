# 聚合广告 SDK

来源：`AndroidSdk-5.6.1.5`（灰鲸聚合广告 Android SDK）。

为减小 APK 体积，广告 SDK 做如下处理：

- `GDTSDK.unionNormal.4.710.1580.aar`：删除插件内 `lib/armeabi` 32 位库；应用仅构建 `arm64-v8a`。
- `wind-common-2.1.1.aar`、`wind-sdk-4.25.86.aar`：删除不参与 Android 构建的 `R.txt`，并重新压缩。
- `wind-common`、`wind-sdk`、`ad-mill-gdt-adapter` 的 consumer ProGuard 规则已收窄为 Banner、插屏和信息流所需入口；R8 会裁掉未使用的奖励、开屏实现。

更新 SDK 后如需保持体积，应重新执行相同裁剪，并至少运行：

```bash
./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug --offline
```

新版 SDK 还需要确认 Banner 和插屏广告都能正常初始化与展示；不要重新加入 `-keep class com.mobads.**` 这类整包保留规则，否则 APK 会明显膨胀。
