package cn.edu.bjtu.foodtime.data.remote;

import static org.junit.Assert.*;

import cn.edu.bjtu.foodtime.domain.model.CommunityPins;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityAuthor;
import cn.edu.bjtu.foodtime.domain.repository.RepositoryException;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;

/** Verifies author homepage data parsing, block access-denied handling, and pin author userId mapping. */
public class CommunityAuthorRepositoryTest {
  private ServerSocket server;
  private ExecutorService workers;
  private RemoteRepository repo;
  private volatile boolean blockedByTarget;
  private volatile boolean blockedByViewer;
  private volatile String lastReportType = "";
  private volatile String lastReportTarget = "";

  @Before
  public void start() throws Exception {
    server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
    workers = Executors.newCachedThreadPool();
    workers.submit(() -> {
      while (!server.isClosed()) {
        try {
          Socket socket = server.accept();
          workers.submit(() -> handle(socket));
        } catch (IOException e) {
          if (!server.isClosed()) throw new UncheckedIOException(e);
        }
      }
    });
    String base = "http://127.0.0.1:" + server.getLocalPort() + "/api/v1/";
    repo = new RemoteRepository(base, new HttpTransport(base));
  }

  @After
  public void stop() throws Exception {
    server.close();
    workers.shutdownNow();
  }

  @Test
  public void authorProfilePostsPinsAndBlockedStateMatchContract() throws Exception {
    repo.restoreSession();

    CommunityAuthor author = repo.communityAuthor("author-1");
    assertEquals("author-1", author.id());
    assertEquals("干饭学长", author.displayName());
    assertEquals(18L, author.followerCount());
    assertFalse(author.blockedByMe());

    blockedByViewer = true;
    CommunityAuthor selfBlocked = repo.communityAuthor("author-1");
    assertTrue(selfBlocked.blockedByMe());
    blockedByViewer = false;

    blockedByTarget = true;
    RepositoryException denied = assertThrows(RepositoryException.class,
        () -> repo.communityAuthor("author-1"));
    assertEquals(403, denied.status());
    assertEquals("AUTHOR_BLOCKED", denied.code());
    assertEquals("该用户拒绝了你的访问", denied.getMessage());

    RepositoryException postsDenied = assertThrows(RepositoryException.class,
        () -> repo.discoverPosts("author-1", false, "", ""));
    assertEquals(403, postsDenied.status());
    assertEquals("该用户拒绝了你的访问", postsDenied.getMessage());

    var pins = repo.managedPins();
    assertEquals(1, pins.items().size());
    CommunityPins.Entry entry = pins.items().get(0);
    assertEquals("author-1", entry.userId());
    assertEquals("干饭学长", entry.userDisplayName());

    repo.reportContent("user", "author-1", "广告骚扰");
    assertEquals("user", lastReportType);
    assertEquals("author-1", lastReportTarget);
  }

  private void handle(Socket socket) {
    try (socket) {
      var in = socket.getInputStream();
      String first = line(in);
      if (first == null) return;
      String line;
      int size = 0;
      while ((line = line(in)) != null && !line.isEmpty()) {
        if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
          size = Integer.parseInt(line.substring(line.indexOf(':') + 1).trim());
        }
      }
      byte[] bytes = in.readNBytes(size);
      String[] parts = first.split(" ");
      String path = parts[1];
      JSONObject body = bytes.length == 0 ? new JSONObject() : new JSONObject(new String(bytes, StandardCharsets.UTF_8));

      int status = 200;
      String code = "OK";
      String message = "ok";
      JSONObject data = new JSONObject();
      if (path.endsWith("/auth/csrf")) {
        data.put("token", "fixture");
      } else if (path.endsWith("/users/me/profile")) {
        data.put("id", "viewer-1").put("email", "viewer@example.test").put("role", "user");
      } else if (path.endsWith("/capabilities")) {
        data.put("capabilities", new JSONArray()).put("revision", "fixture");
      } else if (path.contains("/community/authors/author-1") && blockedByTarget) {
        status = 403;
        code = "AUTHOR_BLOCKED";
        message = "该用户拒绝了你的访问";
      } else if (path.endsWith("/community/authors/author-1")) {
        data.put("id", "author-1")
            .put("displayName", "干饭学长")
            .put("avatarUrl", JSONObject.NULL)
            .put("followerCount", 18L)
            .put("blockedByMe", blockedByViewer);
      } else if (path.endsWith("/admin/community/pins")) {
        JSONArray items = new JSONArray().put(new JSONObject()
            .put("id", "pin-1")
            .put("title", "置顶食记")
            .put("userId", "author-1")
            .put("userDisplayName", "干饭学长")
            .put("status", "approved")
            .put("position", 1));
        data.put("revision", 1L).put("canManage", true).put("items", items);
      } else if (path.endsWith("/reports")) {
        lastReportType = body.getString("targetType");
        lastReportTarget = body.getString("targetId");
      }

      byte[] response = new JSONObject()
          .put("code", code)
          .put("message", message)
          .put("data", data)
          .toString()
          .getBytes(StandardCharsets.UTF_8);
      var out = socket.getOutputStream();
      out.write(("HTTP/1.1 " + status + " OK\r\nContent-Type: application/json\r\nContent-Length: "
          + response.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
      out.write(response);
      out.flush();
    } catch (Exception e) {
      if (!server.isClosed()) throw new RuntimeException(e);
    }
  }

  private static String line(InputStream in) throws IOException {
    var out = new ByteArrayOutputStream();
    int value;
    while ((value = in.read()) != -1 && value != '\n') {
      if (value != '\r') out.write(value);
    }
    return value == -1 && out.size() == 0 ? null : out.toString(StandardCharsets.US_ASCII);
  }
}
