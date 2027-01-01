package id.akutifosi.norelogguard;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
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
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    private static final String MODULE_DIR = "/data/adb/modules/no_relog_guard";
    private static final String APPS_FILE = MODULE_DIR + "/apps.txt";
    private static final String AR_PKG = "com.afarhandanu.appretentionos4";
    private static final Pattern PKG_PATTERN = Pattern.compile("[a-zA-Z0-9_.]+");
    private static final Pattern XML_STRING_PATTERN =
            Pattern.compile("<string>([a-zA-Z0-9_.]+)</string>");

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<AppItem> allApps = new ArrayList<>();
    private final List<AppItem> shownApps = new ArrayList<>();
    private final Set<String> protectedPkgs = new HashSet<>();

    private TextView statusView;
    private AppAdapter adapter;
    private boolean rootGranted = false;
    private boolean moduleInstalled = false;
    private boolean daemonRunning = false;
    private String arXmlPath = null;
    private boolean showSystem = false;
    private String filter = "";

    private static class AppItem {
        final String label;
        final String pkg;
        final Drawable icon;
        final boolean isSystem;

        AppItem(String label, String pkg, Drawable icon, boolean isSystem) {
            this.label = label;
            this.pkg = pkg;
            this.icon = icon;
            this.isSystem = isSystem;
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
        root.setBackgroundColor(Color.parseColor("#121212"));
        int pad = dp(14);
        root.setPadding(pad, dp(42), pad, dp(10));

        TextView title = new TextView(this);
        title.setText("NoRelog Guard v2.0");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.WHITE);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Root anti-relog shield + auto-sync AppRetentionOS4 (LSPosed).");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        subtitle.setTextColor(Color.parseColor("#90A4AE"));
        root.addView(subtitle);

        statusView = new TextView(this);
        statusView.setText("Ngecek root + module + AppRetentionOS4...");
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusView.setTextColor(Color.parseColor("#B0BEC5"));
        statusView.setPadding(0, dp(8), 0, dp(10));
        root.addView(statusView);

        EditText search = new EditText(this);
        search.setHint("Cari app atau package...");
        search.setHintTextColor(Color.parseColor("#78909C"));
        search.setTextColor(Color.WHITE);
        search.setSingleLine(true);
        search.setBackgroundColor(Color.parseColor("#1E1E1E"));
        search.setPadding(dp(12), dp(10), dp(12), dp(10));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                filter = s.toString().trim().toLowerCase(Locale.ROOT);
                applyFilter();
            }
        });
        root.addView(search);

        CheckBox sysToggle = new CheckBox(this);
        sysToggle.setText("Tampilkan system apps");
        sysToggle.setTextColor(Color.parseColor("#CFD8DC"));
        sysToggle.setPadding(0, dp(6), 0, dp(6));
        sysToggle.setOnCheckedChangeListener(
                new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(
                            android.widget.CompoundButton buttonView, boolean isChecked) {
                        showSystem = isChecked;
                        applyFilter();
                    }
                });
        root.addView(sysToggle);

        ListView list = new ListView(this);
        list.setDividerHeight(1);
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        refreshStateAndApps();
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private void refreshStateAndApps() {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                SuResult id = runSu("id");
                final boolean root = id.code == 0 && id.out.contains("uid=0");
                boolean module = false;
                boolean daemon = false;
                String xmlPath = null;
                final Set<String> found = new HashSet<>();

                if (root) {
                    SuResult test = runSu("[ -d '" + MODULE_DIR + "' ] && echo yes || echo no");
                    module = test.out.contains("yes");

                    SuResult ps = runSu("ps -ef 2>/dev/null | grep -F 'no_relog_guard/service.sh' | grep -v grep");
                    daemon = !ps.out.trim().isEmpty();

                    if (module) {
                        SuResult cat = runSu("cat '" + APPS_FILE + "' 2>/dev/null");
                        for (String raw : cat.out.split("\n")) {
                            String pkg = raw.trim();
                            if (pkg.isEmpty() || pkg.startsWith("#")) continue;
                            if (PKG_PATTERN.matcher(pkg).matches()) found.add(pkg);
                        }
                    }

                    // Detect AppRetentionOS4 LSPosed whitelist.xml for combo sync
                    SuResult findXml = runSu(
                            "for f in /data/misc/*/prefs/" + AR_PKG + "/whitelist.xml; do "
                                    + "[ -f \"$f\" ] && echo \"$f\" && break; done");
                    String candidate = findXml.out.trim();
                    if (!candidate.isEmpty() && candidate.startsWith("/data/misc/")) {
                        xmlPath = candidate;
                        SuResult xmlCat = runSu("cat '" + xmlPath + "' 2>/dev/null");
                        Matcher m = XML_STRING_PATTERN.matcher(xmlCat.out);
                        while (m.find()) {
                            String pkg = m.group(1);
                            if (pkg != null && PKG_PATTERN.matcher(pkg).matches()) {
                                found.add(pkg);
                            }
                        }
                    }
                }

                // Load installed apps
                PackageManager pm = getPackageManager();
                List<ApplicationInfo> infos = pm.getInstalledApplications(PackageManager.GET_META_DATA);
                final List<AppItem> loaded = new ArrayList<>(infos.size());
                String myPkg = getPackageName();
                for (ApplicationInfo ai : infos) {
                    String pkg = ai.packageName;
                    if (pkg == null || pkg.equals(myPkg) || pkg.equals(AR_PKG)) continue;
                    if (!PKG_PATTERN.matcher(pkg).matches()) continue;
                    CharSequence lbl = pm.getApplicationLabel(ai);
                    Drawable icon = pm.getApplicationIcon(ai);
                    boolean isSys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                    loaded.add(new AppItem(lbl == null ? pkg : lbl.toString(), pkg, icon, isSys));
                }

                final boolean moduleFinal = module;
                final boolean daemonFinal = daemon;
                final String xmlFinal = xmlPath;

                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        rootGranted = root;
                        moduleInstalled = moduleFinal;
                        daemonRunning = daemonFinal;
                        arXmlPath = xmlFinal;
                        protectedPkgs.clear();
                        protectedPkgs.addAll(found);
                        allApps.clear();
                        allApps.addAll(loaded);
                        sortApps();
                        applyFilter();
                        updateStatus();
                    }
                });
            }
        });
    }

    private void sortApps() {
        Collections.sort(allApps, new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                boolean ap = protectedPkgs.contains(a.pkg);
                boolean bp = protectedPkgs.contains(b.pkg);
                if (ap != bp) return ap ? -1 : 1;
                return a.label.compareToIgnoreCase(b.label);
            }
        });
    }

    private void applyFilter() {
        shownApps.clear();
        for (AppItem app : allApps) {
            boolean isProtected = protectedPkgs.contains(app.pkg);
            if (!showSystem && app.isSystem && !isProtected) continue;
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

    private void updateStatus() {
        if (!rootGranted) {
            statusView.setText("Root belum dikasih. Buka ZephyrSU/KernelSU, kasih izin root "
                    + "buat NoRelog Guard, lalu buka ulang app ini.");
            statusView.setTextColor(Color.parseColor("#FF8A80"));
        } else if (!moduleInstalled) {
            statusView.setText("Root OK, tapi module NoRelog Guard belum keinstall. "
                    + "Flash zip module-nya terus reboot dulu.");
            statusView.setTextColor(Color.parseColor("#FFB74D"));
        } else {
            StringBuilder sb = new StringBuilder();
            sb.append("Root OK • Daemon: ").append(daemonRunning ? "ON" : "OFF");
            sb.append(" • Combo AppRetentionOS4: ")
              .append(arXmlPath != null ? "SYNCED" : "tidak terdeteksi");
            sb.append("\n").append(protectedPkgs.size()).append(" app dilindungi.");
            statusView.setText(sb.toString());
            statusView.setTextColor(Color.parseColor("#81C784"));
        }
    }

    private void onToggle(final AppItem app, final boolean enable) {
        if (!PKG_PATTERN.matcher(app.pkg).matches()) return;
        if (!rootGranted) {
            toast("Root belum dikasih, toggle nggak bisa jalan.");
            adapter.notifyDataSetChanged();
            return;
        }
        if (!moduleInstalled) {
            toast("Module belum keinstall, flash zip-nya dulu.");
            adapter.notifyDataSetChanged();
            return;
        }
        if (enable) protectedPkgs.add(app.pkg);
        else protectedPkgs.remove(app.pkg);
        updateStatus();
        adapter.notifyDataSetChanged();

        final Set<String> snapshot = new HashSet<>(protectedPkgs);
        final String xmlTarget = arXmlPath;
        executor.execute(new Runnable() {
            @Override
            public void run() {
                boolean ok = writeAppsFile(snapshot);
                boolean syncedAr = false;
                if (ok) {
                    if (xmlTarget != null) {
                        syncedAr = syncAppRetentionXml(xmlTarget, snapshot);
                    }
                    applyExemptions(app.pkg, enable);
                }
                final boolean okFinal = ok;
                final boolean syncedFinal = syncedAr;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (okFinal) {
                            String extra = syncedFinal ? " (+ AppRetentionOS4 synced)" : "";
                            toast(enable
                                    ? app.label + " dilindungi" + extra
                                    : app.label + " dilepas" + extra);
                        } else {
                            if (enable) protectedPkgs.remove(app.pkg);
                            else protectedPkgs.add(app.pkg);
                            updateStatus();
                            adapter.notifyDataSetChanged();
                            toast("Gagal nulis apps.txt, coba lagi.");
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

    private boolean syncAppRetentionXml(String xmlPath, Set<String> pkgs) {
        if (xmlPath == null || !xmlPath.startsWith("/data/misc/") || xmlPath.contains("'")) {
            return false;
        }
        List<String> sorted = new ArrayList<>(pkgs);
        Collections.sort(sorted);
        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n");
        if (!sorted.isEmpty()) {
            xml.append("    <set name=\"packages\">\n");
            for (String pkg : sorted) {
                if (!PKG_PATTERN.matcher(pkg).matches()) continue;
                xml.append("        <string>").append(pkg).append("</string>\n");
            }
            xml.append("    </set>\n");
        }
        xml.append("</map>\n");

        // Write in-place to preserve existing owner, 0664 mode, and u:object_r:xposed_data:s0 context
        String cmd = "cat <<'EOF_AR_XML' > '" + xmlPath + "'\n"
                + xml.toString()
                + "EOF_AR_XML\n"
                + "chmod 664 '" + xmlPath + "'";
        return runSu(cmd).code == 0;
    }

    private void applyExemptions(String pkg, boolean enable) {
        if (!PKG_PATTERN.matcher(pkg).matches()) return;
        if (enable) {
            runSu("cmd appops set '" + pkg + "' RUN_IN_BACKGROUND allow; "
                    + "cmd appops set '" + pkg + "' RUN_ANY_IN_BACKGROUND allow; "
                    + "am set-standby-bucket '" + pkg + "' active; "
                    + "dumpsys deviceidle whitelist '+" + pkg + "'; "
                    + "for p in $(pidof '" + pkg + "' 2>/dev/null); do "
                    + "echo -800 > /proc/$p/oom_score_adj 2>/dev/null; done");
        } else {
            runSu("cmd appops set '" + pkg + "' RUN_IN_BACKGROUND default; "
                    + "cmd appops set '" + pkg + "' RUN_ANY_IN_BACKGROUND default; "
                    + "dumpsys deviceidle whitelist '-" + pkg + "'");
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
            ImageView icon;
            TextView label;
            TextView pkgView;
            Switch toggle;

            if (convertView == null) {
                row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(6), dp(10), dp(6), dp(10));

                icon = new ImageView(MainActivity.this);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(40), dp(40));
                ilp.rightMargin = dp(12);
                row.addView(icon, ilp);

                LinearLayout texts = new LinearLayout(MainActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                label = new TextView(MainActivity.this);
                label.setTextColor(Color.WHITE);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                pkgView = new TextView(MainActivity.this);
                pkgView.setTextColor(Color.parseColor("#90A4AE"));
                pkgView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                texts.addView(label);
                texts.addView(pkgView);
                row.addView(texts, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                toggle = new Switch(MainActivity.this);
                row.addView(toggle);

                row.setTag(new View[]{icon, label, pkgView, toggle});
            } else {
                row = (LinearLayout) convertView;
                View[] holder = (View[]) row.getTag();
                icon = (ImageView) holder[0];
                label = (TextView) holder[1];
                pkgView = (TextView) holder[2];
                toggle = (Switch) holder[3];
            }

            final AppItem app = shownApps.get(position);
            final boolean checked = protectedPkgs.contains(app.pkg);
            icon.setImageDrawable(app.icon);
            label.setText(app.label);
            pkgView.setText(app.pkg);
            row.setBackgroundColor(checked ? Color.parseColor("#1B2E1E") : Color.TRANSPARENT);

            toggle.setOnCheckedChangeListener(null);
            toggle.setChecked(checked);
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
