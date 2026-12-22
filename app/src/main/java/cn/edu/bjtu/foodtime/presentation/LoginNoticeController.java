package cn.edu.bjtu.foodtime.presentation;

import android.os.Handler;
import android.os.Looper;
import cn.edu.bjtu.foodtime.domain.model.Models.Notice;
import cn.edu.bjtu.foodtime.domain.repository.FoodtimeRepository;
import java.util.*;
import java.util.concurrent.Executor;

/** Retained across Activity recreation, reset on logout; listens to SSE rollout/recall + timestamp expiry. */
final class LoginNoticeController {
  private final Handler main = new Handler(Looper.getMainLooper());
  private String actor = "";
  private int epoch;
  private boolean checked, checking;
  private Object owner;
  private Runnable observer;
  private final Set<String> delivered = new HashSet<>();
  private final Set<String> recalled = new HashSet<>();
  private final LinkedHashMap<String, Notice> queued = new LinkedHashMap<>();
  private boolean remaining;
  private FoodtimeRepository repository;
  private Executor executor;
  private long clockOffsetMs;
  private final Runnable expiryTask = this::onPendingExpired;
  Notice pending;
  boolean saving, dontShowAgain;
  String error = "", checkError = "";

  void attach(Object owner, Runnable observer) {
    this.owner = owner;
    this.observer = observer;
  }

  void detach(Object owner) {
    if (this.owner == owner) {
      this.owner = null;
      observer = null;
    }
  }

  private void changed() {
    if (observer != null) observer.run();
  }

  private long serverNowMs() {
    return System.currentTimeMillis() + clockOffsetMs;
  }

  void syncServerTime(long serverTimeMs) {
    if (serverTimeMs > 0L) clockOffsetMs = serverTimeMs - System.currentTimeMillis();
  }

  private static String deliveryKey(Notice item) {
    return item == null ? "" : item.id() + ":" + Math.max(1L, item.popupRevision());
  }

  private boolean eligible(Notice item) {
    if (item == null || item.id().isBlank() || item.content().isBlank()) return false;
    if (delivered.contains(deliveryKey(item)) || recalled.contains(item.id())) return false;
    long now = serverNowMs();
    if (item.recalledAt() > 0L && now >= item.recalledAt()) {
      recalled.add(item.id());
      return false;
    }
    if (item.displayEndsAt() > 0L && now >= item.displayEndsAt()) return false;
    if (item.displayStartsAt() > 0L && now < item.displayStartsAt()) return false;
    return item.enabled();
  }

  private void scheduleExpiry(Notice item) {
    main.removeCallbacks(expiryTask);
    if (item == null || item.displayEndsAt() <= 0L) return;
    long waitMs = item.displayEndsAt() - serverNowMs();
    if (waitMs <= 0L) {
      main.post(expiryTask);
    } else {
      main.postDelayed(expiryTask, Math.min(waitMs, 86_400_000L));
    }
  }

  private void onPendingExpired() {
    if (pending == null) return;
    if (pending.displayEndsAt() > 0L && serverNowMs() >= pending.displayEndsAt()) {
      advance();
    } else {
      scheduleExpiry(pending);
    }
  }

  void reset() {
    epoch++;
    actor = "";
    checked = false;
    checking = false;
    pending = null;
    saving = false;
    dontShowAgain = false;
    error = "";
    checkError = "";
    remaining = false;
    clockOffsetMs = 0L;
    delivered.clear();
    recalled.clear();
    queued.clear();
    main.removeCallbacks(expiryTask);
    changed();
  }

  void onSseSnapshot(List<Notice> activeNotices, List<String> recalledIds, long serverTimeMs) {
    main.post(() -> {
      syncServerTime(serverTimeMs);
      if (recalledIds != null) {
        for (String rid : recalledIds) {
          recalled.add(rid);
          queued.remove(rid);
        }
      }
      if (pending != null && !eligible(pending)) {
        pending = null;
        scheduleExpiry(null);
      }
      if (pending == null && activeNotices != null) {
        for (Notice item : activeNotices) {
          if (!eligible(item)) continue;
          if (pending == null) pending = item;
          else queued.put(item.id(), item);
        }
        remaining = !queued.isEmpty();
        scheduleExpiry(pending);
      }
      changed();
    });
  }

  void onSsePush(Notice notice, long serverTimeMs, boolean suppressed) {
    main.post(() -> {
      syncServerTime(serverTimeMs);
      if (notice == null || suppressed) return;
      recalled.remove(notice.id());
      if (!eligible(notice)) return;
      if (pending == null) {
        pending = notice;
        scheduleExpiry(notice);
        changed();
      } else if (pending.id().equals(notice.id()) && notice.popupRevision() > pending.popupRevision()) {
        queued.remove(notice.id());
        pending = notice;
        dontShowAgain = false;
        error = "";
        scheduleExpiry(notice);
        changed();
      } else if (!pending.id().equals(notice.id())) {
        queued.put(notice.id(), notice);
        remaining = true;
      }
    });
  }

  void onSseRecall(String noticeId, long serverTimeMs) {
    main.post(() -> {
      syncServerTime(serverTimeMs);
      if (noticeId == null || noticeId.isBlank()) return;
      recalled.add(noticeId);
      queued.remove(noticeId);
      if (pending != null && noticeId.equals(pending.id())) {
        advance();
      }
    });
  }

  void check(FoodtimeRepository repo, Executor executor) {
    this.repository = repo;
    this.executor = executor;
    if (repo.currentUser() == null) return;
    String user = repo.currentUser().id();
    if (!actor.equals(user)) {
      reset();
      actor = user;
    }
    if (checked) return;
    checked = true;
    checking = true;
    int ticket = epoch;
    executor.execute(() -> {
      List<Notice> notices = List.of();
      RuntimeException failure = null;
      try {
        notices = repo.currentNotices();
        if (notices == null || notices.size() > 2 || notices.stream().anyMatch(Objects::isNull))
          throw new IllegalStateException("公告响应异常");
      } catch (RuntimeException e) {
        failure = e;
      }
      List<Notice> result = notices;
      RuntimeException problem = failure;
      main.post(() -> {
        if (ticket != epoch || repo.currentUser() == null || !user.equals(repo.currentUser().id())) return;
        checking = false;
        if (problem == null) {
          List<Notice> fresh = new ArrayList<>();
          for (Notice item : result) {
            if (item.recalledAt() > 0L) recalled.add(item.id());
            if (eligible(item)) fresh.add(item);
          }
          queued.clear();
          if (!fresh.isEmpty()) {
            pending = fresh.get(0);
            for (int i = 1; i < fresh.size(); i++) queued.put(fresh.get(i).id(), fresh.get(i));
          } else {
            pending = null;
          }
          remaining = !queued.isEmpty();
          scheduleExpiry(pending);
        }
        checkError = problem == null ? "" : "公告暂时无法加载，可在通知信箱重试";
        changed();
      });
    });
  }

  void retry(FoodtimeRepository repo, Executor executor) {
    if (checking) return;
    epoch++;
    checked = false;
    checkError = "";
    check(repo, executor);
  }

  void close() {
    if (!saving) advance();
  }

  private void advance() {
    if (pending != null) delivered.add(deliveryKey(pending));
    pending = null;
    error = "";
    dontShowAgain = false;
    main.removeCallbacks(expiryTask);
    Iterator<Notice> it = queued.values().iterator();
    while (it.hasNext()) {
      Notice candidate = it.next();
      it.remove();
      if (eligible(candidate)) {
        pending = candidate;
        remaining = !queued.isEmpty();
        scheduleExpiry(pending);
        changed();
        return;
      }
    }
    boolean next = remaining;
    remaining = false;
    changed();
    if (next && repository != null && executor != null) {
      checked = false;
      check(repository, executor);
    }
  }

  void foreground(FoodtimeRepository repo, Executor executor) {
    if (pending != null && !eligible(pending)) advance();
    if (pending == null && !checking) {
      checked = false;
      check(repo, executor);
    }
  }

  void confirm(FoodtimeRepository repo, Executor executor) {
    if (saving || pending == null) return;
    int ticket = epoch;
    String id = pending.id(), user = actor;
    boolean suppress = dontShowAgain;
    saving = true;
    error = "";
    changed();
    executor.execute(() -> {
      RuntimeException failure = null;
      try {
        repo.confirmNotice(id, suppress);
      } catch (RuntimeException e) {
        failure = e;
      }
      RuntimeException problem = failure;
      main.post(() -> {
        if (ticket != epoch || repo.currentUser() == null || !user.equals(repo.currentUser().id())) return;
        saving = false;
        if (problem == null) {
          advance();
        } else {
          error = "确认失败，请重试";
        }
        changed();
      });
    });
  }
}
