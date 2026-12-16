package sk.devo.app.sonosnoc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final Context c = context.getApplicationContext();
        final String which = intent.getStringExtra("which");
        if (which == null) { // boot, update or clock change
            Store.scheduleAll(c);
            return;
        }
        final int attempt = intent.getIntExtra("attempt", 0);
        Store.cancelRetries(c);
        if (attempt == 0) Store.schedule(c, which); // tomorrow
        final PowerManager.WakeLock wake = ((PowerManager) c.getSystemService(Context.POWER_SERVICE))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sonosnoc:apply");
        wake.acquire(30_000);
        final PendingResult result = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!Store.apply(c, which.equals(Store.ON)) && attempt < 3)
                        Store.retry(c, which, attempt + 1);
                } finally {
                    result.finish();
                    if (wake.isHeld()) wake.release();
                }
            }
        }).start();
    }
}
