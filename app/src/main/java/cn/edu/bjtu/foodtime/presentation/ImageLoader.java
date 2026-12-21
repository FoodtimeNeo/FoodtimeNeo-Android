package cn.edu.bjtu.foodtime.presentation;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;
import cn.edu.bjtu.foodtime.domain.repository.ImageResource;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Visible-first, cancellable native image pipeline with smooth dark-to-bright reveal. */
final class ImageLoader {
  private record Decoded(Bitmap bitmap, String version, long freshUntil) {}
  private static final long DISPLAY_TTL_MS = 30 * 60 * 1000L;
  private static final long REVEAL_DURATION_MS = 320L;
  private static final PathInterpolator REVEAL_EASE = new PathInterpolator(.22f, 1f, .36f, 1f);
  private static final Handler MAIN = new Handler(Looper.getMainLooper());
  private static final android.util.LruCache<String, Decoded> MEMORY =
      new android.util.LruCache<>((int) Math.min(64L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 6)) {
        @Override protected int sizeOf(String key, Decoded image) {
          return image.bitmap().getByteCount();
        }
      };
  private static final ThreadPoolExecutor WORK = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
      new LinkedBlockingDeque<Runnable>() {
        @Override public boolean offer(Runnable task) { return offerFirst(task); }
      });
  private static final Map<String, Task> TASKS = new HashMap<>();
  private static final Map<View, Runnable[]> BINDINGS = new HashMap<>();
  private static final Map<ImageView, ValueAnimator> REVEALS = new WeakHashMap<>();
  private static boolean paused;
  private static int epoch;

  private static final class Task {
    final String key;
    final List<Consumer<Bitmap>> listeners = new ArrayList<>();
    Future<?> future;
    Task(String key) { this.key = key; }
  }

  static void clear() {
    epoch++;
    MEMORY.evictAll();
    for (Task task : TASKS.values()) if (task.future != null) task.future.cancel(true);
    TASKS.clear();
    WORK.purge();
    for (Runnable[] binding : List.copyOf(BINDINGS.values())) binding[0].run();
  }

  static void pause() { paused = true; }
  static void resume() { paused = false; recheck(); }
  static void recheck() { for (Runnable[] binding : List.copyOf(BINDINGS.values())) binding[1].run(); }
  static void trim() { MEMORY.evictAll(); }

  private static void cancelReveal(ImageView image) {
    ValueAnimator prev = REVEALS.remove(image);
    if (prev != null) prev.cancel();
    image.clearColorFilter();
    image.setAlpha(1f);
  }

  private static void applyBrightness(ImageView image, float factor) {
    ColorMatrix matrix = new ColorMatrix();
    matrix.setScale(factor, factor, factor, 1f);
    image.setColorFilter(new ColorMatrixColorFilter(matrix));
  }

  private static void revealBitmap(ImageView image, TextView placeholder, Bitmap bitmap, boolean immediate) {
    cancelReveal(image);
    image.setImageBitmap(bitmap);
    placeholder.setClickable(false);
    placeholder.setFocusable(false);
    if (immediate || !ValueAnimator.areAnimatorsEnabled()) {
      placeholder.setAlpha(1f);
      placeholder.setVisibility(View.GONE);
      return;
    }
    applyBrightness(image, .22f);
    image.setAlpha(.12f);
    ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
    anim.setDuration(REVEAL_DURATION_MS);
    anim.setInterpolator(REVEAL_EASE);
    anim.addUpdateListener(val -> {
      float t = (float) val.getAnimatedValue();
      applyBrightness(image, .22f + .78f * t);
      image.setAlpha(.12f + .88f * t);
      placeholder.setAlpha(Math.max(0f, 1f - t));
    });
    anim.addListener(new AnimatorListenerAdapter() {
      @Override public void onAnimationEnd(Animator animation) {
        REVEALS.remove(image);
        image.clearColorFilter();
        image.setAlpha(1f);
        placeholder.setAlpha(1f);
        placeholder.setVisibility(View.GONE);
      }

      @Override public void onAnimationCancel(Animator animation) {
        REVEALS.remove(image);
        image.clearColorFilter();
        image.setAlpha(1f);
        placeholder.setAlpha(1f);
      }
    });
    REVEALS.put(image, anim);
    anim.start();
  }

  private static Runnable subscribe(MainActivity a, String path, int bound, Consumer<Bitmap> listener) {
    String identity = a.repo.imageIdentity();
    String key = identity + ":" + path + ":" + bound;
    int ticket = epoch;
    Decoded hit = MEMORY.get(key);
    if (!a.repo.requiresImageValidation(path) && hit != null && hit.freshUntil() > System.currentTimeMillis()) {
      listener.accept(hit.bitmap());
      return () -> {};
    }
    Task task = TASKS.get(key);
    if (task == null) {
      task = new Task(key);
      TASKS.put(key, task);
      Task current = task;
      current.listeners.add(listener);
      current.future = WORK.submit(() -> {
        Bitmap bitmap = null;
        ImageResource resource = null;
        try {
          if (path.startsWith("/api/") || path.startsWith("http:") || path.startsWith("https:")) {
            resource = a.repo.loadImageResource(path);
          } else if (path.startsWith("asset:") && !path.contains("..")) {
            try (InputStream in = a.getAssets().open("images/" + path.substring(6));
                 var out = new ByteArrayOutputStream()) {
              byte[] block = new byte[8192];
              int count;
              while ((count = in.read(block)) != -1) {
                if (out.size() + count > 20 * 1024 * 1024) throw new IOException();
                out.write(block, 0, count);
              }
              resource = new ImageResource(out.toByteArray(), false, 0, path);
            }
          } else if (path.startsWith("file:")) {
            File local = new File(java.net.URI.create(path)).getCanonicalFile();
            File allowed = a.getFilesDir().getCanonicalFile();
            if (!local.getName().startsWith("photo-") || !Objects.equals(local.getParentFile(), allowed)) {
              throw new IOException("非法本地图片路径");
            }
            try (InputStream in = new FileInputStream(local); var out = new ByteArrayOutputStream()) {
              byte[] block = new byte[8192];
              int count;
              while ((count = in.read(block)) != -1) {
                if (out.size() + count > 20 * 1024 * 1024) throw new IOException();
                out.write(block, 0, count);
              }
              resource = new ImageResource(out.toByteArray(), false, 0, path);
            }
          } else {
            throw new IOException("不支持的图片路径");
          }
          if (Thread.currentThread().isInterrupted()) return;
          Decoded decoded = MEMORY.get(key);
          if (resource.reusable() && decoded != null && decoded.version().equals(resource.version())) {
            bitmap = decoded.bitmap();
          } else {
            byte[] bytes = resource.bytes();
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > bound * 2) {
              options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
          }
        } catch (Exception | OutOfMemoryError ignored) { }
        Bitmap result = bitmap;
        ImageResource loaded = resource;
        MAIN.post(() -> {
          if (TASKS.get(key) != current || ticket != epoch || !identity.equals(a.repo.imageIdentity())) return;
          TASKS.remove(key);
          if (result != null && loaded != null && loaded.reusable()) {
            MEMORY.put(key, new Decoded(result, loaded.version(),
                loaded.freshUntil() > 0 ? loaded.freshUntil() : System.currentTimeMillis() + DISPLAY_TTL_MS));
          } else {
            MEMORY.remove(key);
          }
          for (Consumer<Bitmap> callback : List.copyOf(current.listeners)) callback.accept(result);
        });
      });
    } else {
      task.listeners.add(listener);
    }
    Task current = task;
    return () -> {
      current.listeners.remove(listener);
      if (current.listeners.isEmpty() && TASKS.get(key) == current) {
        TASKS.remove(key);
        current.future.cancel(true);
        WORK.purge();
      }
    };
  }

  static void bind(MainActivity a, FrameLayout frame, ImageView image, TextView placeholder,
      String path, Consumer<Bitmap> display) {
    bind(a, frame, image, placeholder, path, display, () -> {});
  }

  static void bind(MainActivity a, FrameLayout frame, ImageView image, TextView placeholder,
      String path, Consumer<Bitmap> display, Runnable onFailure) {
    bind(a, frame, image, placeholder, path, display, onFailure, false);
  }

  /** Full-screen galleries may keep the two adjacent thumbnails ready for a drag. */
  static void bind(MainActivity a, FrameLayout frame, ImageView image, TextView placeholder,
      String path, Consumer<Bitmap> display, Runnable onFailure, boolean eager) {
    final Runnable[] release = {null};
    final boolean[] completed = {false}, failed = {false};
    final int[] generation = {0};
    Runnable check = () -> {
      if (completed[0] || failed[0]) return;
      boolean attached = !paused && !a.isDestroyed()
          && frame.isAttachedToWindow() && frame.getWindowVisibility() == View.VISIBLE;
      boolean thumbnail = path.startsWith("/api/v1/media/") && path.endsWith("?size=thumb");
      int bound = 128;
      while (bound < frame.getWidth() && bound < 1600) bound *= 2;
      bound = Math.min(1600, bound);
      if (thumbnail) bound = 480;
      if (attached && release[0] == null && (thumbnail || frame.getWidth() > 0)) {
        Decoded cached = MEMORY.get(a.repo.imageIdentity() + ":" + path + ":" + bound);
        if (!a.repo.requiresImageValidation(path) && cached != null && cached.freshUntil() > System.currentTimeMillis()) {
          completed[0] = true;
          release[0] = () -> {};
          revealBitmap(image, placeholder, cached.bitmap(), true);
          display.accept(cached.bitmap());
          return;
        }
      }
      boolean visible = attached && (eager || frame.getGlobalVisibleRect(new Rect())) && frame.getWidth() > 0;
      if (!visible) {
        if (release[0] != null && !completed[0]) {
          generation[0]++;
          release[0].run();
          release[0] = null;
        }
        return;
      }
      if (release[0] != null || failed[0]) return;
      int ticket = ++generation[0];
      release[0] = subscribe(a, path, bound, bitmap -> {
        if (a.isDestroyed() || ticket != generation[0] || !frame.isAttachedToWindow()) return;
        if (bitmap == null) {
          failed[0] = true;
          cancelReveal(image);
          placeholder.setAlpha(1f);
          placeholder.setText("图片加载失败，点此重试");
          placeholder.setClickable(true);
          placeholder.setFocusable(true);
          placeholder.setVisibility(View.VISIBLE);
          onFailure.run();
          return;
        }
        completed[0] = true;
        revealBitmap(image, placeholder, bitmap, false);
        display.accept(bitmap);
      });
    };
    placeholder.setOnClickListener(v -> {
      if (!failed[0]) return;
      failed[0] = false;
      completed[0] = false;
      placeholder.setClickable(false);
      placeholder.setFocusable(false);
      if (release[0] != null) release[0].run();
      release[0] = null;
      check.run();
    });
    placeholder.setClickable(false);
    placeholder.setFocusable(false);
    ViewTreeObserver.OnScrollChangedListener scroll = check::run;
    ViewTreeObserver.OnGlobalLayoutListener layout = check::run;
    Runnable reset = () -> {
      generation[0]++;
      if (release[0] != null) release[0].run();
      release[0] = null;
      completed[0] = false;
      failed[0] = false;
      cancelReveal(image);
      placeholder.setClickable(false);
      placeholder.setFocusable(false);
      placeholder.setAlpha(1f);
      image.setImageDrawable(null);
      placeholder.setVisibility(View.VISIBLE);
    };
    frame.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
      @Override public void onViewAttachedToWindow(View v) {
        BINDINGS.put(frame, new Runnable[]{reset, check});
        frame.getViewTreeObserver().addOnScrollChangedListener(scroll);
        frame.getViewTreeObserver().addOnGlobalLayoutListener(layout);
        check.run();
      }

      @Override public void onViewDetachedFromWindow(View v) {
        BINDINGS.remove(frame);
        if (frame.getViewTreeObserver().isAlive()) {
          frame.getViewTreeObserver().removeOnScrollChangedListener(scroll);
          frame.getViewTreeObserver().removeOnGlobalLayoutListener(layout);
        }
        reset.run();
      }
    });
  }

  private ImageLoader() {}
}
