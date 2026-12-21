package cn.edu.bjtu.foodtime.presentation;

import android.app.AlertDialog;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityAuthor;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityFeedSlice;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityPost;
import cn.edu.bjtu.foodtime.domain.model.Models.FollowState;
import cn.edu.bjtu.foodtime.domain.model.Models.User;
import cn.edu.bjtu.foodtime.domain.repository.RepositoryException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

final class CommunityDiscoveryScreen {
  static void show(MainActivity activity, LinearLayout page, MainActivity.Route route) {
    new CommunityDiscoveryScreen(activity, page, route);
  }

  private final MainActivity activity;
  private final LinearLayout page, authorHeader, rows;
  private final String authorId, requestKey = "discover-posts:" + UUID.randomUUID();
  private final boolean following;
  private final EditText input;
  private final TextView search, status, error, more;
  private final List<CommunityPost> posts = new ArrayList<>();
  private String submitted = "", cursor = "", deniedMessage = "";
  private boolean loading, loaded, acting;
  private long totalPosts;
  private CommunityAuthor author;
  private boolean followedByMe;

  private CommunityDiscoveryScreen(MainActivity activity, LinearLayout page, MainActivity.Route route) {
    this.activity = activity;
    this.page = page;
    authorId = route.kind().equals("community-author") ? route.id() : "";
    following = route.kind().equals("community-search") && route.id().equals("following");
    if (authorId.isEmpty()) {
      activity.heading(page, "", following ? "搜索关注的食记" : "搜索食记", "按食记标题或正文里的关键词查找。");
      input = Ui.field(page, "食记关键词", false, false);
      input.setHint("菜名、档口或关键词");
      input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(50)});
      input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
      input.setOnEditorActionListener((view, action, event) -> {
        if (action != EditorInfo.IME_ACTION_SEARCH) return false;
        search();
        return true;
      });
    } else {
      input = null;
    }
    authorHeader = Ui.col(activity);
    page.addView(authorHeader);
    search = Ui.button(activity, input == null ? "刷新食记" : "搜索", false, this::search);
    if (!authorId.isEmpty()) search.setVisibility(View.GONE);
    page.addView(search);
    status = Ui.text(activity, "", 14, Design.MUTED);
    page.addView(status);
    error = Ui.text(activity, "", 14, Design.RED);
    Ui.observeError(error);
    error.addTextChangedListener(new android.text.TextWatcher() {
      public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      public void onTextChanged(CharSequence s, int start, int before, int count) {
        if (s.length() > 0 && acting) {
          acting = false;
          renderAuthorHeader();
        }
      }
      public void afterTextChanged(android.text.Editable s) {}
    });
    page.addView(error);
    rows = Ui.col(activity);
    page.addView(rows);
    more = Ui.button(activity, "加载更多", false, () -> load(submitted, true));
    more.setVisibility(View.GONE);
    page.addView(more);
    if (input == null || input.length() > 0) page.post(this::search);
  }

  private boolean isSelf() {
    User current = activity.repo.currentUser();
    return current != null && current.id().equals(authorId);
  }

  private boolean isVisitor() {
    User current = activity.repo.currentUser();
    return current != null && "visitor".equals(current.role());
  }

  private void search() {
    if (loading) return;
    String keyword = input == null ? "" : input.getText().toString().strip();
    if (authorId.isEmpty() && !following && keyword.isEmpty()) {
      posts.clear();
      rows.removeAllViews();
      cursor = "";
      submitted = "";
      loaded = false;
      status.setText("输入关键词开始搜索。");
      error.setText("");
      more.setVisibility(View.GONE);
      return;
    }
    load(keyword, false);
  }

  private void load(String keyword, boolean append) {
    if (loading || !page.isAttachedToWindow()) return;
    if (!append && !keyword.equals(submitted)) {
      posts.clear();
      rows.removeAllViews();
      cursor = "";
      loaded = false;
      more.setVisibility(View.GONE);
    }
    loading = true;
    deniedMessage = "";
    if (input != null) input.setEnabled(false);
    search.setEnabled(false);
    more.setEnabled(false);
    if (!loaded) status.setText("正在加载" + (authorId.isEmpty() ? "食记…" : "主页…"));
    AtomicReference<CommunityAuthor> profile = new AtomicReference<>(append ? author : null);
    AtomicReference<FollowState> followRef = new AtomicReference<>();
    AtomicReference<CommunityFeedSlice> response = new AtomicReference<>();
    AtomicReference<String> blockedRef = new AtomicReference<>("");
    String position = append ? cursor : "";
    activity.read(requestKey, null, error, () -> {
      try {
        if (!authorId.isEmpty()) {
          CommunityAuthor latest = profile.get() != null ? profile.get() : activity.repo.communityAuthor(authorId);
          profile.set(latest);
          if (!append && latest != null && !isSelf() && !latest.blockedByMe()) {
            try {
              activity.repo.loadCommunityAuthorFollow(authorId);
              followRef.set(activity.repo.followState(authorId));
            } catch (RuntimeException ignored) {}
          }
        }
        response.set(activity.repo.discoverPosts(authorId, following, keyword, position));
      } catch (RepositoryException failure) {
        if (!authorId.isEmpty() && (failure.status() == 403 || "AUTHOR_BLOCKED".equals(failure.code()))) {
          String msg = failure.getMessage();
          blockedRef.set(msg == null || msg.isBlank() ? "该用户拒绝了你的访问" : msg);
          return;
        }
        throw failure;
      }
    }, () -> {
      if (!blockedRef.get().isEmpty()) {
        deniedMessage = blockedRef.get();
        author = null;
        posts.clear();
        rows.removeAllViews();
        cursor = "";
        more.setVisibility(View.GONE);
        status.setText("");
        error.setText("");
        renderBlockedAuthor();
        return;
      }
      if (profile.get() != null) {
        author = profile.get();
      }
      if (followRef.get() != null) {
        followedByMe = followRef.get().followed();
        if (author != null) {
          author = new CommunityAuthor(author.id(), author.displayName(), author.avatarUrl(),
              followRef.get().followerCount(), author.blockedByMe());
        }
      }
      var result = response.get();
      if (result != null) {
        if (!append) posts.clear();
        posts.addAll(result.items());
        totalPosts = result.total();
        loaded = true;
        submitted = keyword;
        cursor = result.nextCursor();
        rows.removeAllViews();
        if (!posts.isEmpty()) CommunityScreen.waterfall(activity, rows, posts);
        status.setText(posts.isEmpty() ? "没有符合条件的公开食记。" : "公开食记 · 共 " + result.total() + " 篇");
        more.setVisibility(cursor.isEmpty() ? View.GONE : View.VISIBLE);
      }
      if (!authorId.isEmpty() && author != null) {
        renderAuthorHeader();
      }
    }, () -> {
      loading = false;
      if (input != null) input.setEnabled(true);
      search.setEnabled(true);
      more.setEnabled(true);
      if (!authorId.isEmpty()) {
        boolean showRetry = !loaded && deniedMessage.isEmpty() && !error.getText().toString().isBlank();
        search.setVisibility(showRetry ? View.VISIBLE : View.GONE);
      }
      if (!loaded && deniedMessage.isEmpty()) status.setText("");
    });
  }

  private void renderBlockedAuthor() {
    authorHeader.removeAllViews();
    LinearLayout card = Ui.card(authorHeader);
    card.setTag("author-access-denied");
    Ui.empty(card, "无法访问该主页", deniedMessage);
  }

  private void renderAuthorHeader() {
    authorHeader.removeAllViews();
    if (author == null) return;
    String name = author.displayName().isBlank() ? "校园干饭人" : author.displayName();

    LinearLayout card = Ui.card(authorHeader);
    card.setTag("author-profile-card");
    LinearLayout topRow = Ui.row(activity);
    topRow.setGravity(Gravity.CENTER_VERTICAL);
    topRow.addView(CommunityDiscussion.avatar(activity, author.avatarUrl(), name, 52));

    LinearLayout meta = Ui.col(activity);
    meta.addView(Ui.title(activity, name, 20));
    Ui.gap(meta, 4);
    meta.addView(Ui.text(activity, "粉丝 " + author.followerCount() + " · 公开食记 " + totalPosts, 13, Design.MUTED));
    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, -2, 1);
    mlp.leftMargin = Ui.dp(activity, 12);
    topRow.addView(meta, mlp);

    if (!isSelf()) {
      ImageView moreBtn = CommunityDiscussion.moreIconButton(activity, 44, 44, 20, Design.INK, () -> {});
      moreBtn.setTag("author-more-actions");
      moreBtn.setContentDescription("用户更多操作");
      moreBtn.setOnClickListener(v -> showAuthorMenu(v));
      topRow.addView(moreBtn, new LinearLayout.LayoutParams(Ui.dp(activity, 44), Ui.dp(activity, 44)));
    }
    card.addView(topRow);

    if (!isSelf()) {
      Ui.gap(card, 12);
      if (author.blockedByMe()) {
        LinearLayout notice = Ui.col(activity);
        notice.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 12), Ui.dp(activity, 10));
        notice.setBackground(Ui.shape(activity, Design.ALT, Design.BORDER, 10));
        notice.setTag("author-self-blocked");
        notice.addView(Ui.text(activity, "你已拉黑该用户，解除拉黑后可恢复关注与私信。", 13, Design.MUTED));
        Ui.gap(notice, 8);
        TextView unblock = Ui.button(activity, "取消拉黑", false, () -> {});
        unblock.setTag("author-unblock-button");
        unblock.setEnabled(!acting);
        unblock.setOnClickListener(v -> toggleBlock(unblock, false));
        notice.addView(unblock);
        card.addView(notice);
      } else {
        LinearLayout actions = Ui.row(activity);
        TextView followBtn = Ui.button(activity, followedByMe ? "已关注" : "+ 关注", !followedByMe, () -> {});
        followBtn.setTag("author-follow-button");
        followBtn.setEnabled(!acting);
        followBtn.setOnClickListener(v -> toggleFollow(followBtn));

        TextView chatBtn = Ui.button(activity, "私信", false, () -> {});
        chatBtn.setTag("author-chat-button");
        chatBtn.setEnabled(!acting);
        chatBtn.setOnClickListener(v -> openChat(chatBtn));

        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, -2, 1);
        flp.rightMargin = Ui.dp(activity, 10);
        actions.addView(followBtn, flp);
        actions.addView(chatBtn, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(actions);
      }
    }
  }

  private void toggleFollow(TextView trigger) {
    if (acting || loading || author == null) return;
    if (isVisitor()) {
      activity.message("访客账号暂不支持关注用户，请先绑定校园邮箱");
      return;
    }
    boolean next = !followedByMe;
    acting = true;
    renderAuthorHeader();
    FollowState[] result = {null};
    activity.request(trigger, error, () -> result[0] = activity.repo.setFollow(authorId, next), () -> {
      acting = false;
      if (result[0] != null) {
        followedByMe = result[0].followed();
        author = new CommunityAuthor(author.id(), author.displayName(), author.avatarUrl(),
            result[0].followerCount(), author.blockedByMe());
        activity.message(followedByMe ? "已关注作者" : "已取消关注");
      }
      renderAuthorHeader();
    });
  }

  private void openChat(TextView trigger) {
    if (acting || loading || author == null) return;
    if (isVisitor()) {
      activity.message("访客账号暂不支持发起私信，请先绑定校园邮箱");
      return;
    }
    acting = true;
    renderAuthorHeader();
    String[] conversationId = {""};
    activity.request(trigger, error, () -> conversationId[0] = activity.repo.startConversation(authorId).id(), () -> {
      acting = false;
      renderAuthorHeader();
      if (!conversationId[0].isBlank()) activity.go("direct-chat", conversationId[0]);
    });
  }

  private void toggleBlock(View trigger, boolean blocked) {
    if (acting || loading || author == null) return;
    String name = author.displayName().isBlank() ? "该用户" : author.displayName();
    String title = blocked ? "拉黑用户？" : "解除拉黑？";
    String prompt = blocked ? "拉黑“" + name + "”后，双方无法继续发送私信。" : "解除对“" + name + "”的拉黑后，你们可恢复关注与私信。";
    Ui.confirm(activity, title, prompt, () -> {
      acting = true;
      renderAuthorHeader();
      activity.request(trigger, error, () -> activity.repo.setBlocked(authorId, blocked), () -> {
        acting = false;
        activity.message(blocked ? "已拉黑" : "已解除拉黑");
        author = null;
        loaded = false;
        load(submitted, false);
      });
    });
  }

  private void showAuthorMenu(View trigger) {
    if (author == null || isSelf()) return;
    boolean currentlyBlocked = author.blockedByMe();
    String[] options = {currentlyBlocked ? "取消拉黑" : "拉黑该用户", "举报该用户"};
    new AlertDialog.Builder(activity)
        .setTitle("更多操作")
        .setItems(options, (d, which) -> {
          if (which == 0) toggleBlock(trigger, !currentlyBlocked);
          else if (which == 1) ContentSafety.report(activity, "user", authorId);
        })
        .show();
  }
}

