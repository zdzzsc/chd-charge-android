# chd-charge-android

将充电桩查询网页封装为 Android 应用，方便在手机桌面点击图标直接打开。应用加载原网站，网站更新后，重新打开或刷新即可查看新版内容，无需重装 APK。

## 生成 APK

1. 在 GitHub 新建仓库，例如 `chd-charge-android`。
2. 解压工程压缩包，将里面的文件上传到仓库根目录，务必包含 `.github/workflows/android.yml`，不要只上传 ZIP 文件。
3. 提交到 `main` 或 `master` 分支后会自动构建。也可以进入仓库的 **Actions → Build Android APK → Run workflow** 手动运行；如果提示启用 Actions，先启用。
4. 等待构建成功（显示绿色勾），打开该次运行，在底部 **Artifacts** 下载 `chd-charge-debug-序号`。
5. 解压下载的文件，将其中的 `chd-charge-debug.apk` 传到 Android 手机，允许该来源安装应用后点击安装。需要 Android 8.0 或更高版本。

无需在电脑上安装 Android 开发环境。默认生成可安装的测试包；如需长期分发并覆盖升级，应配置固定签名。配置签名后，下载名称为 `chd-charge-release-序号`，其中包含 `chd-charge-release.apk`。网站内容更新无需重新构建 APK。

## 来源

- 原网站：[长安大学充电桩查询](https://chd-charge.pages.dev/)
- 原作者：长歌（Changge）
- 原项目：[Qishihe/longsong-chd-charger](https://github.com/Qishihe/longsong-chd-charger)
- 原项目许可证：[MPL-2.0](https://github.com/Qishihe/longsong-chd-charger/blob/master/LICENSE)

本项目为非官方 Android 外壳，未内置原网站源码，与原作者、学校及充电运营商无隶属关系。网页内容及相关作品归原权利人所有。
