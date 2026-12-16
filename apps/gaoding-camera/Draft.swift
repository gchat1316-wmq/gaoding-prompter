import Foundation

#if canImport(FoundationModels)
  import FoundationModels
#endif

final class DirectRequest: NSObject, URLSessionTaskDelegate {
  func urlSession(
    _ session: URLSession, task: URLSessionTask,
    willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest,
    completionHandler: @escaping (URLRequest?) -> Void
  ) { completionHandler(nil) }
}

enum Draft {
  static let instructions = "为中文短视频创作可直接朗读的口播稿。开头吸引注意，正文有例子，结尾给出具体建议。每句换行，不要标题、Markdown、舞台说明或虚构事实。"
  static var available: Bool {
    #if GAODING_IOS
      return apple
    #else
      return apple || LocalWriter.ready
    #endif
  }
  static var apple: Bool {
    #if canImport(FoundationModels)
      if #available(iOS 26.0, macOS 26.0, *) { return SystemLanguageModel.default.isAvailable }
    #endif
    return false
  }
  static func make(
    _ notes: String, style: String, online: Bool, endpoint: String, model: String, key: String
  ) async throws -> String {
    guard !notes.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
      throw CameraError("请填写主题和要点")
    }
    let content = "要求：\(style)\n主题与要点：\(notes)"
    if !online {
      #if canImport(FoundationModels)
        if #available(iOS 26.0, macOS 26.0, *), apple {
          let session = LanguageModelSession(instructions: instructions)
          let reply = try await session.respond(to: content)
          return reply.content.trimmingCharacters(in: .whitespacesAndNewlines)
        }
      #endif
      #if GAODING_IOS
        throw CameraError("设备上的 Apple 智能不可用，请选用 HTTPS 接口")
      #else
        return try LocalWriter.generate(notes, style: style)
      #endif
    }
    guard let url = URL(string: endpoint), url.scheme?.lowercased() == "https", url.host != nil,
      url.user == nil, url.password == nil, !model.isEmpty
    else { throw CameraError("请填写 HTTPS 完整接口地址和模型名") }
    var request = URLRequest(url: url, timeoutInterval: 90)
    request.httpMethod = "POST"
    request.setValue("application/json", forHTTPHeaderField: "Content-Type")
    if !key.isEmpty { request.setValue("Bearer \(key)", forHTTPHeaderField: "Authorization") }
    request.httpBody = try JSONSerialization.data(withJSONObject: [
      "model": model, "stream": false,
      "messages": [
        ["role": "system", "content": instructions], ["role": "user", "content": content],
      ],
    ])
    let config = URLSessionConfiguration.ephemeral
    config.httpCookieStorage = nil
    config.urlCredentialStorage = nil
    let session = URLSession(configuration: config, delegate: DirectRequest(), delegateQueue: nil)
    defer { session.finishTasksAndInvalidate() }
    let (data, response) = try await session.data(for: request)
    guard let http = response as? HTTPURLResponse, http.statusCode == 200 else {
      throw CameraError("生成失败，请核对模型、接口和密钥")
    }
    return try parse(data)
  }
  static func parse(_ data: Data) throws -> String {
    guard data.count <= 1_048_576,
      let json = try JSONSerialization.jsonObject(with: data) as? [String: Any],
      let choices = json["choices"] as? [[String: Any]],
      let message = choices.first?["message"] as? [String: Any],
      let value = message["content"] as? String
    else { throw CameraError("请使用兼容 Chat Completions 的接口") }
    let text = value.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !text.isEmpty, text.count <= 20000 else { throw CameraError("未收到有效的口播稿") }
    return text
  }
}
