package cn.edu.bjtu.foodtime.presentation;

import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.TextView;
import cn.edu.bjtu.foodtime.BuildConfig;
import cn.edu.bjtu.foodtime.data.local.LocalRepository;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityComment;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityCommentPage;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityPoll;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityPollOption;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityPost;
import cn.edu.bjtu.foodtime.domain.model.Models.NotificationEventPage;
import cn.edu.bjtu.foodtime.domain.model.Models.NotificationPreference;
import cn.edu.bjtu.foodtime.domain.model.Models.NotificationPreferences;
import cn.edu.bjtu.foodtime.domain.repository.FoodtimeRepository;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** Reproduces and verifies poll voting layout + comment interaction inside MainActivity. */
public final class CommunityPollUiRunner extends Instrumentation {
  private MainActivity activity;
  private final StringBuilder reportLog = new StringBuilder();

  private void ui(Runnable work) {
    AtomicReference<Throwable> err = new AtomicReference<>();
    runOnMainSync(() -> {
      try {
        work.run();
      } catch (Throwable t) {
        err.set(t);
      }
    });
    if (err.get() != null) throw new AssertionError(err.get());
  }

  private void await(String label, BooleanSupplier cond) {
    long end = SystemClock.uptimeMillis() + 12000;
    while (SystemClock.uptimeMillis() < end) {
      AtomicBoolean ok = new AtomicBoolean();
      ui(() -> ok.set(cond.getAsBoolean()));
      if (ok.get()) return;
      SystemClock.sleep(60);
    }
    throw new AssertionError("Timeout: " + label + "\n" + reportLog);
  }

  private void capture(String name) throws Exception {
    waitForIdleSync();
    SystemClock.sleep(300);
    Bitmap image = getUiAutomation().takeScreenshot();
    File dir = new File(getTargetContext().getExternalFilesDir(null), "poll-evidence");
    dir.mkdirs();
    try (var out = new FileOutputStream(new File(dir, name + ".png"))) {
      if (image != null) image.compress(Bitmap.CompressFormat.PNG, 100, out);
    } finally {
      if (image != null) image.recycle();
    }
  }

  private String dumpTree(View v, int depth) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < depth; i++) sb.append("  ");
    Rect r = new Rect();
    v.getGlobalVisibleRect(r);
    sb.append(v.getClass().getSimpleName())
        .append(" w=").append(v.getWidth()).append(" h=").append(v.getHeight())
        .append(" rect=").append(r)
        .append(" vis=").append(v.getVisibility());
    if (v.getTag() != null) sb.append(" tag=").append(v.getTag());
    if (v instanceof TextView t) sb.append(" text=\"").append(t.getText()).append('"');
    sb.append('\n');
    if (v instanceof ViewGroup g) {
      for (int i = 0; i < g.getChildCount(); i++) {
        sb.append(dumpTree(g.getChildAt(i), depth + 1));
      }
    }
    return sb.toString();
  }

  private void tapCenter(View v) {
    int[] xy = new int[2];
    ui(() -> v.getLocationOnScreen(xy));
    float x = xy[0] + v.getWidth() / 2f;
    float y = xy[1] + v.getHeight() / 2f;
    long down = SystemClock.uptimeMillis();
    MotionEvent d = MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0);
    d.setSource(InputDevice.SOURCE_TOUCHSCREEN);
    getUiAutomation().injectInputEvent(d, true);
    d.recycle();
    MotionEvent u = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0);
    u.setSource(InputDevice.SOURCE_TOUCHSCREEN);
    getUiAutomation().injectInputEvent(u, true);
    u.recycle();
  }

  @Override public void onCreate(Bundle args) {
    super.onCreate(args);
    start();
  }

  @Override public void onStart() {
    Bundle result = new Bundle();
    String ns = "poll-ui-" + UUID.randomUUID();
    try {
      if (!BuildConfig.DEBUG) throw new IllegalStateException("DEBUG build required");
      Context ctx = new ContextWrapper(getTargetContext()) {
        @Override public SharedPreferences getSharedPreferences(String name, int mode) {
          return getBaseContext().getSharedPreferences(ns, mode);
        }
      };
      LocalRepository local = new LocalRepository(ctx);
      local.login("20260001@bjtu.edu.cn", "Foodtime2026!");
      String postId = "poll-post-1";
      List<CommunityPollOption> initialOptions = List.of(
          new CommunityPollOption("opt-1", "学一瓦罐汤", 0, null, null),
          new CommunityPollOption("opt-2", "留园麻辣烫", 1, null, null),
          new CommunityPollOption("opt-3", "明湖小炒", 2, null, null));
      AtomicReference<CommunityPost> postRef = new AtomicReference<>(new CommunityPost(
          postId, "u-author", "美食同学", "帮忙选一下午饭吃哪家！",
          List.of(), 3, 2, 0, "", "", "", false, false, "approved", "",
          System.currentTimeMillis() - 60000, "中午吃哪家好？", "", List.of(), 0,
          "approved", null, 12, 1, 0,
          new CommunityPoll("poll-1", "今天中午吃哪家？", 0, false, "", initialOptions), true));
      List<CommunityComment> comments = new ArrayList<>(List.of(
          new CommunityComment("c-1", postId, "u-2", "路人甲", "瓦罐汤很不错！", 2, "approved", System.currentTimeMillis() - 30000),
          new CommunityComment("c-2", postId, "u-3", "路人乙", "麻辣烫也香", 1, "approved", System.currentTimeMillis() - 10000)));

      FoodtimeRepository repo = (FoodtimeRepository) Proxy.newProxyInstance(
          FoodtimeRepository.class.getClassLoader(),
          new Class[] {FoodtimeRepository.class},
          (proxy, method, args) -> {
            switch (method.getName()) {
              case "refresh" -> { return null; }
              case "checkAppRelease", "appRelease" -> { return null; }
              case "startRealtime", "stopRealtime", "markNotificationDelivered", "recordHistory", "loadCommunityAuthorFollow", "reloadCommunityComments" -> { return null; }
              case "notificationPreferences" -> { return new NotificationPreferences(List.of()); }
              case "adoptLegacyMessagePreference" -> { return new NotificationPreference("message", true, 1); }
              case "notificationEvents" -> { return new NotificationEventPage(List.of(), 0L); }
              case "recordCommunityPostView" -> { return 1L; }
              case "currentNotices" -> { return List.of(); }
              case "unreadCount" -> { return 0L; }
              case "communityPosts" -> { return List.of(postRef.get()); }
              case "communityPost" -> { return postId.equals(args[0]) ? postRef.get() : null; }
              case "communityRoots" -> { return new CommunityCommentPage(comments, comments.size(), false, ""); }
              case "communityReplies" -> { return CommunityCommentPage.empty(); }
              case "communityAuthorFollow" -> { return null; }
              case "followState" -> { return null; }
              case "voteCommunityPoll" -> {
                String chosenId = (String) args[1];
                List<CommunityPollOption> votedOpts = List.of(
                    new CommunityPollOption("opt-1", "学一瓦罐汤", 0, chosenId.equals("opt-1") ? 1L : 0L, chosenId.equals("opt-1") ? 100.0 : 0.0),
                    new CommunityPollOption("opt-2", "留园麻辣烫", 1, chosenId.equals("opt-2") ? 1L : 0L, chosenId.equals("opt-2") ? 100.0 : 0.0),
                    new CommunityPollOption("opt-3", "明湖小炒", 2, chosenId.equals("opt-3") ? 1L : 0L, chosenId.equals("opt-3") ? 100.0 : 0.0));
                CommunityPoll votedPoll = new CommunityPoll("poll-1", "今天中午吃哪家？", 1, true, chosenId, votedOpts);
                postRef.set(postRef.get().withPoll(votedPoll));
                return votedPoll;
              }
              default -> {
                try { return method.invoke(local, args); }
                catch (InvocationTargetException e) { throw e.getCause(); }
              }
            }
          });

      activity = (MainActivity) startActivitySync(new Intent(getTargetContext(), MainActivity.class)
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      ui(() -> {
        activity.repo = repo;
        activity.openApp();
        activity.go("community-detail", postId);
      });
      await("detail open", () -> activity.root.findViewWithTag("poll-choice:opt-1") != null
          && activity.root.findViewWithTag("poll-submit") != null
          && activity.root.hasWindowFocus());
      SystemClock.sleep(500);
      capture("before-vote");

      ui(() -> activity.root.findViewWithTag("poll-choice:opt-1").performClick());
      ui(() -> activity.root.findViewWithTag("poll-submit").performClick());

      await("after vote redraw", () -> postRef.get().poll().resultsVisible()
          && activity.root.findViewWithTag("poll-submit") == null
          && activity.root.findViewWithTag("community-poll-card") != null);
      SystemClock.sleep(500);
      capture("after-vote");

      ui(() -> {
        View card = activity.root.findViewWithTag("community-poll-card");
        reportLog.append("ROOT h=").append(activity.root.getHeight()).append(" w=").append(activity.root.getWidth()).append('\n');
        reportLog.append(dumpTree(card, 0));
        int maxOptionHeight = Ui.dp(activity, 140);
        for (String optId : List.of("opt-1", "opt-2", "opt-3")) {
          View optView = activity.root.findViewWithTag("poll-result:" + optId);
          if (optView == null) throw new AssertionError("Missing result row " + optId);
          Rect rect = new Rect();
          boolean visible = optView.getGlobalVisibleRect(rect);
          if (!visible || optView.getHeight() <= 0 || optView.getHeight() >= maxOptionHeight) {
            throw new AssertionError("Abnormal result row " + optId + " h=" + optView.getHeight() + " visible=" + visible);
          }
        }
        View discussion = activity.root.findViewWithTag("community-discussion");
        if (discussion == null || discussion.getHeight() <= 0) {
          throw new AssertionError("Discussion crushed after voting: " + (discussion == null ? "null" : discussion.getHeight()));
        }
        reportLog.append("--- DISCUSSION ---\n");
        reportLog.append(dumpTree(discussion, 0));
        View entry = activity.root.findViewWithTag("community-comment-entry");
        View c1 = activity.root.findViewWithTag("community-comment:c-1");
        if (entry == null || entry.getHeight() <= 0 || !entry.getGlobalVisibleRect(new Rect())) {
          throw new AssertionError("Comment entry not visible/clickable after voting");
        }
        if (c1 == null || c1.getHeight() <= 0 || !c1.getGlobalVisibleRect(new Rect())) {
          throw new AssertionError("Comment c-1 not visible after voting");
        }
        View dock = activity.root.findViewWithTag("community-comment-dock-entry");
        if (dock == null || dock.getHeight() <= 0) {
          throw new AssertionError("Comment dock missing");
        }
        reportLog.append("DOCK_ENTRY h=").append(dock.getHeight()).append(" w=").append(dock.getWidth()).append('\n');
      });

      tapCenter(activity.root.findViewWithTag("community-comment-entry"));
      long until = SystemClock.uptimeMillis() + 5000;
      boolean composerOpened = false;
      while (SystemClock.uptimeMillis() < until && !composerOpened) {
        var rootNode = getUiAutomation().getRootInActiveWindow();
        if (rootNode != null) {
          var nodes = rootNode.findAccessibilityNodeInfosByText("发送");
          for (AccessibilityNodeInfo n : nodes) {
            if (n.isClickable()) { composerOpened = true; break; }
          }
        }
        if (!composerOpened) SystemClock.sleep(60);
      }
      if (!composerOpened) throw new AssertionError("Comment composer did not open on tap after voting");
      reportLog.append("COMMENT_COMPOSER_OPENED=true\n");
      result.putString("stream", reportLog.toString());
      finish(-1, result);
    } catch (Throwable e) {
      result.putString("stream", android.util.Log.getStackTraceString(e) + "\n" + reportLog);
      finish(1, result);
    } finally {
      if (activity != null) ui(() -> activity.finish());
      getTargetContext().deleteSharedPreferences(ns);
    }
  }
}
