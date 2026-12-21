package cn.edu.bjtu.foodtime.data.remote;

import static org.junit.Assert.*;

import cn.edu.bjtu.foodtime.domain.model.Models.*;
import cn.edu.bjtu.foodtime.domain.repository.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;

/** Verifies poll payload serialization, privacy parsing, voting, and edit locking on RemoteRepository. */
public class CommunityPollRepositoryTest {
  private ServerSocket server;
  private ExecutorService workers;
  private RemoteRepository repo;
  private volatile JSONObject lastSubmitted;
  private volatile String lastMethod = "";
  private volatile String lastPath = "";
  private volatile boolean postVoted;
  private volatile boolean postLocked;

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
  public void submitImagelessPollEditAndVoteSyncsCachedPost() throws Exception {
    repo.restoreSession();

    // 无图无投票被本地校验拒绝
    assertThrows(IllegalArgumentException.class,
        () -> repo.submitCommunityPost("纯文字", "内容", List.of(), "req-bad", "", null));

    // 无图带投票可正常提交并携带 poll 字段
    var pollInput = new CommunityPollInput("今天中午吃哪家？", List.of("学一瓦罐汤", "留园麻辣烫"));
    repo.submitCommunityPost("午饭纠结", "帮我选一家", List.of(), "req-poll-1", "", pollInput);
    assertEquals("POST", lastMethod);
    assertTrue(lastPath.endsWith("/community/posts"));
    assertEquals(0, lastSubmitted.getJSONArray("imageUrls").length());
    assertEquals("今天中午吃哪家？", lastSubmitted.getJSONObject("poll").getString("question"));
    assertEquals(2, lastSubmitted.getJSONObject("poll").getJSONArray("options").length());

    // 未投票详情解析：resultsVisible=false，选项计数和百分比均为 null
    repo.refresh(new ContentRequest(ContentRequest.Query.COMMUNITY_POST, "post-1"));
    CommunityPost beforeVote = repo.communityPost("post-1");
    assertNotNull(beforeVote.poll());
    assertFalse(beforeVote.pollLocked());
    assertFalse(beforeVote.poll().resultsVisible());
    assertNull(beforeVote.poll().options().get(0).voteCount());
    assertNull(beforeVote.poll().options().get(0).percentage());

    // 投票请求后返回 resultsVisible=true 并同步更新缓存帖子
    CommunityPoll voted = repo.voteCommunityPoll("post-1", "opt-2");
    assertTrue(lastPath.endsWith("/community/posts/post-1/poll/vote"));
    assertEquals("opt-2", lastSubmitted.getString("optionId"));
    assertTrue(voted.resultsVisible());
    assertEquals("opt-2", voted.myOptionId());
    assertEquals(Long.valueOf(1L), voted.options().get(1).voteCount());
    assertEquals(Double.valueOf(100.0), voted.options().get(1).percentage());
    assertTrue(repo.communityPost("post-1").poll().resultsVisible());
    assertEquals("opt-2", repo.communityPost("post-1").poll().myOptionId());

    // 点赞同步保留投票与锁定状态
    postLocked = true;
    repo.refresh(new ContentRequest(ContentRequest.Query.COMMUNITY_POST, "post-1"));
    repo.setCommunityLike("post", "post-1", true);
    assertTrue(repo.communityPost("post-1").pollLocked());
    assertNotNull(repo.communityPost("post-1").poll());

    // 过审前删除投票发送 poll=null；不改动投票则省略 poll
    repo.editCommunityPost("post-1", new PostEditRepository.Edit(
        "修改标题", "正文", List.of(), "", 1L, "req-edit-clear", null, true));
    assertTrue(lastSubmitted.has("poll"));
    assertTrue(lastSubmitted.isNull("poll"));

    repo.editCommunityPost("post-1", new PostEditRepository.Edit(
        "无投票修改", "正文", List.of("/api/v1/media/1"), "", 2L, "req-edit-plain"));
    assertFalse(lastSubmitted.has("poll"));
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
      String method = parts[0], path = parts[1];
      lastMethod = method;
      lastPath = path;
      if (bytes.length > 0) lastSubmitted = new JSONObject(new String(bytes, StandardCharsets.UTF_8));

      JSONObject data = new JSONObject();
      if (path.endsWith("/auth/csrf")) {
        data.put("token", "fixture");
      } else if (path.endsWith("/users/me/profile")) {
        data.put("id", "owner").put("email", "fixture@example.test").put("role", "user");
      } else if (path.endsWith("/capabilities")) {
        data.put("capabilities", new JSONArray()).put("revision", "fixture");
      } else if (path.endsWith("/poll/vote")) {
        postVoted = true;
        data = pollJson(true);
      } else if (method.equals("POST") && path.endsWith("/community/posts")) {
        data.put("id", "post-1");
      } else if (method.equals("POST") && path.contains("/likes")) {
        data.put("liked", true).put("likeCount", 1);
      } else if (method.equals("PUT")) {
        data.put("changed", true);
      } else if (path.endsWith("/community/posts/post-1")) {
        data.put("id", "post-1")
            .put("userId", "owner")
            .put("userDisplayName", "同学A")
            .put("title", "午饭纠结")
            .put("content", "帮我选一家")
            .put("status", postLocked ? "approved" : "pending")
            .put("contentRevision", 1)
            .put("pollLocked", postLocked)
            .put("poll", pollJson(postVoted));
      }

      byte[] response = new JSONObject()
          .put("code", "OK")
          .put("message", "ok")
          .put("data", data)
          .toString()
          .getBytes(StandardCharsets.UTF_8);
      var out = socket.getOutputStream();
      out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "
          + response.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
      out.write(response);
      out.flush();
    } catch (Exception e) {
      if (!server.isClosed()) throw new RuntimeException(e);
    }
  }

  private static JSONObject pollJson(boolean voted) throws JSONException {
    JSONArray opts = new JSONArray();
    opts.put(new JSONObject().put("id", "opt-1").put("label", "学一瓦罐汤").put("sortOrder", 0)
        .put("voteCount", voted ? 0L : JSONObject.NULL)
        .put("percentage", voted ? 0.0 : JSONObject.NULL));
    opts.put(new JSONObject().put("id", "opt-2").put("label", "留园麻辣烫").put("sortOrder", 1)
        .put("voteCount", voted ? 1L : JSONObject.NULL)
        .put("percentage", voted ? 100.0 : JSONObject.NULL));
    return new JSONObject()
        .put("id", "poll-1")
        .put("question", "今天中午吃哪家？")
        .put("totalVotes", voted ? 1L : 0L)
        .put("resultsVisible", voted)
        .put("myOptionId", voted ? "opt-2" : JSONObject.NULL)
        .put("options", opts);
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
