package com.cyril.app;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** 外观设置：液态玻璃 / 旧版静态玻璃。 */
public class CyrGlassSettingsActivity extends Activity {
    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    /** 0.80 - 1.80 映射到 0 - 100。 */
    private static int scaleToProgress(float scale) {
        float v = (scale - CyrLyricsStyle.SCALE_MIN) / (CyrLyricsStyle.SCALE_MAX - CyrLyricsStyle.SCALE_MIN);
        int p = Math.round(v * 100f);
        if (p < 0) p = 0;
        if (p > 100) p = 100;
        return p;
    }

    /** 0 - 100 映射回 0.80 - 1.80，按 1% 取整。 */
    private static float progressToScale(int progress) {
        if (progress < 0) progress = 0;
        if (progress > 100) progress = 100;
        return CyrLyricsStyle.SCALE_MIN + progress / 100f;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF080D18);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(26), dp(22), dp(30));
        scroll.addView(root, new ScrollView.LayoutParams(-1, -2));

        TextView title = new TextView(this);
        title.setText("设置");
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(26);
        title.setTypeface(null, 1);
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView sub = new TextView(this);
        sub.setText("外观、资料库去重与中英文歌手合并。");
        sub.setTextColor(0xFF8FA3BF);
        sub.setTextSize(13);
        sub.setLineSpacing(dp(3), 1f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(10);
        root.addView(sub, subLp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xFF111827);
        cardBg.setCornerRadius(dp(16));
        cardBg.setStroke(dp(1), 0x33FFFFFF);
        card.setBackground(cardBg);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.topMargin = dp(20);
        root.addView(card, cardLp);

        Switch sw = new Switch(this);
        sw.setText("液态玻璃折射材质");
        sw.setTextColor(0xFFFFFFFF);
        sw.setTextSize(16);
        sw.setChecked(CyrGlassPrefs.isLiquid(this));
        sw.setPadding(0, 0, 0, 0);
        card.addView(sw, new LinearLayout.LayoutParams(-1, dp(52)));

        TextView hint = new TextView(this);
        hint.setText("关闭 = 旧版静态玻璃（cyr_glass_button / cyr_glass_tab）\n切换后请返回并重启 App 生效。");
        hint.setTextColor(0xFF7D8CA6);
        hint.setTextSize(12);
        hint.setLineSpacing(dp(2), 1f);
        card.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                CyrGlassPrefs.setLiquid(CyrGlassSettingsActivity.this, isChecked);
                Toast.makeText(CyrGlassSettingsActivity.this,
                        isChecked ? "已开启液态玻璃，重启 App 后生效" : "已恢复旧版静态玻璃，重启 App 后生效",
                        Toast.LENGTH_SHORT).show();
            }
        });

        LinearLayout libCard = new LinearLayout(this);
        libCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable libBg = new GradientDrawable();
        libBg.setColor(0xFF111827);
        libBg.setCornerRadius(dp(16));
        libBg.setStroke(dp(1), 0x33FFFFFF);
        libCard.setBackground(libBg);
        libCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams libLp = new LinearLayout.LayoutParams(-1, -2);
        libLp.topMargin = dp(14);
        root.addView(libCard, libLp);

        TextView libTitle = new TextView(this);
        libTitle.setText("资料库");
        libTitle.setTextColor(0xFFFFFFFF);
        libTitle.setTextSize(17);
        libTitle.setTypeface(null, 1);
        libCard.addView(libTitle, new LinearLayout.LayoutParams(-1, -2));

        Switch dedupe = new Switch(this);
        dedupe.setText("同名文件自动去重");
        dedupe.setTextColor(0xFFFFFFFF);
        dedupe.setTextSize(16);
        dedupe.setChecked(CyrDedupe.isEnabled(this));
        dedupe.setPadding(0, 0, 0, 0);
        libCard.addView(dedupe, new LinearLayout.LayoutParams(-1, dp(52)));

        TextView dedupeHint = new TextView(this);
        dedupeHint.setText("相同文件名只保留音质最好的一条：FLAC > WAV/DSD/APE/ALAC > M4A/AAC > OGG > MP3。只隐藏重复条目，不删除磁盘文件；下次扫描或重启资料库时生效。");
        dedupeHint.setTextColor(0xFF7D8CA6);
        dedupeHint.setTextSize(12);
        dedupeHint.setLineSpacing(dp(2), 1f);
        libCard.addView(dedupeHint, new LinearLayout.LayoutParams(-1, -2));

        dedupe.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                CyrDedupe.setEnabled(CyrGlassSettingsActivity.this, isChecked);
                Toast.makeText(CyrGlassSettingsActivity.this,
                        isChecked ? "已开启同名去重，下次扫描生效" : "已关闭同名去重，下次扫描恢复重复项",
                        Toast.LENGTH_SHORT).show();
            }
        });

        Switch merge = new Switch(this);
        merge.setText("合并中英文歌手名");
        merge.setTextColor(0xFFFFFFFF);
        merge.setTextSize(16);
        merge.setChecked(CyrArtist.isMergeEnabled(this));
        libCard.addView(merge, new LinearLayout.LayoutParams(-1, dp(52)));

        TextView mergeHint = new TextView(this);
        mergeHint.setText("把同一歌手的中文名、英文名、常见艺名归为一组，例如周杰伦 / Jay Chou、邓紫棋 / G.E.M.；关闭后按原始标签分开显示。");
        mergeHint.setTextColor(0xFF7D8CA6);
        mergeHint.setTextSize(12);
        mergeHint.setLineSpacing(dp(2), 1f);
        libCard.addView(mergeHint, new LinearLayout.LayoutParams(-1, -2));

        merge.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                CyrArtist.setMergeEnabled(CyrGlassSettingsActivity.this, isChecked);
                Toast.makeText(CyrGlassSettingsActivity.this,
                        isChecked ? "已开启中英文歌手合并，重新扫描/刷新后生效" : "已关闭歌手合并，重新扫描/刷新后生效",
                        Toast.LENGTH_SHORT).show();
            }
        });

        // ---------------------------------------------------------------- 歌词
        LinearLayout lyrCard = new LinearLayout(this);
        lyrCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable lyrBg = new GradientDrawable();
        lyrBg.setColor(0xFF111827);
        lyrBg.setCornerRadius(dp(16));
        lyrBg.setStroke(dp(1), 0x33FFFFFF);
        lyrCard.setBackground(lyrBg);
        lyrCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lyrLp = new LinearLayout.LayoutParams(-1, -2);
        lyrLp.topMargin = dp(14);
        root.addView(lyrCard, lyrLp);

        TextView lyrTitle = new TextView(this);
        lyrTitle.setText("歌词");
        lyrTitle.setTextColor(0xFFFFFFFF);
        lyrTitle.setTextSize(17);
        lyrTitle.setTypeface(null, 1);
        lyrCard.addView(lyrTitle, new LinearLayout.LayoutParams(-1, -2));

        final TextView lyrScaleValue = new TextView(this);
        lyrScaleValue.setText("字号 " + Math.round(CyrLyricsStyle.scale() * 100) + "%");
        lyrScaleValue.setTextColor(0xFFFFFFFF);
        lyrScaleValue.setTextSize(16);
        LinearLayout.LayoutParams lsvLp = new LinearLayout.LayoutParams(-1, -2);
        lsvLp.topMargin = dp(12);
        lyrCard.addView(lyrScaleValue, lsvLp);

        final SeekBar lyrScale = new SeekBar(this);
        lyrScale.setMax(100);
        lyrScale.setProgress(scaleToProgress(CyrLyricsStyle.scale()));
        lyrCard.addView(lyrScale, new LinearLayout.LayoutParams(-1, dp(38)));
        lyrScale.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float v = progressToScale(progress);
                lyrScaleValue.setText("字号 " + Math.round(v * 100) + "%");
                if (fromUser) CyrLyricsStyle.setScale(CyrGlassSettingsActivity.this, v);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });

        TextView lyrHint = new TextView(this);
        lyrHint.setText("80% - 180%。返回播放页后，歌词会在下一句刷新时套用新字号。");
        lyrHint.setTextColor(0xFF7D8CA6);
        lyrHint.setTextSize(12);
        lyrHint.setLineSpacing(dp(2), 1f);
        lyrCard.addView(lyrHint, new LinearLayout.LayoutParams(-1, -2));

        Switch autoColorSw = new Switch(this);
        autoColorSw.setText("歌词颜色随封面自适应");
        autoColorSw.setTextColor(0xFFFFFFFF);
        autoColorSw.setTextSize(16);
        autoColorSw.setChecked(CyrLyricsStyle.autoColor());
        autoColorSw.setPadding(0, dp(6), 0, 0);
        lyrCard.addView(autoColorSw, new LinearLayout.LayoutParams(-1, dp(52)));
        autoColorSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                CyrLyricsStyle.setAutoColor(CyrGlassSettingsActivity.this, isChecked);
                Toast.makeText(CyrGlassSettingsActivity.this,
                        isChecked ? "已开启：按封面亮度自动调歌词颜色" : "已关闭：使用默认歌词配色",
                        Toast.LENGTH_SHORT).show();
            }
        });

        TextView autoHint = new TextView(this);
        autoHint.setText("封面偏亮时把歌词压深、偏暗时提亮，并保证与背景的对比度——深色封面不会再出现灰歌词糊在封面上看不清。");
        autoHint.setTextColor(0xFF7D8CA6);
        autoHint.setTextSize(12);
        autoHint.setLineSpacing(dp(2), 1f);
        lyrCard.addView(autoHint, new LinearLayout.LayoutParams(-1, -2));

        Button done = new Button(this);
        done.setText("完成");
        done.setTextSize(15);
        done.setAllCaps(false);
        GradientDrawable db = new GradientDrawable();
        db.setColor(0x331E88E5);
        db.setCornerRadius(dp(22));
        db.setStroke(dp(1), 0x66FFFFFF);
        done.setBackground(db);
        done.setTextColor(0xFFFFFFFF);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, dp(46));
        dlp.topMargin = dp(24);
        root.addView(done, dlp);
        done.setOnClickListener(new android.view.View.OnClickListener() {
            @Override public void onClick(android.view.View v) { finish(); }
        });

        setContentView(scroll);
    }
}
