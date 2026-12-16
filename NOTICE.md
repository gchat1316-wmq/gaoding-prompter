# 来源与许可

稿定是独立维护的口播工具。以下列出 各版本的主要来源，第三方组件保留各自的版权和许可证。

| 内容                           | 来源与说明                                                                                                                                                                                                                                                    |
| ------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 桌面端、图标、录屏与提词器改动 | [Capwise v0.3.27](https://github.com/joeseesun/capwise/tree/v0.3.27)，上游为 [Cap](https://github.com/CapSoftware/Cap)，Copyright 2023-present Cap Software, Inc.。适用 [LICENSE](LICENSE)，主要为 AGPLv3，部分相机和采集组件适用 [MIT](licenses/LICENSE-MIT) |
| iPhone 主屏幕版与原生版        | 原创代码适用 [LICENSE](LICENSE)。[网页组件说明](docs/iphone/README.md) 列出 Vosk、Mediabunny 及各自许可。原生版使用 Apple 系统框架，复用 Mac 相机代码。                                                                                                       |
| Android 独立应用               | 原创代码适用 [Apache-2.0](apps/koubo-android/LICENSE)。Vosk、JNA、ONNX Runtime 和分割模型见 [组件说明](apps/koubo-android/assets/NOTICE.txt) 和 [ONNX Runtime 许可](apps/koubo-android/assets/ort-license.txt)                                                |
| 普通话识别                     | [Vosk](https://github.com/alphacep/vosk-api) 和 [vosk-model-small-cn-0.22](https://alphacephei.com/vosk/models)，Alpha Cephei，Apache-2.0                                                                                                                     |
| Mac 本地写稿                   | [Qwen2.5-0.5B-Instruct GGUF](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF)，Apache-2.0。[llama.cpp b6301](https://github.com/ggml-org/llama.cpp/releases/tag/b6301)，MIT。许可文本随相机应用放在 Contents/Resources/Writer                          |
| 演示素材                       | [上游说明](apps/koubo-android/assets/demo-notice.txt)。虚构人像用于演示相机效果，测试视频另配合成普通话，人物口型与配音无关                                                                                                                                   |

桌面改动包括提词透明度、中文跟读和回读、应用名称、独立应用数据目录、口播相机入口及相关测试。新增口播相机支持画面处理、AI 写稿、离线字幕、纠错与静音剪辑。安卓为单独的 Java 模块。

安装包为本地签名的测试版本。源码和构建方式见 [构建指南](docs/build.md)。独立口播相机的全部 Swift 源码在 [apps/gaoding-camera](apps/gaoding-camera)，安卓源码在 [apps/koubo-android](apps/koubo-android)。
