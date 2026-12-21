package cn.edu.bjtu.foodtime.data.remote;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Comparator;

/** Scoped persistent cache for user counts and non-sensitive snapshots with integrity verification. */
final class LocalDataCache {
  record Entry(String data, long savedAtMs) {}

  private static final int MAGIC = 0x46544431;
  private static final int MAX_ENTRY = 4 * 1024 * 1024;
  private final File directory;
  private final long limit;

  LocalDataCache(File directory, long limit) {
    this.directory = directory;
    this.limit = limit;
    prune();
  }

  private File file(String key) {
    return new File(directory, ImageDiskCache.hash(key) + ".data");
  }

  synchronized Entry get(String key, long maxAgeMs) {
    File f = file(key);
    if (!f.isFile()) return null;
    try (var in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
      if (f.length() > MAX_ENTRY + 65536L || in.readInt() != MAGIC) throw new IOException();
      long savedAt = in.readLong();
      String checksum = in.readUTF();
      int size = in.readInt();
      if (size < 1 || size > MAX_ENTRY) throw new IOException();
      byte[] bytes = new byte[size];
      in.readFully(bytes);
      if (in.read() != -1 || !checksum.equals(ImageDiskCache.contentHash(bytes))) throw new IOException();
      if (maxAgeMs > 0 && System.currentTimeMillis() - savedAt > maxAgeMs) {
        f.delete();
        return null;
      }
      f.setLastModified(System.currentTimeMillis());
      return new Entry(new String(bytes, StandardCharsets.UTF_8), savedAt);
    } catch (IOException failure) {
      f.delete();
      return null;
    }
  }

  synchronized void put(String key, String json) {
    if (json == null || json.isEmpty()) return;
    byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
    if (bytes.length < 1 || bytes.length > MAX_ENTRY || bytes.length + 512L > limit) return;
    File temp = null;
    try {
      if (!directory.isDirectory() && !directory.mkdirs()) return;
      temp = File.createTempFile("data-", ".tmp", directory);
      try (var out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(temp)))) {
        out.writeInt(MAGIC);
        out.writeLong(System.currentTimeMillis());
        out.writeUTF(ImageDiskCache.contentHash(bytes));
        out.writeInt(bytes.length);
        out.write(bytes);
      }
      try {
        Files.move(temp.toPath(), file(key).toPath(),
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException ignored) {
        Files.move(temp.toPath(), file(key).toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      prune();
    } catch (IOException ignored) {
      /* Storage error never blocks online reads. */
    } finally {
      if (temp != null) temp.delete();
    }
  }

  synchronized void remove(String key) {
    file(key).delete();
  }

  synchronized long size() {
    File[] files = directory.listFiles((dir, name) -> name.endsWith(".data"));
    if (files == null) return 0L;
    long total = 0L;
    for (File f : files) total += f.length();
    return total;
  }

  synchronized void clear() {
    File[] files = directory.listFiles();
    if (files == null) return;
    for (File f : files) {
      if (f.getName().endsWith(".data") || f.getName().endsWith(".tmp")) f.delete();
    }
  }

  private synchronized void prune() {
    File[] files = directory.listFiles((dir, name) -> name.endsWith(".data"));
    if (files == null) return;
    long total = 0L;
    for (File f : files) total += f.length();
    Arrays.sort(files, Comparator.comparingLong(File::lastModified));
    long expire = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000;
    for (File f : files) {
      if (f.lastModified() < expire || total > limit) {
        long len = f.length();
        if (f.delete()) total -= len;
      }
    }
  }
}
