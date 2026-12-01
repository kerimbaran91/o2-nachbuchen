package de.kerim.o2nachbuchen;

import java.util.Locale;

/** Entscheidet, ob eine SMS von O2 ein Nachbuchen auslösen soll. */
public final class Detector {

    public static final String NUMBER = "80112";

    /** WARN80 = 80-%-Hinweis, EMPTY100 = aufgebraucht, CONFIRM = Buchung bestätigt, FAIL = O2 lehnt ab. */
    public enum Result { WARN80, EMPTY100, CONFIRM, FAIL, OTHER }

    private Detector() {}

    /** Weitere O2-Kurzwahlen, von denen laut Kunden 80-/100-%-Hinweise kommen können. */
    static final String[] OTHER_NUMBERS = {"80114", "67777"};

    /** Absender ist die Haupt-Kurzwahl 80112 (auch mit Ländervorwahl). Nur sie gilt als verlässlich. */
    public static boolean isMain(String address) {
        return shortCode(address, NUMBER);
    }

    /** Absender ist irgendeine O2-Info-Kurzwahl: 80112, 80114, 67777 oder „o2info“. */
    public static boolean isO2(String address) {
        if (address == null) return false;
        if (isMain(address)) return true;
        for (String n : OTHER_NUMBERS) if (shortCode(address, n)) return true;
        String a = address.replace(" ", "").toLowerCase(Locale.GERMAN);
        return a.equals("o2info") || a.equals("o2-info");
    }

    private static boolean shortCode(String address, String code) {
        if (address == null) return false;
        String digits = address.replaceAll("[^0-9]", "");
        // nur die echte Kurzwahl (ggf. mit deutscher Ländervorwahl), keine normalen Handynummern
        return digits.equals(code) || digits.equals("49" + code) || digits.equals("0049" + code);
    }

    public static Result classify(String body) {
        if (body == null) return Result.OTHER;
        // geschützte / schmale Leerzeichen (z. B. "80 %") wie normale Leerzeichen behandeln
        String t = body.replace('\u00A0', ' ').replace('\u202F', ' ').replace('\u2009', ' ')
                .replace('\u2007', ' ').toLowerCase(Locale.GERMAN);

        // Fehlermeldungen von O2 -> nicht erneut senden (sonst Endlosschleife)
        if (has(t, "konnte nicht", "nicht durchgeführt", "nicht möglich", "fehlgeschlagen",
                "nicht erfolgreich", "fehler", "existiert nicht", "unbekannt")) {
            return Result.FAIL;
        }

        boolean volumeWord = has(t, "datenvolumen", "highspeed", "high-speed", "volumen", " gb", "gb ");
        boolean usedUp = has(t, "verbraucht", "aufgebraucht", "80 %", "80%", "80 prozent",
                "100 %", "100%", "gedrosselt", "drosselung", "reduziert");
        boolean replyHint = t.contains("weiter");
        boolean confirm = has(t, "erfolgreich", "wurde gebucht", "wurden gebucht", "ist gebucht",
                "hinzugebucht", "aufgebucht", "freigeschaltet");

        boolean eighty = has(t, "80 %", "80%", "80 prozent");

        // 80 %- oder 100 %-Hinweis
        if (usedUp && (volumeWord || replyHint)) return eighty ? Result.WARN80 : Result.EMPTY100;

        // Bestätigung einer Buchung -> nur protokollieren
        if (confirm) return Result.CONFIRM;

        // Aufforderung "antworte mit WEITER" ohne Prozentangabe -> wie 80 % behandeln (Zähler entscheidet)
        if (replyHint && volumeWord) return Result.WARN80;

        return Result.OTHER;
    }

    private static boolean has(String t, String... words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }
}
