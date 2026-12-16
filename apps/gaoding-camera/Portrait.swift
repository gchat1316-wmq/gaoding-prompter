import AVFoundation
import CoreImage
import Vision

struct CameraError: LocalizedError {
  let message: String
  init(_ text: String) { message = text }
  var errorDescription: String? { message }
}

struct Style {
  static let tones = ["原色", "暖阳", "清透", "鲜明", "黑白", "胶片"]
  static let scenes = ["原景", "虚化", "青黛", "暖砂", "照片"]
  var beauty = 0.0
  var light = 0.0
  var tone = 0
  var amount = 75.0
  var scene = 0
  var photo: CIImage?
  var mirror = false
}

extension CIImage {
  func normalized() -> CIImage {
    transformed(by: CGAffineTransform(translationX: -extent.minX, y: -extent.minY))
  }
  func cover(_ box: CGRect) -> CIImage {
    let factor = max(box.width / extent.width, box.height / extent.height)
    let resized = normalized().transformed(by: CGAffineTransform(scaleX: factor, y: factor))
    return resized.transformed(
      by: CGAffineTransform(
        translationX: box.midX - resized.extent.midX, y: box.midY - resized.extent.midY)
    ).cropped(to: box)
  }
}

final class Portrait {
  let context = CIContext(options: [
    .cacheIntermediates: false, .workingColorSpace: CGColorSpaceCreateDeviceRGB(),
  ])
  let segmentation = VNGeneratePersonSegmentationRequest()
  let colorSpace = CGColorSpaceCreateDeviceRGB()
  let soften = CIColorKernel(
    source: """
      kernel vec4 soften(__sample p, __sample b, float smoothness, float light) {
          float l = dot(p.rgb, vec3(0.299,0.587,0.114));
          float cr = (p.r-l)*0.713+0.5;
          float cb = (p.b-l)*0.564+0.5;
          float skin = smoothstep(0.5,0.56,cr)*(1.0-smoothstep(0.65,0.72,cr))
              *smoothstep(0.25,0.34,cb)*(1.0-smoothstep(0.49,0.54,cb))*smoothstep(0.08,0.25,l);
          float edge = 1.0-smoothstep(0.035,0.15,length(p.rgb-b.rgb));
          vec3 c = mix(p.rgb,b.rgb,skin*smoothness*edge);
          c += light*(0.09+0.16*skin)*c*(1.0-c)*3.0;
          return vec4(c,1.0);
      }
      """)
  init() {
    segmentation.qualityLevel = .balanced
    segmentation.outputPixelFormat = kCVPixelFormatType_OneComponent8
  }
  func apply(_ original: CIImage, style: Style) throws -> CIImage {
    let raw = (style.mirror ? original.oriented(.upMirrored) : original).normalized()
    let box = raw.extent
    var image = raw
    if style.beauty > 0 || style.light > 0 {
      let soft = raw.clampedToExtent().applyingGaussianBlur(sigma: 2.8).cropped(to: box)
      guard
        let result = soften?.apply(
          extent: box, arguments: [raw, soft, style.beauty / 100, style.light / 100])
      else {
        throw CameraError("此设备无法执行美颜处理，请还原画面")
      }
      image = result
    }
    if style.scene > 0 {
      let seq = VNImageRequestHandler(ciImage: raw, options: [.ciContext: context])
      try seq.perform([segmentation])
      guard let buffer = segmentation.results?.first?.pixelBuffer else {
        throw CameraError("没有人像蒙版，请切回原景")
      }
      let alpha = CIImage(cvPixelBuffer: buffer, options: [.colorSpace: NSNull()])
      let mask = alpha.transformed(
        by: CGAffineTransform(
          scaleX: box.width / alpha.extent.width, y: box.height / alpha.extent.height))
      let bg: CIImage
      if style.scene == 1 {
        bg = raw.clampedToExtent().applyingGaussianBlur(sigma: 15).cropped(to: box)
      } else if style.scene == 4, let photo = style.photo {
        bg = photo.cover(box)
      } else {
        let blue = style.scene == 2
        guard
          let gradient = CIFilter(
            name: "CILinearGradient",
            parameters: [
              "inputPoint0": CIVector(x: 0, y: 0), "inputPoint1": CIVector(x: 0, y: box.height),
              "inputColor0": blue
                ? CIColor(red: 0.08, green: 0.16, blue: 0.24)
                : CIColor(red: 0.68, green: 0.49, blue: 0.39),
              "inputColor1": blue
                ? CIColor(red: 0.20, green: 0.46, blue: 0.48)
                : CIColor(red: 0.94, green: 0.85, blue: 0.73),
            ])?.outputImage
        else { throw CameraError("无法创建渐变背景") }
        bg = gradient.cropped(to: box)
      }
      image = image.applyingFilter(
        "CIBlendWithMask", parameters: [kCIInputMaskImageKey: mask, kCIInputBackgroundImageKey: bg])
    }
    guard style.tone > 0 && style.amount > 0 else { return image.cropped(to: box) }
    let effect: CIImage
    switch style.tone {
    case 1, 2:
      effect = image.applyingFilter(
        "CITemperatureAndTint",
        parameters: [
          "inputNeutral": CIVector(x: style.tone == 1 ? 7900 : 5100, y: 0),
          "inputTargetNeutral": CIVector(x: 6500, y: 0),
        ])
    case 3:
      effect = image.applyingFilter(
        "CIColorControls", parameters: [kCIInputSaturationKey: 1.24, kCIInputContrastKey: 1.09])
    case 4: effect = image.applyingFilter("CIPhotoEffectMono")
    default: effect = image.applyingFilter("CIPhotoEffectTransfer")
    }
    return image.applyingFilter(
      "CIDissolveTransition",
      parameters: [kCIInputTargetImageKey: effect, kCIInputTimeKey: style.amount / 100]
    ).cropped(to: box)
  }
}

final class Take {
  let url: URL
  let writer: AVAssetWriter
  var video: AVAssetWriterInput?
  var audio: AVAssetWriterInput?
  var adaptor: AVAssetWriterInputPixelBufferAdaptor?
  var origin: CMTime?
  var lastVideo: CMTime?
  var wroteAudio = false
  let needsMic: Bool
  init(url: URL, mic: Bool) throws {
    self.url = url
    needsMic = mic
    writer = try AVAssetWriter(outputURL: url, fileType: .mp4)
    writer.shouldOptimizeForNetworkUse = true
  }
  private func prepare(_ rect: CGRect, _ pts: CMTime) throws {
    let w = Int(rect.width)
    let h = Int(rect.height)
    let v = AVAssetWriterInput(
      mediaType: .video,
      outputSettings: [
        AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: w, AVVideoHeightKey: h,
        AVVideoCompressionPropertiesKey: [
          AVVideoAverageBitRateKey: 6_000_000, AVVideoAllowFrameReorderingKey: false,
        ],
      ])
    v.expectsMediaDataInRealTime = true
    adaptor = AVAssetWriterInputPixelBufferAdaptor(
      assetWriterInput: v,
      sourcePixelBufferAttributes: [
        kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
        kCVPixelBufferWidthKey as String: w, kCVPixelBufferHeightKey as String: h,
        kCVPixelBufferIOSurfacePropertiesKey as String: [:],
      ])
    guard writer.canAdd(v) else { throw CameraError("不能写入该分辨率") }
    writer.add(v)
    video = v
    if needsMic {
      let a = AVAssetWriterInput(
        mediaType: .audio,
        outputSettings: [
          AVFormatIDKey: kAudioFormatMPEG4AAC, AVNumberOfChannelsKey: 1, AVSampleRateKey: 48000,
          AVEncoderBitRateKey: 128000,
        ])
      a.expectsMediaDataInRealTime = true
      guard writer.canAdd(a) else { throw CameraError("不能写入声音") }
      writer.add(a)
      audio = a
    }
    guard writer.startWriting() else { throw writer.error ?? CameraError("写入失败") }
    writer.startSession(atSourceTime: pts)
    origin = pts
  }
  func frame(_ image: CIImage, _ pts: CMTime, using renderer: Portrait) throws {
    if video == nil { try prepare(image.extent, pts) }
    if let last = lastVideo, pts <= last { return }
    guard let adaptor = adaptor, let pool = adaptor.pixelBufferPool,
      video?.isReadyForMoreMediaData == true
    else { return }
    var pixel: CVPixelBuffer?
    guard CVPixelBufferPoolCreatePixelBuffer(nil, pool, &pixel) == kCVReturnSuccess,
      let pixel = pixel
    else { return }
    renderer.context.render(image, to: pixel, bounds: image.extent, colorSpace: renderer.colorSpace)
    guard adaptor.append(pixel, withPresentationTime: pts) else {
      throw writer.error ?? CameraError("画面写入失败")
    }
    lastVideo = pts
  }
  func sound(_ sample: CMSampleBuffer) throws {
    guard let start = origin, sample.presentationTimeStamp >= start, let audio = audio,
      audio.isReadyForMoreMediaData
    else { return }
    guard audio.append(sample) else { throw writer.error ?? CameraError("声音写入失败") }
    wroteAudio = true
  }
  func finish(_ done: @escaping (String?) -> Void) {
    guard lastVideo != nil else {
      writer.cancelWriting()
      done("未收到有效画面")
      return
    }
    video?.markAsFinished()
    audio?.markAsFinished()
    writer.finishWriting { [self] in
      if writer.status != .completed {
        done(writer.error?.localizedDescription ?? "保存失败")
      } else {
        done(needsMic && !wroteAudio ? "视频已保存，但未收到麦克风音频" : nil)
      }
    }
  }
}
