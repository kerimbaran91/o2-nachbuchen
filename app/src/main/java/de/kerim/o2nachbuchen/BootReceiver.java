package de.kerim.o2nachbuchen;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Nach Neustart oder App-Update die Prüfungen wieder anwerfen. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Checker.check(context, "Neustart");
    }
}
