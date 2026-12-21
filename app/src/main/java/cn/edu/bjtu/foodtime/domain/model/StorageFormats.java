package cn.edu.bjtu.foodtime.domain.model;

import java.util.Locale;

/** Formats byte sizes for cache/storage UI using SI MB and GB units. */
public final class StorageFormats {
  public static String formatBytes(long bytes) {
    if (bytes <= 0L) return "0 MB";
    if (bytes >= 1_000_000_000L) {
      return String.format(Locale.CHINA, "%.2f GB", bytes / 1_000_000_000.0);
    }
    double mb = Math.max(0.1, bytes / 1_000_000.0);
    return String.format(Locale.CHINA, "%.1f MB", mb);
  }

  public static String formatSpeed(long bytesPerSecond) {
    if (bytesPerSecond <= 0L) return "0 MB/s";
    if (bytesPerSecond >= 1_000_000_000L) {
      return String.format(Locale.CHINA, "%.2f GB/s", bytesPerSecond / 1_000_000_000.0);
    }
    double mb = Math.max(0.1, bytesPerSecond / 1_000_000.0);
    return String.format(Locale.CHINA, "%.1f MB/s", mb);
  }

  private StorageFormats() {}
}
