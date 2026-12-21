package cn.edu.bjtu.foodtime.domain.repository;

import cn.edu.bjtu.foodtime.domain.model.Models.CommunityPollInput;
import java.util.List;

/** Independent author-edit port; moderation and pin management keep their own contracts. */
public interface PostEditRepository {
  record Edit(String title, String content, List<String> images, String dishId,
      long expectedRevision, String clientRequestId, CommunityPollInput poll, boolean includePoll) {
    public Edit { images = List.copyOf(images); }
    public Edit(String title, String content, List<String> images, String dishId,
        long expectedRevision, String clientRequestId) {
      this(title, content, images, dishId, expectedRevision, clientRequestId, null, false);
    }
  }
  default void editCommunityPost(String id, Edit edit) { throw new UnsupportedOperationException(); }
}
