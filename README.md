# 稿定 · 中文口播提词器

录视频时，你读到哪儿，稿子就跟到哪儿。停下来想一想，或者回头重读上一句，都可以。录完后还能自动生成普通话字幕、对照原稿纠错、剪掉长停顿。

**[iPhone 直接打开稿定](https://gchat1316-wmq.github.io/gaoding-prompter/iphone/)** · [安卓下载](https://github.com/gchat1316-wmq/gaoding-prompter/releases/tag/v0.6.0) · [iOS 原生源码](apps/ios/README.md)

第一次用可以先试样片。提词、拍摄和剪辑无需注册，也不用填 API Key。

## 打开稿定后怎么用？

<img src="docs/images/scripts-mobile.png" alt="台词库" width="210"> <img src="docs/images/videos-mobile.png" alt="视频库" width="210"> <img src="docs/images/camera-mobile.png" alt="拍摄页" width="210">

- **首页**　新建或导入台词，点标题阅读全文。点「编辑」修改原稿，点「开始提词」带着这篇稿子拍摄。
- **作品**　查看视频缩略图和时长，点视频回放或剪辑。手机里的其他视频可点右上角导入。
- **拍摄**　选择前后镜头和原生或美颜模式。点「•••」打开更多设置。
- **文案**　粘贴分享文字，去掉链接后整理成台词。原生应用还支持从音视频提取文字。
- **我的**　查看使用指南，调整偏好或试用会员限制。

<details>
<summary>如何预览免费版与会员版？</summary>

默认关闭「收费预览」，录制时长和台词篇数不设会员限制。打开「我的 → 收费预览」后，单次录像到 3 分钟自动停止并保存，最多保存 5 篇台词。排练不计时。已有台词不会被删除，仍可查看、编辑和删除。超过上限时，删到不足 5 篇或关闭预览即可继续新建。

在「我的 → 稿定会员」可试选 ¥38 / 周、¥188 / 年或 ¥398 终身买断。预览开关仅在本机生效，不会发起支付、订阅或续费。

<img src="docs/images/preview-android.png" alt="达到五篇上限后显示三档价格预览" width="210">

</details>

## 选哪个版本？

按设备选一个版本。iPhone 用 Safari 打开，安卓和 Mac 可直接下载。

| 设备                          | 下载文件                                                                                                                                                | 适合谁                                       |
| ----------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------- |
| iPhone                        | [Safari 主屏幕版](https://gchat1316-wmq.github.io/gaoding-prompter/iphone/)                                                                             | 直接体验提词、录像和字幕剪辑                 |
| iPhone，iOS 17 及以上         | [原生工程预览](https://github.com/gchat1316-wmq/gaoding-prompter/releases/tag/v0.6.0)                                                                   | 开发者用 Xcode 构建，含美颜、滤镜和虚拟背景  |
| Android 10 及以上             | [gaoding-0.6.0-android-offline.apk](https://github.com/gchat1316-wmq/gaoding-prompter/releases/download/v0.6.0/gaoding-0.6.0-android-offline.apk)       | 自己写稿，离线提词、录像、剪辑。无需联网权限 |
| Android 10 及以上             | [gaoding-0.6.0-android-online.apk](https://github.com/gchat1316-wmq/gaoding-prompter/releases/download/v0.6.0/gaoding-0.6.0-android-online.apk)         | 还想用 AI 写稿，或接入局域网 MJPEG 摄像头    |
| Apple 芯片 Mac，macOS 13.3 起 | [gaoding-camera-0.4.0-macos-arm64.zip](https://github.com/gchat1316-wmq/gaoding-prompter/releases/download/v0.4.0/gaoding-camera-0.4.0-macos-arm64.zip) | 独立口播相机，支持写稿、录像和字幕剪辑       |

安卓两个版本选一个即可。Mac 独立相机不含悬浮提词窗，需要悬浮跟读或录屏请按 [完整桌面版构建说明](docs/build.md#完整桌面版) 操作。

这是测试版。安卓包使用调试签名，Mac 包使用本地签名、未公证，系统可能限制打开。可以对照发布页的 `SHA256SUMS.txt` 核对文件，或 [从源码构建](docs/build.md)。

## 用 iPhone 录第一条视频

1. 用 Safari 打开 [稿定](https://gchat1316-wmq.github.io/gaoding-prompter/iphone/)。点「分享 → 添加到主屏幕」即可生成桌面图标。
2. 首页新建台词，保存后点「开始提词」。选前置或后置，再选原生或美颜相机。也可以点「仅排练」。
3. 拖动提词窗顶部移位，拖右下角缩放。选择「语音跟读」或「匀速排练」。点红键录像，再点一次停止。首次跟读或生成字幕会下载约 48 MB，建议使用 Wi-Fi。
4. 到「作品」回放视频，点「生成字幕」再按稿纠错、剪静音。想先试样片，可点「拍摄 → 仅排练 → ••• → 剪辑 → 试用样片」。

**录制时保持前台，完成后及时导出备份。** 网页将视频存在当前浏览器，清除网站数据会丢失本地作品和台词。字幕与剪静音分析限 3 分钟、250 MB，取决于浏览器和编码支持。网页提供柔化与提亮，暂不支持虚拟背景或跨应用悬浮。

iOS 原生工程已通过 iPhone SDK 无签名编译，尚未完成真机验证。需要在 Xcode 中使用自己的账户签名。详见 [网页说明](docs/iphone/README.md) 和 [原生版构建步骤](apps/ios/README.md)。

<br clear="both">

## 在安卓上录第一条视频

点底部「拍摄」，选择前置或后置，再点「原生相机」或「美颜相机」。用其他相机应用拍摄时，可以在「我的」开启悬浮提词。

**竖拍默认 9:16。** 点顶部的比例可以换画幅。个别手机仍侧转时，点「方向校正」，每次顺时针旋转 90°，会按镜头记住设置。点「恢复自动方向」可撤销。录制中可以点「隐藏提词 / 显示提词」，提词层不会录进视频。

1. **写稿。** 点首页的「新建台词」，粘贴 [示例稿](examples/script.txt) 后保存。联网版也可以点「AI 写稿」，填入自己的模型接口和主题。
2. **排练。** 点「排练」，需要切换语音跟读或匀速时点「•••」。读两句，停一下，再重读第一句。拖动提词窗顶部移动位置，拖右下角调整大小，在「••• → 提词样式」里改透明度。
3. **录像。** 结束排练，在「镜头」里选相机，点「滤镜」调美颜、滤镜或虚拟背景。按红键开始，再按一次停止。应用内录像不会把提词窗录进画面。
4. **剪辑。** 从「作品」点开录像，选择「字幕与剪辑」，检查字幕。点「按稿纠错」确认修改，再选是否剪掉长静音。点「导出」，到 `Movies/稿定` 找视频和字幕。原片会保留。

<p>
  <img src="docs/images/writing.png" alt="输入主题和要求生成口播稿" width="23%">
  <img src="docs/images/background.png" alt="在画面面板选择虚拟背景" width="23%">
  <img src="docs/images/correction.png" alt="确认把绿瓶编辑改成录屏编辑" width="23%">
  <img src="docs/images/captions.png" alt="核对字幕和剪后时长" width="23%">
</p>

想配合其他相机应用？点「悬浮」并授权。跨应用时支持匀速或手动滚动，语音跟读在稿定内使用。

## 不开摄像头也能试

下载 [13 秒测试视频](examples/input.mp4)，在安卓点「剪辑 → 导入视频」，或在 Mac 点「字幕与剪辑 → 导入视频」。先粘贴 [示例稿](examples/script.txt) 就能试按稿纠错。试着把识别出的「绿瓶编辑」改成「录屏编辑」。

[查看剪后视频](examples/edited.mp4) · [下载配套字幕](examples/edited.srt)

样片使用虚构人像和合成语音。默认设置剪掉了约 1.5 秒静音。字幕单独保存在同名 SRT 文件中，播放器没自动显示时请手动加载。

## 数据会发到哪里？

- 录后识别、字幕纠错、静音剪切都在本机完成。普通话模型可能听错人名、专业词和数字，发布前请核对。
- Mac 在 macOS 14 及以上可以使用内置千问模型。系统支持 Apple 智能时优先使用系统模型。安卓离线版提供提纲模板。
- 选用联网写稿时，点击「发送生成」才会把主题、要求和提示词发到你指定的 HTTPS 接口。密钥用于认证，应用不会保存密钥。请勿把密钥或私人录音贴到公开问题里。

## 参与开发

[构建与测试](docs/build.md) · [安卓详细说明](apps/koubo-android/README.md) · [第三方组件与许可](NOTICE.md)

欢迎在 Issues 里反馈问题。请写明设备型号、系统版本、使用的版本和复现步骤。

完整桌面版基于 [Capwise](https://github.com/joeseesun/capwise) 和 [Cap](https://github.com/CapSoftware/Cap)。桌面部分沿用 [上游许可](LICENSE)，安卓独立模块的原创代码采用 [Apache-2.0](apps/koubo-android/LICENSE)。
