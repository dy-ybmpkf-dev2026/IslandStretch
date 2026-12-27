package dev.islandstretch;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 3.1 设置界面：浅灰底 + 纯白圆角卡片 + 蓝色强调，四个标签页
 * （主页 / 外观 / 字体 / 颜色）。全部 View 在代码中构建，无 XML 布局依赖。
 */
public class MainActivity extends Activity {
    private SharedPreferences prefs;
    private TextView statusView;
    private int insetTop;
    private int insetBottom;

    private static final String KEY_DISCLAIMER_ACCEPTED = "disclaimer_accepted";
    private static final String KEY_ONBOARDING_DONE = "onboarding_done";

    private static final int BG = 0xFFF4F5F7;
    private static final int CARD = 0xFFFFFFFF;
    private static final int TEXT_PRIMARY = 0xFF111318;
    private static final int TEXT_SECONDARY = 0xFF5B6472;
    private static final int TEXT_MUTED = 0xFF8E96A3;
    private static final int ACCENT = 0xFF3478F6;
    private static final int ACCENT_SOFT = 0xFFEAF1FF;
    /** 酷安风格导航栏选中绿 */
    private static final int COOLAPK_GREEN = 0xFF1E9E5A;
    private static final int TRACK_OFF = 0xFFE4E7EC;

    private static final int REQ_IMPORT_FONT = 1001;

    /** 交流群群号：主群、副群。 */
    private static final String GROUP_NUMBER = "1136870276";
    private static final String GROUP_NUMBER_SUB = "478729927";

    /** 标签名按当前语言取值（见 tabs()）；语言切换后由 recreate() 重建界面。 */
    private static final String[][] TAB_NAMES = {
            {"主页", "Home"}, {"外观", "Island"}, {"字体", "Font"}, {"颜色", "Color"}, {"关于", "About"}};

    private String[] tabs() {
        String[] out = new String[TAB_NAMES.length];
        for (int i = 0; i < TAB_NAMES.length; i++) out[i] = L(TAB_NAMES[i][0], TAB_NAMES[i][1]);
        return out;
    }

    private TextView lspStatusView;
    private TextView rootStatusView;
    private TextView refreshButton;

    /** 3.5: 界面语言是否为 English；中文为默认。切换后调用 recreate() 重建界面。 */
    private static boolean en;

    private FrameLayout pageFrame;
    private LiquidGlassView bottomNav;
    private SegmentedNavBar navBar;
    private ImageView[] navIcons;
    private TextView[] navLabels;
    /** 已提交到内容区的标签索引，-1 表示尚未构建。 */
    private int committedTab = -1;
    private LinearLayout contentContainer;
    private int currentTab = 0;

    /** 3.3 液态玻璃：界面卡片与标签栏的参数（写入 prefs，切换页面时重建生效）。 */
    private boolean glassUiOn;
    private int glassHeightDp = Config.GLASS_HEIGHT_DEF;
    private int glassAmountDp = Config.GLASS_REFRACTION_DEF;
    private int glassDispersionPct = Config.GLASS_DISPERSION_DEF;
    private boolean glassDepth = true;
    private final List<LiquidGlassView> glassViews = new ArrayList<LiquidGlassView>();

    /** 应用内文字缩放：读取配置并包装 Configuration。 */
    @Override
    protected void attachBaseContext(Context newBase) {
        float scale = Config.UI_TEXT_SCALE_DEF;
        try {
            SharedPreferences p = newBase.getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE);
            scale = Config.normalizeUiTextScale(
                    p.getInt(Config.KEY_UI_TEXT_SCALE, Config.UI_TEXT_SCALE_DEF));
        } catch (Throwable ignored) {
        }
        Configuration cfg = new Configuration(newBase.getResources().getConfiguration());
        cfg.fontScale = cfg.fontScale * (scale / (float) Config.UI_TEXT_SCALE_DEF);
        super.attachBaseContext(newBase.createConfigurationContext(cfg));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE);
        en = Strings.isEn(prefs);
        glassUiOn = prefs.getBoolean(Config.KEY_GLASS_UI, true);
        // 3.4: 参数模型改为对齐参考实现（lens 12dp/24dp、默认无色散），旧值一次性重置
        if (prefs.getInt(Config.KEY_GLASS_PARAM_VERSION, 0) < Config.GLASS_PARAM_VERSION) {
            prefs.edit()
                    .remove(Config.KEY_GLASS_REFRACTION_HEIGHT)
                    .remove(Config.KEY_GLASS_REFRACTION)
                    .remove(Config.KEY_GLASS_DISPERSION)
                    .putInt(Config.KEY_GLASS_PARAM_VERSION, Config.GLASS_PARAM_VERSION)
                    .apply();
        }
        glassHeightDp = prefs.getInt(Config.KEY_GLASS_REFRACTION_HEIGHT, Config.GLASS_HEIGHT_DEF);
        glassAmountDp = prefs.getInt(Config.KEY_GLASS_REFRACTION, Config.GLASS_REFRACTION_DEF);
        glassDispersionPct = prefs.getInt(Config.KEY_GLASS_DISPERSION, Config.GLASS_DISPERSION_DEF);
        glassDepth = prefs.getBoolean(Config.KEY_GLASS_DEPTH, true);
        setupWindow();
        handleIntent();
        if (!prefs.getBoolean(KEY_DISCLAIMER_ACCEPTED, false)) {
            showDisclaimer();
        } else if (!prefs.getBoolean(KEY_ONBOARDING_DONE, false)) {
            showPermissions();
        } else {
            showMain();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent();
        // 自动化 / 外部调用带参数重新打开时，按最新配置重建界面
        if (prefs.getBoolean(KEY_DISCLAIMER_ACCEPTED, false)
                && prefs.getBoolean(KEY_ONBOARDING_DONE, false)) {
            showMain();
        }
    }

    private void setupWindow() {
        Window w = getWindow();
        w.setStatusBarColor(0x00000000);
        w.setNavigationBarColor(0x00000000);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            w.setNavigationBarContrastEnforced(false);
        }
    }

    /** 浅色状态栏/导航栏图标，必须在 setContentView 之后调用（DecorView 才存在）。 */
    private void applyLightSystemBars() {
        try {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(light, light);
            }
        } catch (Throwable ignored) {
        }
    }

    /** 构建页面骨架（液态玻璃背景层 + 内容滚动区），返回内容容器。 */
    private LinearLayout newPage() {
        FrameLayout frame = new FrameLayout(this);
        pageFrame = frame;
        frame.setBackgroundColor(BG);

        // 背景层：壁纸 + 主题色光斑，同时作为液态玻璃的采样源
        LiquidBackground background = new LiquidBackground(this);
        frame.addView(background, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);

        final LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(18);
        content.setPadding(pad, dp(14), pad, dp(40));
        scroll.addView(content, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        frame.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applyInsets(frame, content, pad);

        setContentView(frame);
        applyLightSystemBars();
        return content;
    }

    private void applyInsets(View frame, final LinearLayout content, final int pad) {
        frame.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top = 0;
                int bottom = 0;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets i = insets.getInsets(
                            WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    top = i.top;
                    bottom = i.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                insetTop = top;
                insetBottom = bottom;
                content.setPadding(pad, dp(14) + top, pad, dp(40) + bottom + dp(94));
                content.requestLayout();
                return insets;
            }
        });
        frame.requestApplyInsets();
    }

    // ───────────────────────────── 主界面 ─────────────────────────────

    private void showMain() {
        LinearLayout root = newPage();
        currentTab = 0;

        // 标题区
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4), dp(8), dp(4), 0);

        TextView title = makeText("IslandStretch", 30, TEXT_PRIMARY, true);
        header.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // 语言切换：显示当前语言名，点击弹出「中文 / English」
        TextView langButton = makeText(Strings.langName(Strings.lang(prefs)), 12, TEXT_SECONDARY, true);
        langButton.setGravity(Gravity.CENTER);
        langButton.setPadding(dp(10), dp(4), dp(10), dp(4));
        langButton.setBackground(rounded(CARD, dp(12)));
        langButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showLanguagePicker(); }
        });
        header.addView(langButton);

        TextView version = makeText("v" + appVersionName(), 12, ACCENT, true);
        version.setGravity(Gravity.CENTER);
        version.setPadding(dp(10), dp(4), dp(10), dp(4));
        version.setBackground(rounded(ACCENT_SOFT, dp(12)));
        header.addView(version);
        root.addView(header);

        TextView desc = makeText(L("调整 HyperOS 超级岛尺寸、字体与颜色，支持录屏岛。\n", "Adjust the size, font and color of the HyperOS Super Island, with screen recording island support.\n")
                + L("适用于 HyperOS 4（Android 17），修改后约 2 秒生效。", "For HyperOS 4 (Android 17). Changes take effect in about 2 seconds."),
                14, TEXT_SECONDARY, false);
        desc.setLineSpacing(dp(3), 1f);
        desc.setPadding(dp(4), dp(8), dp(4), dp(2));
        root.addView(desc);

        // 导航项已移到页面底部的悬浮玻璃胶囊（见 buildBottomNav）
        contentContainer = new LinearLayout(this);
        contentContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(contentContainer);

        buildBottomNav();
    }

    /** 悬浮在页面底部的液态玻璃胶囊导航栏。 */
    private void buildBottomNav() {
        if (pageFrame == null) return;

        bottomNav = new LiquidGlassView(this);
        bottomNav.setOrientation(LinearLayout.HORIZONTAL);
        bottomNav.setGravity(Gravity.CENTER_VERTICAL);
        bottomNav.setClipChildren(false);
        bottomNav.setClipToPadding(false);
        bottomNav.setRadius(dp(34));
        // 酷安风格：干净的白色半透明玻璃胶囊
        bottomNav.setTint(0xE8FFFFFF);
        bottomNav.setGlassEnabled(glassUiOn);
        bottomNav.setRefractionHeight(dp(glassHeightDp));
        bottomNav.setRefractionAmount(dp(glassAmountDp));
        bottomNav.setDispersion(glassDispersionPct / 100f);
        bottomNav.setDepthEffect(glassDepth);
        bottomNav.setSaturate(1.25f);
        bottomNav.setBorderEnabled(false);
        bottomNav.setBevelEnabled(true);
        bottomNav.setShadowStrength(0f);
        bottomNav.setBackground(null);

        navBar = new SegmentedNavBar(this);
        navBar.setPadding(dp(10), 0, dp(10), 0);
        navBar.setListener(new SegmentedNavBar.Listener() {
            @Override public void onActiveChanged(int index) {
                setNavActive(index);
            }
            @Override public void onSettled(int index) {
                commitTab(index);
            }
        });
        bottomNav.addView(navBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(68), Gravity.BOTTOM);
        lp.leftMargin = dp(14);
        lp.rightMargin = dp(14);
        lp.bottomMargin = insetBottom + dp(14);
        pageFrame.setClipChildren(false);
        pageFrame.addView(bottomNav, lp);

        // 与屏幕底边保留安全边距
        bottomNav.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    bottom = insets.getInsets(WindowInsets.Type.systemBars()
                            | WindowInsets.Type.displayCutout()).bottom;
                } else {
                    bottom = insets.getSystemWindowInsetBottom();
                }
                FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) v.getLayoutParams();
                if (p != null) {
                    p.bottomMargin = bottom + dp(14);
                    v.setLayoutParams(p);
                }
                return insets;
            }
        });
        bottomNav.requestApplyInsets();

        buildNavItems();
        navBar.setPosition(0f);
        commitTab(0);
    }

    /** 底部导航项：只创建一次；高亮由 SegmentedNavBar 统一绘制，保证连续移动。 */
    private void buildNavItems() {
        if (navBar == null) return;
        navBar.removeAllViews();
        navIcons = new ImageView[TAB_NAMES.length];
        navLabels = new TextView[TAB_NAMES.length];
        final String[] TABS = tabs();
        for (int i = 0; i < TABS.length; i++) {
            final int index = i;

            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);

            ImageView icon = new ImageView(this);
            icon.setImageDrawable(new NavIcons(i, TEXT_PRIMARY));
            LinearLayout.LayoutParams ilp =
                    new LinearLayout.LayoutParams(dp(21), dp(21));
            ilp.topMargin = dp(5);
            item.addView(icon, ilp);
            navIcons[i] = icon;

            TextView label = makeText(TABS[i], 11, TEXT_PRIMARY, true);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(2), 0, dp(5));
            item.addView(label);
            navLabels[i] = label;

            // 子项不设置 clickable/onClick：触摸全部交给 SegmentedNavBar 统一处理，
            // 否则子项会吃掉 ACTION_DOWN，拖动无法实时生效
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lp.setMargins(dp(3), dp(7), dp(3), dp(7));
            navBar.addView(item, lp);
        }
    }

    /** 实时选中态：酷安风格选中为绿色，未选中为深黑。 */
    private void setNavActive(int index) {
        if (navIcons == null || navLabels == null) return;
        for (int i = 0; i < navIcons.length; i++) {
            boolean on = i == index;
            int color = on ? COOLAPK_GREEN : TEXT_PRIMARY;
            if (navIcons[i] != null && navIcons[i].getDrawable() instanceof NavIcons) {
                ((NavIcons) navIcons[i].getDrawable()).setColor(color);
            }
            if (navLabels[i] != null) navLabels[i].setTextColor(color);
        }
    }

    /** 点击切换：交给同一套位置动画，不瞬间跳转。 */
    private void selectTab(int index) {
        if (navBar != null && navBar.getChildCount() > 0) {
            navBar.animateTo(index);
        } else {
            commitTab(index);
        }
    }

    /**
     * 设置项变化后刷新当前标签页。
     *
     * commitTab 在「标签未变且页面已有内容」时会直接返回，所以停留在同一页时
     * 修改设置（选字体、恢复跟随系统等）不会重建页面，页面上显示的仍是旧值。
     * 这里先让 commitTab 的去重判断失效，再重建一次。
     */
    private void refreshCurrentTab() {
        if (contentContainer == null) return;
        committedTab = -1;
        commitTab(currentTab);
    }

    /** 提交页面内容：位置稳定后统一调用，布局与原页面保持一致。 */
    private void commitTab(int index) {
        if (contentContainer == null) return;
        if (index == committedTab && contentContainer.getChildCount() > 0) return;

        committedTab = index;
        currentTab = index;
        contentContainer.removeAllViews();
        glassViews.clear();
        if (index == 0) buildHomePage();
        else if (index == 1) buildLookPage();
        else if (index == 2) buildFontPage();
        else if (index == 3) buildColorPage();
        else buildAboutPage();
        updateStatus();
    }

    /** 标签页 4：关于 / 作者 / 权限检测 / 免责声明。 */
    private void buildAboutPage() {
        LinearLayout box = contentContainer;

        TextView tagline = makeText(L("轻量、透明的超级岛外观工具", "A lightweight, transparent tool for restyling the Super Island"), 14, TEXT_SECONDARY, false);
        tagline.setPadding(dp(6), dp(12), dp(6), dp(2));
        box.addView(tagline);

        addGroupLabel(box, L("应用信息", "App info"), null);
        LinearLayout info = addCard(box);
        info.setPadding(dp(18), dp(14), dp(18), dp(14));
        addSectionTitle(info, "IslandStretch",
                L("版本 ", "Version ") + appVersionName() + " (" + appVersionCode() + L(") · 适用于 HyperOS 4 · Android 17", ") · For HyperOS 4 · Android 17"));
        TextView infoBody = makeText(
                L("调整尺寸、圆角与间距，为 HyperOS 超级岛打造更细腻的外观；", "Adjust size, corner radius and spacing for a more refined Super Island look;")
                        + L("3.1 起支持岛字体与岛颜色。", " Island font and color are supported since 3.1."),
                13, TEXT_SECONDARY, false);
        infoBody.setLineSpacing(dp(3), 1f);
        info.addView(infoBody);

        addGroupLabel(box, L("创作团队", "Team"), null);
        LinearLayout team = addCard(box);
        team.setPadding(dp(18), dp(6), dp(18), dp(10));
        team.addView(creatorRow(L("作者", "Author"), "一杯猫屁咖啡", loadAssetBitmap("avatar_author.png", 300)));
        team.addView(divider());
        team.addView(creatorRow(L("共同创作者", "Co-creator"), "yu", loadAssetBitmap("avatar_coauthor.png", 300)));

        addGroupLabel(box, L("交流群", "Groups"), L("主群 / 副群", "Main / Secondary"));
        LinearLayout group = addCard(box);
        group.setPadding(dp(18), dp(10), dp(18), dp(14));
        addGroupBlock(group, L("主群", "Main group"), GROUP_NUMBER,
                L("IslandStretch QQ 群 · 反馈问题、获取更新版本", "IslandStretch QQ group · Report issues and get updates"));
        group.addView(divider());
        addGroupBlock(group, L("副群", "Secondary group"), GROUP_NUMBER_SUB,
                L("IslandStretch 副群 · 备用交流群", "IslandStretch secondary group · Backup group"));

        addGroupLabel(box, L("使用提示", "Tips"), L("让修改正确生效", "Make changes take effect"));
        LinearLayout tips = addCard(box);
        tips.setPadding(dp(18), dp(12), dp(18), dp(14));
        TextView tipBody = makeText(
                L("1. 在 LSPosed 中启用模块。\n", "1. Enable the module in LSPosed.\n")
                        + L("2. 作用域勾选「系统界面」「系统界面插件」「屏幕录制」。\n", "2. Select \"System UI\", \"System UI plugin\" and \"Screen Recorder\" in the scope.\n")
                        + L("3. 修改后重启系统界面（或等待约 2 秒自动生效）。\n", "3. Restart System UI after changes (or wait about 2 seconds for automatic effect).\n")
                        + L("4. 避免同时启用其他超级岛修改模块。", "4. Avoid enabling other Super Island modules at the same time."),
                13, TEXT_SECONDARY, false);
        tipBody.setLineSpacing(dp(3), 1f);
        tips.addView(tipBody);

        addGroupLabel(box, L("权限检测", "Permission check"), null);
        LinearLayout statusCard = addCard(box);
        statusCard.setPadding(dp(18), dp(14), dp(18), dp(14));
        addSectionTitle(statusCard, L("模块运行状态", "Module status"), null);
        TextView st = makeText(checkLspText(), 13, TEXT_SECONDARY, false);
        st.setLineSpacing(dp(2), 1f);
        statusCard.addView(st);
        detectSafeModeAsync(st);

        TextView refresh = makeGlassButton(L("重新检测 LSPosed / Root", "Re-check LSPosed / Root"));
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v1) {
                st.setText(checkLspText());
                detectSafeModeAsync(st);
                toast(L("已重新检测", "Checked again"));
            }
        });
        box.addView(refresh, buttonParams());

        // 赞赏码：放在关于页最底部，滑到最底才能看到
        addGroupLabel(box, L("赞赏码赞赏", "Tip the developer"), null);
        LinearLayout reward = addCard(box);
        reward.setPadding(dp(18), dp(12), dp(18), dp(16));
        ImageView qr = new ImageView(this);
        final Bitmap qrBitmap = loadAssetBitmap("reward_qr.png", 2000);
        if (qrBitmap != null) {
            qr.setImageBitmap(qrBitmap);
        }
        qr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qr.setAdjustViewBounds(true);
        // 只切一个圆角
        qr.setBackground(rounded(0xFFFFFFFF, dp(18)));
        qr.setClipToOutline(true);
        // 点击保存到相册
        qr.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (qrBitmap == null || qrBitmap.isRecycled()) {
                    toast(L("赞赏码加载失败", "Failed to load the QR code"));
                    return;
                }
                saveBitmapToGallery(qrBitmap);
            }
        });
        LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qrLp.topMargin = dp(4);
        reward.addView(qr, qrLp);
    }

    /** 把赞赏码保存到系统相册（MediaStore，无需存储权限）。 */
    private void saveBitmapToGallery(Bitmap bitmap) {
        java.io.OutputStream os = null;
        try {
            String name = L("IslandStretch_赞赏码_", "IslandStretch_tip_")
                    + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss",
                    java.util.Locale.US).format(new java.util.Date()) + ".png";
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            if (Build.VERSION.SDK_INT >= 29) {
                values.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/IslandStretch");
                values.put(MediaStore.Images.Media.IS_PENDING, 1);
            }
            Uri uri = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                toast(L("保存失败：无法创建文件", "Failed: cannot create the file"));
                return;
            }
            os = getContentResolver().openOutputStream(uri);
            if (os == null) {
                toast(L("保存失败：无法写入", "Failed: cannot write the file"));
                return;
            }
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, os);
            os.close();
            os = null;

            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.Images.Media.IS_PENDING, 0);
                getContentResolver().update(uri, done, null, null);
            }
            toast(L("已保存到相册", "Saved to gallery"));
        } catch (Throwable t) {
            toast(L("保存失败：", "Failed: ") + t);
        } finally {
            if (os != null) {
                try {
                    os.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** 头像 + 角色 + 姓名的一行。 */
    private LinearLayout creatorRow(String role, String name, Bitmap avatar) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));

        ImageView iv = new ImageView(this);
        int size = dp(46);
        iv.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        if (avatar != null) {
            iv.setImageBitmap(avatar);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(ACCENT_SOFT);
        iv.setBackground(bg);
        iv.setClipToOutline(true);
        row.addView(iv);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(14), 0, 0, 0);
        texts.addView(makeText(role, 12, TEXT_MUTED, false));
        texts.addView(makeText(name, 17, TEXT_PRIMARY, true));
        row.addView(texts);
        return row;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(0xFFEFF1F4);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return v;
    }

    /** 从 assets 解码图片，超限则按 2 的幂降采样，避免大图 OOM。 */
    private Bitmap loadAssetBitmap(String name, int maxSide) {
        InputStream in = null;
        try {
            BitmapFactory.Options probe = new BitmapFactory.Options();
            probe.inJustDecodeBounds = true;
            in = getAssets().open(name);
            BitmapFactory.decodeStream(in, null, probe);
            in.close();
            in = null;

            int sample = 1;
            int longest = Math.max(probe.outWidth, probe.outHeight);
            while (maxSide > 0 && longest / sample > maxSide) sample *= 2;

            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inSampleSize = sample;
            in = getAssets().open(name);
            Bitmap bmp = BitmapFactory.decodeStream(in, null, opt);
            return bmp;
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try { in.close(); } catch (Throwable ignored) {}
            }
        }
    }

    /** 一组交流群：标签 + 群号（可点复制）+ 说明 + 复制按钮。 */
    private void addGroupBlock(LinearLayout parent, String label,
                               final String number, String hint) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(14), 0, 0);

        TextView badge = makeText(label, 12, ACCENT, true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(dp(10), dp(3), dp(10), dp(3));
        badge.setBackground(rounded(ACCENT_SOFT, dp(10)));
        row.addView(badge);

        TextView num = makeText(number, 17, TEXT_PRIMARY, true);
        num.setPadding(dp(10), 0, 0, 0);
        num.setClickable(true);
        num.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v1) { copyGroupNumber(num, number); }
        });
        row.addView(num, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(row);

        TextView hintView = makeText(hint, 12, TEXT_SECONDARY, false);
        hintView.setLineSpacing(dp(2), 1f);
        hintView.setPadding(0, dp(4), 0, 0);
        parent.addView(hintView);

        final TextView copy = makeGlassButton(L("复制群号 ", "Copy group number ") + number);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v1) { copyGroupNumber(copy, number); }
        });
        parent.addView(copy, buttonParams());
    }

    /** 复制指定群号到剪贴板；feedback 非空时在其上短暂显示「已复制」。 */
    private void copyGroupNumber(final View feedback, final String number) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) {
                toast(L("复制失败：剪贴板不可用，群号 ", "Copy failed: clipboard unavailable, group number ") + number);
                return;
            }
            cm.setPrimaryClip(ClipData.newPlainText(L("IslandStretch QQ 群", "IslandStretch QQ group"), number));
            toast(L("已复制群号 ", "Copied group number ") + number);
            if (feedback instanceof TextView) {
                final TextView tv = (TextView) feedback;
                // 首次点击时记住原文，重复点击不会把「已复制」当成原文
                if (tv.getTag() == null) tv.setTag(tv.getText());
                final CharSequence original = (CharSequence) tv.getTag();
                tv.setText(L("已复制群号 ", "Copied group number ") + number);
                tv.postDelayed(new Runnable() {
                    @Override public void run() {
                        try {
                            tv.setText(original);
                        } catch (Throwable ignored) {
                        }
                    }
                }, 1500L);
            }
        } catch (Throwable t) {
            toast(L("复制失败，群号 ", "Copy failed, group number ") + number);
        }
    }

    /** 标签页 0：总开关 + 状态 + 操作。 */
    private void buildHomePage() {
        LinearLayout box = contentContainer;

        addGroupLabel(box, L("模块", "Module"), null);
        LinearLayout master = addCard(box);
        addSwitchRow(master, L("启用模块", "Enable module"),
                L("总开关；关闭后所有覆盖立即停用（尺寸、字体、颜色），恢复系统原样", "Master switch. Turn off to disable all overrides (size, font, color) and restore the system look"),
                Config.KEY_ENABLED, false, new Runnable() {
                    @Override public void run() { updateStatus(); }
                });

        statusView = makeText("", 13, ACCENT, false);
        statusView.setLineSpacing(dp(3), 1f);
        statusView.setPadding(dp(16), dp(12), dp(16), dp(12));
        statusView.setBackground(rounded(ACCENT_SOFT, dp(18)));
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = dp(16);
        box.addView(statusView, statusLp);

        addGroupLabel(box, L("操作", "Actions"), null);

        TextView preset = makeGlassButton(L("应用灵动岛预设（126dp / 高 37dp）", "Apply Dynamic Island preset (126dp / 37dp tall)"));
        preset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v1) {
                applyPreset();
                toast(L("已应用灵动岛预设", "Dynamic Island preset applied"));
                recreate();
            }
        });
        box.addView(preset, buttonParams());

        TextView reset = makeGlassButton(L("恢复系统默认尺寸", "Restore system default size"));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v1) {
                SharedPreferences.Editor e = prefs.edit();
                e.putInt(Config.KEY_BIG_WIDTH, Config.SYSTEM);
                e.putInt(Config.KEY_SMALL_WIDTH, Config.SYSTEM);
                e.putInt(Config.KEY_HEIGHT, Config.SYSTEM);
                e.putInt(Config.KEY_RADIUS, Config.SYSTEM);
                e.putInt(Config.KEY_ICON_RADIUS, Config.SYSTEM);
                e.putInt(Config.KEY_EXPANDED_RADIUS, Config.SYSTEM);
                e.putInt(Config.KEY_SPACE_OFFSET, 0);
                e.apply();
                toast(L("尺寸已恢复系统默认", "Size restored to system default"));
                recreate();
            }
        });
        box.addView(reset, buttonParams());

        addRestartSystemUiButton(box);

        addGroupLabel(box, L("录屏岛", "Screen recording island"), L("录屏也有超级岛", "Recording gets a Super Island too"));
        LinearLayout recCard = addCard(box);
        addSwitchRow(recCard, L("启用录屏岛", "Enable recording island"),
                L("录屏时在超级岛显示录制状态与计时。需在 LSPosed 中把「屏幕录制」也勾选到本模块作用域", "Show the recording status and timer in the Super Island while recording. Also select \"Screen Recorder\" in this module's LSPosed scope"),
                Config.KEY_RECORD_ISLAND, false, new Runnable() {
                    @Override public void run() {
                        updateStatus();
                        ensureRecorderNotifyPermission();
                    }
                });

        TextView note = makeText(L("提示：\n", "Tips:\n")
                + L("1. 在 LSPosed 中启用本模块，作用域勾选「系统界面」「系统界面插件」「屏幕录制」。\n", "1. Enable this module in LSPosed and select \"System UI\", \"System UI plugin\" and \"Screen Recorder\" in the scope.\n")
                + L("2. 若同时启用 HyperChanger、HyperIsland 等修改超级岛的模块，建议只保留一个。\n", "2. If HyperChanger, HyperIsland or other Super Island modules are also enabled, keep only one.\n")
                + L("3. 遇到异常时关闭总开关并重启系统界面即可恢复。", "3. If anything goes wrong, turn off the master switch and restart System UI to recover."),
                12, TEXT_MUTED, false);
        note.setLineSpacing(dp(3), 1f);
        note.setPadding(dp(6), dp(18), dp(6), dp(6));
        box.addView(note);

        ensureRecorderNotifyPermission();
    }

    /** 标签页 1：尺寸滑杆 + 应用内文字缩放。 */
    private void buildLookPage() {
        LinearLayout box = contentContainer;
        Config.Values v = Config.read(prefs);

        addGroupLabel(box, L("液态玻璃", "Liquid glass"), L("AndroidLiquidGlass 着色器移植", "Ported from the AndroidLiquidGlass shader"));
        LinearLayout glassCard = addCard(box);

        addSwitchRow(glassCard, L("应用到界面", "Apply to app UI"), L("卡片与标签栏也使用液态玻璃材质", "Cards and the tab bar also use the liquid glass material"),
                Config.KEY_GLASS_UI, true, new Runnable() {
                    @Override public void run() {
                        glassUiOn = prefs.getBoolean(Config.KEY_GLASS_UI, true);
                        recreate();
                    }
                });

        addSlider(glassCard, L("折射高度", "Refraction height"), L("玻璃边缘弯曲背景的厚度", "How thick the glass edge bends the background"),
                Config.GLASS_HEIGHT_MAX - Config.GLASS_HEIGHT_MIN,
                Math.max(0, glassHeightDp - Config.GLASS_HEIGHT_MIN),
                new ValueMapper() {
                    @Override public String label(int p) {
                        return (p + Config.GLASS_HEIGHT_MIN) + " dp";
                    }
                    @Override public void save(int p) {
                        glassHeightDp = p + Config.GLASS_HEIGHT_MIN;
                        prefs.edit().putInt(
                                Config.KEY_GLASS_REFRACTION_HEIGHT, glassHeightDp).apply();
                        applyGlassParams();
                    }
                });

        addSlider(glassCard, L("折射强度", "Refraction strength"), L("边缘光线扭曲的幅度，0 为纯模糊玻璃", "How much light is bent at the edges; 0 gives plain frosted glass"),
                Config.GLASS_REFRACTION_MAX, glassAmountDp,
                new ValueMapper() {
                    @Override public String label(int p) { return p + " dp"; }
                    @Override public void save(int p) {
                        glassAmountDp = p;
                        prefs.edit().putInt(Config.KEY_GLASS_REFRACTION, p).apply();
                        applyGlassParams();
                    }
                });

        addSlider(glassCard, L("色散", "Dispersion"), L("边缘 RGB 分离程度，0 为关闭", "RGB separation at the edges; 0 turns it off"),
                Config.GLASS_DISPERSION_MAX, glassDispersionPct,
                new ValueMapper() {
                    @Override public String label(int p) { return p + "%"; }
                    @Override public void save(int p) {
                        glassDispersionPct = p;
                        prefs.edit().putInt(Config.KEY_GLASS_DISPERSION, p).apply();
                        applyGlassParams();
                    }
                });

        addSwitchRow(glassCard, L("纵深效果", "Depth effect"), L("折射带向内收拢，更有立体感", "The refraction band tightens inward for a more 3D look"),
                Config.KEY_GLASS_DEPTH, true, new Runnable() {
                    @Override public void run() {
                        glassDepth = prefs.getBoolean(Config.KEY_GLASS_DEPTH, true);
                        applyGlassParams();
                    }
                });

        addGroupLabel(box, L("界面文字", "App text"), L("拖动即保存，自动应用", "Saved as you drag, applied automatically"));
        LinearLayout textCard = addCard(box);
        addSlider(textCard,
                L("文字缩放", "Text size"),
                L("本应用界面文字大小，默认 100%", "Text size of this app, 100% by default"),
                Config.UI_TEXT_SCALE_MAX - Config.UI_TEXT_SCALE_MIN,
                Config.normalizeUiTextScale(v.uiTextScale) - Config.UI_TEXT_SCALE_MIN,
                new ValueMapper() {
                    @Override public String label(int progress) {
                        return (progress + Config.UI_TEXT_SCALE_MIN) + "%";
                    }
                    @Override public void commit(int progress) {
                        int value = Config.normalizeUiTextScale(
                                progress + Config.UI_TEXT_SCALE_MIN);
                        prefs.edit().putInt(Config.KEY_UI_TEXT_SCALE, value).apply();
                        recreate();
                    }
                });

        addGroupLabel(box, L("超级岛尺寸", "Super Island size"), L("拖动即保存，约 2 秒内生效", "Saved as you drag, takes effect within about 2 seconds"));
        LinearLayout look = addCard(box);

        addSlider(look, L("大岛最小宽度", "Min. width of large island"),
                L("常驻/展开大岛的最小宽度；iPhone 灵动岛约 126dp", "Minimum width of the expanded large island; the iPhone Dynamic Island is about 126dp"),
                Config.BIG_WIDTH_MAX, v.bigWidth < 0 ? 0 : v.bigWidth,
                new ValueMapper() {
                    @Override public String label(int p) {
                        return p == 0 ? L("跟随系统", "System default") : Config.normalizeBigWidth(p) + " dp";
                    }
                    @Override public void save(int p) {
                        prefs.edit().putInt(Config.KEY_BIG_WIDTH,
                                p == 0 ? Config.SYSTEM : Config.normalizeBigWidth(p)).apply();
                        updateStatus();
                    }
                });

        addSlider(look, L("小岛宽度", "Small island width"),
                L("状态栏小岛的宽度；调大后会从圆点变成细长胶囊", "Width of the small status bar island; larger values turn the dot into a slim pill"),
                Config.SMALL_WIDTH_MAX, v.smallWidth < 0 ? 0 : v.smallWidth,
                new ValueMapper() {
                    @Override public String label(int p) {
                        return p == 0 ? L("跟随系统", "System default") : Config.normalizeSmallWidth(p) + " dp";
                    }
                    @Override public void save(int p) {
                        prefs.edit().putInt(Config.KEY_SMALL_WIDTH,
                                p == 0 ? Config.SYSTEM : Config.normalizeSmallWidth(p)).apply();
                        updateStatus();
                    }
                });

        addSlider(look, L("岛高度", "Island height"),
                L("灵动岛高度约 37dp；系统默认约 34dp", "The Dynamic Island is about 37dp tall; the system default is about 34dp"),
                Config.HEIGHT_MAX, v.height < 0 ? 0 : v.height,
                new ValueMapper() {
                    @Override public String label(int p) {
                        return p == 0 ? L("跟随系统", "System default") : Config.normalizeHeight(p) + " dp";
                    }
                    @Override public void save(int p) {
                        prefs.edit().putInt(Config.KEY_HEIGHT,
                                p == 0 ? Config.SYSTEM : Config.normalizeHeight(p)).apply();
                        updateStatus();
                    }
                });

        addSlider(look, L("岛圆角", "Island corner radius"),
                L("收起态胶囊的圆角；设为高度的一半可得到完美胶囊", "Corner radius of the collapsed pill; set it to half the height for a perfect pill"),
                Config.RADIUS_MAX, v.radius < 0 ? 0 : v.radius,
                new ValueMapper() {
                    @Override public String label(int p) {
                        return p == 0 ? L("跟随系统", "System default") : Config.normalizeRadius(p) + " dp";
                    }
                    @Override public void save(int p) {
                        prefs.edit().putInt(Config.KEY_RADIUS,
                                p == 0 ? Config.SYSTEM : Config.normalizeRadius(p)).apply();
                        updateStatus();
                    }
                });

        addSlider(look, L("图标圆角", "Icon corner radius"),
                L("超级岛内应用图标 / 专辑封面的圆角（系统默认约 4.6dp）", "Corner radius of app icons / album art inside the Super Island (system default is about 4.6dp)"),
                Config.ICON_RADIUS_MAX, v.iconRadius < 0 ? 0 : v.iconRadius,
                new ValueMapper() {
                    @Override public String label(int p) {
                        return p == 0 ? L("跟随系统", "System default") : Config.normalizeIconRadius(p) + " dp";
                    }
                    @Override public void save(int p) {
                        prefs.edit().putInt(Config.KEY_ICON_RADIUS,
                                p == 0 ? Config.SYSTEM : Config.normalizeIconRadius(p)).apply();
                        updateStatus();
                    }
                });

        addSlider(look, L("展开卡片圆角", "Expanded card corner radius"),
                L("修改 island_radius（与收起态胶囊联动；设为 0 跟随系统）", "Sets island_radius (linked to the collapsed pill; 0 follows the system)"),
                Config.EXPANDED_RADIUS_MAX, v.expandedRadius < 0 ? 0 : v.expandedRadius,
                new ValueMapper() {
                    @Override public String label(int p) {
                        return p == 0 ? L("跟随系统", "System default") : Config.normalizeExpandedRadius(p) + " dp";
                    }
                    @Override public void save(int p) {
                        prefs.edit().putInt(Config.KEY_EXPANDED_RADIUS,
                                p == 0 ? Config.SYSTEM
                                        : Config.normalizeExpandedRadius(p)).apply();
                        updateStatus();
                    }
                });

        addSlider(look, L("大小岛间距偏移", "Island spacing offset"),
                L("双岛 / 小岛之间的间距，0 为系统默认", "Spacing between the two islands; 0 is the system default"),
                Config.SPACE_OFFSET_MAX - Config.SPACE_OFFSET_MIN,
                v.spaceOffset - Config.SPACE_OFFSET_MIN,
                new ValueMapper() {
                    @Override public String label(int p) {
                        int offset = p + Config.SPACE_OFFSET_MIN;
                        return (offset > 0 ? "+" : "") + offset + " dp";
                    }
                    @Override public void save(int p) {
                        prefs.edit().putInt(Config.KEY_SPACE_OFFSET,
                                p + Config.SPACE_OFFSET_MIN).apply();
                        updateStatus();
                    }
                });

        TextView note = makeText(L("说明：把「岛高度」与「岛圆角」设成相同数值，收起态就是标准胶囊。", "Tip: set \"Island height\" and \"Island corner radius\" to the same value for a standard collapsed pill."),
                12, TEXT_MUTED, false);
        note.setPadding(dp(6), dp(16), dp(6), dp(6));
        box.addView(note);

    }

    /** 标签页 2：岛字体（系统全部字体 + 导入自定义字体）。 */
    private void buildFontPage() {
        LinearLayout box = contentContainer;
        Config.Values v = Config.read(prefs);

        // 进入字体页就在后台预热字体列表，点击「选择系统字体」时可立即弹出
        prepareFontEntriesAsync();

        addGroupLabel(box, L("岛字体", "Island font"), L("超级岛内文字使用的字体", "Font used for text inside the Super Island"));
        LinearLayout card = addCard(box);

        String current = v.islandFontPath;
        TextView currentView = makeText(
                current == null || current.isEmpty()
                        ? L("当前：跟随系统", "Current: system default")
                        : L("当前：", "Current: ") + fontDisplayName(current),
                15, TEXT_PRIMARY, true);
        currentView.setPadding(0, dp(12), 0, dp(4));
        card.addView(currentView);

        if (current != null && !current.isEmpty()) {
            Boolean cn = fontSupportsChinese(new File(current));
            if (!Boolean.TRUE.equals(cn)) {
                TextView warn = makeText(
                        L("⚠ 该字体不含中文字形：英文/数字会变，中文仍显示系统字体。", "⚠ This font has no Chinese glyphs: Latin letters and digits change, Chinese still uses the system font.")
                                + L("想要整体变化请选标注「· 中文」的字体。", " Pick a font marked \"· Chinese\" to change everything."),
                        12, 0xFFE0562E, false);
                warn.setLineSpacing(dp(2), 1f);
                warn.setPadding(0, 0, 0, dp(6));
                card.addView(warn);
            }
        }

        TextView preview = makeText(L("超级岛预览：正在播放 · 01:23 · 已连接", "Super Island preview: Now playing · 01:23 · Connected"), 16, TEXT_SECONDARY, false);
        Typeface tf = FontHook.typefaceFor(current);
        if (tf != null) preview.setTypeface(tf);
        preview.setPadding(0, dp(6), 0, dp(12));
        card.addView(preview);

        // 字形覆盖提示：子集字体（阿拉伯/维吾尔等）不含中英文，岛内文字会回退，看起来"没变化"
        if (tf != null) {
            File curFile = new File(current);
            boolean cjk = Boolean.TRUE.equals(fontSupportsChinese(curFile));
            boolean latin = fontHasCodePoint(curFile, 0x0041);   // 'A'
            TextView cover = makeText(
                    L("字形覆盖：中文 ", "Glyph coverage: Chinese ") + (cjk ? "✓" : "✗") + L("　英文 ", " Latin ") + (latin ? "✓" : "✗"),
                    12, (cjk || latin) ? TEXT_MUTED : 0xFFD9432F, false);
            cover.setPadding(0, 0, 0, dp(10));
            card.addView(cover);
        }

        TextView pick = makeGlassButton(L("选择系统字体（MiSans / 全部语言）", "Pick a system font (MiSans / all languages)"));
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v1) { showFontPicker(); }
        });
        box.addView(pick, buttonParams());

        TextView importBtn = makePrimaryButton(L("导入字体文件（.ttf / .otf）", "Import a font file (.ttf / .otf)"));
        importBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v1) { pickFontFile(); }
        });
        box.addView(importBtn, buttonParams());

        TextView clear = makeGlassButton(L("岛字体恢复跟随系统", "Reset island font to system default"));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v1) {
                prefs.edit()
                        .putString(Config.KEY_ISLAND_FONT_PATH, "")
                        .putString(Config.KEY_ISLAND_FONT_NAME, "")
                        .apply();
                toast(L("已恢复跟随系统字体", "Island font reset to system default"));
                refreshCurrentTab();
            }
        });
        box.addView(clear, buttonParams());

        addGroupLabel(box, L("已导入", "Imported"), null);
        LinearLayout imported = addCard(box);
        imported.setPadding(dp(18), dp(12), dp(18), dp(12));
        List<File> files = importedFonts();
        if (files.isEmpty()) {
            imported.addView(makeText(L("暂无导入字体。点击上方「导入字体文件」添加。", "No imported fonts yet. Tap \"Import a font file\" above to add one."),
                    13, TEXT_MUTED, false));
        } else {
            for (int i = 0; i < files.size(); i++) {
                final File f = files.get(i);
                TextView row = makeText(f.getName(), 14, ACCENT, false);
                row.setPadding(0, dp(10), 0, dp(10));
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v1) {
                        applyFont(f);
                        refreshCurrentTab();
                    }
                });
                imported.addView(row);
            }
        }

        TextView note = makeText(L("说明：\n", "Notes:\n")
                + L("1. 系统字体列表来自 /system/fonts、/product/fonts、/system_ext/fonts，", "1. System fonts come from /system/fonts, /product/fonts and /system_ext/fonts,")
                + L("含 MiSans 全系与各国语言字体。\n", " including all MiSans variants and fonts for many languages.\n")
                + L("2. 兰亭Pro 等系统未内置的字体，请把字体文件导入后在上方选择。\n", "2. For fonts not built into the system, such as LanTingPro, import the font file and select it above.\n")
                + L("3. 导入的字体同时复制到 /data/local/tmp/islandstretch_fonts，", "3. Imported fonts are also copied to /data/local/tmp/islandstretch_fonts")
                + L("确保系统界面进程可读取。", " so that the System UI process can read them."),
                12, TEXT_MUTED, false);
        note.setLineSpacing(dp(3), 1f);
        note.setPadding(dp(6), dp(18), dp(6), dp(6));
        box.addView(note);

        addRestartSystemUiButton(box);
    }

    /** 标签页 3：岛颜色（跟随系统 / 自定义 / 自动跟随壁纸）。 */
    private void buildColorPage() {
        LinearLayout box = contentContainer;
        Config.Values v = Config.read(prefs);

        addGroupLabel(box, L("岛颜色", "Island color"), L("岛背景与周围光晕", "Island background and surrounding glow"));
        LinearLayout card = addCard(box);
        card.setPadding(dp(18), dp(12), dp(18), dp(14));

        final TextView modeLabel = makeText("", 15, TEXT_PRIMARY, true);
        card.addView(modeLabel);

        final TextView preview = makeText("", 13, TEXT_SECONDARY, false);
        preview.setPadding(0, dp(8), 0, dp(10));
        card.addView(preview);

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] btns = new TextView[3];
        final String[] labels = {L("跟随系统", "System default"), L("自定义", "Custom"), L("自动壁纸", "Wallpaper (auto)")};
        for (int i = 0; i < 3; i++) {
            final int mode = i;
            TextView b = makeText(labels[i], 13, TEXT_SECONDARY, true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(6), dp(10), dp(6), dp(10));
            b.setClickable(true);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v1) {
                    prefs.edit().putInt(Config.KEY_ISLAND_COLOR_MODE, mode).apply();
                    refreshCurrentTab();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = i < 2 ? dp(8) : 0;
            seg.addView(b, lp);
            btns[i] = b;
        }
        card.addView(seg);

        final int mode = prefs.getInt(Config.KEY_ISLAND_COLOR_MODE, Config.COLOR_MODE_SYSTEM);
        for (int i = 0; i < 3; i++) {
            boolean on = i == mode;
            btns[i].setTextColor(on ? 0xFFFFFFFF : TEXT_SECONDARY);
            btns[i].setBackground(rounded(on ? ACCENT : TRACK_OFF, dp(16)));
        }
        modeLabel.setText(L("颜色模式：", "Color mode: ") + labels[Math.max(0, Math.min(2, mode))]);
        preview.setText(colorPreviewText(mode));

        if (mode == Config.COLOR_MODE_CUSTOM) {
            addSlider(card, L("色相", "Hue"),
                    L("岛底色固定为深色调，保证文字与图标清晰", "The island color stays dark so text and icons stay legible"),
                    359, hueOf(prefs.getInt(Config.KEY_ISLAND_COLOR, 0xFF101319)),
                    new ValueMapper() {
                        @Override public String label(int p) { return p + "°"; }
                        @Override public void save(int p) {
                            int color = Color.HSVToColor(0xFF, new float[]{p, 0.45f, 0.26f});
                            prefs.edit().putInt(Config.KEY_ISLAND_COLOR, color).apply();
                            preview.setText(colorPreviewText(Config.COLOR_MODE_CUSTOM));
                            updateStatus();
                        }
                    });
        }

        TextView note = makeText(L("说明：\n", "Notes:\n")
                + L("1. 自定义：手动指定岛底色，周围光晕按同色系自动生成（透明度递减）。\n", "1. Custom: set the island color manually; the glow is generated in the same hue with decreasing opacity.\n")
                + L("2. 自动壁纸：取壁纸主色并压暗作为岛底色，更换壁纸后 30 秒内自动跟随。\n", "2. Wallpaper: the wallpaper's main color is darkened and used as the island color; follows wallpaper changes within 30 seconds.\n")
                + L("3. 部分 HyperOS 版本会让通知自带颜色覆盖岛底色，此时以通知颜色为准。", "3. On some HyperOS versions the notification's own color overrides the island color; the notification color wins in that case."),
                12, TEXT_MUTED, false);
        note.setLineSpacing(dp(3), 1f);
        note.setPadding(dp(6), dp(18), dp(6), dp(6));
        box.addView(note);

        addRestartSystemUiButton(box);
    }

    private String colorPreviewText(int mode) {
        if (mode == Config.COLOR_MODE_SYSTEM) return L("当前：跟随系统配色，不做任何覆盖。", "Current: follows the system color scheme with no override.");
        if (mode == Config.COLOR_MODE_CUSTOM) {
            int c = prefs.getInt(Config.KEY_ISLAND_COLOR, 0xFF101319);
            return String.format(L("当前：#%06X", "Current: #%06X"), c & 0xFFFFFF);
        }
        return L("当前：自动读取壁纸主色（锁屏 / 桌面壁纸均可）。", "Current: automatically reads the wallpaper's main color (lock screen or home screen wallpaper).");
    }

    private static int hueOf(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color & 0xFFFFFF, hsv);
        return Math.round(hsv[0]) % 360;
    }

    // ───────────────────────────── 字体逻辑 ─────────────────────────────

    /** 系统字体候选目录。 */
    private static final String[] FONT_DIRS = {
            "/system/fonts", "/product/fonts", "/system_ext/fonts", "/data/fonts"
    };

    /** 系统字体条目：文件 + 中文覆盖率（命中常用汉字数）。 */
    private static final class FontEntry {
        final File file;
        final int cjkHits;
        FontEntry(File file, int cjkHits) {
            this.file = file;
            this.cjkHits = cjkHits;
        }
        /** 能显示中文（少量覆盖也算）。 */
        boolean hasChinese() {
            return cjkHits >= 3;
        }
        /** 中文覆盖较完整。 */
        boolean fullChinese() {
            return cjkHits >= 50;
        }
        String cjkLabel() {
            if (fullChinese()) return L("  · 中文", "  · Chinese");
            if (cjkHits > 0) return L("  · 中文(部分)", "  · Chinese (partial)");
            return L("  · 不含中文", "  · No Chinese");
        }
    }

    /** 常用汉字采样，用于统计字体对中文的覆盖程度。 */
    private static final String CJK_SAMPLE =
            "的一是不了人我在有他这为之大来以个中上们到说国和地也子时道出而要于就"
            + "下得可你年生自会那后能对着事其里所去行过家十用发天如然作方成者多日"
            + "都三小军二无同么经法当起与好看学进种将还分此心前面又定见只主没公从";

    /** 字形检测缓存：key = 路径|大小|修改时间，避免重复解析字体文件。 */
    private static final Object FONT_CACHE_LOCK = new Object();
    private static final java.util.Map<String, Boolean> FONT_CJK_CACHE = new java.util.HashMap<>();

    /** 后台预扫描好的字体列表；ready 后点击按钮直接弹窗。 */
    private static volatile List<FontEntry> sFontEntries;
    private static volatile boolean sFontEntriesReady;
    private static volatile boolean sFontEntriesLoading;

    /** 立即返回：是否已有可直接弹窗的字体列表。 */
    private static boolean fontEntriesReady() {
        return sFontEntriesReady;
    }

    /** 后台扫描系统字体（含中文字形检测与排序），完成后缓存。 */
    private void prepareFontEntriesAsync() {
        if (sFontEntriesReady || sFontEntriesLoading) return;
        sFontEntriesLoading = true;
        new Thread(new Runnable() {
            @Override public void run() {
                List<FontEntry> entries;
                try {
                    entries = buildFontEntries();
                } catch (Throwable t) {
                    entries = new ArrayList<>();
                }
                sFontEntries = entries;
                sFontEntriesReady = true;
                sFontEntriesLoading = false;
            }
        }, "IslandStretchFontScan").start();
    }

    /** 真正干活的方法：只在后台线程调用。 */
    private static List<FontEntry> buildFontEntries() {
        List<File> out = new ArrayList<>();
        for (String dir : FONT_DIRS) {
            File d = new File(dir);
            File[] files = d.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (!f.isFile()) continue;
                String n = f.getName().toLowerCase();
                if (!(n.endsWith(".ttf") || n.endsWith(".otf"))) continue;
                boolean dup = false;
                for (File e : out) {
                    if (e.getName().equalsIgnoreCase(f.getName())) { dup = true; break; }
                }
                if (!dup) out.add(f);
            }
        }
        // 每个文件只检测一次覆盖率（旧实现在比较器里反复解析字体，导致卡顿）
        List<FontEntry> entries = new ArrayList<>(out.size());
        for (File f : out) {
            entries.add(new FontEntry(f, countCjkHits(f)));
        }
        Collections.sort(entries, new java.util.Comparator<FontEntry>() {
            @Override public int compare(FontEntry a, FontEntry b) {
                if (a.cjkHits != b.cjkHits) return a.cjkHits > b.cjkHits ? -1 : 1;
                boolean am = a.file.getName().toLowerCase().startsWith("misans");
                boolean bm = b.file.getName().toLowerCase().startsWith("misans");
                if (am != bm) return am ? -1 : 1;
                return a.file.getName().compareToIgnoreCase(b.file.getName());
            }
        });
        return entries;
    }

    /**
     * 该字体是否含中文字形。
     *
     * <p>直接解析字体文件的 cmap 表判断，不能用 {@code Paint.hasGlyph}：后者会把系统
     * fallback 字体算进去，导致 159 KB 的阿拉伯文子集也被判定为「含中文」。
     * 只读文件头部几 KB，比解析整个字体快得多。
     */
    private static Boolean fontSupportsChinese(File f) {
        if (f == null) return Boolean.FALSE;
        String key;
        try {
            key = f.getAbsolutePath() + "|" + f.length() + "|" + f.lastModified();
        } catch (Throwable t) {
            return Boolean.FALSE;
        }
        synchronized (FONT_CACHE_LOCK) {
            Boolean cached = FONT_CJK_CACHE.get(key);
            if (cached != null) return cached;
        }
        boolean result;
        try {
            result = countCjkHits(f) >= 3;
        } catch (Throwable t) {
            result = false;
        }
        synchronized (FONT_CACHE_LOCK) {
            FONT_CJK_CACHE.put(key, result);
        }
        return result;
    }


    private static int readU16(byte[] b, int off) {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    private static int readU32(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
    }

    // ───────────── cmap 子表加载与覆盖率统计（字体检测用） ─────────────

    /** 已加载到内存的 cmap 子表（format 4 分段映射 / format 12 覆盖表）。 */
    private static final class CmapSub {
        private final int format;
        private final byte[] data;
        private final int segX2;
        private final int nGroups;

        private CmapSub(int format, byte[] data, int segX2, int nGroups) {
            this.format = format;
            this.data = data;
            this.segX2 = segX2;
            this.nGroups = nGroups;
        }

        boolean has(int cp) {
            if (format == 4) {
                if (cp > 0xFFFF) return false;
                int seg = segX2 / 2;
                int endBase = 14;
                int startBase = endBase + segX2 + 2;
                int deltaBase = startBase + segX2;
                int rangeBase = deltaBase + segX2;
                for (int i = 0; i < seg; i++) {
                    int end = readU16(data, endBase + i * 2);
                    if (cp > end) continue;
                    int start = readU16(data, startBase + i * 2);
                    if (cp < start) return false;
                    int delta = (short) readU16(data, deltaBase + i * 2);
                    int rangeOff = readU16(data, rangeBase + i * 2);
                    if (rangeOff == 0) return ((cp + delta) & 0xFFFF) != 0;
                    int idx = rangeBase + i * 2 + rangeOff + (cp - start) * 2;
                    if (idx < 0 || idx + 1 >= data.length) return false;
                    int g = readU16(data, idx);
                    return g != 0 && (((g + delta) & 0xFFFF) != 0);
                }
                return false;
            }
            if (format == 12) {
                int lo = 0;
                int hi = nGroups - 1;
                while (lo <= hi) {
                    int mid = (lo + hi) >>> 1;
                    int b = mid * 12;
                    int s = readU32(data, b);
                    int e = readU32(data, b + 4);
                    if (cp < s) {
                        hi = mid - 1;
                    } else if (cp > e) {
                        lo = mid + 1;
                    } else {
                        return readU32(data, b + 8) != 0;
                    }
                }
                return false;
            }
            return false;
        }
    }

    /**
     * 一次打开字体文件，把所有可用的 Unicode cmap 子表读进内存。
     * 注意：cmap 子表偏移是「相对于 cmap 表开头」，必须加上 cmapOff。
     */
    private static List<CmapSub> loadCmapSubs(File f) {
        List<CmapSub> subs = new ArrayList<>();
        java.io.RandomAccessFile raf = null;
        try {
            raf = new java.io.RandomAccessFile(f, "r");
            byte[] head = new byte[12];
            raf.readFully(head);
            int numTables = readU16(head, 4);
            if (numTables <= 0 || numTables > 512) return subs;
            byte[] recs = new byte[numTables * 16];
            raf.readFully(recs);
            long cmapOff = -1;
            for (int i = 0; i < numTables; i++) {
                int base = i * 16;
                if (recs[base] == 'c' && recs[base + 1] == 'm'
                        && recs[base + 2] == 'a' && recs[base + 3] == 'p') {
                    cmapOff = readU32(recs, base + 8);
                    break;
                }
            }
            if (cmapOff < 0) return subs;
            raf.seek(cmapOff);
            byte[] ch = new byte[4];
            raf.readFully(ch);
            int numEnc = readU16(ch, 2);
            if (numEnc <= 0 || numEnc > 64) return subs;
            byte[] encs = new byte[numEnc * 8];
            raf.readFully(encs);
            java.util.Set<Long> seen = new java.util.HashSet<>();
            for (int i = 0; i < numEnc; i++) {
                int base = i * 8;
                int platform = readU16(encs, base);
                int encoding = readU16(encs, base + 2);
                boolean unicode = platform == 0
                        || (platform == 3 && (encoding == 1 || encoding == 10));
                if (!unicode) continue;
                long off = cmapOff + readU32(encs, base + 4);
                if (!seen.add(off)) continue;   // 多个 record 常指向同一子表
                raf.seek(off);
                byte[] h = new byte[16];
                raf.readFully(h);
                int format = readU16(h, 0);
                if (format == 4) {
                    int len = readU16(h, 2);
                    if (len <= 14 || len > 262144) continue;
                    byte[] t = new byte[len];
                    raf.seek(off);
                    raf.readFully(t);
                    subs.add(new CmapSub(4, t, readU16(t, 6), 0));
                } else if (format == 12) {
                    int nGroups = readU32(h, 12);
                    if (nGroups <= 0 || nGroups > 200000) continue;
                    byte[] g = new byte[nGroups * 12];
                    raf.seek(off + 16);
                    raf.readFully(g);
                    subs.add(new CmapSub(12, g, 0, nGroups));
                }
            }
        } catch (Throwable t) {
            // 忽略损坏的表，返回已读到的部分
        } finally {
            try {
                if (raf != null) raf.close();
            } catch (Throwable ignored) {
            }
        }
        return subs;
    }

    /** 字体对常用汉字的覆盖数（0–100），一次加载 cmap 查完全部采样字。 */
    private static int countCjkHits(File f) {
        List<CmapSub> subs = loadCmapSubs(f);
        if (subs.isEmpty()) return 0;
        int hits = 0;
        for (int i = 0; i < CJK_SAMPLE.length(); i++) {
            int cp = CJK_SAMPLE.charAt(i);
            for (CmapSub s : subs) {
                if (s.has(cp)) {
                    hits++;
                    break;
                }
            }
        }
        return hits;
    }

    /** 字体是否包含指定码点的字形。 */
    private static boolean fontHasCodePoint(File f, int cp) {
        for (CmapSub s : loadCmapSubs(f)) {
            if (s.has(cp)) return true;
        }
        return false;
    }

    private List<File> importedFonts() {
        List<File> out = new ArrayList<>();
        File dir = importedFontDir();
        File[] files = dir == null ? null : dir.listFiles();
        if (files != null) {
            for (File f : files) {
                String n = f.getName().toLowerCase();
                if (f.isFile() && (n.endsWith(".ttf") || n.endsWith(".otf"))) out.add(f);
            }
        }
        Collections.sort(out, new java.util.Comparator<File>() {
            @Override public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        return out;
    }

    private File importedFontDir() {
        try {
            File dir = new File(getExternalFilesDir(null), "fonts");
            if (!dir.exists() && !dir.mkdirs()) {
                File alt = new File(getFilesDir(), "fonts");
                if (!alt.exists()) alt.mkdirs();
                return alt;
            }
            return dir;
        } catch (Throwable t) {
            File alt = new File(getFilesDir(), "fonts");
            if (!alt.exists()) alt.mkdirs();
            return alt;
        }
    }

    private String fontDisplayName(String path) {
        String stored = prefs.getString(Config.KEY_ISLAND_FONT_NAME, "");
        if (stored != null && !stored.isEmpty()) return stored;
        try {
            return new File(path).getName();
        } catch (Throwable t) {
            return path;
        }
    }

    /** 点击「选择系统字体」：缓存就绪时立即弹窗，否则立即弹加载框并等后台扫描完成。 */
    private void showFontPicker() {
        if (fontEntriesReady()) {
            showFontPickerDialog(sFontEntries);
            return;
        }
        // 立即给出反馈，避免看起来没响应
        final AlertDialog loading = new AlertDialog.Builder(this)
                .setTitle(L("正在读取字体列表…", "Loading font list…"))
                .setMessage(L("正在扫描系统字体，请稍候", "Scanning system fonts, please wait"))
                .setCancelable(true)
                .create();
        loading.show();
        prepareFontEntriesAsync();
        new Thread(new Runnable() {
            @Override public void run() {
                long deadline = System.currentTimeMillis() + 15000L;
                while (!sFontEntriesReady && System.currentTimeMillis() < deadline) {
                    try {
                        Thread.sleep(50L);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                if (!sFontEntriesReady) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (!loading.isShowing()) return;
                            try { loading.dismiss(); } catch (Throwable ignored) {}
                            toast(L("读取字体列表超时，请重试", "Loading the font list timed out, please try again"));
                        }
                    });
                    return;
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        // 用户已手动取消加载框则不再弹选择列表
                        if (!loading.isShowing()) return;
                        try { loading.dismiss(); } catch (Throwable ignored) {}
                        showFontPickerDialog(sFontEntries);
                    }
                });
            }
        }, "IslandStretchFontWait").start();
    }

    /** 弹出字体选择对话框。 */
    private void showFontPickerDialog(final List<FontEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            toast(L("未找到系统字体文件", "No system font files found"));
            return;
        }
        final String[] names = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            FontEntry e = entries.get(i);
            File f = e.file;
            String tag = f.getParent() != null && f.getParent().contains("product") ? L("（product）", "(product)")
                    : (f.getParent() != null && f.getParent().contains("system_ext")
                    ? L("（system_ext）", "(system_ext)") : "");
            // 明确标出是否含中文字形，避免选中后「看起来没生效」
            names[i] = f.getName() + tag + e.cjkLabel();
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle(L("选择岛字体（含中文字形的排在最前）", "Pick an island font (fonts with Chinese glyphs listed first)"));
        b.setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                FontEntry e = entries.get(which);
                File f = e.file;
                if (FontHook.typefaceFor(f.getAbsolutePath()) == null) {
                    toast(L("该字体无法加载，已跳过", "This font cannot be loaded and was skipped"));
                    return;
                }
                prefs.edit()
                        .putString(Config.KEY_ISLAND_FONT_PATH, f.getAbsolutePath())
                        .putString(Config.KEY_ISLAND_FONT_NAME, f.getName())
                        .apply();
                if (!e.hasChinese()) {
                    toast(f.getName() + L(" 不含中文字形，中文仍显示系统字体", " has no Chinese glyphs; Chinese still uses the system font"));
                } else if (!e.fullChinese()) {
                    toast(f.getName() + L(" 仅部分覆盖中文，部分汉字仍显示系统字体", " only partly covers Chinese; some characters still use the system font"));
                } else {
                    toast(L("已选择 ", "Selected ") + f.getName());
                }
                refreshCurrentTab();
            }
        });
        b.setNegativeButton(L("取消", "Cancel"), null);
        b.show();
    }

    private void pickFontFile() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.putExtra("android.content.extra.SHOW_ADVANCED", true);
            startActivityForResult(i, REQ_IMPORT_FONT);
        } catch (Throwable t) {
            toast(L("无法打开文件选择器", "Cannot open the file picker"));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_IMPORT_FONT || resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        String name = queryDisplayName(uri);
        if (name == null || name.isEmpty()) name = "imported_" + System.currentTimeMillis() + ".ttf";
        String lower = name.toLowerCase();
        if (!(lower.endsWith(".ttf") || lower.endsWith(".otf"))) {
            toast(L("请选择 .ttf 或 .otf 字体文件", "Please choose a .ttf or .otf font file"));
            return;
        }
        File dir = importedFontDir();
        File target = new File(dir, name);
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            if (in == null) { toast(L("读取文件失败", "Failed to read the file")); return; }
            FileOutputStream out = new FileOutputStream(target);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close();
            in.close();
        } catch (Throwable t) {
            toast(L("保存字体失败：", "Failed to save font: ") + t);
            return;
        }
        if (!canLoadFont(target)) {
            try { target.delete(); } catch (Throwable ignored) {}
            toast(L("字体文件无效", "Invalid font file"));
            return;
        }
        mirrorToLocalTmp(target);
        applyFont(target);
        toast(L("已导入并应用 ", "Imported and applied ") + name);
        refreshCurrentTab();
    }

    private String queryDisplayName(Uri uri) {
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    /** 复制一份到 /data/local/tmp，保证 SystemUI 进程能读到（需要 Root）。 */
    private void mirrorToLocalTmp(final File font) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String dir = FontHook.mirrorDir();
                    String src = font.getAbsolutePath().replace("'", "'\\''");
                    String dst = (dir + "/" + font.getName()).replace("'", "'\\''");
                    String cmd = "mkdir -p '" + dir + "' && cp '" + src + "' '" + dst
                            + "' && chmod 644 '" + dir + "'/* && chmod 755 '" + dir + "'";
                    Runtime.getRuntime().exec(new String[]{"su", "-c", cmd}).waitFor();
                } catch (Throwable ignored) {
                }
            }
        }).start();
    }

    private void applyFont(File f) {
        if (!canLoadFont(f)) { toast(L("字体无法加载", "The font cannot be loaded")); return; }
        prefs.edit()
                .putString(Config.KEY_ISLAND_FONT_PATH, f.getAbsolutePath())
                .putString(Config.KEY_ISLAND_FONT_NAME, f.getName())
                .apply();
        toast(L("已应用 ", "Applied ") + f.getName());
    }

    /** 校验字体文件可被系统解析（createFromFile 对损坏文件会抛异常，必须包住）。 */
    private static boolean canLoadFont(File f) {
        try {
            return Typeface.createFromFile(f) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    // ───────────────────────────── 免责声明 ─────────────────────────────

    private String disclaimerText() {
            return L("欢迎使用「IslandStretch」。\n\n", "Welcome to IslandStretch.\n\n")
            + L("本模块是一个面向小米澎湃 OS 的 LSPosed 模块，用于调整系统「超级岛」的尺寸、圆角、", "This is an LSPosed module for Xiaomi HyperOS that adjusts the size, corner radius,")
            + L("字体与颜色，并提供录屏岛增强。\n\n", " font and color of the system Super Island, and adds a screen recording island.\n\n")
            + L("使用前请阅读并同意以下条款：\n\n", "Please read and agree to the following before use:\n\n")
            + L("1. 本模块仅通过 Hook 运行时资源与通知的方式修改超级岛外观、让录屏通知上岛，", "1. This module only hooks runtime resources and notifications to restyle the Super Island and show the recording notification in it.")
            + L("不修改系统分区文件，也不会替代系统组件。\n", " It does not modify system partition files or replace system components.\n")
            + L("2. 本模块是第三方非官方工具，与小米、HyperOS、LSPosed 官方无关。\n", "2. This is an unofficial third-party tool, not affiliated with Xiaomi, HyperOS or LSPosed.\n")
            + L("3. 使用本模块需要设备已解锁 Bootloader，并安装 Root 与 LSPosed 框架；", "3. Using this module requires an unlocked bootloader, root and the LSPosed framework.")
            + L("相关操作可能导致保修失效、系统异常或数据丢失，风险由使用者自行承担。\n", " These operations may void your warranty, cause system problems or data loss; you use it at your own risk.\n")
            + L("4. 模块与其它修改超级岛的模块（例如 HyperChanger、HyperIsland 等）同时使用时", "4. Using this module together with other Super Island modules (such as HyperChanger or HyperIsland)")
            + L("可能产生冲突，导致显示异常或功能失效。\n", " may cause conflicts, display problems or broken features.\n")
            + L("5. 开发者不对因使用本模块造成的任何直接或间接损失负责；如遇到问题，", "5. The developer is not responsible for any direct or indirect loss caused by using this module.")
            + L("可关闭模块开关、卸载模块并重启系统界面恢复。\n", " If you run into problems, turn off the module, uninstall it and restart System UI to recover.\n")
            + L("6. 继续使用即表示你已理解并接受上述风险。", "6. By continuing to use it, you confirm that you understand and accept these risks.");
    }

    private void showDisclaimer() {
        LinearLayout root = newPage();

        TextView title = makeText(L("免责声明", "Disclaimer"), 30, TEXT_PRIMARY, true);
        title.setPadding(dp(4), dp(8), 0, dp(10));
        root.addView(title);

        LinearLayout card = addCard(root);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        TextView body = makeText(disclaimerText(), 14, TEXT_SECONDARY, false);
        body.setLineSpacing(dp(4), 1f);
        card.addView(body);

        addGroupLabel(root, L("确认", "Confirm"), null);
        LinearLayout agreeCard = addCard(root);
        agreeCard.setPadding(dp(16), dp(10), dp(16), dp(10));
        final CheckBox agree = new CheckBox(this);
        agree.setText(L("我已阅读并同意以上条款", "I have read and agree to the terms above"));
        agree.setTextColor(TEXT_PRIMARY);
        agree.setButtonTintList(ColorStateList.valueOf(ACCENT));
        agreeCard.addView(agree);

        final TextView next = makePrimaryButton(L("下一步", "Next"));
        next.setAlpha(0.4f);
        next.setEnabled(false);
        agree.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                next.setEnabled(isChecked);
                next.setAlpha(isChecked ? 1f : 0.4f);
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.edit().putBoolean(KEY_DISCLAIMER_ACCEPTED, true).commit();
                showPermissions();
            }
        });
        root.addView(next, buttonParams());
    }

    // ───────────────────────────── 权限检测 ─────────────────────────────

    private void showPermissions() {
        LinearLayout root = newPage();

        TextView title = makeText(L("权限检测", "Permission check"), 30, TEXT_PRIMARY, true);
        title.setPadding(dp(4), dp(8), 0, dp(6));
        root.addView(title);

        TextView desc = makeText(L("使用前请确认以下两项权限已经就绪。", "Make sure both of the following are ready before use."), 14, TEXT_SECONDARY, false);
        desc.setPadding(dp(4), 0, 0, dp(2));
        root.addView(desc);

        addGroupLabel(root, L("LSPosed 模块", "LSPosed module"), null);
        LinearLayout lspCard = addCard(root);
        lspCard.setPadding(dp(18), dp(14), dp(18), dp(16));
        addSectionTitle(lspCard, L("LSPosed 模块", "LSPosed module"), L("作用域：系统界面 / 系统界面插件 / 屏幕录制", "Scope: System UI / System UI plugin / Screen Recorder"));
        lspStatusView = makeText("", 13, TEXT_SECONDARY, false);
        lspStatusView.setLineSpacing(dp(2), 1f);
        lspCard.addView(lspStatusView);

        addGroupLabel(root, L("Root 权限", "Root access"), null);
        LinearLayout rootCard = addCard(root);
        rootCard.setPadding(dp(18), dp(14), dp(18), dp(16));
        addSectionTitle(rootCard, L("Root 权限", "Root access"), L("用于重启系统界面与同步字体", "Used to restart System UI and sync fonts"));
        rootStatusView = makeText("", 13, TEXT_SECONDARY, false);
        rootStatusView.setLineSpacing(dp(2), 1f);
        rootCard.addView(rootStatusView);

        refreshButton = makeGlassButton(L("刷新", "Refresh"));
        refreshButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { checkPermissions(); }
        });
        root.addView(refreshButton, buttonParams());

        TextView next = makePrimaryButton(L("下一步（进入设置）", "Next (open settings)"));
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).commit();
                showMain();
            }
        });
        root.addView(next, buttonParams());

        checkPermissions();
    }

    private void checkPermissions() {
        lspStatusView.setText(checkLspText());
        rootStatusView.setText(L("检测中…", "Checking…"));
        refreshButton.setEnabled(false);
        refreshButton.setAlpha(0.4f);
        new Thread(new Runnable() {
            @Override public void run() {
                final boolean root = isRootGranted();
                final Boolean safe = root ? lspSafeMode() : null;
                final String lsp = checkLspText() + safeModeHint(safe);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        lspStatusView.setText(lsp);
                        rootStatusView.setText(root
                                ? L("已授予（su 可用）", "Granted (su available)")
                                : L("未授予：请在 Root 管理器（KernelSU / Magisk）中允许本应用使用 Root，然后点刷新。", "Not granted: allow root for this app in your root manager (KernelSU / Magisk), then tap Refresh."));
                        refreshButton.setEnabled(true);
                        refreshButton.setAlpha(1f);
                    }
                });
            }
        }).start();
    }

    private String checkLspText() {
        long ts = prefs.getLong(Config.KEY_HOOK_LOADED_TS, 0);
        long age = System.currentTimeMillis() - ts;
        String proc = prefs.getString(Config.KEY_HOOK_PROCESS, "");
        if (ts > 0 && age >= 0 && age < 120000) {
            int ver = prefs.getInt(Config.KEY_HOOK_VERSION, 0);
            int current = appVersionCode();
            if (current > 0 && ver != current) {
                return L("系统界面里运行的模块不是当前版本（", "The module running in System UI is not the current version (")
                        + (ver <= 0 ? L("旧版", "older version") : "v" + ver) + L("），当前应用是 v", "), this app is v") + current
                        + L("。点「重启系统界面」后生效。", ". Tap \"Restart System UI\" to apply.");
            }
            return L("已生效：模块已加载到系统界面", "Active: the module is loaded in System UI")
                    + (proc == null || proc.isEmpty() ? "" : L("（pid ", "(pid ") + proc + L("）", ")"));
        }
        return L("未检测到模块加载：请在 LSPosed 管理器中启用「IslandStretch」，作用域勾选", "Module not detected: enable \"IslandStretch\" in the LSPosed manager and select")
                + L("「系统界面」「系统界面插件」「屏幕录制」，然后重启系统界面，再点刷新。", "\"System UI\", \"System UI plugin\" and \"Screen Recorder\" in its scope, then restart System UI and tap Refresh.");
    }

    /** 当前安装包的 versionCode。 */
    private int appVersionCode() {
        try {
            return (int) getPackageManager()
                    .getPackageInfo(getPackageName(), 0).getLongVersionCode();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 安全模式时的补充提示。 */
    private static String safeModeHint(Boolean safe) {
        return Boolean.TRUE.equals(safe)
                ? L("\n⚠ LSPosed 正处于安全模式：所有模块已暂停（通常因系统界面短时间内多次重启触发），", "\n⚠ LSPosed is in safe mode: all modules are paused (usually because System UI restarted several times in a short period).")
                + L("重启手机后自动恢复。", " Restart the phone to recover.")
                : "";
    }

    /** 后台查询 LSPosed 是否处于安全模式；null 表示无法判断。 */
    private static Boolean lspSafeMode() {
        try {
            String out = execRead("su", "-c",
                    "/data/adb/modules/zygisk_lsposed/lspctl --json status 2>/dev/null"
                            + " || lspctl --json status 2>/dev/null");
            if (out == null) return null;
            int i = out.indexOf("\"safeMode\"");
            if (i < 0) return null;
            int t = out.indexOf("true", i);
            int f = out.indexOf("false", i);
            if (t < 0 && f < 0) return null;
            return t >= 0 && (f < 0 || t < f);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String execRead(String... cmd) {
        java.io.InputStream in = null;
        try {
            Process p = Runtime.getRuntime().exec(cmd);
            in = p.getInputStream();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[2048];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > 8192) break;
            }
            p.waitFor();
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** 页面展示状态后，再在后台补上「是否安全模式」的提示。 */
    private void detectSafeModeAsync(final TextView target) {
        new Thread(new Runnable() {
            @Override public void run() {
                final Boolean safe = lspSafeMode();
                if (safe == null) return;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        target.setText(checkLspText() + safeModeHint(safe));
                    }
                });
            }
        }).start();
    }

    private boolean isRootGranted() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", "id"});
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream()));
            String line = r.readLine();
            r.close();
            p.waitFor();
            return line != null && line.contains("uid=0");
        } catch (Throwable t) {
            return false;
        }
    }

    // ───────────────────────────── 意图自动化 ─────────────────────────────

    /** Allows `am start ... --es preset dynamic_island` style automation. */
    private void handleIntent() {
        Intent intent = getIntent();
        if (intent == null) return;
        SharedPreferences.Editor e = prefs.edit();
        boolean changed = false;
        String preset = intent.getStringExtra("preset");
        if ("dynamic_island".equals(preset)) {
            applyPresetTo(e);
            changed = true;
        } else if ("reset".equals(preset)) {
            e.putInt(Config.KEY_BIG_WIDTH, Config.SYSTEM);
            e.putInt(Config.KEY_SMALL_WIDTH, Config.SYSTEM);
            e.putInt(Config.KEY_HEIGHT, Config.SYSTEM);
            e.putInt(Config.KEY_RADIUS, Config.SYSTEM);
            e.putInt(Config.KEY_ICON_RADIUS, Config.SYSTEM);
            e.putInt(Config.KEY_EXPANDED_RADIUS, Config.SYSTEM);
            e.putInt(Config.KEY_SPACE_OFFSET, 0);
            changed = true;
        }
        if (intent.hasExtra("enabled")) {
            e.putBoolean(Config.KEY_ENABLED, intent.getBooleanExtra("enabled", false));
            changed = true;
        }
        if (intent.hasExtra("record_island")) {
            e.putBoolean(Config.KEY_RECORD_ISLAND, intent.getBooleanExtra("record_island", false));
            changed = true;
        }
        if (intent.hasExtra("font")) {
            String f = intent.getStringExtra("font");
            e.putString(Config.KEY_ISLAND_FONT_PATH, f == null ? "" : f);
            if (f != null && !f.isEmpty()) {
                int slash = f.lastIndexOf('/');
                e.putString(Config.KEY_ISLAND_FONT_NAME,
                        slash >= 0 ? f.substring(slash + 1) : f);
            } else {
                e.putString(Config.KEY_ISLAND_FONT_NAME, "");
            }
            changed = true;
        }
        if (intent.hasExtra("font_system")) {
            e.putString(Config.KEY_ISLAND_FONT_PATH, "");
            e.putString(Config.KEY_ISLAND_FONT_NAME, "");
            changed = true;
        }
        if (intent.hasExtra("color_mode")) {
            e.putInt(Config.KEY_ISLAND_COLOR_MODE, intent.getIntExtra("color_mode", 0));
            changed = true;
        }
        if (intent.hasExtra("color")) {
            e.putInt(Config.KEY_ISLAND_COLOR, intent.getIntExtra("color", 0xFF101319));
            changed = true;
        }
        if (intent.hasExtra("ui_text_scale")) {
            e.putInt(Config.KEY_UI_TEXT_SCALE, Config.normalizeUiTextScale(
                    intent.getIntExtra("ui_text_scale", Config.UI_TEXT_SCALE_DEF)));
            changed = true;
        }
        String[] keys = {Config.KEY_BIG_WIDTH, Config.KEY_SMALL_WIDTH, Config.KEY_HEIGHT,
                Config.KEY_RADIUS, Config.KEY_ICON_RADIUS, Config.KEY_EXPANDED_RADIUS,
                Config.KEY_SPACE_OFFSET};
        String[] names = {"big_width", "small_width", "height", "radius",
                "icon_radius", "expanded_radius", "space_offset"};
        for (int i = 0; i < names.length; i++) {
            if (intent.hasExtra(names[i])) {
                e.putInt(keys[i], intent.getIntExtra(names[i], Config.SYSTEM));
                changed = true;
            }
        }
        if (changed) e.commit();
    }

    private void applyPresetTo(SharedPreferences.Editor e) {
        e.putBoolean(Config.KEY_ENABLED, true);
        e.putInt(Config.KEY_BIG_WIDTH, Config.PRESET_BIG_WIDTH);
        e.putInt(Config.KEY_SMALL_WIDTH, Config.PRESET_SMALL_WIDTH);
        e.putInt(Config.KEY_HEIGHT, Config.PRESET_HEIGHT);
        e.putInt(Config.KEY_RADIUS, Config.PRESET_RADIUS);
        e.putInt(Config.KEY_ICON_RADIUS, Config.SYSTEM);
        e.putInt(Config.KEY_EXPANDED_RADIUS, Config.SYSTEM);
        e.putInt(Config.KEY_SPACE_OFFSET, Config.PRESET_SPACE_OFFSET);
    }

    private void applyPreset() {
        SharedPreferences.Editor e = prefs.edit();
        applyPresetTo(e);
        e.apply();
    }

    private void updateStatus() {
        if (statusView == null) return;
        Config.Values v = Config.read(prefs);
        StringBuilder sb = new StringBuilder();
        sb.append(v.enabled ? L("已启用", "Enabled") : L("未启用", "Disabled"));
        sb.append(L("  |  大岛 ", "  |  Large "));
        sb.append(v.bigWidth < 0 ? L("系统", "System") : v.bigWidth + "dp");
        sb.append(L("  小岛 ", "  Small "));
        sb.append(v.smallWidth < 0 ? L("系统", "System") : v.smallWidth + "dp");
        sb.append(L("  高度 ", "  Height "));
        sb.append(v.height < 0 ? L("系统", "System") : v.height + "dp");
        sb.append(L("  岛圆角 ", "  Island radius "));
        sb.append(v.radius < 0 ? L("系统", "System") : v.radius + "dp");
        if (v.iconRadius >= 0) sb.append(L("  图标圆角 ", "  Icon radius ")).append(v.iconRadius).append("dp");
        if (v.expandedRadius >= 0) sb.append(L("  卡片圆角 ", "  Card radius ")).append(v.expandedRadius).append("dp");
        if (v.spaceOffset != 0) {
            sb.append(L("  间距 ", "  Spacing ")).append(v.spaceOffset > 0 ? "+" : "").append(v.spaceOffset).append("dp");
        }
        sb.append(L("\n岛字体：", "\nIsland font: "));
        sb.append(v.islandFontPath.isEmpty() ? L("跟随系统", "System default") : fontDisplayName(v.islandFontPath));
        sb.append(L("  |  岛颜色：", "  |  Island color: "));
        sb.append(v.islandColorMode == Config.COLOR_MODE_CUSTOM ? L("自定义", "Custom")
                : (v.islandColorMode == Config.COLOR_MODE_AUTO ? L("自动壁纸", "Wallpaper (auto)") : L("跟随系统", "System default")));
        sb.append(L("  |  录屏岛 ", "  |  Recording island ")).append(v.recordIsland ? L("开", "On") : L("关", "Off"));
        statusView.setText(sb.toString());
    }

    /** 上次点「重启系统界面」的时间，避免连续点击把系统界面打崩触发安全模式。 */
    private static volatile long sLastRestartAt;

    private void restartSystemUi() {
        long now = System.currentTimeMillis();
        if (now - sLastRestartAt < 15000L) {
            toast(L("正在重启系统界面，请稍候再试", "System UI is restarting, please try again later"));
            return;
        }
        sLastRestartAt = now;
        toast(L("正在重启系统界面…", "Restarting System UI…"));
        final long oldTs = prefs.getLong(Config.KEY_HOOK_LOADED_TS, 0);
        new Thread(new Runnable() {
            @Override public void run() {
                int code = -1;
                try {
                    Process p = Runtime.getRuntime().exec(
                            new String[]{"su", "-c", "killall com.android.systemui"});
                    code = p.waitFor();
                } catch (Throwable ignored) {
                }
                if (code != 0) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            toast(L("重启失败，请手动重启系统界面", "Restart failed, please restart System UI manually"));
                        }
                    });
                    return;
                }
                // 等新进程加载模块并上报，最长 30 秒
                boolean loaded = false;
                for (int i = 0; i < 60; i++) {
                    try {
                        Thread.sleep(500L);
                    } catch (InterruptedException e) {
                        break;
                    }
                    if (prefs.getLong(Config.KEY_HOOK_LOADED_TS, 0) > oldTs) {
                        loaded = true;
                        break;
                    }
                }
                final boolean ok = loaded;
                final Boolean safe = ok ? Boolean.FALSE : lspSafeMode();
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (ok) {
                            toast(L("系统界面已重启，模块已加载", "System UI restarted and the module is loaded"));
                        } else if (Boolean.TRUE.equals(safe)) {
                            toast(L("系统界面已重启，但 LSPosed 处于安全模式，模块未加载；请重启手机", "System UI restarted, but LSPosed is in safe mode so the module is not loaded; please restart the phone"));
                        } else {
                            toast(L("系统界面已重启，但未检测到模块加载；请检查 LSPosed 启用状态与作用域", "System UI restarted, but the module was not detected; check that it is enabled in LSPosed and its scope"));
                        }
                        updateStatus();
                    }
                });
            }
        }).start();
    }

    // ───────────────────────────── UI 构件 ─────────────────────────────

    /** 录屏岛开启时，自动给屏幕录制授予通知权限（否则录屏通知被系统拦截，无法上岛）。 */
    private void ensureRecorderNotifyPermission() {
        if (!prefs.getBoolean(Config.KEY_RECORD_ISLAND, false)) return;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    Runtime.getRuntime().exec(new String[]{"su", "-c",
                            "pm grant com.miui.screenrecorder android.permission.POST_NOTIFICATIONS"})
                            .waitFor();
                } catch (Throwable ignored) {
                }
            }
        }).start();
    }

    /** 按当前语言返回文案：第一个参数是中文，第二个是 English。 */
    private static String L(String zh, String enText) {
        return en ? enText : zh;
    }

    /** 语言选择框：选项各用自己的语言书写，选中后保存并重建界面。 */
    private void showLanguagePicker() {
        final String[] langs = {Strings.LANG_ZH, Strings.LANG_EN};
        String[] names = {Strings.langName(Strings.LANG_ZH), Strings.langName(Strings.LANG_EN)};
        new AlertDialog.Builder(this)
                .setTitle(L("语言", "Language"))
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        String picked = langs[which];
                        if (picked.equals(Strings.lang(prefs))) return;
                        Strings.save(prefs, picked);
                        recreate();
                    }
                })
                .show();
    }

    private void toast(String text) {
        if (text == null) return;
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** 版本名统一取自 AndroidManifest（versionName），避免关于页与实际安装版本不一致。 */
    private String appVersionName() {
        try {
            String name = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (name != null && !name.isEmpty()) return name;
        } catch (Throwable ignored) {
        }
        return "v" + appVersionCode();
    }

    private TextView makeText(String text, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    private Drawable pressable(int normalColor, int pressedColor, float radiusPx) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, rounded(pressedColor, radiusPx));
        s.addState(new int[]{}, rounded(normalColor, radiusPx));
        return s;
    }

    /** 卡片外的分组标签：左侧灰色小标题，右侧可选说明。 */
    private void addGroupLabel(LinearLayout parent, String title, String hint) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(18), dp(6), dp(8));
        TextView t = makeText(title, 13, TEXT_MUTED, true);
        row.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (hint != null && !hint.isEmpty()) {
            TextView h = makeText(hint, 12, TEXT_MUTED, false);
            row.addView(h);
        }
        parent.addView(row);
    }

    /** 液态玻璃卡片；关闭液态玻璃时退回纯白圆角卡片。 */
    private LinearLayout addCard(LinearLayout parent) {
        LiquidGlassView card = new LiquidGlassView(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(8), dp(18), dp(8));
        card.setRadius(dp(24));
        parent.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (glassUiOn) {
            glassViews.add(card);
            applyGlassTo(card);
        } else {
            card.setGlassEnabled(false);
            card.setBackground(rounded(CARD, dp(24)));
        }
        return card;
    }

    /** 把当前液态玻璃参数应用到单个容器。 */
    private void applyGlassTo(LiquidGlassView view) {
        view.setGlassEnabled(glassUiOn);
        view.setRefractionHeight(dp(glassHeightDp));
        view.setRefractionAmount(dp(glassAmountDp));
        view.setDispersion(glassDispersionPct / 100f);
        view.setDepthEffect(glassDepth);
    }

    /** 参数变化后同步刷新底部导航栏与已创建的玻璃容器。 */
    private void applyGlassParams() {
        if (bottomNav != null) {
            bottomNav.setGlassEnabled(glassUiOn);
            bottomNav.setRefractionHeight(dp(glassHeightDp));
            bottomNav.setRefractionAmount(dp(glassAmountDp));
            bottomNav.setDispersion(glassDispersionPct / 100f);
            bottomNav.setDepthEffect(glassDepth);
        }
        for (int i = 0; i < glassViews.size(); i++) {
            applyGlassTo(glassViews.get(i));
        }
    }

    private void addSectionTitle(LinearLayout parent, String title, String hint) {
        TextView t = makeText(title, 16, TEXT_PRIMARY, true);
        parent.addView(t);
        if (hint != null && !hint.isEmpty()) {
            TextView h = makeText(hint, 12, TEXT_MUTED, false);
            h.setPadding(0, dp(3), 0, dp(6));
            parent.addView(h);
        }
    }

    private Switch addSwitchRow(LinearLayout parent, String title, String hint,
                                final String key, boolean def, final Runnable onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(makeText(title, 15, TEXT_PRIMARY, true));
        if (hint != null && !hint.isEmpty()) {
            TextView h = makeText(hint, 12, TEXT_SECONDARY, false);
            h.setLineSpacing(dp(2), 1f);
            h.setPadding(0, dp(3), dp(10), 0);
            texts.addView(h);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Switch sw = new Switch(this);
        sw.setChecked(prefs.getBoolean(key, def));
        sw.setShowText(false);
        sw.setThumbTintList(ColorStateList.valueOf(0xFFFFFFFF));
        sw.setTrackTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{ACCENT, TRACK_OFF}));
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                prefs.edit().putBoolean(key, isChecked).apply();
                if (onChange != null) onChange.run();
            }
        });
        row.addView(sw);
        parent.addView(row);
        return sw;
    }

    /** 白底蓝字的次级按钮（液态玻璃开启时为磨砂玻璃材质）。 */
    private TextView makeGlassButton(String text) {
        TextView b = makeText(text, 15, ACCENT, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(15), dp(18), dp(15));
        b.setBackground(glassUiOn ? frostedButton(dp(22)) : pressable(CARD, 0xFFE9ECF1, dp(22)));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** 磨砂玻璃按钮背景：半透明白 + 顶部细高光。 */
    private Drawable frostedButton(float radiusPx) {
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(0xA6FFFFFF);
        normal.setCornerRadius(radiusPx);
        normal.setStroke(Math.max(1, dp(1)), 0x80FFFFFF);
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(0xFFE4E8EF);
        pressed.setCornerRadius(radiusPx);
        pressed.setStroke(Math.max(1, dp(1)), 0x80FFFFFF);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{}, normal);
        return s;
    }

    /** 蓝底白字的主按钮。 */
    /**
     * 「重启系统界面（应用修改）」按钮；主页、字体页、颜色页共用，
     * 点击后的防连点与结果提示都在 restartSystemUi() 里。
     */
    private void addRestartSystemUiButton(LinearLayout parent) {
        TextView restart = makePrimaryButton(L("重启系统界面（应用修改）", "Restart System UI (apply changes)"));
        restart.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v1) { restartSystemUi(); }
        });
        parent.addView(restart, buttonParams());
    }

    private TextView makePrimaryButton(String text) {
        TextView b = makeText(text, 15, 0xFFFFFFFF, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(15), dp(18), dp(15));
        b.setBackground(pressable(ACCENT, 0xFF2A62D8, dp(22)));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        return lp;
    }

    private interface ValueMapper {
        String label(int progress);
        default void save(int progress) {}
        default void commit(int progress) { save(progress); }
    }

    private void addSlider(LinearLayout root, String title, String hint,
                           int max, int initial, final ValueMapper mapper) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(12), 0, dp(2));

        final TextView label = makeText("", 15, TEXT_PRIMARY, true);
        box.addView(label);

        TextView hintView = makeText(hint, 12, TEXT_SECONDARY, false);
        hintView.setPadding(0, dp(2), 0, 0);
        box.addView(hintView);

        final SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(Math.max(0, Math.min(max, initial)));
        bar.setSplitTrack(false);
        bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(TRACK_OFF));
        bar.setThumbTintList(ColorStateList.valueOf(0xFFFFFFFF));
        box.addView(bar);

        final Runnable refresh = new Runnable() {
            @Override public void run() {
                label.setText(title + L("：", ": ") + mapper.label(bar.getProgress()));
            }
        };
        refresh.run();

        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                refresh.run();
                if (fromUser) mapper.save(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                mapper.commit(seekBar.getProgress());
            }
        });

        root.addView(box);
    }
}
