package studio.koubo.prompt;

import android.content.Context;
import android.graphics.*;
import android.hardware.camera2.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.util.Size;
import android.view.*;
import java.util.*;

final class Lens implements TextureView.SurfaceTextureListener {
  final Studio studio;
  final TextureView texture;
  final CameraManager manager;
  final Handler main = new Handler(Looper.getMainLooper());
  final List<String> ids = new ArrayList<>(), labels = new ArrayList<>();
  String chosen;

  String sourceKey() {
    return clip != null ? "media" : "camera." + chosen;
  }

  int edge() {
    return studio.prefs.getBoolean("fullHD", false) ? 1920 : 1280;
  }

  Uri clip;
  LocalFeed feed;
  int token;
  boolean active, ready, started;
  CameraDevice device;
  CameraCaptureSession session;
  MediaRecorder recorder;
  MediaPlayer player;
  Compositor graph;
  Surface video;
  Movie movie;

  Lens(Studio s, TextureView v) {
    studio = s;
    texture = v;
    manager = (CameraManager) s.getSystemService(Context.CAMERA_SERVICE);
    v.setSurfaceTextureListener(this);
  }

  void list() throws CameraAccessException {
    ids.clear();
    labels.clear();
    for (String id : manager.getCameraIdList()) {
      try {
        CameraCharacteristics c = manager.getCameraCharacteristics(id);
        if (c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) == null) continue;
        Integer where = c.get(CameraCharacteristics.LENS_FACING);
        String name =
            where == null ? "系统镜头" : where == 1 ? "后置相机" : where == 0 ? "前置相机" : "外接 / 虚拟相机";
        int slot = Integer.valueOf(0).equals(where) ? 0 : ids.size();
        ids.add(slot, id);
        labels.add(slot, name + "   ·   ID " + id);
      } catch (CameraAccessException | IllegalArgumentException ignored) {
      }
    }
  }

  void fail(String message) {
    active = false;
    studio.interrupt(message);
    close();
  }

  void start() {
    if (!studio.cameraPage) return;
    active = true;
    if (!texture.isAvailable() || graph != null || player != null || device != null || studio.busy)
      return;
    int gen = ++token;
    try {
      if (clip != null && "http".equals(clip.getScheme())) {
        studio.lensButton.setText("局域网  ▾");
        feed = new LocalFeed(this, clip.toString(), gen);
        new Thread(feed, "mjpeg-camera").start();
        return;
      }
      if (clip != null) {
        studio.lensButton.setText("视频  ▾");
        player = new MediaPlayer();
        if ("demo".equals(clip.getScheme())) {
          try (android.content.res.AssetFileDescriptor fd = studio.getAssets().openFd("demo.mp4")) {
            player.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
          }
        } else player.setDataSource(studio, clip);
        player.setVolume(0, 0);
        player.setLooping(true);
        player.setOnErrorListener(
            (p, x, y) -> {
              if (gen == token) fail("视频源不可用，请重新选择");
              return true;
            });
        player.setOnPreparedListener(
            p -> {
              if (gen != token) return;
              int w = p.getVideoWidth(), h = p.getVideoHeight();
              if (w < 1 || h < 1) {
                fail("请选择有画面的视频");
                return;
              }
              pipeline(
                  w,
                  h,
                  0,
                  false,
                  gen,
                  surface -> {
                    p.setSurface(surface);
                    p.start();
                  });
            });
        player.prepareAsync();
        return;
      }
      list();
      if (ids.isEmpty()) {
        fail("未发现系统镜头，可选择本地视频");
        return;
      }
      if (chosen == null) chosen = ids.get(0);
      if (!ids.contains(chosen)) {
        fail("所选相机已断开，请重新选择");
        return;
      }
      String id = chosen;
      CameraCharacteristics c = manager.getCameraCharacteristics(id);
      boolean timed =
          Integer.valueOf(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME)
              .equals(c.get(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE));
      boolean front = Integer.valueOf(0).equals(c.get(CameraCharacteristics.LENS_FACING));
      int turn = studio.getWindowManager().getDefaultDisplay().getRotation() * 90;
      Integer orientation = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
      int rotation = Framing.rotation(orientation == null ? 0 : orientation, turn, front, 0);
      Size size =
          Collections.min(
              Arrays.asList(
                  c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                      .getOutputSizes(SurfaceTexture.class)),
              Comparator.comparingDouble(
                  s ->
                      Math.abs(s.getWidth() - edge()) + Math.abs(s.getHeight() - edge() * 9 / 16)));
      studio.lensButton.setText(
          (front
                  ? "前置"
                  : Integer.valueOf(1).equals(c.get(CameraCharacteristics.LENS_FACING))
                      ? "后置"
                      : "外接")
              + "  ▾");
      manager.openCamera(
          id,
          new CameraDevice.StateCallback() {
            public void onOpened(CameraDevice camera) {
              if (gen != token || !active) {
                camera.close();
                return;
              }
              device = camera;
              pipeline(
                  size.getWidth(),
                  size.getHeight(),
                  rotation,
                  timed,
                  gen,
                  surface -> attach(camera, surface, gen));
            }

            public void onDisconnected(CameraDevice c) {
              lost(c);
            }

            public void onError(CameraDevice c, int code) {
              lost(c);
            }

            void lost(CameraDevice c) {
              if (gen == token) fail("相机已断开，请切换镜头");
              c.close();
            }
          },
          main);
    } catch (Exception e) {
      fail("无法打开视频源，请重新选择");
    }
  }

  void pipeline(
      int w,
      int h,
      int rotation,
      boolean timed,
      int gen,
      java.util.function.Consumer<Surface> next) {
    rotation = (rotation + studio.prefs.getInt("turn." + sourceKey(), 0)) % 360;
    int ratio = studio.prefs.getInt("ratio", clip == null ? 0 : 7);
    Framing frame = new Framing(w, h, rotation, ratio, edge());
    graph =
        new Compositor(
            studio,
            frame,
            clip == null,
            rotation,
            timed,
            () -> {
              if (gen == token) {
                ready = true;
                studio.refresh();
              }
            },
            () -> {
              if (gen == token) fail("图像处理不可用，请切换镜头");
            });
    aspect();
    graph.open(
        texture.getSurfaceTexture(),
        w,
        h,
        surface -> {
          if (gen == token)
            try {
              next.accept(surface);
            } catch (Exception e) {
              fail("此视频源无法预览");
            }
        });
  }

  void attach(CameraDevice cam, Surface surface, int gen) {
    try {
      CaptureRequest.Builder request = cam.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
      request.addTarget(surface);
      cam.createCaptureSession(
          Collections.singletonList(surface),
          new CameraCaptureSession.StateCallback() {
            public void onConfigured(CameraCaptureSession s) {
              if (gen != token) {
                s.close();
                return;
              }
              session = s;
              try {
                s.setRepeatingRequest(request.build(), null, main);
              } catch (Exception e) {
                fail("无法读取相机画面");
              }
            }

            public void onConfigureFailed(CameraCaptureSession s) {
              s.close();
              if (gen == token) fail("该镜头不支持当前分辨率");
            }
          },
          main);
    } catch (Exception e) {
      fail("相机配置失败");
    }
  }

  void aspect() {
    if (graph == null) return;
    float w = texture.getWidth(), h = texture.getHeight();
    if (w <= 0 || h <= 0) return;
    float aspect = (float) graph.width / graph.height;
    Matrix m = new Matrix();
    m.setScale(Math.min(1, aspect * h / w), Math.min(1, w / (h * aspect)), w / 2, h / 2);
    texture.setTransform(m);
  }

  void record() {
    if (graph == null || !ready) {
      studio.interrupt("视频源尚未就绪");
      return;
    }
    if (player != null) {
      int gen = token;
      player.pause();
      Movie expected = movie;
      player.setOnSeekCompleteListener(
          p -> {
            if (gen != token || movie != expected || !studio.recording) return;
            p.setOnSeekCompleteListener(null);
            encode();
            p.start();
          });
      player.seekTo(0, MediaPlayer.SEEK_CLOSEST_SYNC);
    } else encode();
  }

  void encode() {
    try {
      recorder = new MediaRecorder();
      recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
      recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
      recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
      recorder.setVideoSize(graph.width, graph.height);
      recorder.setVideoEncodingBitRate(6000000);
      recorder.setVideoFrameRate(30);
      recorder.setOutputFile(movie.clip);
      recorder.setOnErrorListener(
          (r, a, b) -> {
            if (r == recorder) studio.interrupt("视频编码中断");
          });
      recorder.prepare();
      video = recorder.getSurface();
      recorder.start();
      started = true;
      movie.startNs = SystemClock.elapsedRealtimeNanos();
      graph.record(video, movie);
      studio.startClock();
    } catch (Exception e) {
      studio.interrupt("该镜头的分辨率无法录像");
    }
  }

  void stopFrames() {
    if (started && graph != null) graph.detach();
  }

  Movie finish() {
    Movie result = null;
    if (recorder != null) {
      if (started)
        try {
          recorder.stop();
          if (movie.clock.videoNs != 0) result = movie;
        } catch (RuntimeException ignored) {
        }
      recorder.release();
      recorder = null;
    }
    if (video != null) {
      video.release();
      video = null;
    }
    if (player != null && active)
      try {
        player.setOnSeekCompleteListener(null);
        player.start();
      } catch (IllegalStateException ignored) {
      }
    movie = null;
    started = false;
    return result;
  }

  void close() {
    active = ready = false;
    token++;
    if (session != null) {
      session.close();
      session = null;
    }
    if (device != null) {
      device.close();
      device = null;
    }
    if (player != null) {
      player.release();
      player = null;
    }
    if (feed != null) {
      feed.close();
      feed = null;
    }
    if (graph != null) {
      graph.close();
      graph = null;
    }
  }

  public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
    studio.interrupt(null);
    close();
    return true;
  }

  public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) {
    if (active) start();
  }

  public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {
    aspect();
  }

  public void onSurfaceTextureUpdated(SurfaceTexture s) {}
}
