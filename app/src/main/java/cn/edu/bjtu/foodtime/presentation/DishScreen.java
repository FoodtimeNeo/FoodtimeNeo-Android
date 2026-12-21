package cn.edu.bjtu.foodtime.presentation;

import android.view.*;
import android.widget.*;
import cn.edu.bjtu.foodtime.domain.model.Models.*;
import java.util.*;

final class DishScreen {

  static void dishes(MainActivity a, LinearLayout page, MainActivity.Route route) {
    Stall stall = a.repo.stall(route.id());
    if (stall == null || !stall.active()) throw new IllegalArgumentException("档口不存在或已停用");
    a.heading(page, "01.2", stall.name(), "");
    CatalogQuickActions.show(a,page,"stalls",stall.id());
    Hall parentHall = a.repo.hall(stall.diningHallId());
    if (parentHall != null) {
      page.addView(DiningScreen.navigationBar(a, parentHall, parentHall.name()),
          new LinearLayout.LayoutParams(-1, -2));
      Ui.gap(page, 10);
    }
    VenueScreen.summary(a,page,"stall",stall.id());
    List<Dish> all = a.repo.dishes(stall.id());
    if (all.isEmpty()) Ui.empty(page, "还没有菜品", "");
    else CatalogList.showGallery(a,page,"搜索菜品","道菜品",all,Dish::name,
        (list,dishes) -> dishGrid(a,list,dishes));
    Ui.gap(page, 16);
    Ui.action(page, "投稿一道新菜", true, () -> a.go("submit-dish", stall.id()));
  }

  private static void dishGrid(MainActivity a,LinearLayout page,List<Dish> dishes) {
    LinearLayout grid=Ui.row(a);grid.setGravity(Gravity.TOP);
    LinearLayout left=Ui.col(a),right=Ui.col(a);
    LinearLayout.LayoutParams ll=new LinearLayout.LayoutParams(0,-2,1);ll.rightMargin=Ui.dp(a,6);
    LinearLayout.LayoutParams rl=new LinearLayout.LayoutParams(0,-2,1);rl.leftMargin=Ui.dp(a,6);
    grid.addView(left,ll);grid.addView(right,rl);
    float[] height={0,0};
    for(int i=0;i<dishes.size();i++) {
      Dish dish=dishes.get(i);int column=height[0]<=height[1]?0:1;
      dishCard(a,column==0?left:right,dish);height[column]+=1f+Math.min(2,dish.name().length()/8)*.18f;
    }
    page.addView(grid,new LinearLayout.LayoutParams(-1,-2));
  }

  private static void dishCard(MainActivity a,LinearLayout column,Dish dish) {
    LinearLayout card=Ui.col(a);card.setBackground(Ui.ripple(a,Design.PAPER,Design.BORDER,16));
    card.setClipToOutline(true);card.setElevation(Ui.dp(a,1));
    LinearLayout body=Ui.col(a);body.setPadding(Ui.dp(a,12),Ui.dp(a,12),Ui.dp(a,12),Ui.dp(a,12));
    TextView name=Ui.title(a,dish.name(),16);name.setMaxLines(2);body.addView(name);Ui.gap(body,8);
    LinearLayout meta=Ui.row(a);
    TextView price=Ui.text(a,cn.edu.bjtu.foodtime.domain.model.PriceHistory.price(dish.price(),dish.priceUnit()),16,Design.RED);
    price.setTypeface(Design.body(),android.graphics.Typeface.BOLD);
    meta.addView(price,new LinearLayout.LayoutParams(0,-2,1));
    body.addView(meta);card.addView(body);
    card.setClickable(true);card.setFocusable(true);card.setContentDescription(dish.name()+"，查看详情");
    card.setOnClickListener(v -> a.go("detail",dish.id()));
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=Ui.dp(a,10);column.addView(card,lp);
  }

  static void detail(MainActivity a, LinearLayout page, MainActivity.Route route) {
    Dish d = a.repo.dish(route.id());
    if (d == null || !d.active()) throw new IllegalArgumentException("菜品不存在或已下架");
    a.recordVisit("dish", d.id());
    Stall s = a.repo.stall(d.stallId());
    Hall h = s == null ? null : a.repo.hall(s.diningHallId());
    String location = (h == null ? "" : h.name()) + (h != null && s != null ? " · " : "") + (s == null ? "" : s.name());
    // Paint the verified dish while the gallery and the review section load separately.
    FrameLayout media = new FrameLayout(a);
    page.addView(media, new LinearLayout.LayoutParams(-1, -2));
    View heroRule = new View(a);
    heroRule.setBackgroundColor(Design.BORDER);
    page.addView(heroRule, new LinearLayout.LayoutParams(-1, Ui.dp(a, 1)));

    // 2. Dish primary metadata block
    LinearLayout info = Ui.col(a);
    info.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 18));
    CatalogQuickActions.show(a, info, "dishes", d.id());

    LinearLayout galleryStrip = Ui.row(a);
    galleryStrip.setGravity(Gravity.END);
    galleryStrip.setVisibility(View.GONE);
    info.addView(galleryStrip, new LinearLayout.LayoutParams(-1, -2));

    TextView titleView = Ui.title(a, d.name(), 26);
    info.addView(titleView);
    if (!location.isBlank()) {
      Ui.gap(info, 6);
      info.addView(Ui.text(a, location, 13, Design.MUTED));
    }

    // Curated semantic tag pills
    if (!d.tags().isEmpty()) {
      TagFlowLayout tagRow = new TagFlowLayout(a);
      for (String code : d.tags()) {
        String label = cn.edu.bjtu.foodtime.domain.model.DishTagModels.labelOf(code, null);
        if (label == null || label.isBlank()) continue;
        TextView pill = Ui.text(a, label, 12, Design.INK);
        pill.setTypeface(Design.body(), android.graphics.Typeface.BOLD);
        pill.setLineSpacing(0, 1);
        pill.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
        pill.setBackground(Ui.shape(a, Design.ALT, Design.BORDER, 999));
        tagRow.addView(pill);
      }
      if (tagRow.getChildCount() > 0) {
        Ui.gap(info, 10);
        info.addView(tagRow, new LinearLayout.LayoutParams(-1, -2));
      }
    }

    // Price + inline price history & correction actions
    boolean canWrite = a.repo.currentUser() != null && !"visitor".equals(a.repo.currentUser().role());
    Ui.gap(info, 12);
    LinearLayout priceRow = Ui.row(a);
    priceRow.setGravity(Gravity.CENTER_VERTICAL);
    TextView priceView = Ui.text(a, cn.edu.bjtu.foodtime.domain.model.PriceHistory.price(d.price(), d.priceUnit()), 24, Design.RED);
    priceView.setTypeface(Design.title());
    priceRow.addView(priceView);

    TextView history = Ui.text(a, "📈 价格走势", 12, Design.MUTED);
    history.setTag("dish-price-history");
    history.setTypeface(Design.body(), android.graphics.Typeface.BOLD);
    history.setGravity(Gravity.CENTER);
    history.setMinHeight(Ui.dp(a, 36));
    history.setPadding(Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4));
    history.setBackground(Ui.ripple(a, android.graphics.Color.TRANSPARENT, 0, 8));
    history.setClickable(true);
    history.setFocusable(true);
    history.setOnClickListener(v -> a.go("price-history", d.id()));
    LinearLayout.LayoutParams historyLp = new LinearLayout.LayoutParams(-2, -2);
    historyLp.leftMargin = Ui.dp(a, 12);
    priceRow.addView(history, historyLp);

    if (canWrite) {
      TextView slash = Ui.text(a, "/", 12, Design.BORDER);
      slash.setPadding(Ui.dp(a, 2), 0, Ui.dp(a, 2), 0);
      priceRow.addView(slash);
      TextView correct = Ui.text(a, "✎ 纠错", 12, Design.MUTED);
      correct.setTypeface(Design.body(), android.graphics.Typeface.BOLD);
      correct.setGravity(Gravity.CENTER);
      correct.setMinHeight(Ui.dp(a, 36));
      correct.setPadding(Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 8), Ui.dp(a, 4));
      correct.setBackground(Ui.ripple(a, android.graphics.Color.TRANSPARENT, 0, 8));
      correct.setClickable(true);
      correct.setFocusable(true);
      correct.setOnClickListener(v -> a.go("correction", d.id()));
      priceRow.addView(correct);
    }
    info.addView(priceRow, new LinearLayout.LayoutParams(-1, -2));

    if (!d.description().isBlank()) {
      Ui.gap(info, 10);
      info.addView(Ui.text(a, d.description(), 14, Design.MUTED));
    }

    // Warm rounded score stamp bar
    Ui.gap(info, 14);
    LinearLayout scoreCard = Ui.row(a);
    scoreCard.setGravity(Gravity.CENTER_VERTICAL);
    scoreCard.setPadding(Ui.dp(a, 14), Ui.dp(a, 12), Ui.dp(a, 14), Ui.dp(a, 12));
    scoreCard.setBackground(Ui.shape(a, Design.ALT, Design.BORDER, 14));
    TextView scoreBadge = Ui.text(a, "—", 15, Design.RED);
    scoreBadge.setTypeface(Design.title());
    scoreBadge.setGravity(Gravity.CENTER);
    scoreBadge.setLineSpacing(0, 1);
    android.graphics.drawable.GradientDrawable stampBg = new android.graphics.drawable.GradientDrawable();
    stampBg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
    stampBg.setColor(Design.PAPER);
    stampBg.setStroke(Ui.dp(a, 1.5f), Design.RED);
    scoreBadge.setBackground(stampBg);
    LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(Ui.dp(a, 42), Ui.dp(a, 42));
    badgeLp.rightMargin = Ui.dp(a, 12);
    scoreCard.addView(scoreBadge, badgeLp);

    LinearLayout scoreMeta = Ui.row(a);
    scoreMeta.setGravity(Gravity.CENTER_VERTICAL);
    TextView scoreTitle = Ui.text(a, "综合评分", 14, Design.INK);
    scoreTitle.setTypeface(Design.body(), android.graphics.Typeface.BOLD);
    TextView scoreValue = Ui.text(a, "", 15, Design.RED);
    scoreValue.setTypeface(Design.title());
    TextView scoreCount = Ui.text(a, "", 12, Design.MUTED);
    scoreMeta.addView(scoreTitle);
    LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(-2, -2);
    valLp.leftMargin = Ui.dp(a, 8);
    scoreMeta.addView(scoreValue, valLp);
    LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(-2, -2);
    countLp.leftMargin = Ui.dp(a, 8);
    scoreMeta.addView(scoreCount, countLp);
    scoreCard.addView(scoreMeta, new LinearLayout.LayoutParams(0, -2, 1));
    info.addView(scoreCard, new LinearLayout.LayoutParams(-1, -2));

    page.addView(info, new LinearLayout.LayoutParams(-1, -2));

    Runnable paintRating = () -> {
      RatingSummary summary = a.repo.rating(d.id());
      float average = summary.averageScore() == null ? 0 : summary.averageScore().floatValue();
      scoreBadge.setText(summary.averageScore() == null ? "—" : String.format(Locale.ROOT, "%.1f", average));
      scoreBadge.setTextColor(summary.averageScore() == null ? Design.MUTED : Design.RED);
      scoreValue.setText(summary.averageScore() == null ? "暂无评分" : String.format(Locale.ROOT, "%.2f / 5", average));
      scoreValue.setTextColor(summary.averageScore() == null ? Design.MUTED : Design.RED);
      scoreCount.setText(summary.reviewCount() + " 条评价");
    };
    // 3. Divider & Reviews section
    View sectionRule = new View(a);
    sectionRule.setBackgroundColor(Design.BORDER);
    page.addView(sectionRule, new LinearLayout.LayoutParams(-1, Ui.dp(a, 1)));

    LinearLayout reviewsBox = Ui.col(a);
    reviewsBox.setPadding(Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 24));
    reviewsBox.addView(Ui.title(a, "同学真实点评", 21));
    Ui.gap(reviewsBox, 10);
    DishReviewSection reviews = new DishReviewSection(a, reviewsBox, d.id(), paintRating);
    page.addView(reviewsBox, new LinearLayout.LayoutParams(-1, -2));

    // 4. Pinned sticky bottom action bar (传实拍 | 想吃 | 写点评)
    a.setDetailBottomBar(detailBottomBar(a, d, canWrite));
    loadDetailGallery(a, d, media, galleryStrip);
    reviews.loadInitial();
  }

  private static void loadDetailGallery(MainActivity a, Dish dish, FrameLayout media,
      LinearLayout galleryStrip) {
    LinearLayout state = Ui.col(a);
    state.setGravity(Gravity.CENTER);
    state.setMinimumHeight(Ui.dp(a, 224));
    state.setBackgroundColor(Design.ALT);
    LinearLayout spinner = LoadingScreen.spinnerHeader(a, "正在加载图册…", 5, false);
    TextView retry = Ui.button(a, "重新加载图册", false, () -> {});
    retry.setVisibility(View.GONE);
    TextView error = Ui.text(a, "", 13, Design.RED);
    Ui.observeError(error);
    state.addView(spinner);
    state.addView(retry);
    state.addView(error);
    media.addView(state, new FrameLayout.LayoutParams(-1, -2));
    Runnable load = () -> {
      spinner.setVisibility(View.VISIBLE);
      retry.setVisibility(View.GONE);
      a.readCatalog("dish-detail-gallery:"+dish.id(), retry, error, () -> a.repo.loadDishGallery(dish.id()), () -> {
        List<Photo> photos = a.repo.photos(dish.id());
        media.removeAllViews();
        media.addView(detailPhoto(a, dish, photos), new FrameLayout.LayoutParams(-1, -2));
        if (photos.isEmpty()) return;
        TextView album = Ui.text(a, "📷 查看图册 (" + photos.size() + ") ›", 12, Design.MUTED);
        album.setTypeface(Design.body(), android.graphics.Typeface.BOLD);
        album.setContentDescription("查看菜品图册");
        album.setPadding(Ui.dp(a, 10), Ui.dp(a, 5), Ui.dp(a, 10), Ui.dp(a, 5));
        album.setBackground(Ui.ripple(a, Design.ALT, Design.BORDER, 999));
        album.setFocusable(true);
        album.setOnClickListener(v -> a.go("gallery", dish.id()));
        galleryStrip.addView(album);
        galleryStrip.setVisibility(View.VISIBLE);
      }, () -> {
        if (error.getText().length() > 0) {
          spinner.setVisibility(View.GONE);
          retry.setText("重新加载图册");
          retry.setVisibility(View.VISIBLE);
        }
      });
    };
    retry.setOnClickListener(v -> load.run());
    load.run();
  }

  private static LinearLayout detailBottomBar(MainActivity a, Dish d, boolean canWrite) {
    LinearLayout wrap = Ui.col(a);
    wrap.setBackgroundColor(Design.PAPER);
    View topRule = new View(a);
    topRule.setBackgroundColor(Design.BORDER);
    wrap.addView(topRule, new LinearLayout.LayoutParams(-1, Ui.dp(a, 1)));

    LinearLayout bar = Ui.row(a);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 10));

    LinearLayout photoBtn = Ui.col(a);
    photoBtn.setGravity(Gravity.CENTER);
    photoBtn.setMinimumWidth(Ui.dp(a, 56));
    photoBtn.setBackground(Ui.ripple(a, android.graphics.Color.TRANSPARENT, 0, 10));
    photoBtn.setClickable(true);
    photoBtn.setFocusable(true);
    photoBtn.setContentDescription("上传菜品图片");
    photoBtn.setOnClickListener(v -> a.go("upload-photo", d.id()));
    TextView camIcon = Ui.text(a, "📷", 16, Design.INK);
    camIcon.setLineSpacing(0, 1);
    TextView camLabel = Ui.text(a, "传实拍", 11, Design.INK);
    camLabel.setTypeface(Design.body(), android.graphics.Typeface.BOLD);
    camLabel.setLineSpacing(0, 1);
    photoBtn.addView(camIcon, new LinearLayout.LayoutParams(-2, -2));
    Ui.gap(photoBtn, 2);
    photoBtn.addView(camLabel, new LinearLayout.LayoutParams(-2, -2));
    bar.addView(photoBtn, new LinearLayout.LayoutParams(Ui.dp(a, 58), Ui.dp(a, 44)));

    if (canWrite) {
      TextView favorite = Ui.button(a, "想吃", false, () -> {});
      favorite.setTextSize(14);
      favorite.setTypeface(Design.body(), android.graphics.Typeface.BOLD);
      favorite.setMinHeight(Ui.dp(a, 44));
      favorite.setPadding(Ui.dp(a, 10), 0, Ui.dp(a, 10), 0);
      LinearLayout.LayoutParams favLp = new LinearLayout.LayoutParams(0, Ui.dp(a, 44), 0.9f);
      favLp.leftMargin = Ui.dp(a, 10);
      bar.addView(favorite, favLp);
      setupFavorite(a, favorite, d.id());
    }

    TextView write = Ui.button(a, "写点评", true, () -> a.go("review", d.id()));
    write.setTextSize(15);
    write.setMinHeight(Ui.dp(a, 44));
    write.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), 0);
    LinearLayout.LayoutParams writeLp = new LinearLayout.LayoutParams(0, Ui.dp(a, 44), 1.25f);
    writeLp.leftMargin = Ui.dp(a, 10);
    bar.addView(write, writeLp);

    wrap.addView(bar, new LinearLayout.LayoutParams(-1, -2));
    return wrap;
  }

  private static void setupFavorite(MainActivity activity, TextView button, String dishId) {
    boolean[] loaded = {false}, saved = {false};
    String readKey = "dish-favorite:" + View.generateViewId();
    Runnable paint = () -> {
      button.setText(saved[0] ? "已想吃" : "想吃");
      button.setSelected(saved[0]);
      button.setTextColor(saved[0] ? Design.RED : Design.INK);
      button.setBackground(Ui.ripple(activity, saved[0] ? Design.RED_SOFT : Design.PAPER,
          saved[0] ? Design.RED : Design.BORDER, 12));
    };
    Runnable load = () -> {
      if (!button.isAttachedToWindow()) return;
      button.setText("读取中…");
      activity.read(readKey, button, new TextView(activity),
          () -> saved[0] = activity.repo.dishFavorite(dishId), () -> {
            loaded[0] = true;
            paint.run();
          }, () -> button.setText("重试收藏"));
    };
    button.setOnClickListener(view -> {
      if (!loaded[0]) {
        load.run();
        return;
      }
      boolean next = !saved[0];
      activity.request(button, null, () -> saved[0] = activity.repo.setDishFavorite(dishId, next), paint);
    });
    button.post(load);
  }

  private static FrameLayout detailPhoto(MainActivity a, Dish dish, List<Photo> photos) {
    if (!photos.isEmpty()) {
      String full = photos.get(0).imageUrl();
      FrameLayout preview = (FrameLayout) Ui.containedImage(a, Ui.thumb(full), dish.name() + "图片");
      preview.setTag("dish-detail-photo");
      preview.setClickable(true);
      preview.setFocusable(true);
      preview.setContentDescription(dish.name() + "图片，点击查看大图");
      preview.setOnClickListener(v -> CommunityGallery.openFull(a, full));
      return preview;
    }
    FrameLayout art = new FrameLayout(a);
    art.setBackgroundColor(Design.ALT);
    art.setContentDescription("暂未上传实拍图，点击贡献首张实拍图");
    View doodle = Ui.foodDoodle(a, 5, 0x33c9341e);
    art.addView(doodle, new FrameLayout.LayoutParams(Ui.dp(a, 180), Ui.dp(a, 128), Gravity.CENTER));

    LinearLayout overlay = Ui.col(a);
    overlay.setGravity(Gravity.CENTER);
    TextView badge = Ui.text(a, "暂未上传实拍图", 12, Design.MUTED);
    badge.setTypeface(Design.body(), android.graphics.Typeface.BOLD);
    badge.setLineSpacing(0, 1);
    badge.setPadding(Ui.dp(a, 12), Ui.dp(a, 5), Ui.dp(a, 12), Ui.dp(a, 5));
    badge.setBackground(Ui.shape(a, Design.PAPER, Design.BORDER, 999));
    overlay.addView(badge, new LinearLayout.LayoutParams(-2, -2));
    Ui.gap(overlay, 10);

    TextView uploadCta = Ui.button(a, "+ 贡献首张实拍图", true, () -> a.go("upload-photo", dish.id()));
    uploadCta.setTextSize(14);
    uploadCta.setMinHeight(Ui.dp(a, 42));
    uploadCta.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), Ui.dp(a, 8));
    uploadCta.setBackground(Ui.ripple(a, Design.RED, 0, 12));
    overlay.addView(uploadCta, new LinearLayout.LayoutParams(-2, -2));
    art.addView(overlay, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
    art.setMinimumHeight(Ui.dp(a, 224));
    return art;
  }

  private static final class TagFlowLayout extends ViewGroup {
    TagFlowLayout(android.content.Context context) { super(context); }
    @Override protected void onMeasure(int widthSpec, int heightSpec) {
      int width = MeasureSpec.getSize(widthSpec);
      int gap = Ui.dp(getContext(), 6);
      int x = 0, y = 0, line = 0;
      for (int i = 0; i < getChildCount(); i++) {
        View child = getChildAt(i);
        if (child.getVisibility() == GONE) continue;
        child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int cw = child.getMeasuredWidth(), ch = child.getMeasuredHeight();
        if (x > 0 && x + cw > width) {
          y += line + gap;
          x = 0;
          line = 0;
        }
        x += cw + gap;
        line = Math.max(line, ch);
      }
      setMeasuredDimension(resolveSize(width, widthSpec), resolveSize(y + line, heightSpec));
    }
    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
      int width = right - left;
      int gap = Ui.dp(getContext(), 6);
      int x = 0, y = 0, line = 0;
      for (int i = 0; i < getChildCount(); i++) {
        View child = getChildAt(i);
        if (child.getVisibility() == GONE) continue;
        int cw = child.getMeasuredWidth(), ch = child.getMeasuredHeight();
        if (x > 0 && x + cw > width) {
          y += line + gap;
          x = 0;
          line = 0;
        }
        child.layout(x, y, x + cw, y + ch);
        x += cw + gap;
        line = Math.max(line, ch);
      }
    }
  }

  static void gallery(MainActivity a, LinearLayout page, MainActivity.Route route) {
    Dish d = a.repo.dish(route.id());
    if (d == null) throw new IllegalArgumentException("菜品不存在或已下架");
    a.heading(page, "01.4", d.name() + " · 图册", "");
    List<Photo> photos = a.repo.photos(d.id());
    if (photos.isEmpty()) Ui.empty(page, "暂无图片", "");
    for (Photo p : photos) {
      LinearLayout c = Ui.card(page);
      c.setPadding(0, 0, 0, Ui.dp(a, 4));
      String full = p.imageUrl();
      FrameLayout preview = (FrameLayout) Ui.containedImage(a, Ui.thumb(full), "菜品图片");
      preview.setClickable(true);
      preview.setFocusable(true);
      preview.setContentDescription("菜品图片，点击查看大图");
      preview.setOnClickListener(v -> CommunityGallery.openFull(a, full));
      c.addView(preview);
    }
    Ui.action(page, "上传菜品图片", true, () -> a.go("upload-photo", d.id()));
  }
}
