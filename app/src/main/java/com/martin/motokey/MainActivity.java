package com.martin.motokey;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 简单配置界面：三个手势各一个下拉框（动作类型 + 目标应用）。 */
public class MainActivity extends Activity {

    private static final String[] GESTURES = {"short", "long", "double"};
    private static final String[] GESTURE_NAMES = {"短按", "长按", "双击"};
    private static final String[] ACTIONS =
            {"none", "torch", "media:play_pause", "media:next", "media:prev", "app:"};
    private static final String[] ACTION_NAMES =
            {"无操作", "手电筒开关", "媒体 播放/暂停", "媒体 下一首", "媒体 上一首", "启动应用…"};

    private final Spinner[] typeSpinners = new Spinner[3];
    private final Button[] appButtons = new Button[3];
    private final String[] chosenApps = new String[3];
    private JSONObject cfg;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        try {
            cfg = new JSONObject(ConfigStore.read(this));
        } catch (Exception e) {
            cfg = new JSONObject();
        }

        int pad = (int) (getResources().getDisplayMetrics().density * 16);

        // 外层：垂直布局 = 固定标题 + 可滚动内容
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setFitsSystemWindows(true); // 避开状态栏，防止标题被顶栏遮挡

        // 固定标题区（永不滚动、不与内容重叠）
        TextView title = new TextView(this);
        title.setText("MotoKeyMapper — 左侧键自定义");
        title.setTextSize(18);
        title.setPadding(pad, pad, pad, (int) (pad * 0.5));
        outer.addView(title);

        // 可滚动内容区
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, 0, pad, pad);
        scroll.addView(content);
        outer.addView(scroll,
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(outer);

        for (int i = 0; i < 3; i++) {
            final int gi = i;
            TextView lbl = new TextView(this);
            lbl.setText(GESTURE_NAMES[i] + "：");
            lbl.setPadding(0, pad, 0, 4);
            content.addView(lbl);

            Spinner sp = new Spinner(this);
            ArrayAdapter<String> ad = new ArrayAdapter<>(this,
                    android.R.layout.simple_spinner_item, ACTION_NAMES);
            ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            sp.setAdapter(ad);
            typeSpinners[i] = sp;
            content.addView(sp);

            Button appBtn = new Button(this);
            appBtn.setText("选择应用");
            appBtn.setVisibility(View.GONE);
            appBtn.setOnClickListener(v -> pickApp(gi));
            appButtons[i] = appBtn;
            content.addView(appBtn);

            // 载入现有配置
            String cur = cfg.optString(GESTURES[i], "");
            if (cur.startsWith("app:")) {
                sp.setSelection(ACTIONS.length - 1);
                chosenApps[i] = cur.substring(4);
                appBtn.setText("应用: " + appName(chosenApps[i]));
                appBtn.setVisibility(View.VISIBLE);
            } else {
                for (int k = 0; k < ACTIONS.length - 1; k++)
                    if (ACTIONS[k].equals(cur)) { sp.setSelection(k); break; }
            }
            sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                    boolean isApp = pos == ACTIONS.length - 1;
                    appButtons[gi].setVisibility(isApp ? View.VISIBLE : View.GONE);
                    if (!isApp) save();
                }
                @Override public void onNothingSelected(AdapterView<?> p) {}
            });
        }

        TextView hint = new TextView(this);
        hint.setText("\n使用步骤：\n1. 在 LSPosed 中启用本模块，作用域勾选「系统框架(android)」\n2. 重启手机\n3. 返回此 App 配置手势\n\n提示：若按键无反应，用 root 执行一次：\nsu -c \"cp /sdcard/Android/data/com.martin.motokey/files/config.json /data/local/tmp/motokey_config.json && chmod 666 /data/local/tmp/motokey_config.json\"");
        hint.setTextSize(13);
        content.addView(hint);
    }

    /** 列出所有已安装应用（系统 + 用户），系统应用标注「(系统)」 */
    private void pickApp(int gi) {
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> apps = pm.getInstalledApplications(0);
        List<String> names0 = new ArrayList<>(), pkgs0 = new ArrayList<>();
        for (ApplicationInfo ai : apps) {
            String label;
            try {
                label = pm.getApplicationLabel(ai).toString();
            } catch (Exception e) {
                label = ai.packageName;
            }
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0)
                label += " (系统)";
            names0.add(label);
            pkgs0.add(ai.packageName);
        }
        List<Integer> idx = new ArrayList<>();
        for (int j = 0; j < names0.size(); j++) idx.add(j);
        Collections.sort(idx, (a, b2) -> names0.get(a).compareToIgnoreCase(names0.get(b2)));
        final List<String> names = new ArrayList<>();
        final List<String> pkgs = new ArrayList<>();
        for (int j : idx) { names.add(names0.get(j)); pkgs.add(pkgs0.get(j)); }

        android.app.AlertDialog.Builder builder = new android.app.AlertDialog.Builder(this);
        builder.setTitle("选择应用（共 " + names.size() + " 个）");
        // 用自带滚动列表展示全部应用
        android.widget.ListView lv = new android.widget.ListView(this);
        ArrayAdapter<String> la = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, names);
        lv.setAdapter(la);
        lv.setOnItemClickListener((p, v, pos, id) -> {
            chosenApps[gi] = pkgs.get(pos);
            appButtons[gi].setText("应用: " + names.get(pos));
            save();
            android.app.Dialog d = (android.app.Dialog) p.getTag();
            if (d != null) d.dismiss();
        });
        android.app.AlertDialog dlg = builder.setView(lv).create();
        lv.setTag(dlg);
        dlg.show();
    }

    private void save() {
        try {
            JSONObject o = new JSONObject();
            for (int i = 0; i < 3; i++) {
                int pos = typeSpinners[i].getSelectedItemPosition();
                String val = ACTIONS[pos];
                if ("app:".equals(val)) val = "app:" + (chosenApps[i] == null ? "" : chosenApps[i]);
                o.put(GESTURES[i], val);
            }
            ConfigStore.write(this, o.toString());
        } catch (Exception ignored) {}
    }

    private String appName(String pkg) {
        try {
            return getPackageManager().getApplicationLabel(
                    getPackageManager().getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) { return pkg; }
    }
}
