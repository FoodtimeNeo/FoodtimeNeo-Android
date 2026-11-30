package cn.edu.bjtu.foodtime.presentation;

import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import cn.edu.bjtu.foodtime.domain.model.CommunityText;
import cn.edu.bjtu.foodtime.domain.model.Models.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 一对一私信：顶部固定返回/联系人，中间柔和画布+居中时间分割+外侧头像+清晰气泡，底部单行自适应输入条。
 * 与 Web 端移动 App 私信体验保持 1:1 一致。
 */
final class ChatScreen {
  private static final long TIME_GROUP_GAP_MS = 5 * 60 * 1000L;
  private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
  private static final DateTimeFormatter TIME_HM = DateTimeFormatter.ofPattern("HH:mm");
  private static final DateTimeFormatter DATE_MD_HM = DateTimeFormatter.ofPattern("M月d日 HH:mm");
  private static final DateTimeFormatter DATE_YMD_HM = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm");

  static void chat(MainActivity a, LinearLayout page, MainActivity.Route route) {
    Conversation conversation = a.repo.conversation(route.id());
    if (conversation == null) {
      Ui.empty(page, "正在打开私信…", "消息马上就来。");
      return;
    }
    page.setBackgroundColor(Design.ALT);
    if (conversation.unreadCount() > 0) {
      a.read("chat-read:" + route.id(), null, null,
          () -> a.repo.readConversation(route.id()), () -> {}, () -> {});
    }

    LinearLayout list = Ui.col(a);
    list.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 18));
    page.addView(list, new LinearLayout.LayoutParams(-1, -2));
    renderMessages(a, list, conversation);

    if (!a.repo.conversationMessages(route.id()).items().isEmpty())
      a.scroll.post(() -> a.scroll.fullScroll(View.FOCUS_DOWN));
    Runnable refresh = () -> {
      list.removeAllViews();
      Conversation latest = a.repo.conversation(route.id());
      renderMessages(a, list, latest != null ? latest : conversation);
      if (latest != null && latest.unreadCount() > 0) {
        a.read("chat-read:" + route.id(), null, null,
            () -> a.repo.readConversation(route.id()), () -> {}, () -> {});
      }
    };

    LinearLayout bar = Ui.col(a);
    View rule = new View(a);
    rule.setBackgroundColor(Design.BORDER);
    bar.addView(rule, new LinearLayout.LayoutParams(-1, Ui.dp(a, 1)));
    LinearLayout composer = Ui.row(a);
    composer.setGravity(Gravity.BOTTOM);
    composer.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 8));
    composer.setBackgroundColor(Design.PAPER);

    EditText input = new EditText(a);
    input.setTextSize(15);
    input.setTextColor(Design.INK);
    input.setHintTextColor(Design.MUTED);
    input.setTypeface(Design.body());
    input.setHint("发消息…");
    input.setContentDescription("私信内容");
    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    input.setSingleLine(false);
    input.setMaxLines(4);
    input.setMinHeight(Ui.dp(a, 40));
    input.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
    input.setBackground(Ui.shape(a, Design.ALT, Design.BORDER, 20));
    input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1000)});
    LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(0, -2, 1);
    inputLp.rightMargin = Ui.dp(a, 8);
    composer.addView(input, inputLp);

    TextView send = Ui.button(a, "发送", true, () -> {});
    send.setTextSize(14);
    send.setMinWidth(Ui.dp(a, 66));
    send.setMinHeight(Ui.dp(a, 40));
    send.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), 0);
    Runnable paintSend = () -> {
      boolean ready = !input.getText().toString().trim().isEmpty();
      send.setBackground(Ui.ripple(a, ready ? Design.RED : Design.BORDER, 0, 20));
      send.setTextColor(ready ? Design.ON_RED : Design.MUTED);
    };
    paintSend.run();
    Ui.observe(input, paintSend);
    composer.addView(send, new LinearLayout.LayoutParams(-2, Ui.dp(a, 40)));
    bar.addView(composer, new LinearLayout.LayoutParams(-1, -2));

    TextView blockInfo = Ui.text(a, "已拉黑该用户，可在右上角解除。", 13, Design.MUTED);
    blockInfo.setGravity(Gravity.CENTER);
    blockInfo.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
    bar.addView(blockInfo);
    Runnable showComposer = () -> {
      boolean blocked = a.drafts.getBoolean(a.draftKey("chatBlocked"));
      composer.setVisibility(blocked ? View.GONE : View.VISIBLE);
      blockInfo.setVisibility(blocked ? View.VISIBLE : View.GONE);
    };
    showComposer.run();
    a.setDetailBottomBar(bar);

    boolean[] blocked = {false};
    String versionKey = a.draftKey("chatBlockVersion");
    long version = a.drafts.getLong(versionKey);
    a.read("chat-block-state:" + route.id(), null, new TextView(a),
        () -> blocked[0] = a.repo.blockedByMe(conversation.other().id()), () -> {
          if (version != a.drafts.getLong(versionKey)) return;
          a.drafts.putBoolean(a.draftKey("chatBlocked"), blocked[0]);
          showComposer.run();
        }, () -> {});
    a.onContentRefresh(() -> {
      refresh.run();
      showComposer.run();
    });

    String pendingBodyKey = a.draftKey("pendingChatBody");
    String pendingIdKey = a.draftKey("pendingChatRequestId");
    send.setOnClickListener(v -> {
      String body = input.getText().toString().trim();
      if (body.isEmpty()) { a.message("消息不能为空"); return; }
      if (body.length() > 1000) { a.message("消息不能超过1000字"); return; }
      String requestId = body.equals(a.drafts.getString(pendingBodyKey, ""))
          ? a.drafts.getString(pendingIdKey, "") : "";
      if (requestId.isBlank()) {
        requestId = UUID.randomUUID().toString();
        a.drafts.putString(pendingBodyKey, body);
        a.drafts.putString(pendingIdKey, requestId);
      }
      final String idempotencyId = requestId;
      a.read("chat-send:" + route.id(), send, null,
          () -> a.repo.sendDirectMessage(route.id(), body, idempotencyId),
          () -> {
            a.drafts.remove(pendingBodyKey);
            a.drafts.remove(pendingIdKey);
            input.setText("");
            a.refreshContent();
            a.scroll.post(() -> a.scroll.fullScroll(View.FOCUS_DOWN));
          }, () -> {});
    });
  }

  private static void renderMessages(MainActivity a, LinearLayout list, Conversation conversation) {
    String conversationId = conversation.id();
    DirectMessagePage messages = a.repo.conversationMessages(conversationId);
    if (messages.hasMore()) {
      LinearLayout olderWrap = Ui.row(a);
      olderWrap.setGravity(Gravity.CENTER);
      TextView older = Ui.text(a, "查看更早消息", 12, Design.MUTED);
      older.setTypeface(Design.body(), Typeface.BOLD);
      older.setPadding(Ui.dp(a, 14), Ui.dp(a, 6), Ui.dp(a, 14), Ui.dp(a, 6));
      older.setBackground(Ui.ripple(a, Design.PAPER, Design.BORDER, 999));
      older.setClickable(true);
      older.setFocusable(true);
      older.setOnClickListener(v -> {
        int oldHeight = list.getHeight(), oldOffset = a.scroll.getScrollY();
        a.read("chat-older:" + conversationId, v, null,
            () -> a.repo.loadMoreConversationMessages(conversationId), () -> {
              a.refreshContent();
              list.post(() -> a.scroll.scrollTo(0, oldOffset + list.getHeight() - oldHeight));
            }, () -> {});
      });
      olderWrap.addView(older);
      list.addView(olderWrap, new LinearLayout.LayoutParams(-1, -2));
      Ui.gap(list, 10);
    }
    if (messages.items().isEmpty()) {
      TextView empty = Ui.text(a, "发一句问候，聊聊今天吃什么吧～", 13, Design.MUTED);
      empty.setGravity(Gravity.CENTER);
      empty.setPadding(Ui.dp(a, 16), Ui.dp(a, 36), Ui.dp(a, 16), Ui.dp(a, 36));
      list.addView(empty, new LinearLayout.LayoutParams(-1, -2));
      return;
    }
    User self = a.repo.currentUser();
    String me = self == null ? "" : self.id();
    String selfInitial = initialOf(self == null ? "" : self.displayName(), "我");
    String otherInitial = initialOf(conversation.other().displayName(), "饭");

    DirectMessage prev = null;
    long prevMs = 0L;
    for (DirectMessage message : messages.items()) {
      long ms = message.createdAt();
      boolean gapExceeded = prev == null || ms <= 0L || prevMs <= 0L
          || ms - prevMs >= TIME_GROUP_GAP_MS;
      boolean grouped = prev != null && !gapExceeded && prev.senderId().equals(message.senderId());
      if (gapExceeded && ms > 0L) {
        if (prev != null) Ui.gap(list, 12);
        timeDivider(a, list, formatDivider(ms));
        Ui.gap(list, 8);
      } else if (prev != null) {
        Ui.gap(list, grouped ? 5 : 12);
      }
      boolean mine = message.senderId().equals(me);
      messageRow(a, list, message, mine, grouped, mine ? selfInitial : otherInitial);
      prev = message;
      prevMs = ms;
    }
  }

  private static void timeDivider(MainActivity a, LinearLayout list, String label) {
    LinearLayout wrap = Ui.row(a);
    wrap.setGravity(Gravity.CENTER);
    TextView pill = Ui.text(a, label, 11, Design.MUTED);
    pill.setLineSpacing(0, 1);
    pill.setPadding(Ui.dp(a, 10), Ui.dp(a, 3), Ui.dp(a, 10), Ui.dp(a, 3));
    pill.setBackground(Ui.shape(a, Design.PRESSED, 0, 999));
    wrap.addView(pill);
    list.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
  }

  private static void messageRow(
      MainActivity a,
      LinearLayout list,
      DirectMessage message,
      boolean mine,
      boolean grouped,
      String initial) {
    LinearLayout line = Ui.row(a);
    line.setGravity(Gravity.TOP | (mine ? Gravity.END : Gravity.START));

    View avatar = avatarChip(a, initial, grouped);
    LinearLayout bubble = Ui.col(a);
    bubble.setPadding(Ui.dp(a, 13), Ui.dp(a, 9), Ui.dp(a, 13), Ui.dp(a, 9));
    bubble.setBackground(bubbleDrawable(a, mine));
    TextView text = Ui.text(a, message.content(), 15, mine ? Design.ON_RED : Design.INK);
    text.setMaxWidth(Ui.dp(a, 252));
    bubble.addView(text, new LinearLayout.LayoutParams(-2, -2));

    View.OnLongClickListener actions = view -> {
      String timeLabel = CommunityText.publishedAt(message.createdAt());
      String title = timeLabel.isBlank() ? "消息操作" : "消息操作 · " + timeLabel;
      new android.app.AlertDialog.Builder(a).setTitle(title)
          .setItems(mine ? new String[]{"复制"} : new String[]{"复制", "举报"}, (dialog, index) -> {
            if (index == 1) {
              ContentSafety.report(a, "message", message.id());
            } else {
              android.content.ClipboardManager clipboard =
                  (android.content.ClipboardManager) a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
              clipboard.setPrimaryClip(android.content.ClipData.newPlainText("私信", message.content()));
              a.message("已复制");
            }
          }).show();
      return true;
    };
    bubble.setOnLongClickListener(actions);
    text.setOnLongClickListener(actions);
    bubble.setTooltipText("长按可复制或举报消息");

    int avatarSize = Ui.dp(a, 34);
    int gap = Ui.dp(a, 8);
    if (mine) {
      line.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
      LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(avatarSize, avatarSize);
      avLp.leftMargin = gap;
      line.addView(avatar, avLp);
    } else {
      LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(avatarSize, avatarSize);
      avLp.rightMargin = gap;
      line.addView(avatar, avLp);
      line.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
    }
    list.addView(line, new LinearLayout.LayoutParams(-1, -2));
  }

  private static View avatarChip(MainActivity a, String initial, boolean invisible) {
    TextView v = Ui.text(a, invisible ? "" : initial, 13, Design.INK);
    v.setTypeface(Design.body(), Typeface.BOLD);
    v.setGravity(Gravity.CENTER);
    v.setLineSpacing(0, 1);
    if (invisible) {
      v.setVisibility(View.INVISIBLE);
    } else {
      v.setBackground(Ui.shape(a, Design.PAPER, Design.BORDER, 999));
    }
    v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    return v;
  }

  private static android.graphics.drawable.GradientDrawable bubbleDrawable(MainActivity a, boolean mine) {
    float r = Ui.dp(a, 16);
    float tail = Ui.dp(a, 4);
    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
    d.setColor(mine ? Design.RED : Design.PAPER);
    if (!mine) d.setStroke(Ui.dp(a, 1), Design.BORDER);
    d.setCornerRadii(mine
        ? new float[]{r, r, tail, tail, r, r, r, r}
        : new float[]{tail, tail, r, r, r, r, r, r});
    return d;
  }

  private static String initialOf(String name, String fallback) {
    if (name == null || name.isBlank()) return fallback;
    String trimmed = name.trim();
    return trimmed.substring(0, trimmed.offsetByCodePoints(0, 1));
  }

  private static String formatDivider(long epochMs) {
    if (epochMs <= 0L) return CommunityText.publishedAt(epochMs);
    ZonedDateTime dt = Instant.ofEpochMilli(epochMs).atZone(SHANGHAI);
    LocalDate today = LocalDate.now(SHANGHAI);
    LocalDate d = dt.toLocalDate();
    if (d.equals(today)) return dt.format(TIME_HM);
    if (d.equals(today.minusDays(1))) return "昨天 " + dt.format(TIME_HM);
    if (d.getYear() == today.getYear()) return dt.format(DATE_MD_HM);
    return dt.format(DATE_YMD_HM);
  }
}
