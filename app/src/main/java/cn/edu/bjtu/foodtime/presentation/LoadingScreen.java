package cn.edu.bjtu.foodtime.presentation;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Branded spinners and Bilibili-inspired skeleton placeholders shared across screens. */
final class LoadingScreen {
  static boolean catalog(MainActivity.Route route) {
    return route.kind().equals("stalls") || route.kind().equals("dishes");
  }

  static String title(MainActivity a, MainActivity.Route route) {
    if (route.kind().equals("stalls")) {
      var hall = a.repo.hall(route.id());
      return hall == null ? "档口" : hall.name();
    }
    var stall = a.repo.stall(route.id());
    return stall == null ? "菜品" : stall.name();
  }

  static LinearLayout begin(MainActivity a, LinearLayout page, MainActivity.Route route) {
    page.addView(Ui.title(a, title(a, route), 30));
    Ui.gap(page, 16);
    LinearLayout body = Ui.col(a);
    page.addView(body, new LinearLayout.LayoutParams(-1, -2));
    return body;
  }

  /** Creates a branded spinner ring + bowl icon header for buffering/loading areas. */
  static LinearLayout spinnerHeader(Context c, String message, int doodleVariant, boolean horizontal) {
    LinearLayout row = horizontal ? Ui.row(c) : Ui.col(c);
    row.setGravity(Gravity.CENTER);
    FrameLayout emblem = new FrameLayout(c);
    SpinnerRingView ring = new SpinnerRingView(c, Design.RED);
    emblem.addView(ring, new FrameLayout.LayoutParams(-1, -1));
    View doodle = Ui.foodDoodle(c, doodleVariant, Design.RED);
    int inner = Ui.dp(c, horizontal ? 18 : 26);
    emblem.addView(doodle, new FrameLayout.LayoutParams(inner, inner, Gravity.CENTER));
    int outer = Ui.dp(c, horizontal ? 32 : 48);
    row.addView(emblem, new LinearLayout.LayoutParams(outer, outer));

    TextView caption = Ui.text(c, message == null || message.isBlank() ? "正在缓冲热乎内容…" : message,
        horizontal ? 13 : 14, Design.MUTED);
    caption.setGravity(horizontal ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.CENTER);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    if (horizontal) lp.leftMargin = Ui.dp(c, 10);
    else lp.topMargin = Ui.dp(c, 10);
    row.addView(caption, lp);
    return row;
  }

  static LinearLayout inlineRow(Context c, String message) {
    LinearLayout row = spinnerHeader(c, message, 0, true);
    row.setPadding(Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 10));
    row.setGravity(Gravity.CENTER_VERTICAL);
    return row;
  }

  static LinearLayout general(MainActivity a, LinearLayout page, MainActivity.Route route) {
    LinearLayout body = Ui.col(a);
    body.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 16));
    body.setContentDescription("正在准备页面内容");

    LinearLayout topCard = Ui.col(a);
    topCard.setGravity(Gravity.CENTER);
    topCard.setPadding(Ui.dp(a, 20), Ui.dp(a, 26), Ui.dp(a, 20), Ui.dp(a, 26));
    topCard.setBackground(Ui.shape(a, Design.ALT, Design.BORDER, 18));
    topCard.addView(spinnerHeader(a, loadingNote(route), doodleFor(route), false));
    body.addView(topCard, new LinearLayout.LayoutParams(-1, -2));
    Ui.gap(body, 14);

    feedSkeletonRows(a, body, true, 4);
    page.addView(body, new LinearLayout.LayoutParams(-1, -2));
    return body;
  }

  static void feedSkeleton(MainActivity a, LinearLayout body, String message) {
    body.removeAllViews();
    body.setContentDescription(message == null || message.isBlank() ? "正在加载食记" : message);
    LinearLayout header = spinnerHeader(a, message, 1, true);
    header.setPadding(Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 8));
    body.addView(header, new LinearLayout.LayoutParams(-1, -2));
    feedSkeletonRows(a, body, true, 4);
  }

  static void listSkeleton(MainActivity a, LinearLayout body, String message, int rows) {
    body.removeAllViews();
    body.setContentDescription(message == null || message.isBlank() ? "正在加载内容" : message);
    LinearLayout header = inlineRow(a, message);
    body.addView(header, new LinearLayout.LayoutParams(-1, -2));
    feedSkeletonRows(a, body, false, rows);
  }

  static void skeleton(MainActivity a, LinearLayout body, boolean dishes) {
    body.removeAllViews();
    body.setContentDescription(dishes ? "正在加载菜品" : "正在加载档口");
    body.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
    LinearLayout hello = spinnerHeader(a, dishes ? "正在看看今天有哪些好菜" : "正在找寻热乎的档口", dishes ? 5 : 0, true);
    body.addView(hello, new LinearLayout.LayoutParams(-1, -2));
    Ui.gap(body, 12);
    View search = block(a, 48, 24);
    search.setBackground(Ui.shape(a, Design.ALT, 0, 24));
    body.addView(search);
    Ui.gap(body, 12);
    chipRow(a, body, 5);
    Ui.gap(body, 14);
    LinearLayout grid = Ui.row(a);
    grid.setGravity(Gravity.TOP);
    for (int column = 0; column < 2; column++) {
      LinearLayout stack = Ui.col(a);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
      if (column == 0) lp.rightMargin = Ui.dp(a, 6);
      else lp.leftMargin = Ui.dp(a, 6);
      grid.addView(stack, lp);
      for (int row = 0; row < 2; row++) {
        LinearLayout card = Ui.col(a);
        card.setBackground(Ui.shape(a, Design.PAPER, Design.BORDER, 20));
        card.setClipToOutline(true);
        card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        float ratio = dishes ? new float[]{.65f, .65f, .72f, .8f}[row * 2 + column]
            : new float[]{.72f, .94f, .8f, 1.02f}[row * 2 + column];
        View image = new View(a) {
          @Override protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.round(MeasureSpec.getSize(w) * ratio), MeasureSpec.EXACTLY));
          }
        };
        image.setBackgroundColor(Design.KRAFT_SOFT);
        card.addView(image, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout copy = Ui.col(a);
        copy.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 14));
        copy.addView(block(a, 18, 100), new LinearLayout.LayoutParams(-1, Ui.dp(a, 18)));
        if (dishes) {
          Ui.gap(copy, 7);
          copy.addView(block(a, 15, 100), new LinearLayout.LayoutParams(Ui.dp(a, 54), Ui.dp(a, 15)));
        }
        card.addView(copy);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.bottomMargin = Ui.dp(a, 12);
        stack.addView(card, cardLp);
      }
    }
    body.addView(grid);
    shimmerPulse(grid);
  }

  private static void feedSkeletonRows(Context c, LinearLayout target, boolean withHeaderAndChips, int count) {
    LinearLayout wrap = Ui.col(c);
    wrap.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    if (withHeaderAndChips) {
      LinearLayout topRow = Ui.row(c);
      topRow.setGravity(Gravity.CENTER_VERTICAL);
      View titleBar = block(c, 22, 8);
      topRow.addView(titleBar, new LinearLayout.LayoutParams(0, Ui.dp(c, 22), 1));
      View pill = block(c, 26, 999);
      LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(Ui.dp(c, 74), Ui.dp(c, 26));
      pillLp.leftMargin = Ui.dp(c, 16);
      topRow.addView(pill, pillLp);
      wrap.addView(topRow);
      Ui.gap(wrap, 10);
      wrap.addView(block(c, 13, 6));
      Ui.gap(wrap, 8);
      wrap.addView(block(c, 13, 6), new LinearLayout.LayoutParams(Ui.dp(c, 220), Ui.dp(c, 13)));
      Ui.gap(wrap, 14);
      chipRow(c, wrap, 5);
      Ui.gap(wrap, 14);
    }

    for (int i = 0; i < count; i++) {
      LinearLayout row = Ui.row(c);
      row.setGravity(Gravity.CENTER_VERTICAL);
      View thumb = block(c, 68, 10);
      LinearLayout.LayoutParams thumbLp = new LinearLayout.LayoutParams(Ui.dp(c, 104), Ui.dp(c, 68));
      thumbLp.rightMargin = Ui.dp(c, 12);
      row.addView(thumb, thumbLp);

      LinearLayout lines = Ui.col(c);
      lines.addView(block(c, 14, 6));
      Ui.gap(lines, 8);
      lines.addView(block(c, 12, 6), new LinearLayout.LayoutParams(Ui.dp(c, 160), Ui.dp(c, 12)));
      Ui.gap(lines, 8);
      lines.addView(block(c, 12, 6), new LinearLayout.LayoutParams(Ui.dp(c, 96), Ui.dp(c, 12)));
      row.addView(lines, new LinearLayout.LayoutParams(0, -2, 1));

      LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
      rowLp.bottomMargin = Ui.dp(c, 14);
      wrap.addView(row, rowLp);
    }
    target.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
    shimmerPulse(wrap);
  }

  private static void chipRow(Context c, LinearLayout target, int count) {
    LinearLayout chips = Ui.row(c);
    for (int i = 0; i < count; i++) {
      View chip = block(c, 42, 10);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(c, 42), 1);
      if (i > 0) lp.leftMargin = Ui.dp(c, 8);
      chips.addView(chip, lp);
    }
    target.addView(chips, new LinearLayout.LayoutParams(-1, -2));
  }

  private static void shimmerPulse(View target) {
    if (!ValueAnimator.areAnimatorsEnabled()) return;
    ValueAnimator pulse = ValueAnimator.ofFloat(1f, .52f);
    pulse.setDuration(850);
    pulse.setRepeatCount(ValueAnimator.INFINITE);
    pulse.setRepeatMode(ValueAnimator.REVERSE);
    pulse.addUpdateListener(anim -> target.setAlpha((float) anim.getAnimatedValue()));
    target.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
      @Override public void onViewAttachedToWindow(View v) { pulse.start(); }
      @Override public void onViewDetachedFromWindow(View v) { pulse.cancel(); }
    });
    if (target.isAttachedToWindow()) pulse.start();
  }

  private static View block(Context c, int height, int radius) {
    View view = new View(c);
    view.setBackground(Ui.shape(c, Design.KRAFT_SOFT, 0, radius == 100 ? 4 : radius));
    view.setLayoutParams(new LinearLayout.LayoutParams(-1, Ui.dp(c, height)));
    return view;
  }

  private static int doodleFor(MainActivity.Route route) {
    return switch (route.kind()) {
      case "community", "community-detail", "community-mine", "community-favorites" -> 1;
      case "profile", "profile-edit", "password", "mine-reviews", "mine-review-replies", "mine-submissions", "inbox" -> 3;
      case "review", "review-replies", "reply-review" -> 7;
      default -> 0;
    };
  }

  private static String loadingNote(MainActivity.Route route) {
    return switch (route.kind()) {
      case "community", "community-detail", "community-mine", "community-favorites" -> "正在缓冲校园食记…";
      case "profile", "profile-edit", "password", "mine-reviews", "mine-review-replies", "mine-submissions", "inbox" -> "正在整理你的校园味道…";
      case "admin", "admin-community" -> "正在加载管理数据…";
      default -> "热乎的内容马上端上来…";
    };
  }

  static void failure(MainActivity a, LinearLayout body) {
    failure(a, body, "加载失败");
  }

  static void failure(MainActivity a, LinearLayout body, String message) {
    body.removeAllViews();
    body.setContentDescription(null);
    Ui.gap(body, 40);
    TextView error = Ui.text(a, message, 16, Design.MUTED);
    error.setGravity(Gravity.CENTER);
    error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    body.addView(error);
    Ui.gap(body, 18);
    LinearLayout row = Ui.row(a);
    row.setGravity(Gravity.CENTER);
    row.addView(Ui.button(a, "重试", true, a::render));
    body.addView(row);
  }

  /** Lightweight Canvas arc spinner that automatically stops when detached. */
  private static final class SpinnerRingView extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private float angle;
    private ValueAnimator animator;

    SpinnerRingView(Context c, int color) {
      super(c);
      float stroke = Math.max(2f, Ui.dp(c, 2.5f));
      track.setStyle(Paint.Style.STROKE);
      track.setStrokeWidth(stroke);
      track.setColor((color & 0x00FFFFFF) | 0x26000000);
      arc.setStyle(Paint.Style.STROKE);
      arc.setStrokeCap(Paint.Cap.ROUND);
      arc.setStrokeWidth(stroke);
      arc.setColor(color);
    }

    @Override protected void onDraw(Canvas canvas) {
      super.onDraw(canvas);
      float pad = arc.getStrokeWidth();
      oval.set(pad, pad, getWidth() - pad, getHeight() - pad);
      canvas.drawArc(oval, 0, 360, false, track);
      canvas.drawArc(oval, angle, 118f, false, arc);
    }

    @Override protected void onAttachedToWindow() {
      super.onAttachedToWindow();
      if (!ValueAnimator.areAnimatorsEnabled()) return;
      animator = ValueAnimator.ofFloat(0f, 360f);
      animator.setDuration(1050);
      animator.setRepeatCount(ValueAnimator.INFINITE);
      animator.setInterpolator(new android.view.animation.LinearInterpolator());
      animator.addUpdateListener(val -> {
        angle = (float) val.getAnimatedValue();
        invalidate();
      });
      animator.start();
    }

    @Override protected void onDetachedFromWindow() {
      if (animator != null) {
        animator.cancel();
        animator = null;
      }
      super.onDetachedFromWindow();
    }
  }

  private LoadingScreen() {}
}
