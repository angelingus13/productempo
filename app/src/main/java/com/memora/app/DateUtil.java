package com.memora.app;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public final class DateUtil {
    private static final String ISO = "yyyy-MM-dd";

    private DateUtil() {}

    public static String today() {
        return new SimpleDateFormat(ISO, Locale.US).format(new Date());
    }

    public static String addDays(String iso, int days) {
        Calendar c = Calendar.getInstance();
        try {
            c.setTime(new SimpleDateFormat(ISO, Locale.US).parse(iso));
        } catch (Exception ignored) {}
        c.add(Calendar.DAY_OF_YEAR, days);
        return new SimpleDateFormat(ISO, Locale.US).format(c.getTime());
    }

    public static int compare(String a, String b) {
        return a.compareTo(b);
    }

    public static String display(String iso) {
        try {
            Date d = new SimpleDateFormat(ISO, Locale.US).parse(iso);
            return new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(d);
        } catch (Exception e) {
            return iso;
        }
    }

    public static long alarmMillis(String iso, int hour, int minute) {
        return SuiteRecurrence.at(iso, String.format(Locale.US, "%02d:%02d", hour, minute));
    }

    public static String fromMillis(long millis) {
        return new SimpleDateFormat(ISO, Locale.US).format(new Date(millis));
    }
}
