package cn.edu.bjtu.foodtime.data.remote;

import cn.edu.bjtu.foodtime.domain.model.Models.DirectMessage;
import cn.edu.bjtu.foodtime.domain.model.Models.Notice;
import cn.edu.bjtu.foodtime.domain.repository.FoodtimeRepository.RealtimeListener;
import cn.edu.bjtu.foodtime.domain.repository.RepositoryException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import okhttp3.Call;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.json.JSONArray;
import org.json.JSONObject;

/** Manages OkHttp WebSocket (direct messages) and SSE (notices rollout & recall) cleanly off the UI thread. */
final class RealtimeClients {
  interface Sink {
    Notice parseNotice(JSONObject json);
    DirectMessage parseDirectMessage(JSONObject json);
    void onWsConnected(long unreadCount);
    void onWsMessage(DirectMessage message);
    void onWsUnread(long unreadCount);
    void onWsRead(String conversationId);
    void onSseNoticeUnread(long unreadCount);
    void onSseRecall(String noticeId, long unreadCount);
  }

  private final HttpTransport http;
  private final Sink sink;
  private final CopyOnWriteArrayList<RealtimeListener> listeners = new CopyOnWriteArrayList<>();
  private final ConcurrentHashMap<String, CompletableFuture<DirectMessage>> pendingSends = new ConcurrentHashMap<>();
  private final AtomicBoolean active = new AtomicBoolean(false);
  private final AtomicBoolean wsOpen = new AtomicBoolean(false);
  private final AtomicLong generation = new AtomicLong();
  private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread t = new Thread(r, "foodtime-realtime-sched");
    t.setDaemon(true);
    return t;
  });
  private final ExecutorService sseWorker = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "foodtime-notice-sse");
    t.setDaemon(true);
    return t;
  });

  private volatile WebSocket socket;
  private volatile Call sseCall;
  private volatile int wsAttempts;
  private volatile int sseAttempts;

  RealtimeClients(HttpTransport http, Sink sink) {
    this.http = http;
    this.sink = sink;
  }

  void start() {
    if (!http.hasSessionCookie()) return;
    if (active.compareAndSet(false, true)) {
      long gen = generation.incrementAndGet();
      wsAttempts = 0;
      sseAttempts = 0;
      connectWs(gen);
      sseWorker.execute(() -> runSseLoop(gen));
    } else if (!wsOpen.get()) {
      long gen = generation.get();
      connectWs(gen);
    }
  }

  void stop() {
    active.set(false);
    wsOpen.set(false);
    generation.incrementAndGet();
    WebSocket ws = socket;
    socket = null;
    if (ws != null) {
      try { ws.close(1000, "logout"); } catch (RuntimeException ignored) {}
    }
    Call call = sseCall;
    sseCall = null;
    if (call != null) call.cancel();
    for (var entry : pendingSends.entrySet()) {
      CompletableFuture<DirectMessage> future = pendingSends.remove(entry.getKey());
      if (future != null) future.cancel(false);
    }
    notifyStatus(false);
  }

  boolean isWsConnected() {
    return active.get() && wsOpen.get() && socket != null;
  }

  DirectMessage sendDirectMessageViaWs(String conversationId, String content, String clientRequestId) {
    WebSocket ws = socket;
    if (!isWsConnected() || ws == null) return null;
    CompletableFuture<DirectMessage> ack = new CompletableFuture<>();
    pendingSends.put(clientRequestId, ack);
    try {
      JSONObject frame = new JSONObject();
      frame.put("type", "send");
      frame.put("conversationId", conversationId);
      frame.put("content", content);
      frame.put("clientRequestId", clientRequestId);
      if (!ws.send(frame.toString())) {
        pendingSends.remove(clientRequestId);
        return null;
      }
      return ack.get(8, TimeUnit.SECONDS);
    } catch (ExecutionException failure) {
      if (failure.getCause() instanceof RepositoryException repoErr) throw repoErr;
      return null;
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      return null;
    } catch (Exception fallback) {
      return null;
    } finally {
      pendingSends.remove(clientRequestId);
    }
  }

  boolean markReadViaWs(String conversationId) {
    WebSocket ws = socket;
    if (!isWsConnected() || ws == null) return false;
    try {
      JSONObject frame = new JSONObject();
      frame.put("type", "read");
      frame.put("conversationId", conversationId);
      return ws.send(frame.toString());
    } catch (Exception ignored) {
      return false;
    }
  }

  AutoCloseable addListener(RealtimeListener listener) {
    if (listener == null) return () -> {};
    listeners.add(listener);
    return () -> listeners.remove(listener);
  }

  private void connectWs(long expectedGen) {
    if (!active.get() || expectedGen != generation.get() || !http.hasSessionCookie()) return;
    try {
      socket = http.openWebSocket("ws/direct-messages", new WebSocketListener() {
        @Override public void onOpen(WebSocket ws, Response response) {
          if (!active.get() || expectedGen != generation.get()) {
            ws.close(1000, "stale");
            return;
          }
          wsAttempts = 0;
        }

        @Override public void onMessage(WebSocket ws, String text) {
          if (!active.get() || expectedGen != generation.get()) return;
          handleWsFrame(text);
        }

        @Override public void onClosing(WebSocket ws, int code, String reason) {
          ws.close(1000, null);
        }

        @Override public void onClosed(WebSocket ws, int code, String reason) {
          onWsDisconnected(expectedGen, code == 1008 || code == 4401 || code == 4403);
        }

        @Override public void onFailure(WebSocket ws, Throwable t, Response response) {
          boolean forbidden = response != null && (response.code() == 401 || response.code() == 403);
          onWsDisconnected(expectedGen, forbidden);
        }
      });
    } catch (IOException | RuntimeException err) {
      onWsDisconnected(expectedGen, false);
    }
  }

  private void onWsDisconnected(long expectedGen, boolean fatalAuth) {
    wsOpen.set(false);
    socket = null;
    for (var entry : pendingSends.entrySet()) {
      CompletableFuture<DirectMessage> f = pendingSends.remove(entry.getKey());
      if (f != null) f.complete(null);
    }
    notifyStatus(false);
    if (fatalAuth || !active.get() || expectedGen != generation.get()) return;
    long delay = Math.min(15_000L, 1000L * (1L << Math.min(wsAttempts++, 4)));
    scheduler.schedule(() -> connectWs(expectedGen), delay, TimeUnit.MILLISECONDS);
  }

  private void handleWsFrame(String raw) {
    try {
      JSONObject frame = new JSONObject(raw);
      String type = frame.optString("type", "");
      switch (type) {
        case "connected" -> {
          wsOpen.set(true);
          notifyStatus(true);
          long unread = frame.optLong("unreadCount", 0L);
          sink.onWsConnected(unread);
          for (var l : listeners) l.onDirectUnread(unread);
        }
        case "ack" -> {
          String reqId = frame.optString("clientRequestId", "");
          JSONObject msgJson = frame.optJSONObject("message");
          DirectMessage msg = msgJson == null ? null : sink.parseDirectMessage(msgJson);
          if (msg != null) {
            sink.onWsMessage(msg);
            CompletableFuture<DirectMessage> f = pendingSends.remove(reqId);
            if (f != null) f.complete(msg);
            for (var l : listeners) l.onDirectMessage(msg);
          }
        }
        case "message" -> {
          JSONObject msgJson = frame.optJSONObject("message");
          if (msgJson != null) {
            DirectMessage msg = sink.parseDirectMessage(msgJson);
            sink.onWsMessage(msg);
            for (var l : listeners) l.onDirectMessage(msg);
          }
        }
        case "unread" -> {
          long unread = frame.optLong("unreadCount", 0L);
          sink.onWsUnread(unread);
          for (var l : listeners) l.onDirectUnread(unread);
        }
        case "read" -> {
          String cid = frame.optString("conversationId", "");
          if (!cid.isBlank()) sink.onWsRead(cid);
        }
        case "error" -> {
          String reqId = frame.optString("clientRequestId", "");
          String code = frame.optString("code", "SEND_FAILED");
          String msg = frame.optString("message", "发送失败");
          long retryAfter = frame.optLong("retryAfter", 0L);
          int status = "VISITOR_READ_ONLY".equals(code) || "DIRECT_MESSAGE_UNAVAILABLE".equals(code) ? 403 : 400;
          if (!reqId.isBlank()) {
            CompletableFuture<DirectMessage> f = pendingSends.remove(reqId);
            if (f != null) f.completeExceptionally(new RepositoryException(status, code, msg, retryAfter));
          }
        }
        default -> {}
      }
    } catch (Exception ignored) {
      /* Ignore malformed server frame. */
    }
  }

  private void runSseLoop(long expectedGen) {
    while (active.get() && expectedGen == generation.get() && http.hasSessionCookie()) {
      try {
        Call call = http.openSseCall("users/me/notices/stream");
        sseCall = call;
        try (Response resp = call.execute()) {
          if (resp.code() == 401 || resp.code() == 403) {
            return;
          }
          if (resp.isSuccessful() && resp.body() != null) {
            sseAttempts = 0;
            try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(resp.body().byteStream(), StandardCharsets.UTF_8))) {
              String eventName = "message";
              StringBuilder data = new StringBuilder();
              String line;
              while (active.get() && expectedGen == generation.get() && (line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                  if (data.length() > 0) {
                    dispatchSseEvent(eventName, data.toString());
                    data.setLength(0);
                    eventName = "message";
                  }
                } else if (line.startsWith("event:")) {
                  eventName = line.substring(6).trim();
                } else if (line.startsWith("data:")) {
                  if (data.length() > 0) data.append('\n');
                  data.append(line.substring(5).trim());
                }
              }
            }
          }
        }
      } catch (IOException | RuntimeException ignored) {
        /* Reconnect with exponential backoff below. */
      }
      if (!active.get() || expectedGen != generation.get()) return;
      long delay = Math.min(15_000L, 1000L * (1L << Math.min(sseAttempts++, 4)));
      try {
        Thread.sleep(delay);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
        return;
      }
    }
  }

  private void dispatchSseEvent(String eventName, String payloadRaw) {
    try {
      JSONObject j = new JSONObject(payloadRaw);
      long serverTimeMs = j.optLong("serverTimeMs", System.currentTimeMillis());
      switch (eventName) {
        case "snapshot" -> {
          long unread = j.optLong("unreadCount", 0L);
          sink.onSseNoticeUnread(unread);
          List<Notice> notices = new ArrayList<>();
          JSONArray arr = j.optJSONArray("activeNotices");
          if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
              JSONObject item = arr.optJSONObject(i);
              if (item != null && !item.optBoolean("dontShowAgain")) notices.add(sink.parseNotice(item));
            }
          }
          List<String> recalledIds = new ArrayList<>();
          JSONArray rArr = j.optJSONArray("recalledIds");
          if (rArr != null) {
            for (int i = 0; i < rArr.length(); i++) {
              String rid = rArr.optString(i, "");
              if (!rid.isBlank()) recalledIds.add(rid);
            }
          }
          for (var l : listeners) l.onNoticeSnapshot(notices, recalledIds, unread, serverTimeMs);
        }
        case "notice" -> {
          long unread = j.optLong("unreadCount", 0L);
          sink.onSseNoticeUnread(unread);
          boolean suppressed = j.optBoolean("suppressed");
          JSONObject nj = j.optJSONObject("notice");
          if (nj != null) {
            Notice notice = sink.parseNotice(nj);
            for (var l : listeners) l.onNoticePush(notice, unread, serverTimeMs, suppressed);
          }
        }
        case "notice-recall" -> {
          String id = j.optString("noticeId", "");
          long unread = j.optLong("unreadCount", 0L);
          sink.onSseRecall(id, unread);
          if (!id.isBlank()) {
            for (var l : listeners) l.onNoticeRecall(id, unread, serverTimeMs);
          }
        }
        default -> {}
      }
    } catch (Exception ignored) {
      /* Ignore invalid SSE JSON payload. */
    }
  }

  private void notifyStatus(boolean connected) {
    for (var l : listeners) l.onRealtimeStatus(connected);
  }
}
