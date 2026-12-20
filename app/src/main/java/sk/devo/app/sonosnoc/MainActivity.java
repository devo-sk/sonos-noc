package sk.devo.app.sonosnoc;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.io.IOException;
import java.util.*;

public class MainActivity extends Activity {
    private static final String RELEASES_URL = "https://github.com/devo-sk/sonos-noc/releases";
    private final List<Sonos.Device> found = new ArrayList<>(); // UI thread only
    private Ui ui;
    private LinearLayout page;
    private String status; // shown while working or after an error
    private boolean busy;
    private Boolean pending; // switch position while a command is being sent

    private interface Job {
        /** Runs in background, returns the UI update. */
        Runnable run() throws IOException;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ui = new Ui(this);
        page = ui.column();
        page.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(24));
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(page);
        setContentView(scroll);

        getWindow().getDecorView().setBackgroundColor(ui.bg);
        getWindow().setStatusBarColor(ui.bg);
        if (!ui.dark) { // dark status/navigation bar icons on light background
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags |= 0x10; // SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                getWindow().setNavigationBarColor(ui.bg);
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        } else {
            getWindow().setNavigationBarColor(ui.bg);
        }

        Store.scheduleAll(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        search(); // state may have changed by schedule or in the Sonos app
    }

    private Sonos.Device selected() {
        String id = Store.prefs(this).getString("id", null);
        for (Sonos.Device d : found) if (d.id.equals(id)) return d;
        return null;
    }

    private void render() {
        page.removeAllViews();
        LinearLayout head = ui.row();
        TextView title = ui.label(getString(R.string.app_name), 36, ui.text, false);
        title.setPadding(ui.dp(8), ui.dp(24), 0, ui.dp(8));
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(helpIcon());
        Ui.add(page, head, 0);
        Ui.add(page, speakerCard(), ui.dp(8));
        Ui.add(page, scheduleCard(), ui.dp(12));
        Ui.add(page, devicesCard(), ui.dp(12));
        TextView last = ui.label(getString(R.string.last, Store.lastAction(this)),
                13, ui.subtle, false);
        last.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        Ui.add(page, last, ui.dp(16));
    }

    private String versionText() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return "v" + info.versionName + " (" + info.versionCode + ")";
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private View helpIcon() {
        TextView icon = ui.label("?", 18, ui.subtle, true);
        icon.setGravity(Gravity.CENTER);
        icon.setContentDescription(getString(R.string.about));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ui.dp(40), ui.dp(40));
        p.gravity = Gravity.CENTER_VERTICAL;
        p.leftMargin = ui.dp(8);
        icon.setLayoutParams(p);
        ui.press(icon, ui.surfaceHigh, 20, new Runnable() {
            public void run() { showAbout(); }
        });
        return icon;
    }

    private void showAbout() {
        LinearLayout content = ui.column();
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.icon);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(ui.dp(72), ui.dp(72));
        ip.gravity = Gravity.CENTER_HORIZONTAL;
        icon.setLayoutParams(ip);
        Ui.add(content, icon, 0);
        Ui.add(content, centered(getString(R.string.app_name), 22, ui.text, true), ui.dp(12));
        Ui.add(content, centered(getString(R.string.app_info), 14, ui.text, false), ui.dp(16));
        Ui.add(content, centered(getString(R.string.privacy), 13, ui.subtle, false), ui.dp(12));
        LinearLayout row = ui.row();
        row.setGravity(Gravity.CENTER);
        row.addView(ui.label(getString(R.string.version), 13, ui.subtle, false));
        TextView version = ui.label(versionText(), 13, ui.text, true);
        version.setPadding(ui.dp(8), 0, 0, 0);
        row.addView(version);
        Ui.add(content, row, ui.dp(16));
        Ui.add(content, centered(getString(R.string.license), 12, ui.subtle, false), ui.dp(8));
        ui.dialog(null, content, getString(R.string.updates), new Runnable() {
            public void run() { openReleases(); }
        }).show();
    }

    private TextView centered(String s, float sp, int color, boolean medium) {
        TextView t = ui.label(s, sp, color, medium);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private void openReleases() {
        openUrl(RELEASES_URL);
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            toast(getString(R.string.no_browser));
        }
    }

    private View speakerCard() {
        Sonos.Device d = selected();
        LinearLayout card = ui.card(ui.container);
        Ui.add(card, ui.label(d != null ? d.room
                : Store.prefs(this).getString("name", getString(R.string.no_speaker)), 16, ui.onContainer, true), 0);
        if (d != null) Ui.add(card, ui.label(d.model, 13, ui.onContainer, false), 0);

        // one switch: shows the current state and changes it
        boolean known = d != null && d.night != null;
        boolean on = pending != null ? pending : known && d.night;
        LinearLayout row = ui.row();
        LinearLayout names = ui.column();
        Ui.add(names, ui.label(getString(R.string.night_mode), 28, ui.onContainer, false), 0);
        String line = status != null ? status
                : d == null ? getString(R.string.unavailable)
                : getString(d.night == null ? R.string.no_night : d.night ? R.string.state_on : R.string.state_off);
        Ui.add(names, ui.label(line, 15, ui.onContainer, false), ui.dp(2));
        row.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        Ui.M3Switch sw = new Ui.M3Switch(ui);
        sw.setContentDescription(getString(R.string.night_mode));
        sw.setChecked(on);
        sw.setEnabled(known && !busy);
        sw.setAlpha(known ? 1f : 0.4f);
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                now(checked);
            }
        });
        row.addView(sw);
        Ui.add(card, row, ui.dp(16));
        if (busy) {
            ProgressBar p = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            p.setIndeterminate(true);
            p.getIndeterminateDrawable().setTint(ui.primary);
            Ui.add(card, p, ui.dp(8));
        }
        return card;
    }

    private View scheduleCard() {
        LinearLayout card = ui.card(ui.surface);
        final boolean enabled = Store.prefs(this).getBoolean("enabled", false);
        LinearLayout head = ui.row();
        LinearLayout names = ui.column();
        Ui.add(names, ui.label(getString(R.string.plan), 22, ui.text, false), 0);
        Ui.add(names, ui.label(getString(enabled ? R.string.daily : R.string.plan_off), 14, ui.subtle, false), 0);
        head.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
        Ui.M3Switch sw = new Ui.M3Switch(ui);
        sw.setContentDescription(getString(R.string.plan_switch));
        sw.setChecked(enabled);
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean on) {
                Store.prefs(MainActivity.this).edit().putBoolean("enabled", on).apply();
                Store.cancelRetries(MainActivity.this);
                Store.scheduleAll(MainActivity.this);
                render();
            }
        });
        head.addView(sw);
        Ui.add(card, head, 0);
        LinearLayout tiles = ui.row();
        ui.split(tiles, timeTile(getString(R.string.on_at), Store.ON), timeTile(getString(R.string.off_at), Store.OFF));
        tiles.setAlpha(enabled ? 1f : 0.55f);
        Ui.add(card, tiles, ui.dp(16));
        return card;
    }

    private View timeTile(final String name, final String which) {
        LinearLayout tile = ui.column();
        tile.setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(14));
        Ui.add(tile, ui.label(name, 13, ui.onSecondary, true), 0);
        Ui.add(tile, ui.label(Store.format(Store.time(this, which)), 40, ui.onSecondary, false), 0);
        ui.press(tile, ui.secondary, 20, new Runnable() {
            public void run() { editTime(name, which); }
        });
        return tile;
    }

    private View devicesCard() {
        LinearLayout card = ui.card(ui.surface);
        Ui.add(card, ui.label(getString(R.string.network), 22, ui.text, false), 0);
        if (found.isEmpty() && !busy)
            Ui.add(card, ui.label(getString(R.string.nothing),
                    14, ui.subtle, false), ui.dp(8));
        String id = Store.prefs(this).getString("id", null);
        for (final Sonos.Device d : found) {
            boolean sel = d.id.equals(id);
            LinearLayout item = ui.column();
            item.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
            int ink = sel ? ui.onSecondary : ui.text;
            Ui.add(item, ui.label((sel ? "✓  " : "") + d.room, 16, ink, true), 0);
            Ui.add(item, ui.label(d.model + (d.night == null ? " · " + getString(R.string.no_night) : "")
                    + "\nIP " + d.ip + " · " + getString(R.string.software) + " " + d.version, 13, sel ? ink : ui.subtle, false), ui.dp(2));
            ui.press(item, sel ? ui.secondary : ui.surfaceHigh, 16, new Runnable() {
                public void run() {
                    if (busy) return;
                    if (d.night == null) {
                        toast(getString(R.string.lacks_night));
                        return;
                    }
                    Store.save(MainActivity.this, d);
                    status = null;
                    render();
                }
            });
            Ui.add(card, item, ui.dp(8));
        }
        LinearLayout actions = ui.row();
        ui.split(actions, ui.button(getString(R.string.search), ui.secondary, ui.onSecondary, 28, new Runnable() {
            public void run() { search(); }
        }), ui.button(getString(R.string.enter_ip), ui.surfaceHigh, ui.primary, 28, new Runnable() {
            public void run() { manualIp(); }
        }));
        Ui.add(card, actions, ui.dp(16));
        return card;
    }

    private EditText field(String hint, int inputType, float sp) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(inputType);
        e.setTextSize(sp);
        e.setTextColor(ui.text);
        e.setHintTextColor(ui.outline);
        e.setGravity(Gravity.CENTER);
        e.setSelectAllOnFocus(true);
        e.setBackground(ui.shape(ui.bg, 12));
        e.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        return e;
    }

    private void open(Dialog d, EditText first) {
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        first.requestFocus();
    }

    private void editTime(String name, final String which) {
        int m = Store.time(this, which);
        final EditText h = field("hh", InputType.TYPE_CLASS_NUMBER, 45);
        final EditText min = field("mm", InputType.TYPE_CLASS_NUMBER, 45);
        h.setText(String.format(Locale.US, "%02d", m / 60));
        min.setText(String.format(Locale.US, "%02d", m % 60));
        InputFilter[] two = {new InputFilter.LengthFilter(2)};
        h.setFilters(two);
        min.setFilters(two);
        LinearLayout r = ui.row();
        r.addView(h, new LinearLayout.LayoutParams(0, -2, 1));
        TextView colon = ui.label(" : ", 45, ui.text, false);
        r.addView(colon);
        r.addView(min, new LinearLayout.LayoutParams(0, -2, 1));
        open(ui.dialog(name, r, new Runnable() {
            public void run() {
                try {
                    int hh = Integer.parseInt(h.getText().toString());
                    int mm = Integer.parseInt(min.getText().toString());
                    if (hh > 23 || mm > 59) throw new NumberFormatException();
                    Store.prefs(MainActivity.this).edit().putInt(which, hh * 60 + mm).apply();
                    Store.schedule(MainActivity.this, which);
                    render();
                } catch (NumberFormatException e) {
                    toast(getString(R.string.bad_time));
                }
            }
        }), h);
    }

    private void manualIp() {
        if (busy) return;
        final EditText input = field("192.168.1.50", InputType.TYPE_CLASS_PHONE, 24);
        open(ui.dialog(getString(R.string.speaker_ip), input, new Runnable() {
            public void run() {
                final String ip = input.getText().toString().trim();
                if (ip.isEmpty()) return;
                background(getString(R.string.connecting), new Job() {
                    public Runnable run() throws IOException {
                        final Sonos.Device d = Sonos.describe(ip);
                        return new Runnable() {
                            public void run() {
                                found.clear();
                                found.add(d);
                                if (d.night != null) Store.save(MainActivity.this, d);
                            }
                        };
                    }
                });
            }
        }), input);
    }

    /** Runs network work off the UI thread and redraws. */
    private void background(String wait, final Job job) {
        if (busy) return;
        busy = true;
        status = wait;
        render();
        new Thread(new Runnable() {
            @Override
            public void run() {
                Runnable update = null;
                String error = null;
                try {
                    update = job.run();
                } catch (IOException e) {
                    error = getString(R.string.error, Store.message(MainActivity.this, e.getMessage()));
                }
                final Runnable u = update;
                final String err = error;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        status = err;
                        if (u != null) u.run();
                        render();
                    }
                });
            }
        }).start();
    }

    private void search() {
        background(getString(R.string.searching), new Job() {
            public Runnable run() throws IOException {
                final List<Sonos.Device> list = new ArrayList<>();
                for (String ip : Store.discover(MainActivity.this, 2500)) {
                    try {
                        list.add(Sonos.describe(ip));
                    } catch (IOException ignored) { }
                }
                return new Runnable() {
                    public void run() {
                        found.clear();
                        found.addAll(list);
                        Sonos.Device current = selected();
                        if (current != null) Store.save(MainActivity.this, current);
                        else if (!Store.prefs(MainActivity.this).contains("id"))
                            for (Sonos.Device d : found)
                                if (d.night != null) {
                                    Store.save(MainActivity.this, d);
                                    break;
                                }
                    }
                };
            }
        });
    }

    private void now(final boolean on) {
        if (busy) {
            toast(getString(R.string.wait));
            return;
        }
        Store.cancelRetries(this);
        pending = on;
        background(getString(R.string.sending), new Job() {
            public Runnable run() {
                final boolean ok = Store.apply(MainActivity.this, on);
                return new Runnable() {
                    public void run() {
                        pending = null;
                        Sonos.Device d = selected();
                        if (ok && d != null) d.night = on;
                        if (!ok) status = getString(R.string.failed);
                    }
                };
            }
        });
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
