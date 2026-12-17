package studio.koubo.prompt;

import static android.opengl.EGL14.*;
import static android.opengl.GLES20.*;

import android.graphics.*;
import android.opengl.*;
import android.os.*;
import android.view.Surface;
import java.nio.*;
import java.util.Scanner;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class Compositor {
  final HandlerThread thread = new HandlerThread("gaoding-gl");
  final Handler gl;
  final Studio studio;
  final Looks look;
  final Matte matte;
  final Runnable fault, first;
  final int width, height, rotation;
  final Framing frameSize;
  final boolean timed, camera;
  final FloatBuffer quad =
      ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
  final float[] matrix = new float[16];
  EGLDisplay display;
  EGLContext context;
  EGLConfig config;
  EGLSurface screen, encoder;
  SurfaceTexture input;
  Surface source, output;
  Movie movie;
  Bitmap uploaded;
  int oes, mask, photo, target, small, frame, effects, show;
  boolean maskReady, notified;
  volatile boolean closed;
  long prevNs;
  static final int EXTERNAL = GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
  static final String VERT =
      "attribute vec2 a;varying vec2 uv;void main(){gl_Position=vec4(a,0.,1.);uv=a*.5+.5;}";
  static final String COPY =
      "precision mediump float;varying vec2 uv;uniform sampler2D tex;void"
          + " main(){gl_FragColor=texture2D(tex,uv);}";

  Compositor(
      Studio s,
      Framing framing,
      boolean isCamera,
      int rotation,
      boolean timed,
      Runnable first,
      Runnable fault) {
    studio = s;
    look = s.looks;
    this.rotation = rotation;
    this.timed = timed;
    frameSize = framing;
    camera = isCamera;
    width = framing.width;
    height = framing.height;
    this.first = first;
    this.fault = fault;
    thread.start();
    gl = new Handler(thread.getLooper());
    matte =
        new Matte(
            s.getAssets(),
            () ->
                s.main.post(
                    () -> {
                      if (!closed) {
                        s.interrupt("人像分割不可用，已停止并恢复原景");
                        look.scene = 0;
                        look.save(s.prefs);
                      }
                    }));
    quad.put(new float[] {-1, -1, 1, -1, -1, 1, 1, 1}).rewind();
  }

  void open(SurfaceTexture view, int srcW, int srcH, Consumer<Surface> ready) {
    gl.post(
        () -> {
          try {
            display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
            require(eglInitialize(display, new int[2], 0, new int[2], 0));
            EGLConfig[] list = new EGLConfig[1];
            require(
                eglChooseConfig(
                    display,
                    new int[] {
                      EGL_RENDERABLE_TYPE,
                      EGL_OPENGL_ES2_BIT,
                      EGL_RED_SIZE,
                      8,
                      EGL_GREEN_SIZE,
                      8,
                      EGL_BLUE_SIZE,
                      8,
                      0x3142,
                      1,
                      EGL_NONE
                    },
                    0,
                    list,
                    0,
                    1,
                    new int[1],
                    0));
            config = list[0];
            context =
                eglCreateContext(
                    display,
                    config,
                    EGL_NO_CONTEXT,
                    new int[] {EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE},
                    0);
            view.setDefaultBufferSize(width, height);
            output = new Surface(view);
            screen = window(output);
            current(screen);
            try (Scanner scan = new Scanner(studio.getAssets().open("portrait.frag"), "UTF-8")) {
              effects = program(scan.useDelimiter("\\A").next());
            }
            show = program(COPY);
            oes = texture(EXTERNAL);
            photo = texture(GL_TEXTURE_2D);
            allocate(1, 1);
            mask = texture(GL_TEXTURE_2D);
            glTexImage2D(
                GL_TEXTURE_2D,
                0,
                GL_LUMINANCE,
                256,
                256,
                0,
                GL_LUMINANCE,
                GL_UNSIGNED_BYTE,
                ByteBuffer.allocateDirect(Matte.N));
            small = texture(GL_TEXTURE_2D);
            allocate(256, 256);
            target = texture(GL_TEXTURE_2D);
            allocate(width, height);
            int[] buf = new int[1];
            glGenFramebuffers(1, buf, 0);
            frame = buf[0];
            input = new SurfaceTexture(oes);
            input.setDefaultBufferSize(srcW, srcH);
            source = new Surface(input);
            input.setOnFrameAvailableListener(st -> draw(), gl);
            studio.main.post(
                () -> {
                  if (!closed) ready.accept(source);
                });
          } catch (Exception e) {
            fail(e);
          }
        });
  }

  void require(boolean value) {
    if (!value) throw new IllegalStateException("EGL " + eglGetError());
  }

  EGLSurface window(Surface output) {
    EGLSurface s = eglCreateWindowSurface(display, config, output, new int[] {EGL_NONE}, 0);
    require(s != EGL_NO_SURFACE);
    return s;
  }

  void current(EGLSurface s) {
    require(eglMakeCurrent(display, s, s, context));
  }

  int shader(int type, String text) {
    int id = glCreateShader(type);
    glShaderSource(id, text);
    glCompileShader(id);
    int[] ok = new int[1];
    glGetShaderiv(id, GL_COMPILE_STATUS, ok, 0);
    if (ok[0] == 0) throw new IllegalStateException(glGetShaderInfoLog(id));
    return id;
  }

  int program(String fragment) {
    int p = glCreateProgram();
    glAttachShader(p, shader(GL_VERTEX_SHADER, VERT));
    glAttachShader(p, shader(GL_FRAGMENT_SHADER, fragment));
    glBindAttribLocation(p, 0, "a");
    glLinkProgram(p);
    int[] ok = new int[1];
    glGetProgramiv(p, GL_LINK_STATUS, ok, 0);
    if (ok[0] == 0) throw new IllegalStateException(glGetProgramInfoLog(p));
    return p;
  }

  void allocate(int w, int h) {
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, null);
  }

  int texture(int type) {
    int[] id = new int[1];
    glGenTextures(1, id, 0);
    glBindTexture(type, id[0]);
    glTexParameteri(type, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(type, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(type, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(type, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    return id[0];
  }

  void bind(int slot, int type, int id) {
    glActiveTexture(GL_TEXTURE0 + slot);
    glBindTexture(type, id);
  }

  int u(String name) {
    return glGetUniformLocation(effects, name);
  }

  void render(int tex, int w, int h, int raw) {
    glBindFramebuffer(GL_FRAMEBUFFER, frame);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex, 0);
    glViewport(0, 0, w, h);
    glUniform1i(u("raw"), raw);
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
  }

  void present(EGLSurface s, long time) {
    current(s);
    glViewport(0, 0, width, height);
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    if (s == encoder) EGLExt.eglPresentationTimeANDROID(display, s, time);
    require(eglSwapBuffers(display, s));
  }

  void draw() {
    if (closed) return;
    try {
      current(screen);
      input.updateTexImage();
      input.getTransformMatrix(matrix);
      if (camera) Framing.sensorCrop(matrix);
      long now = SystemClock.elapsedRealtimeNanos(), stamp = input.getTimestamp();
      long time = timed && stamp > 0 && Math.abs(now - stamp) < 500000000L ? stamp : now;
      glUseProgram(effects);
      glEnableVertexAttribArray(0);
      glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, quad);
      bind(0, EXTERNAL, oes);
      bind(1, GL_TEXTURE_2D, mask);
      bind(2, GL_TEXTURE_2D, photo);
      int scene = look.scene;
      Bitmap image = look.photo;
      if (scene == 4 && image != null && image != uploaded) {
        Bitmap cover = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(cover);
        float scale =
            Math.max(width / (float) image.getWidth(), height / (float) image.getHeight());
        float x = (width - image.getWidth() * scale) / 2,
            y = (height - image.getHeight() * scale) / 2;
        canvas.drawBitmap(
            image,
            null,
            new RectF(x, y, width - x, height - y),
            new Paint(Paint.FILTER_BITMAP_FLAG));
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, cover, 0);
        cover.recycle();
        uploaded = image;
      }
      glUniform1i(u("feed"), 0);
      glUniform1i(u("alphaMap"), 1);
      glUniform1i(u("backdrop"), 2);
      glUniformMatrix4fv(u("transform"), 1, false, matrix, 0);
      glUniform1i(u("rotation"), rotation);
      float zoom = studio.zoom;
      glUniform2f(u("crop"), frameSize.cropX / zoom, frameSize.cropY / zoom);
      glUniform1i(u("mirror"), look.mirror ? 1 : 0);
      glUniform1f(u("beauty"), look.beauty / 100f);
      glUniform1f(u("light"), look.light / 100f);
      glUniform1f(u("amount"), look.amount / 100f);
      glUniform1i(u("grade"), look.grade);
      glUniform2f(u("stepSize"), 1f / width, 1f / height);
      if (scene != 0) {
        ByteBuffer map = matte.output;
        if (map != null) {
          matte.output = null;
          bind(1, GL_TEXTURE_2D, mask);
          glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 256, 256, GL_LUMINANCE, GL_UNSIGNED_BYTE, map);
          maskReady = true;
        }
        if (matte.request(now)) {
          render(small, 256, 256, 1);
          glReadPixels(0, 0, 256, 256, GL_RGBA, GL_UNSIGNED_BYTE, matte.pixels);
          matte.submit();
        }
      }
      glUniform1i(u("scene"), scene);
      render(target, width, height, 0);
      glBindFramebuffer(GL_FRAMEBUFFER, 0);
      glUseProgram(show);
      bind(0, GL_TEXTURE_2D, target);
      if (glGetError() != GL_NO_ERROR) throw new IllegalStateException("GL render");
      if (encoder != null && time > prevNs) {
        movie.clock.picture(time, now, true);
        prevNs = time;
        present(encoder, System.nanoTime() - (SystemClock.elapsedRealtimeNanos() - time));
      }
      present(screen, 0);
      if (!notified && (scene == 0 || maskReady)) {
        notified = true;
        studio.main.post(
            () -> {
              if (!closed) first.run();
            });
      }
    } catch (Exception e) {
      fail(e);
    }
  }

  void fail(Exception e) {
    android.util.Log.e("Gaoding", "预览输出失败", e);
    studio.main.post(
        () -> {
          if (!closed) fault.run();
        });
  }

  void record(Surface surface, Movie take) {
    gl.post(
        () -> {
          if (closed) return;
          try {
            encoder = window(surface);
            prevNs = take.startNs;
            movie = take;
          } catch (Exception e) {
            fail(e);
          }
        });
  }

  void detach() {
    CountDownLatch done = new CountDownLatch(1);
    gl.post(
        () -> {
          try {
            if (encoder != null) {
              eglMakeCurrent(display, screen, screen, context);
              eglDestroySurface(display, encoder);
              encoder = null;
              movie = null;
            }
          } finally {
            done.countDown();
          }
        });
    try {
      done.await(1500, TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  void close() {
    closed = true;
    gl.post(
        () -> {
          matte.close();
          if (input != null) {
            input.setOnFrameAvailableListener(null);
            input.release();
          }
          if (source != null) source.release();
          if (display != null) {
            eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
            if (encoder != null) eglDestroySurface(display, encoder);
            if (screen != null) eglDestroySurface(display, screen);
            if (context != null) eglDestroyContext(display, context);
            eglReleaseThread();
            eglTerminate(display);
          }
          if (output != null) output.release();
          thread.quitSafely();
        });
  }
}
