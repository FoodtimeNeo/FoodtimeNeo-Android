package cn.edu.bjtu.foodtime.presentation;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityPoll;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityPollInput;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityPollOption;
import cn.edu.bjtu.foodtime.domain.model.Models.CommunityPost;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Shared poll creation/editing UI (Image 2) and post-publish interactive poll rendering. */
final class CommunityPollUi {
  private static final int MAX_OPTIONS = 6;

  private static String k(MainActivity a, String suffix) {
    return a.draftKey("poll:" + suffix);
  }

  static void hydrate(MainActivity a, CommunityPollInput poll) {
    clearDraft(a);
    if (poll == null) return;
    CommunityPollInput normalized = tryNormalize(poll);
    if (normalized != null) {
      a.drafts.putBoolean(k(a, "confirmed"), true);
      a.drafts.putString(k(a, "question"), normalized.question());
      a.drafts.putInt(k(a, "count"), normalized.options().size());
      for (int i = 0; i < normalized.options().size(); i++) {
        a.drafts.putString(k(a, "opt:" + i), normalized.options().get(i));
      }
      return;
    }
    List<String> raw = new ArrayList<>(poll.options());
    while (raw.size() < 2) raw.add("");
    int count = Math.min(MAX_OPTIONS, raw.size());
    a.drafts.putBoolean(k(a, "open"), true);
    a.drafts.putString(k(a, "draftQuestion"), poll.question() == null ? "" : poll.question());
    a.drafts.putInt(k(a, "draftCount"), count);
    for (int i = 0; i < count; i++) {
      a.drafts.putString(k(a, "draftOpt:" + i), raw.get(i) == null ? "" : raw.get(i));
    }
  }

  static void hydrateFromPost(MainActivity a, CommunityPost post) {
    if (post == null || post.poll() == null) {
      clearDraft(a);
      return;
    }
    List<String> labels = new ArrayList<>();
    for (CommunityPollOption opt : post.poll().options()) {
      labels.add(opt.label());
    }
    hydrate(a, new CommunityPollInput(post.poll().question(), labels));
  }

  static void clearDraft(MainActivity a) {
    a.drafts.remove(k(a, "open"));
    a.drafts.remove(k(a, "confirmed"));
    a.drafts.remove(k(a, "question"));
    a.drafts.remove(k(a, "draftQuestion"));
    a.drafts.remove(k(a, "count"));
    a.drafts.remove(k(a, "draftCount"));
    a.drafts.remove(k(a, "error"));
    for (int i = 0; i < MAX_OPTIONS; i++) {
      a.drafts.remove(k(a, "opt:" + i));
      a.drafts.remove(k(a, "draftOpt:" + i));
    }
  }

  static boolean isEditorOpen(MainActivity a) {
    return a.drafts.getBoolean(k(a, "open"), false);
  }

  static void toggleEditor(MainActivity a) {
    if (isEditorOpen(a)) {
      a.drafts.putBoolean(k(a, "open"), false);
      a.drafts.remove(k(a, "error"));
      a.redraw();
      return;
    }
    CommunityPollInput existing = confirmedPoll(a);
    if (existing != null) {
      a.drafts.putString(k(a, "draftQuestion"), existing.question());
      a.drafts.putInt(k(a, "draftCount"), Math.max(2, existing.options().size()));
      for (int i = 0; i < MAX_OPTIONS; i++) {
        a.drafts.putString(k(a, "draftOpt:" + i), i < existing.options().size() ? existing.options().get(i) : "");
      }
    } else if (a.drafts.getInt(k(a, "draftCount"), 0) < 2) {
      a.drafts.putString(k(a, "draftQuestion"), "");
      a.drafts.putInt(k(a, "draftCount"), 2);
      for (int i = 0; i < MAX_OPTIONS; i++) a.drafts.putString(k(a, "draftOpt:" + i), "");
    }
    a.drafts.putBoolean(a.draftKey("composer:emojiOpen"), false);
    a.drafts.remove(k(a, "error"));
    a.drafts.putBoolean(k(a, "open"), true);
    a.redraw();
  }

  static CommunityPollInput confirmedPoll(MainActivity a) {
    if (!a.drafts.getBoolean(k(a, "confirmed"), false)) return null;
    String q = a.drafts.getString(k(a, "question"), "").strip();
    int count = Math.min(MAX_OPTIONS, Math.max(0, a.drafts.getInt(k(a, "count"), 0)));
    List<String> opts = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      String label = a.drafts.getString(k(a, "opt:" + i), "").strip();
      if (!label.isEmpty()) opts.add(label);
    }
    return tryNormalize(new CommunityPollInput(q, opts));
  }

  static boolean hasPollDraft(MainActivity a) {
    if (confirmedPoll(a) != null) return true;
    if (!a.drafts.getString(k(a, "draftQuestion"), "").isBlank()) return true;
    int count = Math.min(MAX_OPTIONS, Math.max(0, a.drafts.getInt(k(a, "draftCount"), 0)));
    for (int i = 0; i < count; i++) {
      if (!a.drafts.getString(k(a, "draftOpt:" + i), "").isBlank()) return true;
    }
    return false;
  }

  static CommunityPollInput savedDraftPoll(MainActivity a) {
    CommunityPollInput confirmed = confirmedPoll(a);
    if (confirmed != null) return confirmed;
    if (!hasPollDraft(a)) return null;
    int count = Math.min(MAX_OPTIONS, Math.max(2, a.drafts.getInt(k(a, "draftCount"), 2)));
    List<String> opts = new ArrayList<>();
    for (int i = 0; i < count; i++) opts.add(a.drafts.getString(k(a, "draftOpt:" + i), ""));
    return new CommunityPollInput(a.drafts.getString(k(a, "draftQuestion"), ""), opts);
  }

  static void renderComposer(MainActivity a, LinearLayout host, boolean locked, boolean disabledForRepost) {
    CommunityPollInput confirmed = confirmedPoll(a);
    boolean open = !locked && !disabledForRepost && isEditorOpen(a);
    if (!open && confirmed == null) return;

    LinearLayout card = Ui.col(a);
    card.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14));
    card.setBackground(Ui.shape(a, Design.ALT, Design.BORDER, 14));
    LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
    cardLp.topMargin = Ui.dp(a, 8);
    cardLp.bottomMargin = Ui.dp(a, 10);
    host.addView(card, cardLp);

    if (open) {
      LinearLayout head = Ui.row(a);
      head.setGravity(Gravity.CENTER_VERTICAL);
      TextView heading = Ui.text(a, "发起投票", 14, Design.MUTED);
      heading.setTypeface(android.graphics.Typeface.create(Design.body(), android.graphics.Typeface.BOLD));
      head.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
      head.addView(Ui.text(a, "单选 · 2–6 个选项", 12, Design.MUTED));
      card.addView(head);
      Ui.gap(card, 10);

      EditText questionInput = pollInput(a, a.drafts.getString(k(a, "draftQuestion"), ""),
          "投票主题（如：今天中午吃哪家）", "投票主题", 60, value -> {
            a.drafts.putString(k(a, "draftQuestion"), value);
            a.drafts.remove(k(a, "error"));
          });
      questionInput.setTag("poll-question-input");
      card.addView(questionInput, new LinearLayout.LayoutParams(-1, -2));
      Ui.gap(card, 8);

      int count = Math.min(MAX_OPTIONS, Math.max(2, a.drafts.getInt(k(a, "draftCount"), 2)));
      a.drafts.putInt(k(a, "draftCount"), count);
      for (int i = 0; i < count; i++) {
        int index = i;
        LinearLayout optRow = Ui.row(a);
        optRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText optInput = pollInput(a, a.drafts.getString(k(a, "draftOpt:" + index), ""),
            "选项" + (index + 1), "选项" + (index + 1), 40, value -> {
              a.drafts.putString(k(a, "draftOpt:" + index), value);
              a.drafts.remove(k(a, "error"));
            });
        optInput.setTag("poll-option-input-" + index);
        optRow.addView(optInput, new LinearLayout.LayoutParams(0, -2, 1));
        if (count > 2) {
          TextView remove = Ui.text(a, "×", 18, Design.MUTED);
          remove.setGravity(Gravity.CENTER);
          remove.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 6), Ui.dp(a, 8));
          remove.setContentDescription("移除选项" + (index + 1));
          remove.setOnClickListener(v -> {
            List<String> current = new ArrayList<>();
            for (int j = 0; j < count; j++) {
              if (j != index) current.add(a.drafts.getString(k(a, "draftOpt:" + j), ""));
            }
            for (int j = 0; j < MAX_OPTIONS; j++) {
              a.drafts.putString(k(a, "draftOpt:" + j), j < current.size() ? current.get(j) : "");
            }
            a.drafts.putInt(k(a, "draftCount"), current.size());
            a.drafts.remove(k(a, "error"));
            a.redraw();
          });
          optRow.addView(remove);
        }
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.bottomMargin = Ui.dp(a, 8);
        card.addView(optRow, rowLp);
      }

      if (count < MAX_OPTIONS) {
        TextView addOpt = Ui.text(a, "+ 添加选项", 14, Design.BLUE);
        addOpt.setPadding(0, Ui.dp(a, 4), Ui.dp(a, 12), Ui.dp(a, 8));
        addOpt.setTypeface(android.graphics.Typeface.create(Design.body(), android.graphics.Typeface.BOLD));
        addOpt.setOnClickListener(v -> {
          a.drafts.putInt(k(a, "draftCount"), count + 1);
          a.drafts.putString(k(a, "draftOpt:" + count), "");
          a.drafts.remove(k(a, "error"));
          a.redraw();
        });
        card.addView(addOpt);
      }

      String errText = a.drafts.getString(k(a, "error"), "");
      TextView errorView = Ui.text(a, errText, 13, Design.RED);
      if (errText.isEmpty()) errorView.setVisibility(View.GONE);
      card.addView(errorView);
      Ui.gap(card, 6);

      LinearLayout actions = Ui.row(a);
      TextView cancelBtn = actionPill(a, "取消", false, () -> {
        a.drafts.putBoolean(k(a, "open"), false);
        a.drafts.remove(k(a, "error"));
        a.redraw();
      });
      TextView doneBtn = actionPill(a, "完成", true, () -> {
        String q = a.drafts.getString(k(a, "draftQuestion"), "");
        List<String> raw = new ArrayList<>();
        for (int j = 0; j < count; j++) raw.add(a.drafts.getString(k(a, "draftOpt:" + j), ""));
        try {
          CommunityPollInput valid = validateOrThrow(new CommunityPollInput(q, raw));
          a.drafts.putBoolean(k(a, "confirmed"), true);
          a.drafts.putString(k(a, "question"), valid.question());
          a.drafts.putInt(k(a, "count"), valid.options().size());
          for (int j = 0; j < MAX_OPTIONS; j++) {
            a.drafts.putString(k(a, "opt:" + j), j < valid.options().size() ? valid.options().get(j) : "");
          }
          a.drafts.putBoolean(k(a, "open"), false);
          a.drafts.remove(k(a, "error"));
          a.redraw();
        } catch (IllegalArgumentException bad) {
          a.drafts.putString(k(a, "error"), bad.getMessage());
          errorView.setText(bad.getMessage());
          errorView.setVisibility(View.VISIBLE);
        }
      });
      LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0, -2, 1);
      cancelLp.rightMargin = Ui.dp(a, 10);
      actions.addView(cancelBtn, cancelLp);
      actions.addView(doneBtn, new LinearLayout.LayoutParams(0, -2, 1));
      card.addView(actions);
      return;
    }

    card.setTag("poll-summary-card");
    LinearLayout head = Ui.row(a);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.addView(Ui.stamp(a, "已添加投票", Design.BLUE));
    View spacer = new View(a);
    head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
    if (locked) {
      head.addView(Ui.text(a, "过审后已锁定", 12, Design.MUTED));
    } else {
      TextView editBtn = Ui.text(a, "修改", 13, Design.BLUE);
      editBtn.setPadding(Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 8), Ui.dp(a, 4));
      editBtn.setOnClickListener(v -> toggleEditor(a));
      TextView delBtn = Ui.text(a, "移除", 13, Design.RED);
      delBtn.setPadding(Ui.dp(a, 8), Ui.dp(a, 4), 0, Ui.dp(a, 4));
      delBtn.setOnClickListener(v -> {
        clearDraft(a);
        a.redraw();
      });
      head.addView(editBtn);
      head.addView(delBtn);
    }
    card.addView(head);
    Ui.gap(card, 8);
    TextView qText = Ui.text(a, confirmed.question(), 15, Design.INK);
    qText.setTypeface(android.graphics.Typeface.create(Design.body(), android.graphics.Typeface.BOLD));
    card.addView(qText);
    Ui.gap(card, 8);
    for (int i = 0; i < confirmed.options().size(); i++) {
      TextView chip = Ui.text(a, (i + 1) + ". " + confirmed.options().get(i), 13, Design.MUTED);
      chip.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
      chip.setBackground(Ui.shape(a, Design.PAPER, Design.BORDER, 8));
      LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
      clp.bottomMargin = Ui.dp(a, 6);
      card.addView(chip, clp);
    }
  }

  static void showCardChip(MainActivity a, LinearLayout body, CommunityPoll poll) {
    if (poll == null) return;
    LinearLayout row = Ui.row(a);
    row.setGravity(Gravity.CENTER_VERTICAL);
    TextView badge = Ui.text(a, "投票", 11, Design.BLUE);
    badge.setPadding(Ui.dp(a, 6), Ui.dp(a, 2), Ui.dp(a, 6), Ui.dp(a, 2));
    badge.setBackground(Ui.shape(a, Design.ALT, Design.BLUE, 6));
    badge.setTypeface(android.graphics.Typeface.create(Design.body(), android.graphics.Typeface.BOLD));
    row.addView(badge);
    TextView q = Ui.text(a, poll.question(), 12, Design.MUTED);
    q.setSingleLine(true);
    q.setEllipsize(TextUtils.TruncateAt.END);
    LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(0, -2, 1);
    qlp.leftMargin = Ui.dp(a, 6);
    row.addView(q, qlp);
    body.addView(row);
    Ui.gap(body, 6);
  }

  static void showDetailPoll(MainActivity a, LinearLayout container, CommunityPost post) {
    CommunityPoll poll = post.poll();
    if (poll == null) return;
    renderPollView(a, container, post.id(), poll, post.status(), false);
  }

  static void showReadonlyPreview(MainActivity a, LinearLayout container, CommunityPoll poll) {
    if (poll == null) return;
    renderPollView(a, container, "", poll, "pending", true);
  }

  private static void renderPollView(MainActivity a, LinearLayout container, String postId,
      CommunityPoll poll, String postStatus, boolean readonly) {
    LinearLayout card = Ui.col(a);
    card.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14));
    card.setBackground(Ui.shape(a, Design.ALT, Design.BORDER, 14));
    card.setTag("community-poll-card");
    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
    clp.topMargin = Ui.dp(a, 10);
    clp.bottomMargin = Ui.dp(a, 6);
    container.addView(card, clp);

    LinearLayout head = Ui.row(a);
    head.setGravity(Gravity.CENTER_VERTICAL);
    head.addView(Ui.stamp(a, "投票", Design.BLUE));
    String note;
    if (readonly) note = "投票内容预览";
    else if (!"approved".equals(postStatus)) note = "审核通过后开放投票";
    else if (poll.resultsVisible()) note = "共 " + poll.totalVotes() + " 票 · 已投票不可修改";
    else note = poll.totalVotes() > 0
        ? "单选 · 已有 " + poll.totalVotes() + " 人参与，投票后查看结果"
        : "单选 · 投票后查看结果";
    TextView noteView = Ui.text(a, note, 12, Design.MUTED);
    noteView.setGravity(Gravity.END);
    head.addView(noteView, new LinearLayout.LayoutParams(0, -2, 1));
    card.addView(head);
    Ui.gap(card, 10);

    TextView qView = Ui.text(a, poll.question(), 16, Design.INK);
    qView.setTypeface(android.graphics.Typeface.create(Design.body(), android.graphics.Typeface.BOLD));
    card.addView(qView);
    Ui.gap(card, 10);

    if (poll.resultsVisible()) {
      for (CommunityPollOption opt : poll.options()) {
        boolean mine = opt.id().equals(poll.myOptionId());
        double pct = opt.percentage() == null ? 0.0 : Math.max(0.0, Math.min(100.0, opt.percentage()));

        LinearLayout row = Ui.row(a);
        row.setTag("poll-result:" + opt.id());
        row.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
        row.setGravity(Gravity.CENTER_VERTICAL);
        // Draw the progress fill directly on the row background so ScrollView(fillViewport) never
        // stretches a MATCH_PARENT child bar to full screen and crushes sibling options or comments.
        row.setBackground(new PollResultDrawable(
            Design.PAPER,
            mine ? Design.RED_SOFT : Design.KRAFT_SOFT,
            mine ? Design.RED : Design.BORDER,
            Ui.dp(a, 10),
            Ui.dp(a, 1),
            (float) (pct / 100.0)));
        TextView label = Ui.text(a, opt.label() + (mine ? " · 已选" : ""), 14, mine ? Design.RED : Design.INK);
        if (mine) label.setTypeface(android.graphics.Typeface.create(Design.body(), android.graphics.Typeface.BOLD));
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        long count = opt.voteCount() == null ? 0L : opt.voteCount();
        String pctLabel = pct == Math.rint(pct)
            ? String.format(Locale.US, "%.0f%%", pct)
            : String.format(Locale.US, "%.1f%%", pct);
        TextView stats = Ui.text(a, count + " 票 · " + pctLabel, 12, mine ? Design.RED : Design.MUTED);
        LinearLayout.LayoutParams statsLp = new LinearLayout.LayoutParams(-2, -2);
        statsLp.leftMargin = Ui.dp(a, 8);
        row.addView(stats, statsLp);

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.bottomMargin = Ui.dp(a, 8);
        card.addView(row, blp);
      }
      return;
    }

    if (!readonly && "approved".equals(postStatus)) {
      String selectionKey = a.draftKey("poll:selected:" + postId);
      String[] chosen = {a.drafts.getString(selectionKey, "")};
      List<LinearLayout> choiceRows = new ArrayList<>();
      List<TextView> choiceDots = new ArrayList<>();
      List<TextView> choiceLabels = new ArrayList<>();
      TextView submit = Ui.button(a, "确认投票", true, () -> {});
      Runnable repaintChoices = () -> {
        for (int i = 0; i < poll.options().size(); i++) {
          boolean selected = poll.options().get(i).id().equals(chosen[0]);
          choiceRows.get(i).setBackground(Ui.shape(a, selected ? Design.RED_SOFT : Design.PAPER,
              selected ? Design.RED : Design.BORDER, 10));
          choiceDots.get(i).setText(selected ? "●" : "○");
          choiceDots.get(i).setTextColor(selected ? Design.RED : Design.MUTED);
          choiceLabels.get(i).setTextColor(selected ? Design.RED : Design.INK);
        }
        submit.setEnabled(!chosen[0].isBlank());
        submit.setAlpha(chosen[0].isBlank() ? 0.5f : 1f);
      };

      for (CommunityPollOption opt : poll.options()) {
        LinearLayout row = Ui.row(a);
        row.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setFocusable(true);
        row.setTag("poll-choice:" + opt.id());
        TextView dot = Ui.text(a, "○", 15, Design.MUTED);
        TextView label = Ui.text(a, opt.label(), 14, Design.INK);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(0, -2, 1);
        llp.leftMargin = Ui.dp(a, 8);
        row.addView(dot);
        row.addView(label, llp);
        choiceRows.add(row);
        choiceDots.add(dot);
        choiceLabels.add(label);
        row.setOnClickListener(v -> {
          chosen[0] = opt.id();
          a.drafts.putString(selectionKey, opt.id());
          repaintChoices.run();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.bottomMargin = Ui.dp(a, 8);
        card.addView(row, rlp);
      }

      TextView error = Ui.text(a, "", 13, Design.RED);
      error.setVisibility(View.GONE);
      error.addTextChangedListener(new android.text.TextWatcher() {
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        public void onTextChanged(CharSequence s, int start, int before, int count) {
          error.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
        }
        public void afterTextChanged(android.text.Editable s) {}
      });
      card.addView(error);
      submit.setTag("poll-submit");
      repaintChoices.run();
      submit.setOnClickListener(v -> {
        if (chosen[0].isBlank()) return;
        error.setText("");
        a.request(submit, error, () -> a.repo.voteCommunityPoll(postId, chosen[0]), () -> {
          a.drafts.remove(selectionKey);
          a.requireFreshContent("community", "");
          a.requireFreshContent("community-following", "");
          a.requireFreshContent("community-mine", "");
          a.message("投票成功");
          a.redraw();
        });
      });
      card.addView(submit, new LinearLayout.LayoutParams(-1, -2));
      return;
    }

    for (int i = 0; i < poll.options().size(); i++) {
      TextView item = Ui.text(a, (i + 1) + ". " + poll.options().get(i).label(), 14, Design.INK);
      item.setPadding(Ui.dp(a, 12), Ui.dp(a, 9), Ui.dp(a, 12), Ui.dp(a, 9));
      item.setBackground(Ui.shape(a, Design.PAPER, Design.BORDER, 10));
      LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
      ilp.bottomMargin = Ui.dp(a, 6);
      card.addView(item, ilp);
    }
  }

  private static EditText pollInput(MainActivity a, String initial, String hint, String description,
      int maxLen, java.util.function.Consumer<String> onChange) {
    EditText input = new EditText(a);
    input.setTextSize(14);
    input.setTextColor(Design.INK);
    input.setHintTextColor(Design.MUTED);
    input.setTypeface(Design.body());
    input.setSingleLine(true);
    input.setHint(hint);
    input.setContentDescription(description);
    input.setFilters(new InputFilter[] {new InputFilter.LengthFilter(maxLen)});
    input.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
    input.setBackground(Ui.shape(a, Design.PAPER, Design.BORDER, 10));
    input.setMinHeight(Ui.dp(a, 44));
    input.setText(initial);
    Ui.observe(input, () -> onChange.accept(input.getText().toString()));
    return input;
  }

  private static TextView actionPill(MainActivity a, String label, boolean primary, Runnable action) {
    TextView button = Ui.text(a, label, 15, primary ? Design.ON_RED : Design.INK);
    button.setGravity(Gravity.CENTER);
    button.setTypeface(android.graphics.Typeface.create(Design.body(), android.graphics.Typeface.BOLD));
    button.setPadding(Ui.dp(a, 16), Ui.dp(a, 11), Ui.dp(a, 16), Ui.dp(a, 11));
    button.setMinHeight(Ui.dp(a, 44));
    button.setBackground(Ui.ripple(a, primary ? Design.RED : Design.PAPER, primary ? 0 : Design.BORDER, 22));
    button.setOnClickListener(v -> action.run());
    return button;
  }

  static CommunityPollInput tryNormalize(CommunityPollInput poll) {
    if (poll == null) return null;
    try {
      return validateOrThrow(poll);
    } catch (IllegalArgumentException ignored) {
      return null;
    }
  }

  static CommunityPollInput validateOrThrow(CommunityPollInput poll) {
    if (poll == null) throw new IllegalArgumentException("请输入投票主题");
    String question = poll.question() == null ? "" : poll.question().strip();
    if (question.isEmpty()) throw new IllegalArgumentException("请输入投票主题");
    if (question.length() > 60) throw new IllegalArgumentException("投票主题最多 60 个字");
    List<String> normalized = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (String raw : poll.options()) {
      String label = raw == null ? "" : raw.strip();
      if (label.isEmpty()) continue;
      if (label.length() > 40) throw new IllegalArgumentException("投票选项最多 40 个字");
      if (!seen.add(label)) throw new IllegalArgumentException("投票选项不能重复");
      normalized.add(label);
    }
    if (normalized.size() < 2) throw new IllegalArgumentException("至少填写 2 个非空选项");
    if (normalized.size() > MAX_OPTIONS) throw new IllegalArgumentException("最多支持 6 个选项");
    return new CommunityPollInput(question, normalized);
  }

  private static final class PollResultDrawable extends Drawable {
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius;
    private final float strokeWidth;
    private final float ratio;
    private final RectF rect = new RectF();
    private final Path clip = new Path();

    PollResultDrawable(int fillColor, int barColor, int strokeColor,
        float radius, float strokeWidth, float ratio) {
      this.fillPaint.setColor(fillColor);
      this.barPaint.setColor(barColor);
      this.strokePaint.setColor(strokeColor);
      this.strokePaint.setStyle(Paint.Style.STROKE);
      this.strokePaint.setStrokeWidth(strokeWidth);
      this.radius = radius;
      this.strokeWidth = strokeWidth;
      this.ratio = Math.max(0f, Math.min(1f, ratio));
    }

    @Override public void draw(Canvas canvas) {
      Rect b = getBounds();
      if (b.isEmpty()) return;
      float inset = strokeWidth / 2f;
      rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
      canvas.drawRoundRect(rect, radius, radius, fillPaint);
      if (ratio > 0f) {
        clip.reset();
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        int saved = canvas.save();
        canvas.clipPath(clip);
        canvas.drawRect(b.left, b.top, b.left + b.width() * ratio, b.bottom, barPaint);
        canvas.restoreToCount(saved);
      }
      canvas.drawRoundRect(rect, radius, radius, strokePaint);
    }

    @Override public void setAlpha(int alpha) {
      fillPaint.setAlpha(alpha);
      barPaint.setAlpha(alpha);
      strokePaint.setAlpha(alpha);
      invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter colorFilter) {
      fillPaint.setColorFilter(colorFilter);
      barPaint.setColorFilter(colorFilter);
      strokePaint.setColorFilter(colorFilter);
      invalidateSelf();
    }

    @SuppressWarnings("deprecation")
    @Override public int getOpacity() {
      return PixelFormat.TRANSLUCENT;
    }
  }

  private CommunityPollUi() {}
}
