package cn.edu.bjtu.foodtime.data.remote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import cn.edu.bjtu.foodtime.domain.repository.FoodtimeRepository.ProfileCounts;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LocalDataCacheTest {
  @Rule public TemporaryFolder temp = new TemporaryFolder();
  private ServerSocket server;
  private ExecutorService worker;
  private String baseUrl;
  private final AtomicInteger countsCalls = new AtomicInteger();

  @Before
  public void startServer() throws Exception {
    server = new ServerSocket();
    server.bind(new InetSocketAddress("127.0.0.1", 0));
    baseUrl = "http://127.0.0.1:" + server.getLocalPort() + "/api/v1/";
    worker = Executors.newSingleThreadExecutor();
    worker.submit(() -> {
      while (!server.isClosed()) {
        try (Socket socket = server.accept()) {
          BufferedReader in = new BufferedReader(
              new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
          String line = in.readLine();
          if (line == null) continue;
          String path = line.split(" ")[1];
          while (true) {
            String h = in.readLine();
            if (h == null || h.isEmpty()) break;
          }
          String json;
          if (path.contains("/auth/csrf")) {
            json = "{\"code\":\"OK\",\"data\":{\"token\":\"csrf-1\"}}";
          } else if (path.contains("/users/me/profile/counts")) {
            countsCalls.incrementAndGet();
            json = "{\"code\":\"OK\",\"data\":{"
                + "\"followingCount\":4,\"followerCount\":9,"
                + "\"favoriteDishCount\":11,\"favoritePostCount\":6,"
                + "\"myPostCount\":3,\"myReviewCount\":2,"
                + "\"myVenueReviewCount\":5,\"myReplyCount\":7,"
                + "\"unreadNoticeCount\":1,\"unreadMessageCount\":0,"
                + "\"unreadDirectMessageCount\":1,\"totalUnreadCount\":2}}";
          } else if (path.contains("/users/me/dish-favorites/")) {
            json = "{\"code\":\"OK\",\"data\":{\"saved\":true}}";
          } else {
            json = "{\"code\":\"OK\",\"data\":{"
                + "\"id\":\"u-local\",\"email\":\"u@bjtu.edu.cn\",\"displayName\":\"小饭\","
                + "\"role\":\"user\",\"status\":\"active\",\"followingCount\":4,\"followerCount\":9}}";
          }
          byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
          OutputStream out = socket.getOutputStream();
          out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: "
              + bytes.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
          out.write(bytes);
          out.flush();
        } catch (Exception ignored) {
          break;
        }
      }
    });
  }

  @After
  public void stopServer() throws Exception {
    if (server != null) server.close();
    if (worker != null) worker.shutdownNow();
  }

  @Test
  public void profileCountsPreferDiskCacheAdjustLocallyAndClearOnLogout() throws Exception {
    File imageDir = temp.newFolder("media");
    File catalogDir = temp.newFolder("catalog");
    File dataDir = temp.newFolder("data");

    CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    HttpCookie session = new HttpCookie("FOODTIME_SESSION", "sess-1");
    session.setPath("/");
    cookies.getCookieStore().add(URI.create(baseUrl), session);

    RemoteRepository repo = new RemoteRepository(baseUrl, new HttpTransport(baseUrl, cookies))
        .withImageCache(imageDir)
        .withCatalogCache(catalogDir)
        .withDataCache(dataDir);
    repo.restoreSession();

    ProfileCounts first = repo.profileCounts(false);
    assertNotNull(first);
    assertEquals(11L, first.favoriteDishCount());
    assertEquals(1, countsCalls.get());

    // Re-creating repository with same cookie reuses persistent disk cache with zero network requests.
    RemoteRepository restarted = new RemoteRepository(baseUrl, new HttpTransport(baseUrl, cookies))
        .withImageCache(imageDir)
        .withCatalogCache(catalogDir)
        .withDataCache(dataDir);
    restarted.restoreSession();
    ProfileCounts fromDisk = restarted.profileCounts(false);
    assertNotNull(fromDisk);
    assertEquals(11L, fromDisk.favoriteDishCount());
    assertEquals(1, countsCalls.get());

    // Mutation updates cached count locally without re-querying /counts.
    assertTrue(restarted.setDishFavorite("d-1", true));
    assertEquals(12L, restarted.cachedProfileCounts().favoriteDishCount());
    assertEquals(1, countsCalls.get());
    assertTrue(restarted.totalLocalCacheBytes() > 0L);

    // Explicit refresh hits the server cleanly; clearLocalCache wipes disk data.
    ProfileCounts refreshed = restarted.profileCounts(true);
    assertEquals(11L, refreshed.favoriteDishCount());
    assertEquals(2, countsCalls.get());

    restarted.clearLocalCache();
    assertNull(restarted.cachedProfileCounts());
    assertEquals(0L, restarted.totalLocalCacheBytes());
  }
}
