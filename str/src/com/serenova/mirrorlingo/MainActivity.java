package com.serenova.mirrorlingo;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 主界面：权限、引擎、接口配置和启动入口。 */
public class MainActivity extends Activity {

    private static final int REQ_CAPTURE = 101;
    private static final int REQ_NOTIFY = 102;

    private final Handler main = new Handler(Looper.getMainLooper());
    private ExecutorService bg;

    private TextView pillOverlay;
    private TextView pillService;
    private TextView startBtn;
    private TextView startHint;
    private TextView dsResult;
    private TextView offlineStats;
    private TextView engineHint;
    private TextView selfResult;

    private TextView[] engineChips;
    private TextView[] ocrEngineChips = new TextView[3];
    private static final String[] SRC_CODES = {"auto", "en", "zh", "ja", "ko", "fr", "de", "es", "ru"};
    private static final String[] SRC_NAMES = {"自动", "英语", "中文", "日语", "韩语", "法语", "德语", "西班牙语", "俄语"};
    private static final String[] DST_CODES = {"zh", "en", "ja", "ko", "fr", "de", "es", "ru"};
    private static final String[] DST_NAMES = {"中文", "英语", "日语", "韩语", "法语", "德语", "西班牙语", "俄语"};
    private final List<TextView> srcChips = new ArrayList<>();
    private final List<TextView> dstChips = new ArrayList<>();
    private TextView[] ocrChips;
    private Switch swAuto;
    private Switch swInPlace;
    private Switch swComic;
    private Switch swPanel;
    private EditText keyField;
    private EditText modelField;
    private EditText baseField;

    private int dp(float v) { return Ui.dp(this, v); }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        bg = Executors.newSingleThreadExecutor();
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        setContentView(buildUi());
        loadOfflineStats();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshStatus();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (bg != null) bg.shutdownNow();
    }

    // ---------------- 界面 ----------------

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout root = Ui.col(this);
        root.setPadding(dp(20), dp(18), dp(20), dp(36));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(buildHeader());
        root.addView(buildStatusCard(), top(dp(16)));
        root.addView(buildStartCard(), top(dp(14)));
        root.addView(buildEngineCard(), top(dp(20)));
        root.addView(buildPpPacksCard(), top(dp(20)));
        root.addView(buildDsCard(), top(dp(20)));
        root.addView(buildCaptureCard(), top(dp(20)));
        root.addView(buildOfflineCard(), top(dp(20)));
        root.addView(buildHelpCard(), top(dp(20)));

        TextView footer = Ui.tv(this, "镜译 v1.5.0 · 作者 静元子SereNova · AI 合作开发 · 截屏只在本地处理，只有识别出的文字会发给你配置的翻译接口",
                11, 0xFF5B6678, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(24), 0, 0);
        root.addView(footer, top(dp(6)));
        return scroll;
    }

    private LinearLayout.LayoutParams top(int px) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px;
        return lp;
    }

    private View buildHeader() {
        LinearLayout row = Ui.row(this);
        TextView logo = Ui.tv(this, "译", 22, Color.WHITE, true);
        logo.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF4C8DFF, 0xFF1B4FD8});
        bg.setShape(GradientDrawable.OVAL);
        logo.setBackground(bg);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(46), dp(46));
        llp.rightMargin = dp(12);
        row.addView(logo, llp);

        LinearLayout col = Ui.col(this);
        TextView title = Ui.tv(this, "镜译", 24, Ui.TEXT, true);
        col.addView(title);
        TextView sub = Ui.tv(this, "屏幕 / 漫画实时翻译 · DeepSeek + 离线建议", 12, Ui.DIM, false);
        sub.setPadding(0, dp(3), 0, 0);
        col.addView(sub);
        row.addView(col);
        return row;
    }

    private View buildStatusCard() {
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.row(this);
        pillOverlay = Ui.pill(this, "悬浮窗", Ui.WARN, false);
        pillService = Ui.pill(this, "服务", Ui.WARN, false);
        row.addView(pillOverlay);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.leftMargin = dp(8);
        row.addView(pillService, lp1);

        View flex = new View(this);
        row.addView(flex, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView open = Ui.tv(this, "悬浮窗权限 ›", 12, Ui.DIM, false);
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception ignored) {}
            }
        });
        row.addView(open);
        card.addView(row);

        TextView hint = Ui.tv(this, "首次使用：允许「显示在其他应用上层」→ 点开始 → 系统弹窗里允许截屏。", 12, Ui.DIM, false);
        hint.setPadding(0, dp(10), 0, 0);
        hint.setLineSpacing(dp(2), 1f);
        card.addView(hint);
        return card;
    }

    private View buildStartCard() {
        LinearLayout card = Ui.col(this);
        GradientDrawable g = Ui.gradient(0xFF24458E, 0xFF111C3A, dp(22));
        g.setStroke(1, 0xFF3D5BA8);
        card.setBackground(g);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));

        TextView title = Ui.tv(this, "开始屏幕翻译", 18, Color.WHITE, true);
        card.addView(title);

        startHint = Ui.tv(this, "授权一次截屏后会出现悬浮气泡：点一下翻译当前屏幕，长按打开菜单。", 12, 0xFFB9C7E6, false);
        startHint.setPadding(0, dp(8), 0, 0);
        startHint.setLineSpacing(dp(2), 1f);
        card.addView(startHint);

        startBtn = Ui.button(this, "开始悬浮翻译", 0xFFFFFFFF, 0xFF16306B);
        startBtn.setTextSize(15);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        blp.topMargin = dp(16);
        card.addView(startBtn, blp);
        startBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onStartStopClicked(); }
        });

        TextView tip = Ui.tv(this, "识别时会自动排除气泡和译文区域，不会把自己的译文再识别一遍。", 11, 0xFF7E8FB5, false);
        tip.setPadding(0, dp(10), 0, 0);
        card.addView(tip);
        return card;
    }

    private View buildEngineCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.sectionTitle(this, "翻译引擎"));
        TextView desc = Ui.tv(this, "DeepSeek 质量最好；离线用内置词典做逐词建议，断网也能用。", 12, Ui.DIM, false);
        desc.setPadding(0, dp(6), 0, dp(10));
        card.addView(desc);

        LinearLayout engines = Ui.row(this);
        engineChips = new TextView[3];
        String[] labels = {"DeepSeek", "离线", "自动"};
        String[] values = {Prefs.ENGINE_DS, Prefs.ENGINE_OFFLINE, Prefs.ENGINE_AUTO};
        for (int i = 0; i < 3; i++) {
            final String value = values[i];
            TextView chip = Ui.chip(this, labels[i]);
            chip.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            if (i > 0) lp.leftMargin = dp(8);
            engines.addView(chip, lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Prefs.engine(MainActivity.this, value);
                    refreshStatus();
                }
            });
            engineChips[i] = chip;
        }
        card.addView(engines);

        addLangRow(card, "源语言", SRC_CODES, SRC_NAMES, true);
        addLangRow(card, "目标语言", DST_CODES, DST_NAMES, false);

        engineHint = Ui.tv(this, "", 11, Ui.DIM, false);
        engineHint.setPadding(0, dp(10), 0, 0);
        card.addView(engineHint);
        return card;
    }

    private void addLangRow(LinearLayout card, String title, final String[] codes,
                            String[] names, final boolean isSrc) {
        TextView label = Ui.tv(this, title, 12, Ui.DIM, true);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(12);
        card.addView(label, llp);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = Ui.row(this);
        row.setPadding(0, dp(8), 0, 0);
        final List<TextView> target = isSrc ? srcChips : dstChips;
        target.clear();
        for (int i = 0; i < codes.length; i++) {
            final String code = codes[i];
            TextView chip = Ui.chip(this, names[i]);
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
            if (i > 0) lp.leftMargin = dp(8);
            row.addView(chip, lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isSrc) Prefs.srcLang(MainActivity.this, code);
                    else Prefs.dstLang(MainActivity.this, code);
                    refreshStatus();
                }
            });
            target.add(chip);
        }
        hs.addView(row);
        card.addView(hs);
    }

    private View buildPpPacksCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.tv(this, "PP-OCR 语言包", 12, Ui.DIM, true));
        TextView hint = Ui.tv(this, "中英文已内置；其它语言按需下载识别模型，下载后自动使用", 11, Ui.DIM, false);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(6);
        card.addView(hint, hp);
        for (final PpOcr.Pack p : PpOcr.packs().values()) {
            if (p.bundled) continue;
            LinearLayout row = Ui.row(this);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.topMargin = dp(10);
            TextView name = Ui.tv(this, p.label + " · " + p.sizeMb + "MB", 13, Ui.TEXT, true);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            final TextView status = Ui.tv(this, PpOcr.hasPack(this, p.code) ? "已安装" : "未安装",
                    11, PpOcr.hasPack(this, p.code) ? Ui.GREEN : Ui.DIM, false);
            row.addView(status);
            final TextView btn = Ui.chip(this, PpOcr.hasPack(this, p.code) ? "已装" : "下载");
            btn.setPadding(dp(12), dp(6), dp(12), dp(6));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
            bp.leftMargin = dp(8);
            row.addView(btn, bp);
            card.addView(row, rp);
            final TextView fstatus = status;
            final TextView fbtn = btn;
            btn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (PpOcr.hasPack(MainActivity.this, p.code)) {
                        Toast.makeText(MainActivity.this, "「" + p.label + "」已安装", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    fbtn.setEnabled(false);
                    fbtn.setText("下载中");
                    fstatus.setText("准备中");
                    new Thread(new Runnable() {
                        @Override public void run() {
                            PpOcr.download(MainActivity.this, p.code, new PpOcr.DownloadListener() {
                                @Override public void progress(final int percent, final boolean done, final String error) {
                                    runOnUiThread(new Runnable() {
                                        @Override public void run() {
                                            if (!done) {
                                                fstatus.setText(percent + "%");
                                                return;
                                            }
                                            fbtn.setEnabled(true);
                                            if (error == null && PpOcr.hasPack(MainActivity.this, p.code)) {
                                                fbtn.setText("已装");
                                                fstatus.setText("已安装");
                                                Toast.makeText(MainActivity.this, "「" + p.label + "」下载完成", Toast.LENGTH_SHORT).show();
                                            } else {
                                                fbtn.setText("重试");
                                                fstatus.setText("失败");
                                                Toast.makeText(MainActivity.this, "下载失败：" + error, Toast.LENGTH_LONG).show();
                                            }
                                        }
                                    });
                                }
                            });
                        }
                    }).start();
                }
            });
        }
        return card;
    }

    private View buildDsCard() {
        LinearLayout card = Ui.card(this);
        LinearLayout head = Ui.row(this);
        head.addView(Ui.sectionTitle(this, "DEEPSEEK 接口"));
        View flex = new View(this);
        head.addView(flex, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView link = Ui.tv(this, "获取 Key", 12, Ui.ACCENT, false);
        link.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://platform.deepseek.com/api_keys")));
                } catch (Exception ignored) {}
            }
        });
        head.addView(link);
        card.addView(head);

        card.addView(labelTop("API Key"));
        keyField = Ui.field(this, "sk-...");
        // 不用密码输入类型：部分系统（如 vivo）检测到密码框会强制停止屏幕共享
        keyField.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_NORMAL);
        keyField.setText(Prefs.key(this));
        card.addView(keyField, top(dp(6)));

        card.addView(labelTop("模型"));
        modelField = Ui.field(this, "deepseek-chat");
        modelField.setText(Prefs.model(this));
        card.addView(modelField, top(dp(6)));
        LinearLayout modelRow = Ui.row(this);
        String[] modelPresets = {"deepseek-chat", "deepseek-reasoner"};
        for (int i = 0; i < modelPresets.length; i++) {
            final String m = modelPresets[i];
            TextView chip = Ui.chip(this, m.equals("deepseek-chat") ? "chat（快）" : "reasoner（强）");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            if (i > 0) lp.leftMargin = dp(8);
            lp.topMargin = dp(8);
            chip.setGravity(Gravity.CENTER);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    modelField.setText(m);
                    Prefs.model(MainActivity.this, m);
                    Toast.makeText(MainActivity.this, "模型已切到 " + m, Toast.LENGTH_SHORT).show();
                }
            });
            modelRow.addView(chip, lp);
        }
        card.addView(modelRow);

        card.addView(labelTop("接口地址"));
        baseField = Ui.field(this, "https://api.deepseek.com/chat/completions");
        baseField.setText(Prefs.base(this));
        card.addView(baseField, top(dp(6)));

        LinearLayout row = Ui.row(this);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        rlp.topMargin = dp(12);
        TextView test = Ui.button(this, "保存并测试", Ui.CARD2, Ui.TEXT);
        test.setBackground(Ui.bg(Ui.CARD2, dp(12), 0xFF33405A, 1));
        row.addView(test, new LinearLayout.LayoutParams(dp(120), dp(44)));
        dsResult = Ui.tv(this, "", 11, Ui.DIM, false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dlp.leftMargin = dp(12);
        row.addView(dsResult, dlp);
        card.addView(row, rlp);

        test.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveAndTest(); }
        });

        TextView note = Ui.tv(this, "Key 只保存在本机；译文请求走你填的接口地址，不会上传截图。", 11, 0xFF6B7688, false);
        note.setPadding(0, dp(8), 0, 0);
        card.addView(note);
        return card;
    }

    private View buildCaptureCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.sectionTitle(this, "捕捉与显示"));

        swAuto = new Switch(this);
        addSwitchRow(card, swAuto, "自动扫描",
                "画面变化时自动重新识别，适合看文档和长列表（更耗电）");
        swAuto.setChecked(Prefs.autoScan(this));
        swAuto.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.autoScan(MainActivity.this, checked);
            }
        });

        card.addView(Ui.divider(this));

        swInPlace = new Switch(this);
        addSwitchRow(card, swInPlace, "原位覆盖",
                "把译文直接画在原文位置；关闭后只在底部面板显示");
        swInPlace.setChecked(Prefs.inPlace(this));
        swInPlace.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.inPlace(MainActivity.this, checked);
            }
        });

        card.addView(Ui.divider(this));

        swComic = new Switch(this);
        addSwitchRow(card, swComic, "漫画模式",
                "把同一气泡/段落里的几行合并成一段翻译，再整块排版（漫画、对话推荐开）");
        swComic.setChecked(Prefs.comicMode(this));
        swComic.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.comicMode(MainActivity.this, checked);
            }
        });

        card.addView(Ui.divider(this));
        swPanel = new Switch(this);
        addSwitchRow(card, swPanel, "底部结果面板",
                "关闭时只用原位译文，不再弹出「原文/译文」列表（默认关）");
        swPanel.setChecked(Prefs.showPanel(this));
        swPanel.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                Prefs.showPanel(MainActivity.this, checked);
            }
        });

        card.addView(Ui.divider(this));
        TextView t = Ui.tv(this, "识别语言", 13, Ui.TEXT, true);
        card.addView(t);
        LinearLayout row = Ui.row(this);
        ocrChips = new TextView[3];
        String[] ol = {"自动", "英文", "中文"};
        String[] ov = {"auto", "eng", "chi"};
        for (int i = 0; i < 3; i++) {
            final String value = ov[i];
            TextView chip = Ui.chip(this, ol[i]);
            chip.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
            if (i > 0) lp.leftMargin = dp(8);
            row.addView(chip, lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Prefs.ocrLang(MainActivity.this, value);
                    refreshStatus();
                }
            });
            ocrChips[i] = chip;
        }
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(10);
        card.addView(row, rlp);

        card.addView(Ui.divider(this));
        card.addView(Ui.tv(this, "识别引擎", 12, Ui.DIM, true));
        LinearLayout engineRow = Ui.row(this);
        String[] engineNames = {"自动", "PP-OCR", "Tesseract", "竖排"};
        String[] engineVals = {"auto", "ppocr", "tess", "vert"};
        ocrEngineChips = new TextView[4];
        for (int i = 0; i < engineNames.length; i++) {
            final String value = engineVals[i];
            TextView chip = Ui.chip(this, engineNames[i]);
            chip.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1f);
            if (i > 0) lp.leftMargin = dp(8);
            lp.topMargin = dp(8);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Prefs.ocrEngine(MainActivity.this, value);
                    refreshStatus();
                }
            });
            engineRow.addView(chip, lp);
            ocrEngineChips[i] = chip;
        }
        card.addView(engineRow);
        return card;
    }

    private void addSwitchRow(LinearLayout card, Switch sw, String title, String desc) {
        LinearLayout row = Ui.row(this);
        LinearLayout col = Ui.col(this);
        col.addView(Ui.tv(this, title, 14, Ui.TEXT, true));
        TextView d = Ui.tv(this, desc, 11, Ui.DIM, false);
        d.setPadding(0, dp(3), dp(8), dp(0));
        d.setLineSpacing(dp(1), 1f);
        col.addView(d);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Ui.setSwitchLook(sw);
        row.addView(sw);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        card.addView(row, lp);
    }

    private View buildOfflineCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.sectionTitle(this, "离线建议翻译"));
        offlineStats = Ui.tv(this, "正在读取内置词典…", 13, Ui.TEXT, false);
        offlineStats.setPadding(0, dp(8), 0, 0);
        card.addView(offlineStats);
        TextView note = Ui.tv(this,
                "离线引擎用内置英汉 / 汉英词典做逐词、短语对照，不联网、不耗额度。"
                        + "它给的是「建议译文」，长句语序不会很顺；需要通顺整句时请切到 DeepSeek。",
                12, Ui.DIM, false);
        note.setPadding(0, dp(8), 0, 0);
        note.setLineSpacing(dp(2), 1f);
        card.addView(note);
        return card;
    }

    private View buildHelpCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.sectionTitle(this, "使用说明"));
        String[] steps = {
                "1. 填好 DeepSeek API Key（或在引擎里选「离线」直接用）。",
                "2. 点「开始悬浮翻译」，系统弹窗里允许截屏。",
                "3. 按 Home 回桌面，打开要翻译的页面/App。",
                "4. 点悬浮的「译」气泡：OCR 当前屏幕 → 翻译 → 原位显示。",
                "5. 长按气泡：自动扫描、原位覆盖、打开设置、关闭。",
                "6. 自动扫描只在画面变化时重新识别，静止页面不会反复请求。"
        };
        for (String s : steps) {
            TextView t = Ui.tv(this, s, 12, 0xFFB4BFD0, false);
            t.setLineSpacing(dp(3), 1f);
            t.setPadding(0, dp(7), 0, 0);
            card.addView(t);
        }
        TextView export = Ui.tv(this, "遇到问题？导出诊断日志", 12, Ui.ACCENT, true);
        export.setPadding(0, dp(14), 0, dp(2));
        export.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exportLogs(); }
        });
        card.addView(export);

        TextView self = Ui.tv(this, "运行 OCR 自检（离线，不用截屏）", 12, Ui.ACCENT, true);
        self.setPadding(0, dp(12), 0, dp(2));
        self.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { runSelfTest(); }
        });
        card.addView(self);

        selfResult = Ui.tv(this, "", 11, Ui.DIM, false);
        selfResult.setPadding(0, dp(6), 0, dp(2));
        selfResult.setLineSpacing(dp(2), 1f);
        card.addView(selfResult);
        return card;
    }

    /** 在本地画一张图跑 OCR，用来验证 Tesseract 在当前设备上是否可用。 */
    private void runSelfTest() {
        if (selfResult == null) return;
        selfResult.setTextColor(Ui.DIM);
        selfResult.setText("自检中，请稍候…（约 3–10 秒）");
        Logx.i("selftest", "用户点击自检");
        bg.execute(new Runnable() {
            @Override public void run() {
                final StringBuilder sb = new StringBuilder();
                try {
                    Bitmap bmp = makeSampleBitmap();
                    Logx.i("selftest", "样张 " + bmp.getWidth() + "x" + bmp.getHeight());
                    Ocr ocr = new Ocr(MainActivity.this);
                    String[] langs = {"eng", "chi_sim+eng"};
                    for (String lang : langs) {
                        List<Ocr.Line> lines = ocr.recognize(bmp, lang);
                        sb.append(lang).append("：识别 ").append(lines.size()).append(" 行\n");
                        for (int i = 0; i < Math.min(2, lines.size()); i++) {
                            sb.append("  ").append(TextUtil.truncate(lines.get(i).text, 40)).append('\n');
                        }
                    }
                    ocr.close();
                    bmp.recycle();
                    Logx.i("selftest", "完成");
                } catch (Throwable t) {
                    Logx.e("selftest", "失败", t);
                    sb.append("失败：").append(t.getClass().getSimpleName())
                            .append(' ').append(t.getMessage()).append('\n');
                }
                final String text = sb.length() == 0 ? "没有输出" : sb.toString();
                main.post(new Runnable() {
                    @Override public void run() {
                        if (selfResult != null) {
                            selfResult.setText(text);
                            selfResult.setTextColor(text.startsWith("失败") ? Ui.RED : Ui.GREEN);
                        }
                    }
                });
            }
        });
    }

    private Bitmap makeSampleBitmap() {
        Bitmap b = Bitmap.createBitmap(900, 420, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF10151F);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFF2F6FF);
        p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        p.setTextSize(34);
        c.drawText("Settings", 40, 70, p);
        c.drawText("Screen translation is ready.", 40, 130, p);
        c.drawText("Battery 87%   Wi-Fi   Notifications", 40, 190, p);
        p.setTextSize(40);
        c.drawText("屏幕 设置 翻译 电池", 40, 270, p);
        p.setTextSize(30);
        c.drawText("Open the app and tap the bubble.", 40, 340, p);
        return b;
    }

    private void exportLogs() {
        Toast.makeText(this, "正在导出…", Toast.LENGTH_SHORT).show();
        bg.execute(new Runnable() {
            @Override public void run() {
                String msg;
                try {
                    String name = Logx.export(MainActivity.this);
                    msg = "已导出到 下载/" + name;
                } catch (Exception e) {
                    msg = "导出失败：" + e.getMessage();
                    Logx.e("export", "导出日志失败", e);
                }
                final String m = msg;
                main.post(new Runnable() {
                    @Override public void run() {
                        Toast.makeText(MainActivity.this, m, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private TextView labelTop(String s) {
        TextView t = Ui.tv(this, s, 11, 0xFF7E8A9E, true);
        t.setLetterSpacing(0.05f);
        t.setPadding(0, dp(14), 0, 0);
        return t;
    }

    // ---------------- 状态 ----------------

    private void refreshStatus() {
        boolean overlayOk = Settings.canDrawOverlays(this);
        boolean running = TranslateService.isRunning();
        if (overlayOk) {
            pillOverlay.setText("悬浮窗 已允许");
            pillOverlay.setTextColor(Ui.GREEN);
            pillOverlay.setBackground(Ui.bg(0x1A2ED3A0, dp(30), Ui.GREEN, 1));
        } else {
            pillOverlay.setText("悬浮窗 未允许");
            pillOverlay.setTextColor(Ui.WARN);
            pillOverlay.setBackground(Ui.bg(0x1AFFB020, dp(30), Ui.WARN, 1));
        }
        if (running) {
            pillService.setText("服务 运行中");
            pillService.setTextColor(Ui.GREEN);
            pillService.setBackground(Ui.bg(0x1A2ED3A0, dp(30), Ui.GREEN, 1));
            startBtn.setText("停止屏幕翻译");
            startBtn.setTextColor(0xFFFFD5D5);
            startBtn.setBackground(Ui.bg(0xFF3A2430, dp(14), 0xFF7A3B48, 1));
            startHint.setText("正在运行。回到桌面点「译」气泡即可翻译；长按气泡有更多选项。");
        } else {
            pillService.setText("服务 未运行");
            pillService.setTextColor(Ui.DIM);
            pillService.setBackground(Ui.bg(0x00000000, dp(30), 0xFF3A4457, 1));
            startBtn.setText("开始悬浮翻译");
            startBtn.setTextColor(0xFF16306B);
            startBtn.setBackground(Ui.bg(Color.WHITE, dp(14)));
            startHint.setText("授权一次截屏后会出现悬浮气泡：点一下翻译当前屏幕，长按打开菜单。");
        }

        String engine = Prefs.engine(this);
        for (int i = 0; i < 3; i++) {
            String v = i == 0 ? Prefs.ENGINE_DS : i == 1 ? Prefs.ENGINE_OFFLINE : Prefs.ENGINE_AUTO;
            int accent = i == 1 ? Ui.GREEN : Ui.ACCENT;
            Ui.setChipSelected(engineChips[i], engine.equals(v), accent);
        }
        String src = Prefs.srcLang(this);
        for (int i = 0; i < srcChips.size() && i < SRC_CODES.length; i++) {
            Ui.setChipSelected(srcChips.get(i), SRC_CODES[i].equals(src), Ui.ACCENT);
        }
        String dst = Prefs.dstLang(this);
        for (int i = 0; i < dstChips.size() && i < DST_CODES.length; i++) {
            Ui.setChipSelected(dstChips.get(i), DST_CODES[i].equals(dst), Ui.ACCENT);
        }
        String ocrLang = Prefs.ocrLang(this);
        for (int i = 0; i < 3; i++) {
            String v = i == 0 ? "auto" : i == 1 ? "eng" : "chi";
            Ui.setChipSelected(ocrChips[i], ocrLang.equals(v), Ui.ACCENT);
        }
        if (swAuto != null) swAuto.setChecked(Prefs.autoScan(this));
        if (swInPlace != null) swInPlace.setChecked(Prefs.inPlace(this));
        if (swComic != null) swComic.setChecked(Prefs.comicMode(this));
        if (swPanel != null) swPanel.setChecked(Prefs.showPanel(this));
        String eng = Prefs.ocrEngine(this);
        String[] engineVals = {"auto", "ppocr", "tess", "vert"};
        for (int i = 0; i < ocrEngineChips.length; i++) {
            if (ocrEngineChips[i] != null) Ui.setChipSelected(ocrEngineChips[i], engineVals[i].equals(eng), Ui.ACCENT);
        }

        boolean hasKey = !Prefs.key(this).isEmpty();
        if (Prefs.ENGINE_OFFLINE.equals(engine)) {
            engineHint.setText("当前固定使用离线建议，不需要 API Key。");
        } else if (!hasKey) {
            engineHint.setText("还没填 API Key：DeepSeek 会失败，自动模式会自动落到离线建议。");
        } else {
            engineHint.setText("当前引擎：" + ("ds".equals(engine) ? "DeepSeek"
                    : "auto".equals(engine) ? "自动（DeepSeek 优先，失败转离线）" : "离线建议"));
        }
    }

    private void loadOfflineStats() {
        bg.execute(new Runnable() {
            @Override public void run() {
                try {
                    Offline.load(MainActivity.this);
                    final int en = Offline.enSize();
                    final int zh = Offline.zhSize();
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (offlineStats != null) {
                                offlineStats.setText(String.format(java.util.Locale.CHINA,
                                        "已内置 %d 条英→中词条 · %d 条中→英词条", en, zh));
                            }
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (offlineStats != null) {
                                offlineStats.setText("离线词典加载失败：" + e.getMessage());
                                offlineStats.setTextColor(Ui.RED);
                            }
                        }
                    });
                }
            }
        });
    }

    // ---------------- 启动流程 ----------------

    private void onStartStopClicked() {
        if (TranslateService.isRunning()) {
            startService(new Intent(this, TranslateService.class)
                    .setAction(TranslateService.ACTION_STOP));
            main.postDelayed(new Runnable() {
                @Override public void run() { refreshStatus(); }
            }, 400);
            Toast.makeText(this, "已停止屏幕翻译", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请先允许「显示在其他应用上层」", Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {}
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
        }
        MediaProjectionManager mpm =
                (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        if (mpm == null) {
            Toast.makeText(this, "设备不支持屏幕捕获", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
        } catch (Exception e) {
            Toast.makeText(this, "无法发起截屏授权：" + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_CAPTURE) return;
        if (resultCode != RESULT_OK || data == null) {
            Toast.makeText(this, "没有获得截屏授权，无法开始翻译", Toast.LENGTH_LONG).show();
            return;
        }
        Intent svc = new Intent(this, TranslateService.class)
                .setAction(TranslateService.ACTION_START)
                .putExtra(TranslateService.EXTRA_CODE, resultCode)
                .putExtra(TranslateService.EXTRA_DATA, data);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
            else startService(svc);
        } catch (Exception e) {
            Toast.makeText(this, "启动服务失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, "已开启，按 Home 回桌面使用悬浮气泡", Toast.LENGTH_LONG).show();
        main.postDelayed(new Runnable() {
            @Override public void run() { refreshStatus(); }
        }, 800);
    }

    private void saveAndTest() {
        Prefs.key(this, keyField.getText().toString());
        Prefs.model(this, modelField.getText().toString());
        Prefs.base(this, baseField.getText().toString());
        keyField.setText(Prefs.key(this));
        modelField.setText(Prefs.model(this));
        baseField.setText(Prefs.base(this));
        if (Prefs.key(this).isEmpty()) {
            dsResult.setText("先填 API Key");
            dsResult.setTextColor(Ui.WARN);
            return;
        }
        dsResult.setText("测试中…");
        dsResult.setTextColor(Ui.DIM);
        bg.execute(new Runnable() {
            @Override public void run() {
                final DeepSeek.Result r = DeepSeek.ping(MainActivity.this);
                main.post(new Runnable() {
                    @Override public void run() {
                        if (r.ok && !r.lines.isEmpty()) {
                            dsResult.setText("连接正常：" + TextUtil.truncate(r.lines.get(0), 24));
                            dsResult.setTextColor(Ui.GREEN);
                        } else {
                            dsResult.setText(r.error == null ? "连接失败" : r.error);
                            dsResult.setTextColor(Ui.RED);
                        }
                        refreshStatus();
                    }
                });
            }
        });
    }

}
