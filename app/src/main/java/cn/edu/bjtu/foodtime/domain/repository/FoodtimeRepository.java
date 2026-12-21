package cn.edu.bjtu.foodtime.domain.repository;

import cn.edu.bjtu.foodtime.domain.model.Models.*;
import cn.edu.bjtu.foodtime.domain.model.FeedbackModels;
import cn.edu.bjtu.foodtime.domain.model.NoticeSchedule;
import java.math.BigDecimal;
import java.util.List;

/** Screen-facing contract. Network implementations should load/cache off the main thread. */
public interface FoodtimeRepository extends AuthRepository, CatalogRepository, VenueRepository, ReportManagementRepository, NotificationRepository, AppealRepository, PriceHistoryRepository, CommunityPinRepository, PostEditRepository, SearchRepository {
  /** Run on a worker. Read methods below return immutable cached snapshots. */
  default boolean hasSessionToRestore() { return true; }
  default void restoreSession() {}
  /** Verify the saved identity for the home page. Capability-dependent controls load separately. */
  default void restoreSessionForHome() { restoreSession(); }
  default void refresh(ContentRequest request) {}
  default RatingSummary rating(String dishId) { return new RatingSummary(null,0); }
  default ReviewPage dishReviews(String dishId) {
    List<Review> items=reviews(dishId);return new ReviewPage(items,items.size(),1,false);
  }
  /** Public dish comments are fetched one page at a time, on the worker. */
  default void loadDishReviews(String dishId) { refresh(new ContentRequest(ContentRequest.Query.DISH_DETAIL,dishId)); }
  /** Refresh the gallery for an already opened dish, on the worker. */
  default void loadDishGallery(String dishId) { refresh(new ContentRequest(ContentRequest.Query.DISH_IMAGES,dishId)); }
  default void loadMoreDishReviews(String dishId) { throw new UnsupportedOperationException(); }
  default byte[] loadImage(String reference) { throw new UnsupportedOperationException(); }
  default ImageResource loadImageResource(String reference) { return new ImageResource(loadImage(reference),false,0,""); }
  default boolean requiresImageValidation(String reference) { return false; }
  default String imageIdentity() { var user=currentUser();return user==null?"guest":user.id()+":"+user.role(); }
  record ProfileCounts(
      long followingCount,
      long followerCount,
      long favoriteDishCount,
      long favoritePostCount,
      long myPostCount,
      long myReviewCount,
      long myVenueReviewCount,
      long myReplyCount,
      long unreadNoticeCount,
      long unreadMessageCount,
      long unreadDirectMessageCount,
      long totalUnreadCount,
      long cachedAtMs) {}
  default ProfileCounts cachedProfileCounts() { return null; }
  default ProfileCounts profileCounts(boolean forceRefresh) { return cachedProfileCounts(); }
  default long imageCacheBytes() { return 0; }
  default void clearImageCache() {}
  default long totalLocalCacheBytes() { return imageCacheBytes(); }
  default void clearLocalCache() { clearImageCache(); }
  /** Cached, account-scoped superadmin overview; null until a real refresh succeeds. */
  default AdminDashboard adminDashboard() { return null; }
  default DailyRecommendations dailyRecommendations() { return null; }

  default boolean blockedByMe(String userId) { throw new UnsupportedOperationException(); }
  default void setBlocked(String userId, boolean blocked) { throw new UnsupportedOperationException(); }
  default BlockedUserPage blockedUsers(int page) { throw new UnsupportedOperationException(); }
  default void reportContent(String type, String id, String reason) { throw new UnsupportedOperationException(); }
  default ReportPage reports(int page) { throw new UnsupportedOperationException(); }
  default void reviewReport(String id) { throw new UnsupportedOperationException(); }
  default FeedbackModels.Page feedback(boolean admin,boolean archived,int page) {throw new UnsupportedOperationException();}
  default FeedbackModels.Feedback feedbackDetail(String id,boolean admin) {throw new UnsupportedOperationException();}
  default FeedbackModels.ReplyPage feedbackReplies(String id,boolean admin,int page) {throw new UnsupportedOperationException();}
  default FeedbackModels.Feedback submitFeedback(String type,String content,String requestId) {throw new UnsupportedOperationException();}
  default FeedbackModels.Feedback replyToFeedback(String id,String reply,boolean completed,String requestId) {throw new UnsupportedOperationException();}
  default FeedbackModels.Export exportFeedback() {throw new UnsupportedOperationException();}
  default FeedbackModels.ImportResult importFeedback(String csv) {throw new UnsupportedOperationException();}

  default List<CommunityPost> communityPosts() { return List.of(); }
  default CommunityAuthor communityAuthor(String userId) { throw new UnsupportedOperationException(); }
  default CommunityFeedSlice discoverPosts(String authorId, boolean following, String query, String cursor) {
    throw new UnsupportedOperationException();
  }
  default boolean communityPrototypeEnabled() { return false; }
  default CommunityPost communityPost(String id) { return null; }
  default List<CommunityComment> communityComments(String postId) { return List.of(); }
  default void submitCommunityPost(String content, List<String> images) {
    throw new UnsupportedOperationException("此数据源不支持社区发帖");
  }
  default void submitCommunityPost(String title,String content,List<String> images,String clientRequestId) {throw new UnsupportedOperationException();}
  default void submitCommunityPost(String title,String content,List<String> images,String clientRequestId,String dishId) {
    if (!dishId.isBlank()) throw new UnsupportedOperationException();
    submitCommunityPost(title,content,images,clientRequestId);
  }
  default void submitCommunityPost(String title,String content,List<String> images,String clientRequestId,String dishId,CommunityPollInput poll) {
    if (poll != null) throw new UnsupportedOperationException();
    submitCommunityPost(title,content,images,clientRequestId,dishId);
  }
  default CommunityPoll voteCommunityPoll(String postId, String optionId) {
    throw new UnsupportedOperationException("此数据源不支持投票");
  }
  default void loadMoreCommunityPosts(){throw new UnsupportedOperationException();}
  default boolean hasMoreCommunityPosts(){return false;}
  default CommunityFeedSlice communityFollowing() { return new CommunityFeedSlice(List.of(), 0, ""); }
  default void loadMoreCommunityFollowing() {}
  default String submitCommunityComment(String postId, String content) {
    throw new UnsupportedOperationException("此数据源不支持社区评论");
  }
  default CommunityCommentPage communityRoots(String postId){return CommunityCommentPage.empty();}
  default CommunityCommentPage communityReplies(String rootId){return CommunityCommentPage.empty();}
  default void loadMoreCommunityComments(String postId){throw new UnsupportedOperationException();}
  default void loadCommunityReplies(String postId,String rootId,boolean more){throw new UnsupportedOperationException();}
  /** 深链定位：按需加载评论所在楼层与回复，找到目标后返回 true。 */
  default boolean ensureCommunityCommentVisible(String postId,String rootId,String commentId){return false;}
  default String submitCommunityComment(String postId,String content,String rootId,String targetId,String requestId){throw new UnsupportedOperationException();}
  /** 提交后轮询审核结果；返回 null 表示评论已不可见。 */
  default String communityCommentStatus(String commentId) { return null; }
  default void reloadCommunityComments(String postId) {}
  default void loadCommunityAuthorFollow(String userId) {}
  default void reloadCommunityReplies(String postId,String rootId) {}
  default void deleteCommunityComment(String id){throw new UnsupportedOperationException();}
  default CommunityPostPage communityCollection(boolean favorites){return CommunityPostPage.empty();}
  default CommunityPostPage favoritePosts(int page,String groupId,boolean unfiled){throw new UnsupportedOperationException();}
  default void loadMoreCommunityCollection(boolean favorites){throw new UnsupportedOperationException();}
  default void deleteCommunityPost(String id){throw new UnsupportedOperationException();}
  default CommunityAction setCommunityLike(String type,String id,boolean active){throw new UnsupportedOperationException();}
  default CommunityAction setCommunityFavorite(String id,boolean active){throw new UnsupportedOperationException();}
  default CommunityAuditPage communityAudit(){return CommunityAuditPage.empty();}
  default CommunityAuditDetail communityAuditDetail(){return null;}
  default void moderateCommunity(String type,String id,String action,String reason){throw new UnsupportedOperationException();}
  default void moderateCommunity(String type,String id,String action,String reason,long revision){throw new UnsupportedOperationException();}
  default void removeCommunityAsAdmin(String type,String id,String reason){throw new UnsupportedOperationException();}
  default CommunityAction toggleCommunityLike(String targetType, String targetId) {
    throw new UnsupportedOperationException("此数据源不支持点赞");
  }
  default CommunityAction toggleCommunityFavorite(String postId) {
    throw new UnsupportedOperationException("此数据源不支持收藏");
  }
  /** Announcement inbox, newest first. Refreshed by ContentRequest NOTICES on a worker. */
  record AdminNotice(String id,String title,String content,NoticeSchedule schedule,String status,
      String recalledAt,String rolloutState,int rolloutDispatched,int rolloutTotal,String serverLoadLevel) {
    public AdminNotice(String id,String title,String content,NoticeSchedule schedule,String status) {
      this(id,title,content,schedule,status,"","",0,0,"");
    }
    public AdminNotice(String id,String title,String content){this(id,title,content,new NoticeSchedule("","","","",false,true,false),"paused");}
  }
  record AdminNoticePage(List<AdminNotice> items,long total) {}
  default AdminNoticePage adminNotices(int page,String query) { throw new UnsupportedOperationException(); }
  default AdminNotice adminNotice(String id) { throw new UnsupportedOperationException(); }
  default AdminNotice recallAdminNotice(String id) { throw new UnsupportedOperationException(); }
  default String noticeSetting() { throw new UnsupportedOperationException(); }
  default void setNoticeSetting(String id) { throw new UnsupportedOperationException(); }
  default AdminNotice saveNotice(String id,String content) { throw new UnsupportedOperationException(); }
  default AdminNotice saveNotice(String id,String content,NoticeSchedule schedule) {throw new UnsupportedOperationException();}
  default AdminNotice saveNoticeSchedule(String id,NoticeSchedule schedule) {throw new UnsupportedOperationException();}
  interface RealtimeListener {
    default void onNoticeSnapshot(List<Notice> activeNotices, List<String> recalledIds, long unreadCount, long serverTimeMs) {}
    default void onNoticePush(Notice notice, long unreadCount, long serverTimeMs, boolean suppressed) {}
    default void onNoticeRecall(String noticeId, long unreadCount, long serverTimeMs) {}
    default void onDirectMessage(DirectMessage message) {}
    default void onDirectUnread(long unreadCount) {}
    default void onRealtimeStatus(boolean wsConnected) {}
  }
  default void startRealtime() {}
  default void stopRealtime() {}
  default boolean isDirectWebSocketConnected() { return false; }
  default AutoCloseable addRealtimeListener(RealtimeListener listener) { return () -> {}; }
  default NoticePage notices() { return NoticePage.empty(); }
  default void loadMoreNotices() { throw new UnsupportedOperationException(); }
  /** Personal system messages, newest first. Refreshed by ContentRequest MESSAGES on a worker. */
  /** My follow lists, refreshed by ContentRequest FOLLOWING / FOLLOWERS on a worker. */
  default FollowPage following() { return FollowPage.empty(); }
  default FollowPage followers() { return FollowPage.empty(); }
  default void loadFollows(boolean followers) { throw new UnsupportedOperationException(); }
  default void loadMoreFollows(boolean followers) { throw new UnsupportedOperationException(); }
  default UserSearchPage userSearchResults() { return UserSearchPage.empty(); }
  /** Explicit network read; run on the worker, then consume the identity-scoped snapshot above. */
  default void loadUserSearch(String query,int page) { throw new UnsupportedOperationException(); }
  /** Cached relation state for one author; null when it has not been loaded yet. */
  default FollowState followState(String userId) { return null; }
  default FollowState setFollow(String userId, boolean follow) { throw new UnsupportedOperationException("此数据源不支持关注"); }
  default MessagePage messages() { return MessagePage.empty(); }
  default void loadMoreMessages() { throw new UnsupportedOperationException(); }
  /** Combined unread badge: unread announcements plus unread personal messages. */
  /** 应用内更新检查；返回 null 表示后端未配置或无更新。 */
  default AppRelease appRelease() { return null; }
  /** 访客绑定学校邮箱：先发验证码，再带验证码绑定并刷新当前用户。 */
  default void sendSchoolEmailCode(String email) { throw new UnsupportedOperationException("此数据源不支持绑定学校邮箱"); }
  default void bindSchoolEmail(String email, String code) { throw new UnsupportedOperationException("此数据源不支持绑定学校邮箱"); }
  default cn.edu.bjtu.foodtime.domain.model.AccountLifecycle.Summary accountLifecycle(){throw new UnsupportedOperationException();}
  default cn.edu.bjtu.foodtime.domain.model.AccountLifecycle.Sent sendAccountActionCode(boolean deletion){throw new UnsupportedOperationException();}
  default String unbindSchoolEmail(String code){throw new UnsupportedOperationException();}
  default String deleteAccount(String code){throw new UnsupportedOperationException();}
  default long unreadCount() { return 0; }
  /** Incremental announcement feed for background polling; does not reset page caches. */
  default NoticeFeed noticeFeed(long sinceSeq, int limit) { return NoticeFeed.empty(); }
  default void markNoticeRead(String id) {}
  /** Login-only check. Null means no configured announcement or this user opted out. */
  default Notice currentNotice() { return null; }
  default List<Notice> currentNotices() {var current=currentNotice();return current==null?List.of():List.of(current);}
  default void confirmNotice(String id, boolean dontShowAgain) {}
  default void readMessage(String id) {}
  default void readAllMessages() {}
  /** 一对一私信会话（按最近消息排序）。 */
  default ConversationPage conversations() { return ConversationPage.empty(); }
  default void loadMoreConversations() { throw new UnsupportedOperationException(); }
  default Conversation conversation(String id) { return null; }
  default long directUnreadCount() { return 0; }
  default long refreshDirectUnread() { return directUnreadCount(); }
  /** 会话消息按时间正序缓存；cursor 用于加载更早的消息。 */
  default DirectMessagePage conversationMessages(String conversationId) { return DirectMessagePage.empty(); }
  default void loadMoreConversationMessages(String conversationId) { throw new UnsupportedOperationException(); }
  default DirectMessage sendDirectMessage(String conversationId, String content, String clientRequestId) { throw new UnsupportedOperationException("此数据源不支持私信"); }
  default Conversation startConversation(String userId) { throw new UnsupportedOperationException("此数据源不支持私信"); }
  default void readConversation(String id) {}
  default void hideConversation(String id) {}
  void submitPhoto(String dishId, String imageUrl);
  default String submitReviewTracked(String dishId, int rating, String content) { throw new UnsupportedOperationException("点评关联不可用"); }
  default String uploadReviewPhoto(String image) { throw new UnsupportedOperationException("图片上传不可用"); }
  default void submitReviewPhoto(String dishId,String imageUrl,String reviewSubmissionId) { throw new UnsupportedOperationException("点评图片不可用"); }

  void submitReview(String dishId, int rating, String content);
  default LikeState setReviewLike(String reviewId, boolean liked) { throw new UnsupportedOperationException("该数据源不支持评论点赞"); }

  default ReplyPage reviewReplies(String reviewId) { return ReplyPage.empty(); }
  default boolean hasLoadedReviewReplies(String reviewId) { return false; }
  /** Fetch only this thread's first page on a worker, without refreshing the dish. */
  default void loadReviewReplies(String reviewId) { refresh(new ContentRequest(ContentRequest.Query.REVIEW_REPLIES,reviewId)); }
  default ReplyPage myReviewReplies() { return ReplyPage.empty(); }
  default void loadMoreReplies(String reviewId) { throw new UnsupportedOperationException(); }
  default void submitReply(String reviewId,String replyToId,String content,String clientRequestId) { throw new UnsupportedOperationException(); }
  default void deleteReply(String replyId) { throw new UnsupportedOperationException(); }
  default LikeState setReplyLike(String replyId,boolean liked) { throw new UnsupportedOperationException(); }
  default void removeReplyAsAdmin(String replyId,String reason) { throw new UnsupportedOperationException(); }

  void submitDish(
      String stallId, String name, String description, BigDecimal price, String imageUrl);

  void submitStall(String hallId, String name, String description, String imageUrl);

  List<Submission> submissions(String userId);

  String context(String dishId);

  List<Review> myReviews();

  void deleteReview(String reviewId);

  void changePassword(String oldPassword, String newPassword);

  default User updateProfile(String displayName, String avatarReference) {
    throw new UnsupportedOperationException("此数据源不支持修改个人资料");
  }

  void moderate(String submissionId, String action, String reason);
  default void moderate(String submissionId,String action,String reason,BigDecimal price) {
    moderate(submissionId,action,reason);
  }

  List<Audit> audits();

  List<AdminEntity> entities(String table, String parentId);

  AdminEntity entity(String table, String id);

  default void editEntity(String type,String id,String parent,String name,String description,String price,String image,boolean active,String unit,Double latitude,Double longitude,boolean clearCoordinates){editEntity(type,id,parent,name,description,price,image,active,unit);}
  default void editEntity(String type,String id,String parent,String name,String description,String price,String image,boolean active,String unit){editEntity(type,id,parent,name,description,price,image,active);}
  void editEntity(
      String table,
      String id,
      String parentId,
      String name,
      String description,
      String price,
      String image,
      boolean active);

  void removeReviewAsAdmin(String reviewId);
  default void removeReviewAsAdmin(String reviewId,String reason) { removeReviewAsAdmin(reviewId); }
  default void removeEntity(String table,String id) { throw new UnsupportedOperationException("此数据源不支持删除"); }
  default long recordCommunityPostView(String postId,String requestId) { return 0; }
  default CatalogImagePage managedImages(String table,String id,int page) { throw new UnsupportedOperationException("此数据源不支持图片管理"); }
  default void addManagedImage(String table,String id,String file) { throw new UnsupportedOperationException("此数据源不支持图片管理"); }
  default void removeManagedImage(String table,String id,String imageId) { throw new UnsupportedOperationException("此数据源不支持图片管理"); }

  List<User> users();

  void updateUser(String userId, String role, boolean active);
}
