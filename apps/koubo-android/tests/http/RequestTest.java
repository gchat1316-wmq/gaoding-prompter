package studio.koubo.prompt;

import java.io.*;
import java.net.*;
import org.json.*;

public class RequestTest {
  static class Dummy extends HttpURLConnection {
    ByteArrayOutputStream body = new ByteArrayOutputStream();

    Dummy(URL url) {
      super(url);
    }

    public void connect() {}

    public void disconnect() {}

    public boolean usingProxy() {
      return false;
    }

    public OutputStream getOutputStream() {
      return body;
    }

    public int getResponseCode() {
      return url.getPath().endsWith("bad") ? 401 : 200;
    }

    public InputStream getInputStream() throws IOException {
      JSONObject sent = new JSONObject(body.toString("UTF-8"));
      if (getInstanceFollowRedirects()
          || !"POST".equals(getRequestMethod())
          || !"Bearer sample".equals(getRequestProperty("Authorization"))
          || !sent.getString("model").equals("mock")
          || !sent.getJSONArray("messages").getJSONObject(1).getString("content").contains("拍摄"))
        throw new AssertionError();
      String output =
          new JSONObject()
              .put(
                  "choices",
                  new JSONArray()
                      .put(
                          new JSONObject()
                              .put("message", new JSONObject().put("content", "  我们先打开相机。  "))))
              .toString();
      return new ByteArrayInputStream(output.getBytes("UTF-8"));
    }
  }

  public static void main(String[] args) throws Exception {
    URL.setURLStreamHandlerFactory(
        proto ->
            "https".equals(proto)
                ? new URLStreamHandler() {
                  protected URLConnection openConnection(URL url) {
                    return new Dummy(url);
                  }
                }
                : null);
    if (!Workshop.request(
            "https://example.invalid/v1/chat/completions", "mock", "sample", "拍摄", "15 秒")
        .equals("我们先打开相机。")) throw new AssertionError();
    for (String endpoint : new String[] {"http://example.invalid", "https://example.invalid/bad"}) {
      try {
        Workshop.request(endpoint, "mock", "sample", "拍摄", "15 秒");
        throw new AssertionError();
      } catch (Workshop.Problem expected) {
      }
    }
    System.out.println("PASS: request, generated text, HTTP and 401");
  }
}
