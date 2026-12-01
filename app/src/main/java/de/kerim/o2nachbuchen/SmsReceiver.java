package de.kerim.o2nachbuchen;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/** Wird vom System bei jeder eingehenden SMS aufgerufen – auch wenn die App geschlossen ist. */
public class SmsReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Telephony.Sms.Intents.SMS_RECEIVED_ACTION.equals(intent.getAction())) return;
        try {
            SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
            if (parts == null || parts.length == 0) return;

            String from = parts[0].getDisplayOriginatingAddress();
            if (!Detector.isO2(from)) return;   // andere SMS interessieren uns nicht

            StringBuilder sb = new StringBuilder();
            for (SmsMessage m : parts) {
                if (m != null && m.getDisplayMessageBody() != null) sb.append(m.getDisplayMessageBody());
            }
            String body = sb.toString();

            int subId = intent.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX",
                    intent.getIntExtra("subscription", -1));
            Store.setLastSubId(context, subId);

            handle(context, Detector.classify(body), body, subId, Detector.isMain(from), from);
            Checker.schedule(context);
        } catch (Exception e) {
            Store.log(context, "ERR", "Fehler beim Lesen der SMS: " + e.getMessage());
        }
    }

    static void handle(Context context, Detector.Result r, String body, int subId, boolean main, String from) {
        String shortText = (main ? "" : "[von " + from + "] ")
                + (body.length() > 160 ? body.substring(0, 160) + "…" : body);
        Plan.State s = Volume.state(context);

        switch (r) {
            case WARN80: {
                Store.log(context, "INFO", "O2-SMS (80 %): " + shortText);
                // Erste 80-%-SMS im Zeitraum = O2 zählt jetzt 80 % des Inklusiv-Volumens -> Startwert
                if (s.booked == 0 && main) {
                    baselineFromSms(context, s, 0.8 * s.inclGb * Plan.GB, "80-%-SMS");
                    s = Volume.state(context);
                }
                Plan.Decision d = Plan.on80(s);
                book(context, subId, d);
                break;
            }
            case EMPTY100: {
                Store.log(context, "INFO", "O2-SMS (aufgebraucht): " + shortText);
                if (s.booked == 0 && main) {
                    baselineFromSms(context, s, s.inclGb * Plan.GB, "100-%-SMS");
                }
                book(context, subId, Plan.on100(s));
                break;
            }
            case CONFIRM:
                Store.log(context, "OK", "O2 bestätigt: " + shortText);
                break;
            case FAIL: {
                Store.log(context, "ERR", "O2 lehnt ab: " + shortText);
                // Gehört die Ablehnung zu unserer letzten Buchung (letzte 15 Min.)? Dann nicht mitzählen.
                long since = System.currentTimeMillis() - Store.lastAny(context);
                if (since >= 0 && since < 15 * 60 * 1000L) {
                    Store.undoSent(context);
                    if (s.hasCounter()) Store.setFailUsage(context, s.usedAndroid);
                    Store.log(context, "INFO", "Buchung nicht gezählt – nächster Versuch, wenn nötig, nach weiteren 150 MB");
                } else {
                    Booker.notify(context, Booker.CH_WARN, 4, "O2 meldet ein Problem beim Nachbuchen", body);
                }
                break;
            }
            default:
                Store.log(context, "INFO", "O2-SMS (keine Aktion): " + shortText);
        }
    }

    /**
     * Startwert aus einer O2-SMS übernehmen – aber nur, wenn er höher ist als die eigene Rechnung.
     * (Kommt die SMS verspätet, wäre ihr Wert zu niedrig; der höhere Wert ist immer der sicherere.)
     */
    private static void baselineFromSms(Context context, Plan.State s, double o2Bytes, String source) {
        if (!s.hasCounter()) return;
        if (Plan.keepOwnValue(s, o2Bytes)) {
            Store.log(context, "INFO", source + ": eigene Rechnung (" + Plan.gb(s.usedO2())
                    + ") ist schon höher als " + Plan.gb(o2Bytes) + " – Startwert bleibt (sicherer)");
            return;
        }
        Volume.setBaseline(context, o2Bytes, source);
    }

    private static void book(Context context, int subId, Plan.Decision d) {
        if (!d.book) {
            Store.log(context, "INFO", d.reason);
            return;
        }
        if (!Store.isEnabled(context)) {
            Store.log(context, "WARN", d.reason + " – aber Automatik ist ausgeschaltet");
            return;
        }
        Booker.book(context, subId, true, d.reason);
    }
}
