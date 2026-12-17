# 稿定 · iPhone 原生版 0.6.0 预览

想直接试用？用 iPhone 的 Safari 打开 [稿定主屏幕版](https://gchat1316-wmq.github.io/gaoding-prompter/iphone/)，从分享菜单选择「添加到主屏幕」。

这个目录是 iOS 17 及以上的 **SwiftUI 原生工程**。目前提供源码，已通过 iPhoneOS 27.3 SDK 的无签名编译，尚未在真机上测试，没有签名安装包。

## 在自己的 iPhone 上运行

1. 在 Mac 上安装完整的 Xcode，准备好与手机系统兼容的 iOS SDK。解压整个源码包，保留各级目录。
2. 打开 `apps/ios/Gaoding.xcodeproj`，选择 **Gaoding** 目标，在 **Signing & Capabilities** 里选择自己的 Team，把 Bundle Identifier 换成自己的唯一标识。
3. 连接 iPhone，按系统提示信任设备并开启开发者模式。在 Xcode 顶部选中这部手机，按 ⌘R。
4. 点底部「拍摄」选前置或后置镜头，再选原生或美颜相机。允许相机和麦克风，点「语音跟读」允许语音识别。也可以先点「仅排练 → ••• → 剪辑 → 试用样片」检查导出。

## 从写稿到成片

- **台词库与作品**　首页点标题阅读全文，支持新建、搜索、编辑和左滑删除。作品页显示视频封面和时长，支持从文件导入 MP4、MOV、M4V，点开可回放、剪辑或分享。文案页可从「文件」导入音视频、图片或纯文本，分享文字可以去掉网址。图片识别使用本机 Vision。没有接入第三方平台链接解析。
- **取景**　默认 9:16，点比例可切换画幅和分辨率来源。点「隐藏提词 / 显示提词」可在录制中切换，提词进度继续。

- **写稿**　粘贴文案，或填入主题生成草稿。用支持 Foundation Models 的 SDK 构建且设备上的 Apple 智能可用时，可以在本机生成。也可填入可信的 HTTPS Chat Completions 完整地址、模型和密钥。点「发送生成」后，写稿要求和提示词会发往该服务，密钥仅用于本次界面内的请求。
- **提词**　拖动顶部移位，拖右下角缩放，在「••• → 提词样式」里改字号和透明度。点某句话可以跳读。「语音跟读」根据普通话识别结果定位，停顿时保持位置，回读需要连续匹配。识别中断可重新开启。设备不支持本机普通话识别时，可用匀速或手动提词。
- **拍摄**　可切换前后镜头。点「••• → 美颜与滤镜」调磨皮、提亮、滤镜、背景虚化或渐变背景。点红键开始，再点一次结束。保持应用在前台，建议先录十秒确认声音和画面。提词窗仅在应用内显示，不会录入视频。当前没有跨应用悬浮或虚拟摄像头输入。
- **剪辑**　选择最近录像、样片，或从「文件」导入带声音的视频。点「生成字幕和分析静音」，再点时间试听、手动改字或逐条采用按稿纠错建议。调整静音时长后导出。MP4 和 SRT 分开保存到「文件 → 我的 iPhone → 稿定」，可分别分享。原片保留。关闭剪辑页前请先导出修改。

录后识别会临时提取音轨，只请求本机识别。系统可能限制识别时长，建议用短片。若识别失败仍可分析静音。录像、导出文件和本机保存的稿件请自行妥善保管。

## 开发与验证

工程依赖同级的 `../gaoding-camera/{Portrait,Edit,Draft}.swift` 和仓库中的 `examples/input.mp4`，不需要另装依赖。目标使用 `GAODING_IOS` 编译条件。原生版通过 AVFoundation 采集，Speech 识别，Vision 和 Core Image 处理画面。与 Mac 相机共用写入、剪辑和写稿代码。

在安装完整 Xcode 的 Mac 上，从仓库根目录检查模拟器构建。

```bash
xcodebuild -project apps/ios/Gaoding.xcodeproj -scheme Gaoding \
  -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build
```

本仓库带有独立的共享逻辑测试。在 Mac 上从仓库根目录执行以下命令，测试跟读、停顿、回读、提取音轨、字幕纠错及剪后音画时长。测试输入采用合成样片和预设的识别词时间，未调用真实语音服务。

```bash
mkdir -p build
swiftc -swift-version 5 -D GAODING_IOS -parse-as-library \
  apps/gaoding-camera/{Portrait,Edit,Draft}.swift \
  apps/ios/Mobile.swift apps/ios/tests/Checks.swift -o build/check-ios
build/check-ios
```

## 收费预览

默认关闭「收费预览」，录制时长和台词篇数不设会员限制。打开「我的 → 收费预览」后，单次录像到 3 分钟自动停止并保存，最多保存 5 篇台词。排练不计时。已有台词不会被删除，仍可查看、编辑和删除。超过上限时，删到不足 5 篇或关闭预览即可继续新建。

在「我的 → 稿定会员」可试选 ¥38 / 周、¥188 / 年或 ¥398 终身买断。预览开关仅在本机生效，不会发起支付、订阅或续费。
