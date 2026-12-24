# Mihon Upscale Panel

[English](README.md) | 简体中文

基于 [Mihon Upscale](https://github.com/HaoweiLi97/mihon_img_upscale)（带 AI 图像增强的 [Mihon](https://github.com/mihonapp/mihon) 分支）的个人修改版，为在小屏手机上看漫画而做，在 Mihon Upscale 之上多了三样东西：

- **逐格阅读**：把一页切成格子，一格一格放大着看。
- **云端备份与自动同步**：备份文件放在 WebDAV 或 OneDrive 上，书架和阅读进度在设备之间自动流转。
- **按名字列出缺失的扩展**：恢复备份后直接告诉你少了哪些扩展并能一键安装，不再显示一串图源数字。

Mihon Upscale 原有的功能都保留着：GPU 或 NPU 上的 AI 图像增强、书本翻页、墨水滤镜、章节同步到 WebDAV 或 OneDrive、浏览本机和远程文件。这些请看[上游的说明](https://github.com/HaoweiLi97/mihon_img_upscale)。

应用名为 **Mihon Upscale Panel**（包名 `app.mihon.upscale.panel`），与 Mihon、Mihon Upscale 并存安装，需要 Android 8.0 或更高版本。现成的安装包在 [Releases](https://github.com/awerdswww/mihon-upscale-panel/releases) 页面（大多数手机用 `arm64-v8a`，其余设备用 `universal`），也可以自行编译。

## 逐格阅读

设置在阅读器的设置面板「阅读模式」页，以及「设置 → 阅读器」里。

| 设置 | 作用 |
| :--- | :--- |
| 逐格导航 | 翻页前先依次放大到识别出的每个分格 |
| 遮住当前分格以外的区域 | 用阅读器背景色填充当前放大分格之外的内容 |
| 分格阅读方向 | 从左到右、从右到左或跟随翻页方向，不必和阅读模式一致 |
| 四格漫画 | 按列阅读，先读完一列再读下一列；大图下面是同样大小的格子时，依次读大图、右列、左列；大图在格子下面时，依次读右列、左列、大图。其它页面不受影响 |
| 横条和大格分段放大 | 宽到放不大的格子分成两段或更多逐步显示 |

页面下方有个小标签，显示这一页共有几格、当前在第几格。四格旁边窄窄的一列（通常是作者的话）排在格子之后读。规则网格排版的页面（比如四格合集）上，被气泡或特效和邻格糊在一起的格子会按网格重新摆正，每一格单独放大；和下面的画面连在一起的格子会在格线处切开。页面被裁到外框线、格间距一直通到图片边缘时也能分开。分格是按显示出来的页面识别的，裁掉白边或换成增强后的图片之后位置依然正确。

逐格阅读只在经典的分页阅读器里有。请关掉「使用高质量渲染器」，那个阅读器没有逐格导航。

## 云端备份与自动同步

「设置 → 数据和存储 → 云端备份」把应用的备份文件（`.tachibk`）放到「设置 → 远程同步」里保存的 WebDAV 或 OneDrive 连接的一个目录里。那里只放备份文件，不放漫画。这个页面可以列出备份、还原或删除某一份、立即上传一份，并显示上次上传的时间。本应用自己做的备份保留最近 10 份。

它和 Mihon Upscale 原有的「远程同步」是两回事：那个存的是章节文件，而且只针对选定的分类。

**自动同步**（默认关闭）让使用同一个云端目录的设备保持相同的书架和阅读进度：

- 离开阅读器（返回、回桌面、切到别的应用或熄屏）时上传一份备份；书架有变动后约 45 秒也会上传。
- 应用打开或回到前台时检查云端，之后放在前台期间每 2 分钟检查一次，把其他设备上传的备份合并进来。
- 合并不会让进度倒退：读过的章节保持已读，页码取更靠后的，所以分开用过一段时间的设备按任何顺序都能对上。
- 只合并书架条目、分类和进度。应用设置各设备各自保留；在一台设备上删书或把章节标成未读，不会传到其他设备。

新设备上先在同一个列表里手动还原一次最新的备份，勾上应用设置和扩展仓库列表，之后的同步交给自动同步。

目前只用 WebDAV 测过。OneDrive 的代码写了，但没有账号，没有实际跑过。

## 缺失的扩展

备份里记着每个图源的名字和语言。「设置 → 数据和存储 → 缺失的扩展」、还原完成通知上的按钮，以及图源未安装的漫画详情页上的警告，都会打开一个列表，按扩展分组列出书架需要而本机没有的扩展，可以逐个安装或全部安装。漫画详情页原来显示图源数字的地方，现在显示图源的名字。

这个修改版写出的备份里，每个图源多一个字段（语言）。其他版本的 Mihon 会忽略它，照常读取；它们的备份在这里也照常读取。

## 编译

需要 JDK 17 或更高版本、Android SDK（路径写在 `local.properties` 里），以及 Gradle 要求的 NDK 和 CMake。

```sh
./gradlew assembleRelease
```

安装包在 `app/build/outputs/apk/release/`，大多数手机用 `app-arm64-v8a-release.apk`。正式版用仓库根目录 `keystore.properties` 里描述的密钥签名（可以从 `keystore.properties.example` 复制一份来写）；没有这个文件时用的是调试密钥。不同密钥签名的包不能互相覆盖安装，所以第一次用哪把密钥就一直用它；自己编译的包不能覆盖安装 Release 里的包，后者用的是发布这些包的密钥。加上 `-Pinclude-telemetry=false` 可以不带遥测。NPU 后端需要额外准备模型，见上游说明。

## 许可证与模型

代码基于 [Apache License 2.0](LICENSE) 发布，与 Mihon 相同，并保留上游版权声明：

```text
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project
```

图像增强模型遵循各自作者的许可证：

| 模型 | 许可证 |
| :--- | :--- |
| AnimeJaNai v2 UltraCompact、sudo UltraCompact | CC BY-NC-SA 4.0，仅限非商业用途，见文件旁的 `ATTRIBUTION.txt` |
| SPAN NomosUni Photo | CC BY 4.0，见文件旁的 `ATTRIBUTION.txt` |
| Real-ESRGAN | BSD-3-Clause，[xinntao/Real-ESRGAN](https://github.com/xinntao/Real-ESRGAN) |
| Anime4K | MIT，[bloc97/Anime4K](https://github.com/bloc97/Anime4K) |
| Real-CUGAN、Waifu2x、W2xEX | 见各自的项目页面：[Bilibili AI Lab](https://github.com/bilibili/ailab/tree/main/Real-CUGAN)、[nagadomi/waifu2x](https://github.com/nagadomi/waifu2x)、[W2xEX 模型](https://huggingface.co/randomblock1/W2xEX-ESRGAN)。其中有些没有写明模型的许可证。 |

这是个人用途的非商业构建。要把模型用于其他用途，请先查看它的条款。

项目不提供漫画内容，与第三方内容提供者没有关联。
