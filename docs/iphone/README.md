# 在 iPhone 上用稿定

用 Safari 打开 [稿定](https://gchat1316-wmq.github.io/gaoding-prompter/iphone/)。点分享，选择「添加到主屏幕」。建议使用较新的 iOS 和竖屏模式。

1. 启动时选择前置或后置，再选原生或美颜相机。也可以选「仅排练」。点「台词库」新建、搜索或导入文本，点「写稿」粘贴内容。稿件保存在当前浏览器的本地存储。提词窗可以拖动顶部移位、拖右下角缩放，点一句就能回到这一句。
2. 如未开镜头，点「打开镜头」并授权，然后选「语音跟读」或「匀速排练」。首次使用跟读或字幕会下载约 48 MB 的识别组件，建议使用 Wi-Fi。语音识别在本机运行，首次加载可能需要等待。
3. 点红键开始录像，录完再点一次。点顶部可随时隐藏或恢复提词窗。提词文字不会出现在录制画面里。先保存原片，刷新页面或关闭应用会丢失未保存的录像和字幕。
4. 点「剪辑 → 试用样片」可以不打开镜头就验证字幕功能。选择「生成字幕」，再点「按稿纠错」。核对句子后，选择静音时长，生成成片。成片和字幕需要分别保存。

网页版本以短视频为主，每次录制最多 3 分钟，识别限 3 分钟和 250 MB。录制和导出时请保持页面在前台。剪静音需要 WebCodecs 和 AAC 音轨，优先使用 H.264 / AAC MP4。浏览器不支持视频剪切时，仍可保存原片和原片 SRT。网页美颜采用全画面柔化与提亮，画幅、变焦与美颜需要浏览器支持画布录制。网页不支持跨应用悬浮、虚拟背景或系统虚拟摄像头。

可选的 AI 写稿需要自备支持浏览器跨域请求的 HTTPS Chat Completions 接口。点击「发送生成」才向所填服务发送写稿要求。请使用可信接口与临时密钥。密钥不会写入本地存储。请勿把密钥提交到仓库。

## 自行部署

将此目录原样放到 HTTPS 静态网站即可。页面不依赖应用后端。部署后更新文件时请同时更新 worker.js 的缓存版本号。

- 语音库来自 [vosk-browser 0.0.8](https://www.npmjs.com/package/vosk-browser/v/0.0.8)，模型来自 [Vosk 中文小模型 0.22](https://alphacephei.com/vosk/models)，由 Alpha Cephei 发布。模型目录改名为 model 后打成 tar.gz，权重未修改。见 [Apache-2.0](lib/Apache-2.0.txt)。
- 视频封装与解码使用 [Mediabunny 1.33.0 源码](https://registry.npmjs.org/mediabunny/-/mediabunny-1.33.0.tgz)，Copyright 2026-present Vanilagy and contributors。lib/media-codecs.js 是该版本的 mediabunny.min.mjs 原文件，见 [MPL-2.0](lib/MPL-2.0.txt)。
- 演示视频与封面使用 [项目样片](../../examples/demo-notice.txt)，虚构人像配合合成语音。
