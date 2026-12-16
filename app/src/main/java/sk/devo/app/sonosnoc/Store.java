package sk.devo.app.sonosnoc;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.*;

/** Settings, scheduling and the actual switching. */
final class Store {
    static final String ON = "on", OFF = "off";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("s", Context.MODE_PRIVATE);
    }

    /** Minutes after midnight. */
    static int time(Context c, String which) {
        return prefs(c).getInt(which, which.equals(ON) ? 22 * 60 : 7 * 60);
    }

    static String format(int minutes) {
        return String.format(Locale.US, "%02d:%02d", minutes / 60, minutes % 60);
    }

    private static PendingIntent intent(Context c, String which, int attempt) {
        Intent i = new Intent(c, AlarmReceiver.class)
                .setAction(which + (attempt > 0 ? ".retry" : ""))
                .putExtra("which", which).putExtra("attempt", attempt);
        return PendingIntent.getBroadcast(c, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void set(Context c, long at, PendingIntent p) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        } catch (SecurityException e) { // exact alarms revoked by the user
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        }
    }

    static void schedule(Context c, String which) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(intent(c, which, 0));
        if (!prefs(c).getBoolean("enabled", false)) return;
        int m = time(c, which);
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, m / 60);
        t.set(Calendar.MINUTE, m % 60);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis()) t.add(Calendar.DATE, 1);
        set(c, t.getTimeInMillis(), intent(c, which, 0));
    }

    static void scheduleAll(Context c) {
        schedule(c, ON);
        schedule(c, OFF);
    }

    static void retry(Context c, String which, int attempt) {
        set(c, System.currentTimeMillis() + 10 * 60_000L, intent(c, which, attempt));
    }

    static void cancelRetries(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(intent(c, ON, 1));
        am.cancel(intent(c, OFF, 1));
    }

    static Set<String> discover(Context c, int millis) throws IOException {
        WifiManager w = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        WifiManager.MulticastLock lock = w.createMulticastLock("sonos");
        lock.acquire();
        try {
            return Sonos.discover(millis);
        } finally {
            lock.release();
        }
    }

    static void save(Context c, Sonos.Device d) {
        prefs(c).edit().putString("ip", d.ip).putString("id", d.id)
                .putString("name", d.room + " (" + d.model + ")").apply();
    }

    /** Error code (or system message) as text in the phone's language. */
    static String message(Context c, String code) {
        if (code == null) return "?";
        if (code.startsWith("http:")) return c.getString(R.string.err_http, code.substring(5));
        switch (code) {
            case "net": return c.getString(R.string.err_net);
            case "not_sonos": return c.getString(R.string.err_not_sonos);
            case "reply": return c.getString(R.string.err_reply);
            case "ip": return c.getString(R.string.err_ip);
            case "select": return c.getString(R.string.err_select);
            default: return code;
        }
    }

    static String lastAction(Context c) {
        SharedPreferences p = prefs(c);
        String when = p.getString("lastWhen", null), error = p.getString("lastError", null);
        if (when == null) return c.getString(R.string.none);
        boolean on = p.getBoolean("lastOn", false);
        return error == null ? c.getString(on ? R.string.ok_on : R.string.ok_off, when)
                : c.getString(on ? R.string.fail_on : R.string.fail_off, when, message(c, error));
    }

    /** Switches night mode on the saved speaker; finds it again if its IP changed. Blocking. */
    static boolean apply(Context c, boolean on) {
        SharedPreferences p = prefs(c);
        String error = null;
        String ip = p.getString("ip", null), id = p.getString("id", null);
        if (ip == null) {
            error = "select";
        } else {
            try {
                // IP may now belong to another speaker, so check identity first
                if (!Sonos.describe(ip).id.equals(id)) throw new IOException("ip");
                Sonos.setNight(ip, on);
            } catch (IOException first) {
                error = first.getMessage();
                try {
                    for (String other : discover(c, 1500)) {
                        try {
                            Sonos.Device d = Sonos.describe(other);
                            if (!d.id.equals(id)) continue;
                            Sonos.setNight(other, on);
                            save(c, d);
                            error = null;
                            break;
                        } catch (IOException e) {
                            error = e.getMessage();
                        }
                    }
                } catch (IOException e) {
                    error = e.getMessage();
                }
            }
        }
        String when = new SimpleDateFormat("d.M. HH:mm", Locale.US).format(new Date());
        p.edit().putString("lastWhen", when).putBoolean("lastOn", on)
                .putString("lastError", error).apply();
        return error == null;
    }
}
