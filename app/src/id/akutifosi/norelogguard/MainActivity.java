package id.akutifosi.norelogguard;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    private static final String MODULE_DIR = "/data/adb/modules/no_relog_guard";
    private static final String APPS_FILE = MODULE_DIR + "/apps.txt";
    private static final Pattern PKG_PATTERN = Pattern.compile("[a-zA-Z0-9_.]+");

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<AppItem> allApps = new ArrayList<>();
    private final List<AppItem> shownApps = new ArrayList<>();
    private final Set<String> protectedPkgs = new HashSet<>();

    private TextView statusView;
    private AppAdapter adapter;
    private boolean rootGranted = false;
    private boolean moduleInstalled = false;
    private String filter = "";

    private static class AppItem {
        final String label;
        final String pkg;
        AppItem(String label, String pkg) {
            this.label = label;
            this.pkg = pkg;
        }
    }

    private static class SuResult {
        final int code;
        final String out;
        SuResult(int code, String out) {
            this.code = code;
            this.out = out;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("NoRelog Guard");
        title.setTextSize(24);
        title.setTextColor(Color.BLACK);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Pilih app yang mau dilindungi biar nggak ke-kill di background.");
        subtitle.setTextSize(14);
        root.addView(subtitle);

        statusView = new TextView(this);
        statusView.setText("Ngecek root + module...");
        statusView.setTextSize(14);
        statusView.setPadding(0, dp(10), 0, dp(10));
        root.addView(statusView);

        EditText search = new EditText(this);
        search.setHint("Cari app...");
        search.setSingleLine(true);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                filter = s.toString().trim().toLowerCase(Locale.ROOT);
                applyFilter();
            }
        });
        root.addView(search);

        ListView list = new ListView(this);
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        loadApps();
        refreshState();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(intent, 0);
        Map<String, AppItem> byPkg = new LinkedHashMap<>();
        for (ResolveInfo info : infos) {
            if (info.activityInfo == null) continue;
            String pkg = info.activityInfo.packageName;
            if (pkg == null || pkg.equals(getPackageName())) continue;
            if (!PKG_PATTERN.matcher(pkg).matches()) continue;
            if (byPkg.containsKey(pkg)) continue;
            CharSequence label = info.loadLabel(pm);
            byPkg.put(pkg, new AppItem(label == null ? pkg : label.toString(), pkg));
        }
        allApps.clear();
        allApps.addAll(byPkg.values());
        Collections.sort(allApps, new Comparator<AppItem>() {
            @Override public int compare(AppItem a, AppItem b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        applyFilter();
    }

    private void applyFilter() {
        shownApps.clear();
        for (AppItem app : allApps) {
            if (filter.isEmpty()
                    || app.label.toLowerCase(Locale.ROOT).contains(filter)
                    || app.pkg.toLowerCase(Locale.ROOT).contains(filter)) {
                shownApps.add(app);
            }
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private SuResult runSu(String command) {
        try {
            Process p = new ProcessBuilder("su", "-c", command)
                    .redirectErrorStream(true)
                    .start();
            StringBuilder sb = new StringBuilder();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(p.getInputStream()));
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            int code = p.waitFor();
            return new SuResult(code, sb.toString());
        } catch (Exception e) {
            return new SuResult(-1, String.valueOf(e));
        }
    }

    private void refreshState() {
        executor.execute(new Runnable() {
            @Override public void run() {
                SuResult id = runSu("id");
                final boolean root = id.code == 0 && id.out.contains("uid=0");
                boolean module = false;
                final Set<String> found = new HashSet<>();
                if (root) {
                    SuResult test = runSu("[ -d '" + MODULE_DIR + "' ] && echo yes || echo no");
                    module = test.out.contains("yes");
                    if (module) {
                        SuResult cat = runSu("cat '" + APPS_FILE + "' 2>/dev/null");
                        for (String raw : cat.out.split("\n")) {
                            String pkg = raw.trim();
                            if (pkg.isEmpty() || pkg.startsWith("#")) continue;
                            if (PKG_PATTERN.matcher(pkg).matches()) found.add(pkg);
                        }
                    }
                }
                final boolean moduleFinal = module;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        rootGranted = root;
                        moduleInstalled = moduleFinal;
                        protectedPkgs.clear();
                        protectedPkgs.addAll(found);
                        updateStatus();
                        adapter.notifyDataSetChanged();
                    }
                });
            }
        });
    }

    private void updateStatus() {
        if (!rootGranted) {
            statusView.setText("Root nggak dikasih bro. Buka ZephyrSU, kasih izin root "
                    + "buat NoRelog Guard, terus buka lagi app ini.");
            statusView.setTextColor(Color.rgb(183, 28, 28));
        } else if (!moduleInstalled) {
            statusView.setText("Root OK, tapi module NoRelog Guard belum keinstall. "
                    + "Flash zip module-nya di ZephyrSU terus reboot dulu ya.");
            statusView.setTextColor(Color.rgb(230, 81, 0));
        } else {
            statusView.setText("Root OK, module keinstall. "
                    + protectedPkgs.size() + " app lagi dilindungi.");
            statusView.setTextColor(Color.rgb(27, 94, 32));
        }
    }

    private void onToggle(final AppItem app, final boolean enable) {
        if (!PKG_PATTERN.matcher(app.pkg).matches()) return;
        if (!rootGranted) {
            toast("Root belum dikasih bro, toggle-nya nggak bisa jalan.");
            adapter.notifyDataSetChanged();
            return;
        }
        if (!moduleInstalled) {
            toast("Module-nya belum keinstall, flash zip-nya dulu ya.");
            adapter.notifyDataSetChanged();
            return;
        }
        // Optimistic update, reverted on failure
        if (enable) protectedPkgs.add(app.pkg);
        else protectedPkgs.remove(app.pkg);
        updateStatus();
        adapter.notifyDataSetChanged();

        final Set<String> snapshot = new HashSet<>(protectedPkgs);
        executor.execute(new Runnable() {
            @Override public void run() {
                boolean ok = writeAppsFile(snapshot);
                if (ok) applyExemptions(app.pkg, enable);
                final boolean okFinal = ok;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (okFinal) {
                            toast(enable
                                    ? app.label + " sekarang dilindungi."
                                    : app.label + " udah nggak dilindungi.");
                        } else {
                            if (enable) protectedPkgs.remove(app.pkg);
                            else protectedPkgs.add(app.pkg);
                            updateStatus();
                            adapter.notifyDataSetChanged();
                            toast("Gagal nulis apps.txt bro, coba lagi.");
                        }
                    }
                });
            }
        });
    }

    private boolean writeAppsFile(Set<String> pkgs) {
        List<String> sorted = new ArrayList<>(pkgs);
        Collections.sort(sorted);
        StringBuilder cmd = new StringBuilder();
        cmd.append("mkdir -p '").append(MODULE_DIR).append("' && ");
        if (sorted.isEmpty()) {
            cmd.append(": > '").append(APPS_FILE).append(".tmp'");
        } else {
            cmd.append("printf '%s\\n'");
            for (String pkg : sorted) {
                if (!PKG_PATTERN.matcher(pkg).matches()) continue;
                cmd.append(" '").append(pkg).append("'");
            }
            cmd.append(" > '").append(APPS_FILE).append(".tmp'");
        }
        cmd.append(" && mv '").append(APPS_FILE).append(".tmp' '")
           .append(APPS_FILE).append("'")
           .append(" && chmod 644 '").append(APPS_FILE).append("'");
        return runSu(cmd.toString()).code == 0;
    }

    private void applyExemptions(String pkg, boolean enable) {
        if (!PKG_PATTERN.matcher(pkg).matches()) return;
        if (enable) {
            runSu("cmd appops set '" + pkg + "' RUN_IN_BACKGROUND allow; "
                    + "cmd appops set '" + pkg + "' RUN_ANY_IN_BACKGROUND allow; "
                    + "am set-standby-bucket '" + pkg + "' active; "
                    + "dumpsys deviceidle whitelist '+" + pkg + "'");
        } else {
            runSu("dumpsys deviceidle whitelist '-" + pkg + "'");
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return shownApps.size(); }
        @Override public Object getItem(int position) { return shownApps.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row;
            TextView texts;
            Switch toggle;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
                texts = (TextView) row.getChildAt(0);
                toggle = (Switch) row.getChildAt(1);
            } else {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                int p = dp(10);
                row.setPadding(p, p, p, p);
                texts = new TextView(MainActivity.this);
                texts.setTextSize(15);
                row.addView(texts, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                toggle = new Switch(MainActivity.this);
                row.addView(toggle);
            }
            final AppItem app = shownApps.get(position);
            texts.setText(app.label + "\n" + app.pkg);
            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(protectedPkgs.contains(app.pkg));
            toggle.setOnCheckedChangeListener(
                    new android.widget.CompoundButton.OnCheckedChangeListener() {
                        @Override
                        public void onCheckedChanged(
                                android.widget.CompoundButton button, boolean isChecked) {
                            onToggle(app, isChecked);
                        }
                    });
            return row;
        }
    }
}
