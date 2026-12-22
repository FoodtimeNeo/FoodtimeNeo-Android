package cn.edu.bjtu.foodtime.domain.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

public class NoticeRolloutTimesTest {
  @Test
  public void recalledStatusUsesHiddenLabelAndRolloutValidationChecksBounds() {
    assertEquals("已撤回（用户端已隐藏）", NoticeTimes.status("recalled"));
    assertEquals("已截止，信箱留档", NoticeTimes.status("expired"));

    NoticeSchedule blank = new NoticeSchedule("", "", "", "", false, false, false, null, null);
    NoticeSchedule parsed = NoticeTimes.resolve(
        "",
        "",
        "",
        "2026-12-30",
        "date",
        blank,
        false,
        true,
        true,
        "25",
        "600");
    assertEquals(Integer.valueOf(25), parsed.rolloutBatchSize());
    assertEquals(Integer.valueOf(600), parsed.rolloutIntervalMs());

    NoticeSchedule defaulted = NoticeTimes.resolve(
        "",
        "",
        "",
        "",
        "none",
        blank,
        false,
        false,
        false,
        "  ",
        "");
    assertNull(defaulted.rolloutBatchSize());
    assertNull(defaulted.rolloutIntervalMs());

    assertThrows(IllegalArgumentException.class, () -> NoticeTimes.resolve(
        "", "", "", "", "none", blank, false, true, true, "0", ""));
    assertThrows(IllegalArgumentException.class, () -> NoticeTimes.resolve(
        "", "", "", "", "none", blank, false, true, true, "1001", ""));
    assertThrows(IllegalArgumentException.class, () -> NoticeTimes.resolve(
        "", "", "", "", "none", blank, false, true, true, "abc", ""));
    assertThrows(IllegalArgumentException.class, () -> NoticeTimes.resolve(
        "", "", "", "", "none", blank, false, true, true, "", "99"));
    assertThrows(IllegalArgumentException.class, () -> NoticeTimes.resolve(
        "", "", "", "", "none", blank, false, true, true, "", "60001"));
    assertThrows(IllegalArgumentException.class, () -> NoticeTimes.resolve(
        "", "", "", "", "none", blank, false, true, true, "", "ms"));

    NoticeSchedule withRefresh = defaulted.withRefreshPopup(true);
    assertEquals(Boolean.TRUE, withRefresh.refreshPopup());
    assertEquals(Boolean.FALSE, withRefresh.withRefreshPopup(false).refreshPopup());
    Models.Notice defaultNotice = new Models.Notice("n1", "# 标题", 1000L);
    assertEquals(1L, defaultNotice.popupRevision());
  }
}
