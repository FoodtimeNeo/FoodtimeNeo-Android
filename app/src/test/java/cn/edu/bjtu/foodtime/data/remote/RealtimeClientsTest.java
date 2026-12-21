package cn.edu.bjtu.foodtime.data.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import cn.edu.bjtu.foodtime.domain.model.Models.DirectMessage;
import cn.edu.bjtu.foodtime.domain.model.Models.Notice;
import cn.edu.bjtu.foodtime.domain.repository.FoodtimeRepository.AdminNotice;
import cn.edu.bjtu.foodtime.domain.repository.FoodtimeRepository.RealtimeListener;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class RealtimeClientsTest {
  private ServerSocket server;
  private ExecutorService pool;
  private HttpTransport http;
  private String baseUrl;
  private volatile Socket heldWsSocket;
  private volatile Socket heldSseSocket;

  @Before
  public void setUp() throws Exception {
    server = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
    pool = Executors.newCachedThreadPool();
    baseUrl = "http://127.0.0.1:" + server.getLocalPort() + "/api/v1/";
    CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    HttpCookie session = new HttpCookie("FOODTIME_SESSION", "unit-test-session");
    session.setPath("/");
    cookies.getCookieStore().add(URI.create(baseUrl), session);
    http = new HttpTransport(baseUrl, cookies);
  }

  @After
  public void tearDown() {
    closeQuietly(heldWsSocket);
    closeQuietly(heldSseSocket);
    if (server != null) {
      try { server.close(); } catch (IOException ignored) {}
    }
    if (pool != null) pool.shutdownNow();
  }

  @Test
  public void wsSendAckReadPushAndSseSnapshotNoticeRecallWorkTogether() throws Exception {
    CountDownLatch connectedLatch = new CountDownLatch(1);
    CountDownLatch sseRecallLatch = new CountDownLatch(1);
    CountDownLatch readFrameLatch = new CountDownLatch(1);
    List<String> events = new CopyOnWriteArrayList<>();

    pool.submit(() -> {
      while (!server.isClosed()) {
        try {
          Socket socket = server.accept();
          pool.submit(() -> handleConnection(socket, readFrameLatch));
        } catch (IOException ignored) {
          break;
        }
      }
    });

    RealtimeClients clients = new RealtimeClients(http, new RealtimeClients.Sink() {
      @Override public Notice parseNotice(JSONObject json) {
        return new Notice(
            json.optString("id", ""),
            json.optString("content", ""),
            json.optLong("publishedAtMs", 1000L),
            json.optBoolean("isUpdate", false));
      }

      @Override public DirectMessage parseDirectMessage(JSONObject json) {
        return new DirectMessage(
            json.optString("id", ""),
            json.optString("conversationId", ""),
            json.optString("senderId", ""),
            json.optString("content", ""),
            json.optLong("sentAtMs", 2000L));
      }

      @Override public void onWsConnected(long unreadCount) {
        events.add("ws-connected:" + unreadCount);
        connectedLatch.countDown();
      }

      @Override public void onWsMessage(DirectMessage message) {
        events.add("ws-msg:" + message.id() + "@" + message.createdAt());
      }

      @Override public void onWsUnread(long unreadCount) {
        events.add("ws-unread:" + unreadCount);
      }

      @Override public void onWsRead(String conversationId) {}

      @Override public void onSseNoticeUnread(long unreadCount) {
        events.add("sse-unread:" + unreadCount);
      }

      @Override public void onSseRecall(String noticeId, long unreadCount) {
        events.add("sse-recall:" + noticeId);
        sseRecallLatch.countDown();
      }
    });

    List<String> listenerLog = new CopyOnWriteArrayList<>();
    AutoCloseable reg = clients.addListener(new RealtimeListener() {
      @Override public void onNoticeSnapshot(List<Notice> activeNotices, List<String> recalledIds, long unreadCount, long serverTimeMs) {
        listenerLog.add("snapshot:" + activeNotices.size() + ":" + recalledIds);
      }

      @Override public void onNoticePush(Notice notice, long unreadCount, long serverTimeMs, boolean suppressed) {
        listenerLog.add("push:" + notice.id() + ":" + suppressed);
      }

      @Override public void onNoticeRecall(String noticeId, long unreadCount, long serverTimeMs) {
        listenerLog.add("recall:" + noticeId);
      }
    });

    try {
      clients.start();
      assertTrue("WS should connect promptly", connectedLatch.await(5, TimeUnit.SECONDS));
      assertTrue(clients.isWsConnected());
      assertTrue("SSE should receive snapshot/notice/recall", sseRecallLatch.await(5, TimeUnit.SECONDS));

      DirectMessage sent = clients.sendDirectMessageViaWs("conv-1", "食堂新品推荐", "req-42");
      assertNotNull(sent);
      assertEquals("m-ack", sent.id());
      assertEquals("食堂新品推荐", sent.content());
      assertEquals(1760000123456L, sent.createdAt());

      assertTrue(clients.markReadViaWs("conv-1"));
      assertTrue("Server should receive read WS frame", readFrameLatch.await(5, TimeUnit.SECONDS));

      assertTrue(events.contains("ws-connected:2"));
      assertTrue(events.contains("sse-recall:n-1"));
      assertTrue(listenerLog.contains("snapshot:1:[n-old]"));
      assertTrue(listenerLog.contains("push:n-2:false"));
      assertTrue(listenerLog.contains("recall:n-1"));
    } finally {
      reg.close();
      clients.stop();
    }
  }

  @Test
  public void recallAdminNoticeParsesRecalledStatusAndRolloutProgress() throws Exception {
    pool.submit(() -> {
      while (!server.isClosed()) {
        try (Socket socket = server.accept()) {
          List<String> lines = readHttpHeaders(socket.getInputStream());
          if (lines.isEmpty()) continue;
          String reqLine = lines.get(0);
          String jsonBody;
          if (reqLine.contains("/auth/csrf")) {
            jsonBody = "{\"code\":\"OK\",\"data\":{\"token\":\"csrf-unit-1\"}}";
          } else {
            jsonBody = "{\"code\":\"OK\",\"data\":{"
                + "\"id\":\"n-9\","
                + "\"title\":\"临时通知\","
                + "\"content\":\"已撤回正文\","
                + "\"status\":\"recalled\","
                + "\"recalledAt\":\"2026-12-21T12:00:00Z\","
                + "\"publishedAt\":\"2026-12-21T11:00:00Z\","
                + "\"displayStartsAt\":\"2026-12-21T11:00:00Z\","
                + "\"displayEndsAt\":\"2026-12-21T13:00:00Z\","
                + "\"published\":false,"
                + "\"enabled\":false,"
                + "\"isUpdate\":false,"
                + "\"rollout\":{\"state\":\"completed\",\"dispatchedCount\":25,\"totalTargets\":25,"
                + "\"batchSize\":50,\"intervalMs\":300,\"serverLoadLevel\":\"LOW\"}"
                + "}}";
          }
          byte[] body = jsonBody.getBytes(StandardCharsets.UTF_8);
          OutputStream out = socket.getOutputStream();
          out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: "
              + body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
          out.write(body);
          out.flush();
        } catch (IOException ignored) {
          break;
        }
      }
    });

    RemoteRepository repo = new RemoteRepository(baseUrl, http);
    AdminNotice recalled = repo.recallAdminNotice("n-9");
    assertEquals("n-9", recalled.id());
    assertEquals("recalled", recalled.status());
    assertEquals("2026-12-21T12:00:00Z", recalled.recalledAt());
    assertEquals("completed", recalled.rolloutState());
    assertEquals(25, recalled.rolloutDispatched());
    assertEquals(25, recalled.rolloutTotal());
    assertEquals("LOW", recalled.serverLoadLevel());
    assertEquals(Integer.valueOf(50), recalled.schedule().rolloutBatchSize());
    assertEquals(Integer.valueOf(300), recalled.schedule().rolloutIntervalMs());
  }

  private void handleConnection(Socket socket, CountDownLatch readFrameLatch) {
    try {
      InputStream in = socket.getInputStream();
      OutputStream out = socket.getOutputStream();
      List<String> lines = readHttpHeaders(in);
      if (lines.isEmpty()) {
        socket.close();
        return;
      }
      String requestLine = lines.get(0);
      Map<String, String> headers = new HashMap<>();
      for (int i = 1; i < lines.size(); i++) {
        int colon = lines.get(i).indexOf(':');
        if (colon > 0) {
          headers.put(lines.get(i).substring(0, colon).trim().toLowerCase(Locale.ROOT),
              lines.get(i).substring(colon + 1).trim());
        }
      }

      if (requestLine.contains("/ws/direct-messages")) {
        heldWsSocket = socket;
        String key = headers.get("sec-websocket-key");
        String accept = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-1")
                .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
        out.write(("HTTP/1.1 101 Switching Protocols\r\n"
            + "Upgrade: websocket\r\n"
            + "Connection: Upgrade\r\n"
            + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.flush();
        writeWsTextFrame(out, "{\"type\":\"connected\",\"unreadCount\":2}");

        while (!socket.isClosed()) {
          String payload = readWsTextFrame(in);
          if (payload == null) break;
          JSONObject frame = new JSONObject(payload);
          String type = frame.optString("type", "");
          if ("send".equals(type)) {
            JSONObject ack = new JSONObject();
            ack.put("type", "ack");
            ack.put("clientRequestId", frame.optString("clientRequestId"));
            ack.put("message", new JSONObject()
                .put("id", "m-ack")
                .put("conversationId", frame.optString("conversationId"))
                .put("senderId", "u1")
                .put("content", frame.optString("content"))
                .put("sentAtMs", 1760000123456L));
            writeWsTextFrame(out, ack.toString());
          } else if ("read".equals(type)) {
            readFrameLatch.countDown();
          }
        }
        return;
      }

      if (requestLine.contains("/users/me/notices/stream")) {
        heldSseSocket = socket;
        out.write(("HTTP/1.1 200 OK\r\n"
            + "Content-Type: text/event-stream; charset=utf-8\r\n"
            + "Cache-Control: no-cache\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        String sseBody =
            "event: snapshot\n"
                + "data: {\"serverTimeMs\":1760000000000,\"unreadCount\":1,"
                + "\"activeNotices\":[{\"id\":\"n-1\",\"content\":\"首条公告\",\"publishedAtMs\":1760000000000}],"
                + "\"recalledIds\":[\"n-old\"]}\n\n"
                + "event: notice\n"
                + "data: {\"serverTimeMs\":1760000001000,\"unreadCount\":2,\"suppressed\":false,"
                + "\"notice\":{\"id\":\"n-2\",\"content\":\"滚动下发\",\"publishedAtMs\":1760000001000}}\n\n"
                + "event: notice-recall\n"
                + "data: {\"serverTimeMs\":1760000002000,\"unreadCount\":1,\"noticeId\":\"n-1\"}\n\n";
        out.write(sseBody.getBytes(StandardCharsets.UTF_8));
        out.flush();
        while (!socket.isClosed()) {
          if (in.read() == -1) break;
        }
      }
    } catch (Exception ignored) {
      closeQuietly(socket);
    }
  }

  private static List<String> readHttpHeaders(InputStream in) throws IOException {
    List<String> lines = new ArrayList<>();
    ByteArrayOutputStream line = new ByteArrayOutputStream();
    int prev = -1;
    int b;
    while ((b = in.read()) != -1) {
      if (b == '\n') {
        byte[] bytes = line.toByteArray();
        int len = bytes.length > 0 && bytes[bytes.length - 1] == '\r' ? bytes.length - 1 : bytes.length;
        String text = new String(bytes, 0, len, StandardCharsets.US_ASCII);
        line.reset();
        if (text.isEmpty()) break;
        lines.add(text);
      } else {
        line.write(b);
      }
      prev = b;
    }
    return lines;
  }

  private static void writeWsTextFrame(OutputStream out, String text) throws IOException {
    byte[] payload = text.getBytes(StandardCharsets.UTF_8);
    out.write(0x81);
    if (payload.length < 126) {
      out.write(payload.length);
    } else {
      out.write(126);
      out.write((payload.length >> 8) & 0xFF);
      out.write(payload.length & 0xFF);
    }
    out.write(payload);
    out.flush();
  }

  private static String readWsTextFrame(InputStream in) throws IOException {
    int b0 = in.read();
    if (b0 == -1 || (b0 & 0x0F) == 0x08) return null;
    int b1 = in.read();
    if (b1 == -1) throw new EOFException();
    boolean masked = (b1 & 0x80) != 0;
    int len = b1 & 0x7F;
    if (len == 126) {
      int hi = in.read();
      int lo = in.read();
      if (hi == -1 || lo == -1) throw new EOFException();
      len = (hi << 8) | lo;
    }
    byte[] mask = new byte[4];
    if (masked) readFully(in, mask);
    byte[] payload = new byte[len];
    readFully(in, payload);
    if (masked) {
      for (int i = 0; i < len; i++) payload[i] = (byte) (payload[i] ^ mask[i & 3]);
    }
    return new String(payload, StandardCharsets.UTF_8);
  }

  private static void readFully(InputStream in, byte[] dst) throws IOException {
    int off = 0;
    while (off < dst.length) {
      int n = in.read(dst, off, dst.length - off);
      if (n < 0) throw new EOFException();
      off += n;
    }
  }

  private static void closeQuietly(Socket socket) {
    if (socket != null) {
      try { socket.close(); } catch (IOException ignored) {}
    }
  }
}
