package cn.edu.bjtu.foodtime.data.remote;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okio.BufferedSink;

/** HTTP protocol only. Callers execute requests off the UI thread and interpret API JSON. */
public final class HttpTransport {
  private static final java.util.concurrent.ScheduledExecutorService CANCELLATIONS=java.util.concurrent.Executors.newSingleThreadScheduledExecutor(run->{Thread thread=new Thread(run,"image-request-cancellation");thread.setDaemon(true);return thread;});
  private static final int RESPONSE_LIMIT = 20 * 1024 * 1024;
  private static final String JSON = "application/json; charset=utf-8";
  private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
      .followRedirects(false)
      .retryOnConnectionFailure(false)
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(10, TimeUnit.SECONDS)
      .build();
  private static final OkHttpClient READ_CLIENT = CLIENT.newBuilder()
      .retryOnConnectionFailure(true)
      .build();
  private static final OkHttpClient UPLOAD_CLIENT = CLIENT.newBuilder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(180, TimeUnit.SECONDS)
      .writeTimeout(180, TimeUnit.SECONDS)
      .build();
  private static final OkHttpClient STREAM_CLIENT = CLIENT.newBuilder()
      .readTimeout(0, TimeUnit.SECONDS)
      .pingInterval(25, TimeUnit.SECONDS)
      .build();

  public record Response(int status, String body, Map<String, List<String>> headers, String protocol) {
    public String header(String name) {
      List<String> values = headers.get(name);
      return values == null || values.isEmpty() ? "" : values.get(0);
    }
  }
  public record BinaryResponse(int status, byte[] body, Map<String, List<String>> headers, String protocol) {}

  private final URI base;
  private final CookieManager cookies;
  private long sessionGeneration;

  public HttpTransport(String baseUrl) {
    this(baseUrl, new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER), false);
  }

  public HttpTransport(String baseUrl, CookieManager cookies) {
    this(baseUrl, cookies, false);
  }

  /**
   * allowLanCleartext 只允许 debug 构建传入 true（联调用 http 回环/内网地址）。
   * release 下 http 非回环地址直接拒绝，避免会话 Cookie 明文传输。
   */
  public HttpTransport(String baseUrl, CookieManager cookies, boolean allowLanCleartext) {
    base = URI.create(baseUrl.endsWith("/") ? baseUrl : baseUrl + "/");
    String scheme = base.getScheme();
    if (base.getHost() == null || scheme == null
        || !(scheme.equals("http") || scheme.equals("https"))) {
      throw new IllegalArgumentException("Invalid API base URL");
    }
    if (scheme.equals("http") && !allowLanCleartext && !isLoopback(base.getHost())) {
      throw new IllegalArgumentException("Cleartext API URL is not allowed in this build");
    }
    this.cookies = cookies;
  }

  /** 回环地址：本机联调走 http 不受影响，公网 IP 走 http 一律拒绝。 */
  static boolean isLoopback(String host) {
    return host.equalsIgnoreCase("localhost") || host.equals("127.0.0.1") || host.equals("::1")
        || host.equals("10.0.2.2");
  }

  public Response request(String method, String path, String json, String csrf)
      throws IOException {
    return request(method, path, json, csrf, Map.of());
  }

  public Response request(String method,String path,String json,String csrf,Map<String,String> headers) throws IOException {
    RequestBody body = json == null ? null : RequestBody.create(json, MediaType.get(JSON));
    return text(exchange(CLIENT, method, path, body, csrf, headers));
  }

  public Response send(String method, String path, byte[] payload, String contentType,
      String csrf) throws IOException {
    MediaType type = contentType == null ? null : MediaType.parse(contentType);
    RequestBody body = payload == null ? null : RequestBody.create(payload, type);
    return text(exchange(CLIENT, method, path, body, csrf, Map.of()));
  }
  /** Streams one image file as multipart without buffering the whole payload in memory. */
  public Response sendFile(String path, File file, String csrf) throws IOException {
    var body = new MultipartBody.Builder().setType(MultipartBody.FORM)
        .addFormDataPart("file", "photo.jpg", RequestBody.create(file, MediaType.get("image/jpeg")))
        .build();
    return text(exchange(UPLOAD_CLIENT, "POST", path, body, csrf, Map.of()));
  }
  public BinaryResponse bytes(String path) throws IOException {
    return bytes(path,Map.of());
  }
  public BinaryResponse bytes(String path,Map<String,String> headers) throws IOException {
    return exchange(CLIENT, "GET", path, null, null, headers);
  }

  public okhttp3.Call openSseCall(String path) throws IOException {
    URI target = resolveSameOrigin(path);
    var request = buildAuthenticatedGet(target, "text/event-stream");
    return STREAM_CLIENT.newCall(request.build());
  }

  public okhttp3.WebSocket openWebSocket(String path, okhttp3.WebSocketListener listener) throws IOException {
    URI target = resolveSameOrigin(path);
    var request = buildAuthenticatedGet(target, "application/json");
    String wsScheme = target.getScheme().equals("https") ? "wss" : "ws";
    URI wsUri = URI.create(wsScheme + "://" + target.getAuthority() + target.getRawPath()
        + (target.getRawQuery() == null ? "" : "?" + target.getRawQuery()));
    request.url(wsUri.toString());
    return STREAM_CLIENT.newWebSocket(request.build(), listener);
  }

  private URI resolveSameOrigin(String path) {
    URI target = base.resolve(path.startsWith("/") ? path.substring(1) : path);
    if (!base.getScheme().equals(target.getScheme()) || !base.getAuthority().equals(target.getAuthority())) {
      throw new IllegalArgumentException("Requests must remain on the configured API origin");
    }
    return target;
  }

  private Request.Builder buildAuthenticatedGet(URI target, String accept) throws IOException {
    var request = new Request.Builder().url(target.toString())
        .header("Accept", accept).header("X-Foodtime-Client", "android");
    synchronized (cookies) {
      for (var header : cookies.get(target, Map.of()).entrySet()) {
        if (!header.getValue().isEmpty()) request.header(header.getKey(), String.join("; ", header.getValue()));
      }
    }
    return request;
  }

  private static Response text(BinaryResponse raw) {
    return new Response(raw.status(), new String(raw.body(), StandardCharsets.UTF_8), raw.headers(), raw.protocol());
  }

  private BinaryResponse exchange(OkHttpClient client, String method, String path, RequestBody body,
      String csrf, Map<String, String> extra) throws IOException {
    Thread caller = Thread.currentThread();
    if (caller.isInterrupted()) throw new InterruptedIOException("Request cancelled");
    URI target = base.resolve(path.startsWith("/") ? path.substring(1) : path);
    if (!base.getScheme().equals(target.getScheme()) || !base.getAuthority().equals(target.getAuthority())) {
      throw new IllegalArgumentException("Requests must remain on the configured API origin");
    }
    var request = new Request.Builder().url(target.toString())
        .header("Accept", "application/json").header("X-Foodtime-Client", "android");
    // Cleartext integration fixtures can use HTTP/1.0 and close without a Connection header.
    if (target.getScheme().equals("http")) request.header("Connection", "close");
    long ticket;
    synchronized (cookies) {
      ticket = sessionGeneration;
      for (var header : cookies.get(target, Map.of()).entrySet()) {
        if (!header.getValue().isEmpty()) request.header(header.getKey(), String.join("; ", header.getValue()));
      }
    }
    for (var header : extra.entrySet()) {
      if (header.getKey().equalsIgnoreCase("If-None-Match")) request.header(header.getKey(), header.getValue());
    }
    if (csrf != null && !csrf.isEmpty()) request.header("X-CSRF-TOKEN", csrf);
    boolean read = method.equals("GET") || method.equals("HEAD");
    if (!read) body = singleUse(body);
    var call = (read ? READ_CLIENT : client).newCall(request.method(method, body).build());
    var cancellation = CANCELLATIONS.scheduleWithFixedDelay(() -> {
      if (caller.isInterrupted()) call.cancel();
    }, 50, 50, TimeUnit.MILLISECONDS);
    try (var response = call.execute()) {
      Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
      response.headers().toMultimap().forEach((name, values) -> headers.put(name, List.copyOf(values)));
      synchronized (cookies) {
        if (ticket == sessionGeneration && !caller.isInterrupted()) cookies.put(target, headers);
      }
      byte[] data = response.code() == 304 ? new byte[0] : readBody(response.body().byteStream());
      synchronized (cookies) {
        if (ticket != sessionGeneration) throw new IOException("Session changed during request");
      }
      if (caller.isInterrupted()) throw new InterruptedIOException("Request cancelled");
      return new BinaryResponse(response.code(), data, Collections.unmodifiableMap(headers), response.protocol().toString());
    } finally {
      cancellation.cancel(false);
    }
  }

  private static byte[] readBody(InputStream stream) throws IOException {
    try (stream; var out = new ByteArrayOutputStream()) {
      byte[] buffer = new byte[8192];
      int count;
      while ((count = stream.read(buffer)) != -1) {
        if (out.size() + count > RESPONSE_LIMIT) throw new IOException("Response exceeds limit");
        out.write(buffer, 0, count);
      }
      return out.toByteArray();
    }
  }

  /** Preserve the caller's one-attempt contract even if an upstream suggests replaying a write. */
  private static RequestBody singleUse(RequestBody body) {
    RequestBody delegate = body == null ? RequestBody.create(new byte[0], null) : body;
    return new RequestBody() {
      @Override public MediaType contentType() { return delegate.contentType(); }
      @Override public long contentLength() throws IOException { return delegate.contentLength(); }
      @Override public void writeTo(BufferedSink sink) throws IOException { delegate.writeTo(sink); }
      @Override public boolean isOneShot() { return true; }
    };
  }

  public void clearSession() {
    synchronized(cookies){
      sessionGeneration++;
      // Device quota belongs to the installation, not to the account being signed out.
      var store=cookies.getCookieStore();
      for(var cookie:new java.util.ArrayList<>(store.getCookies()))
        if(!cookie.getName().equals("foodtime_device"))store.remove(base,cookie);
    }
  }
  /** Only the session cookie for this origin can justify a cold-start identity lookup. */
  public boolean hasSessionCookie() {
    synchronized (cookies) {
      return cookies.getCookieStore().get(base).stream().anyMatch(cookie ->
          "FOODTIME_SESSION".equals(cookie.getName()) && !cookie.hasExpired() && !cookie.getValue().isEmpty());
    }
  }
  public String sessionKey() {
    synchronized(cookies) {
      StringBuilder value=new StringBuilder();
      cookies.getCookieStore().getCookies().stream().filter(c->!c.hasExpired()&&!c.getName().equals("foodtime_device")).sorted(java.util.Comparator.comparing(java.net.HttpCookie::getName)).forEach(c->value.append(c.getName()).append('=').append(c.getValue()).append(';'));
      return ImageDiskCache.hash(value.toString());
    }
  }
  public CookieManager cookieManager() { return cookies; }
}
