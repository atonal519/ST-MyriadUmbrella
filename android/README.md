# 千机伞 Android

[下载 0.3.0 安装包](https://github.com/atonal519/ST-MyriadUmbrella/releases/download/apk-v0.3.0/qianjisan-0.3.0.apk) · versionCode 31 · Android 7.0 及以上

千机伞是连接自有 SillyTavern 或 Luker 服务器的 WebView 浏览器。已安装的用户可在首页右上角点版本号检查更新，按系统提示覆盖安装。启动时也会自动检查一次。点「稍后」可以继续留在当前酒馆页面。

## 0.3.0 更新

- 首页换用浅色和深色两套毛玻璃样式，连接状态和服务端插件集中显示。外壳移除了独立卡库，角色卡仍在酒馆里管理。
- 改进长回复的后台保活。使用 Luker 时，生成期间和返回前台时会检查回复连接，必要时尝试重连。
- 在「网络与账号」里管理登录域名和站外链接。连接失败可直接重试或修改地址，登录页不支持通行密钥时可切换登录方式。
- 改进预设、世界书等文件的下载，新增启动恢复页和诊断日志导出。

本次仅更新 Android 外壳，酒馆内的千机伞扩展单独更新。

## 常用操作

- 在首页点铅笔修改酒馆地址和入口账号。按系统返回键回到首页，点「返回酒馆」继续当前页面。需要重新加载时，先点「关闭页面」再进入。
- 在「主题联动」里绑定两套已保存的酒馆主题，开启后随系统深浅色切换。默认关闭。
- 「偏好设置」里可以分别开关后台保活、悬浮球和回复通知。后台运行还需要手机系统允许千机伞在后台活动。
- 在「显示设置」里调整手机状态栏、挖孔布局、屏幕常亮等选项。防烧屏模式下会隐藏顶部状态栏和底部导航栏，上滑解除。
- 预设、世界书、主题、正则等文件会保存在手机的 `下载/SillyTavern` 目录。网页生成的 Blob 文件上限约为 48 MiB。
- 遇到故障时，从「系统设置 → 调试与诊断」导出日志。连续启动失败时，可以在恢复页导出诊断或进入安全模式。

## 构建

需要 JDK 17、Android SDK Platform 36、Build Tools 36.0.0。Gradle 9.6.0 由项目 wrapper 固定。

```sh
cd android/tavernium
./gradlew lintDebug assembleDebug
```

安装包位于 `app/build/outputs/apk/debug/qianjisan-debug-0.3.0.apk`。当前公开附件沿用上述已验证的 debug 构建流程与维护者保留的同一签名，兼容已有安装；仓库不包含签名私钥。本地重新构建会使用构建者自己的签名。

## 发布更新

APK 版本和 versionCode 在 `tavernium/app/build.gradle` 中维护。发布时沿用同一应用包名及签名，递增 versionCode。

1. 构建并核验 APK，发布文件命名为 `qianjisan-<versionName>.apk`。
2. 用 Android SDK 的 `aapt2`、`apksigner` 加入 PATH 后运行：

   ```sh
   python3 scripts/create-trial-update.py qianjisan-0.3.0.apk \
     --notes '本次更新说明' --output qianjisan-trial-update.json
   ```

3. 将 APK 上传到本仓库对应的 `apk-v<versionName>` Release，再更新仓库 main 根目录的 `qianjisan-trial-update.json`。

为兼容已安装的旧客户端，清单内部 `channel` 仍保留 `trial`；它与 GitHub Release 的 prerelease 标记独立，0.3.0 为正式公开发布。不要直接改为 `stable`，旧客户端会过滤掉该条更新。

App 直接读取固定 Raw 清单，按实际版本、文件大小、SHA256、应用包名和签名核验安装包。前端插件版本使用独立的扩展清单。

## 来源与许可

基于 [flashsky1024/tavernium](https://github.com/flashsky1024/tavernium)，以 `86b63647e6f6b6bb0c8fb156c11df9ebb4dd2f91` 为起点，选取上游截至 [e20ec09](https://github.com/flashsky1024/tavernium/commit/e20ec09bda52367fdbd6ee72323487da577f447e) 的相关更新。本目录包含千机伞修改后的对应源码和构建文件，沿用 [GNU AGPL v3](LICENSE)。

第三方图标与动画署名见 [ASSET-LICENSES.txt](tavernium/app/src/main/assets/bainiao/ASSET-LICENSES.txt)。
