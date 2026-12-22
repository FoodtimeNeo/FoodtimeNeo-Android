package cn.edu.bjtu.foodtime.domain.model;

/** Absolute ISO instants; an optional expiresOn is interpreted by the server as an inclusive UTC+8 day. */
public record NoticeSchedule(String publishedAt, String displayStartsAt, String displayEndsAt, String expiresOn,
                             boolean isUpdate, boolean published, boolean enabled,
                             Integer rolloutBatchSize, Integer rolloutIntervalMs,
                             Boolean refreshPopup) {
  public NoticeSchedule(String publishedAt, String displayStartsAt, String displayEndsAt, String expiresOn,
                        boolean isUpdate, boolean published, boolean enabled,
                        Integer rolloutBatchSize, Integer rolloutIntervalMs) {
    this(publishedAt, displayStartsAt, displayEndsAt, expiresOn, isUpdate, published, enabled,
        rolloutBatchSize, rolloutIntervalMs, null);
  }
  public NoticeSchedule(String publishedAt, String displayStartsAt, String displayEndsAt, String expiresOn,
                        boolean isUpdate, boolean published, boolean enabled) {
    this(publishedAt, displayStartsAt, displayEndsAt, expiresOn, isUpdate, published, enabled, null, null, null);
  }

  public NoticeSchedule withRefreshPopup(boolean value) {
    return new NoticeSchedule(publishedAt, displayStartsAt, displayEndsAt, expiresOn, isUpdate,
        published, enabled, rolloutBatchSize, rolloutIntervalMs, value);
  }

  public NoticeSchedule {
    publishedAt = publishedAt == null ? "" : publishedAt;
    displayStartsAt = displayStartsAt == null ? "" : displayStartsAt;
    displayEndsAt = displayEndsAt == null ? "" : displayEndsAt;
    expiresOn = expiresOn == null ? "" : expiresOn;
  }
}
