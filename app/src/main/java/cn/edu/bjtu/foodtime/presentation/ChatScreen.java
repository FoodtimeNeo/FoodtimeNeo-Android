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
 * 一对一私信（小红书风格）：极简顶栏、空会话校园干饭破冰卡片、带时间戳与严格排序的气泡流、底部胶囊输入栏。
 */
final class ChatScreen {
  private static final long TIME_GROUP_GAP_MS = 5 * 60 * 1000L;
  private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
  private static final DateTimeFormatter TIME_HM = DateTimeFormatter.ofPattern("HH:mm");
  private static final DateTimeFormatter DATE_MD_HM = DateTimeFormatter.ofPattern("M月d日 HH:mm");
  private static final DateTimeFormatter DATE_YMD_HM = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm");

  private static final String[] QUICK_EMOJIS = {
      "😋", "🤤", "🍲", "🍜", "🍚", "🥟", "🍗", "🧋", "☕", "🔥", "❤️", "👍", "✨", "🎉", "🙏"
  };

  private record Icebreaker(String badge, String title, String desc, int bgTint, int fgColor) { }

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

    LinearLayout bar = Ui.col(a);
    bar.setBackgroundColor(Design.ALT);
    LinearLayout emojiTray = Ui.col(a);
    emojiTray.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 4));
    emojiTray.setBackgroundColor(Design.PAPER);
    emojiTray.setVisibility(View.GONE);
    bar.addView(emojiTray, new LinearLayout.LayoutParams(-1, -2));

    LinearLayout promptsTray = Ui.col(a);
    promptsTray.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 4));
    promptsTray.setBackgroundColor(Design.PAPER);
    promptsTray.setVisibility(View.GONE);
    bar.addView(promptsTray, new LinearLayout.LayoutParams(-1, -2));

    LinearLayout composerWrap = Ui.col(a);
    composerWrap.setPadding(Ui.dp(a, 12), Ui.dp(a, 6), Ui.dp(a, 12), Ui.dp(a, 8));

    LinearLayout capsule = Ui.row(a);
    capsule.setGravity(Gravity.BOTTOM);
    capsule.setPadding(Ui.dp(a, 6), Ui.dp(a, 5), Ui.dp(a, 6), Ui.dp(a, 5));
    capsule.setBackground(Ui.shape(a, Design.PAPER, Design.BORDER, 26));

    TextView emojiBtn = Ui.text(a, "☺", 18, Design.MUTED);
    emojiBtn.setGravity(Gravity.CENTER);
    emojiBtn.setClickable(true);
    emojiBtn.setFocusable(true);
    emojiBtn.setContentDescription("快捷表情");
    capsule.addView(emojiBtn, new LinearLayout.LayoutParams(Ui.dp(a, 36), Ui.dp(a, 36)));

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
    input.setMinHeight(Ui.dp(a, 36));
    input.setPadding(Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 6));
    input.setBackgroundColor(0x00000000);
    input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1000)});
    capsule.addView(input, new LinearLayout.LayoutParams(0, -2, 1));

    TextView plusBtn = Ui.text(a, "+", 20, Design.MUTED);
    plusBtn.setTypeface(Design.body(), Typeface.BOLD);
    plusBtn.setGravity(Gravity.CENTER);
    plusBtn.setClickable(true);
    plusBtn.setFocusable(true);
    plusBtn.setContentDescription("快捷话题");
    capsule.addView(plusBtn, new LinearLayout.LayoutParams(Ui.dp(a, 34), Ui.dp(a, 36)));

    TextView send = Ui.button(a, "发送", true, () -> {});
    send.setTextSize(13);
    send.setMinWidth(Ui.dp(a, 58));
    send.setMinHeight(Ui.dp(a, 36));
    send.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), 0);
    Runnable paintSend = () -> {
      boolean ready = !input.getText().toString().trim().isEmpty();
      send.setBackground(Ui.ripple(a, ready ? Design.RED : Design.BORDER, 0, 999));
      send.setTextColor(ready ? Design.ON_RED : Design.MUTED);
    };
    paintSend.run();
    Ui.observe(input, paintSend);
    capsule.addView(send, new LinearLayout.LayoutParams(-2, Ui.dp(a, 36)));
    composerWrap.addView(capsule, new LinearLayout.LayoutParams(-1, -2));

    Ui.gap(composerWrap, 4);
    TextView hintLine = Ui.text(a, a.repo.isDirectWebSocketConnected()
        ? "WebSocket 实时连接中 · 按发送时间排序"
        : "实时通道待命 · 长按消息可复制或举报", 11, Design.MUTED);
    hintLine.setGravity(Gravity.CENTER);
    composerWrap.addView(hintLine, new LinearLayout.LayoutParams(-1, -2));
    bar.addView(composerWrap, new LinearLayout.LayoutParams(-1, -2));

    // Populate quick emoji strip & quick icebreaker drawer.
    populateEmojiTray(a, emojiTray, input);
    populatePromptsTray(a, promptsTray, input);
    emojiBtn.setOnClickListener(v -> {
      promptsTray.setVisibility(View.GONE);
      emojiTray.setVisibility(emojiTray.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    });
    plusBtn.setOnClickListener(v -> {
      emojiTray.setVisibility(View.GONE);
      promptsTray.setVisibility(promptsTray.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    });

    TextView blockInfo = Ui.text(a, "已拉黑该用户，可在右上角解除。", 13, Design.MUTED);
    blockInfo.setGravity(Gravity.CENTER);
    blockInfo.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
    bar.addView(blockInfo);
    Runnable showComposer = () -> {
      boolean blocked = a.drafts.getBoolean(a.draftKey("chatBlocked"));
      composerWrap.setVisibility(blocked ? View.GONE : View.VISIBLE);
      blockInfo.setVisibility(blocked ? View.VISIBLE : View.GONE);
      if (blocked) {
        emojiTray.setVisibility(View.GONE);
        promptsTray.setVisibility(View.GONE);
      }
    };
    showComposer.run();
    a.setDetailBottomBar(bar);

    LinearLayout list = Ui.col(a);
    list.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 18));
    page.addView(list, new LinearLayout.LayoutParams(-1, -2));
    renderMessages(a, list, conversation, input);

    if (!a.repo.conversationMessages(route.id()).items().isEmpty()) {
      a.scroll.post(() -> a.scroll.fullScroll(View.FOCUS_DOWN));
    }
    Runnable refresh = () -> {
      list.removeAllViews();
      Conversation latest = a.repo.conversation(route.id());
      renderMessages(a, list, latest != null ? latest : conversation, input);
      hintLine.setText(a.repo.isDirectWebSocketConnected()
          ? "WebSocket 实时连接中 · 按发送时间排序"
          : "实时通道待命 · 长按消息可复制或举报");
      if (latest != null && latest.unreadCount() > 0) {
        a.read("chat-read:" + route.id(), null, null,
            () -> a.repo.readConversation(route.id()), () -> {}, () -> {});
      }
    };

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
      emojiTray.setVisibility(View.GONE);
      promptsTray.setVisibility(View.GONE);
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

  private static void populateEmojiTray(MainActivity a, LinearLayout tray, EditText input) {
    LinearLayout row = null;
    for (int i = 0; i < QUICK_EMOJIS.length; i++) {
      if (i % 5 == 0) {
        row = Ui.row(a);
        tray.addView(row, new LinearLayout.LayoutParams(-1, -2));
      }
      String emoji = QUICK_EMOJIS[i];
      TextView cell = Ui.text(a, emoji, 20, Design.INK);
      cell.setGravity(Gravity.CENTER);
      cell.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));
      cell.setClickable(true);
      cell.setFocusable(true);
      cell.setOnClickListener(v -> {
        String cur = input.getText().toString();
        if (cur.length() + emoji.length() <= 1000) {
          input.append(emoji);
        }
        tray.setVisibility(View.GONE);
        input.requestFocus();
      });
      row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
    }
  }

  private static void populatePromptsTray(MainActivity a, LinearLayout tray, EditText input) {
    for (Icebreaker item : icebreakers()) {
      TextView chip = Ui.text(a, item.title() + "：" + item.desc(), 13, Design.INK);
      chip.setPadding(Ui.dp(a, 12), Ui.dp(a, 9), Ui.dp(a, 12), Ui.dp(a, 9));
      chip.setBackground(Ui.ripple(a, Design.ALT, Design.BORDER, 12));
      chip.setClickable(true);
      chip.setFocusable(true);
      chip.setOnClickListener(v -> {
        input.setText(item.desc());
        input.setSelection(input.getText().length());
        tray.setVisibility(View.GONE);
        input.requestFocus();
      });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
      lp.bottomMargin = Ui.dp(a, 6);
      tray.addView(chip, lp);
    }
  }

  private static List<Icebreaker> icebreakers() {
    boolean dark = Design.PAPER == 0xff1a1613;
    return List.of(
        new Icebreaker("口碑推荐", "宝藏窗口问问", "最近哪个食堂窗口最惊艳，有没有闭眼冲的菜？",
            dark ? 0xff4e3f1c : 0xfffce7a8, dark ? 0xfffff6dc : 0xff3a2418),
        new Icebreaker("干饭灵感", "今日吃点啥", "今天正纠结吃什么，求推荐一道你吃过最香的菜～",
            Design.PAPER, Design.INK),
        new Icebreaker("约饭搭子", "拼饭一起吃", "待会儿方不方便一起去食堂干饭，或者互相探探新窗口？",
            dark ? 0xff222d36 : 0xffeef4f8, Design.INK),
        new Icebreaker("真实测评", "口味与分量", "想问下你分享过的那道菜分量足不足、偏甜还是偏辣呀？",
            dark ? 0xff222e24 : 0xffedf4ea, Design.INK));
  }

  private static void renderMessages(MainActivity a, LinearLayout list, Conversation conversation, EditText input) {
    String conversationId = conversation.id();
    DirectMessagePage page = a.repo.conversationMessages(conversationId);
    List<DirectMessage> sorted = new ArrayList<>(page.items());
    sorted.sort(Comparator.comparingLong(DirectMessage::createdAt).thenComparing(DirectMessage::id));

    if (page.hasMore()) {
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

    if (sorted.isEmpty()) {
      renderWelcomeCard(a, list, conversation, input);
      return;
    }

    User self = a.repo.currentUser();
    String me = self == null ? "" : self.id();
    String selfInitial = initialOf(self == null ? "" : self.displayName(), "我");
    String otherInitial = initialOf(conversation.other().displayName(), "饭");

    DirectMessage prev = null;
    long prevMs = 0L;
    for (DirectMessage message : sorted) {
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

  private static void renderWelcomeCard(MainActivity a, LinearLayout list, Conversation conversation, EditText input) {
    LinearLayout wrap = Ui.col(a);
    wrap.setPadding(Ui.dp(a, 6), Ui.dp(a, 16), Ui.dp(a, 6), Ui.dp(a, 16));
    String peerName = conversation.other().displayName().isBlank() ? "同学" : conversation.other().displayName();
    wrap.addView(CommunityDiscussion.avatar(a, conversation.other().avatarUrl(), peerName, 54));
    Ui.gap(wrap, 12);
    TextView intro = Ui.text(a,
        "你好，我是 " + peerName + "。买饭纠结、想探新窗口或找饭搭子，都可以发句消息聊聊～",
        15, Design.INK);
    wrap.addView(intro);
    Ui.gap(wrap, 14);

    List<Icebreaker> cards = icebreakers();
    for (int rowIdx = 0; rowIdx < cards.size(); rowIdx += 2) {
      LinearLayout gridRow = Ui.row(a);
      for (int colIdx = 0; colIdx < 2 && rowIdx + colIdx < cards.size(); colIdx++) {
        Icebreaker cardData = cards.get(rowIdx + colIdx);
        LinearLayout card = Ui.col(a);
        card.setPadding(Ui.dp(a, 13), Ui.dp(a, 12), Ui.dp(a, 13), Ui.dp(a, 14));
        card.setBackground(Ui.ripple(a, cardData.bgTint(), Design.BORDER, 16));
        TextView badge = Ui.text(a, cardData.badge(), 11, cardData.fgColor());
        badge.setAlpha(0.72f);
        card.addView(badge);
        Ui.gap(card, 4);
        TextView title = Ui.text(a, cardData.title(), 14, cardData.fgColor());
        title.setTypeface(Design.body(), Typeface.BOLD);
        card.addView(title);
        Ui.gap(card, 4);
        TextView desc = Ui.text(a, cardData.desc(), 12, cardData.fgColor());
        desc.setAlpha(0.78f);
        card.addView(desc);
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> {
          input.setText(cardData.desc());
          input.setSelection(input.getText().length());
          input.requestFocus();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        if (colIdx == 0) lp.rightMargin = Ui.dp(a, 8);
        gridRow.addView(card, lp);
      }
      LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
      rowLp.bottomMargin = Ui.dp(a, 10);
      wrap.addView(gridRow, rowLp);
    }
    list.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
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

    LinearLayout msgCol = Ui.col(a);
    msgCol.setGravity(mine ? Gravity.END : Gravity.START);

    LinearLayout bubble = Ui.col(a);
    bubble.setPadding(Ui.dp(a, 13), Ui.dp(a, 9), Ui.dp(a, 13), Ui.dp(a, 9));
    bubble.setBackground(bubbleDrawable(a, mine));
    TextView text = Ui.text(a, message.content(), 15, mine ? Design.ON_RED : Design.INK);
    text.setMaxWidth(Ui.dp(a, 248));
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

    msgCol.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
    if (message.createdAt() > 0L) {
      String hhmm = Instant.ofEpochMilli(message.createdAt()).atZone(SHANGHAI).format(TIME_HM);
      TextView timeView = Ui.text(a, hhmm, 10, Design.MUTED);
      timeView.setAlpha(0.76f);
      timeView.setPadding(Ui.dp(a, 4), Ui.dp(a, 2), Ui.dp(a, 4), 0);
      msgCol.addView(timeView, new LinearLayout.LayoutParams(-2, -2));
    }

    int avatarSize = Ui.dp(a, 34);
    int gap = Ui.dp(a, 8);
    if (mine) {
      line.addView(msgCol, new LinearLayout.LayoutParams(-2, -2));
      LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(avatarSize, avatarSize);
      avLp.leftMargin = gap;
      line.addView(avatar, avLp);
    } else {
      LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(avatarSize, avatarSize);
      avLp.rightMargin = gap;
      line.addView(avatar, avLp);
      line.addView(msgCol, new LinearLayout.LayoutParams(-2, -2));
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
    float r = Ui.dp(a, 18);
    float tail = Ui.dp(a, 6);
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
