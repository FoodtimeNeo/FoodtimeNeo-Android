package cn.edu.bjtu.foodtime.domain.model;

import java.time.*;
import java.time.format.*;
import java.util.Locale;

public final class NoticeTimes {
  public static final ZoneOffset ZONE = ZoneOffset.ofHours(8);
  private static final DateTimeFormatter INPUT = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT)
      .withResolverStyle(ResolverStyle.STRICT);

  public static String input(String instant) {
    return instant == null || instant.isBlank() ? "" : Instant.parse(instant).atOffset(ZONE).format(INPUT);
  }

  public static String display(String instant) {
    return instant == null || instant.isBlank() ? "未设置" : input(instant) + "（UTC+8）";
  }

  public static String instant(String input) {
    if (input == null || input.isBlank()) return "";
    try {
      return LocalDateTime.parse(input.strip().replace('T', ' '), INPUT).toInstant(ZONE).toString();
    } catch (DateTimeException error) {
      throw new IllegalArgumentException("请按 年月日 时:分 填写有效时间，例如 2026-11-11 15:30");
    }
  }

  public static String preserve(String input, String original) {
    String entered = input == null ? "" : input;
    return original != null && !original.isBlank() && entered.equals(input(original)) ? original : instant(entered);
  }

  public static NoticeSchedule resolve(String publication, String starts, String ends, String date, String mode,
      NoticeSchedule original, boolean update, boolean published, boolean enabled) {
    return resolve(publication, starts, ends, date, mode, original, update, published, enabled, "", "");
  }

  public static NoticeSchedule resolve(String publication, String starts, String ends, String date, String mode,
      NoticeSchedule original, boolean update, boolean published, boolean enabled,
      String batchSizeInput, String intervalMsInput) {
    String pub = preserve(publication, original.publishedAt());
    String start = preserve(starts, original.displayStartsAt());
    String end = mode.equals("minute") ? preserve(ends, original.displayEndsAt()) : "";
    String expires = "";
    if (mode.equals("minute") && end.isBlank()) throw new IllegalArgumentException("请填写截止日期和时分");
    if (mode.equals("date")) {
      try {
        expires = LocalDate.parse(date).toString();
      } catch (DateTimeException error) {
        throw new IllegalArgumentException("请填写有效截止日期，例如 2026-11-15");
      }
    }
    if (!pub.isBlank() && !start.isBlank() && Instant.parse(start).isBefore(Instant.parse(pub))) {
      throw new IllegalArgumentException("开始显示时间不能早于发布时间");
    }
    String first = start.isBlank() ? pub : start;
    if (!end.isBlank() && !first.isBlank() && !Instant.parse(end).isAfter(Instant.parse(first))) {
      throw new IllegalArgumentException("截止时间必须晚于开始显示时间");
    }
    Integer batchSize = null;
    if (batchSizeInput != null && !batchSizeInput.isBlank()) {
      try {
        batchSize = Integer.parseInt(batchSizeInput.strip());
      } catch (NumberFormatException ignored) {
        throw new IllegalArgumentException("分批人数需为整数");
      }
      if (batchSize < 1 || batchSize > 1000) {
        throw new IllegalArgumentException("分批人数必须在 1 到 1000 之间");
      }
    }
    Integer intervalMs = null;
    if (intervalMsInput != null && !intervalMsInput.isBlank()) {
      try {
        intervalMs = Integer.parseInt(intervalMsInput.strip());
      } catch (NumberFormatException ignored) {
        throw new IllegalArgumentException("分批间隔需为整数毫秒");
      }
      if (intervalMs < 100 || intervalMs > 60000) {
        throw new IllegalArgumentException("分批间隔必须在 100 到 60000 毫秒之间");
      }
    }
    return new NoticeSchedule(pub, start, end, expires, update, published, published && enabled, batchSize, intervalMs);
  }

  public static String status(String value) {
    return switch (value) {
      case "draft" -> "草稿";
      case "scheduled" -> "等待发布";
      case "waiting" -> "等待弹窗开始";
      case "active" -> "弹窗生效中";
      case "expired" -> "已截止，信箱留档";
      case "recalled" -> "已撤回（用户端已隐藏）";
      default -> "弹窗已停用";
    };
  }

  private NoticeTimes() {}
}
