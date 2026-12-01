package de.kerim.o2nachbuchen;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Vom Wecker ausgelöste Prüfung. */
public class CheckReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Checker.check(context, "Wecker");
    }
}
