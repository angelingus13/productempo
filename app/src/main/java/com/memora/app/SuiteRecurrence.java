package com.memora.app;

import org.json.JSONObject;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Calendar-based recurrence. Invalid dates are rejected; DST gaps move forward by the gap. */
final class SuiteRecurrence {
    static void validateDate(String date) {
        if (!date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new IllegalArgumentException("Fecha inválida");
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        f.setLenient(false);
        ParsePosition position = new ParsePosition(0);
        Date parsed = f.parse(date, position);
        if (parsed == null || position.getIndex() != date.length() || !f.format(parsed).equals(date)) throw new IllegalArgumentException("Fecha inválida");
    }
    static void validateTime(String time) {
        if (!time.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")) throw new IllegalArgumentException("Hora inválida");
    }
    static long at(String date, String time) {
        validateDate(date); validateTime(time);
        Calendar c = Calendar.getInstance();
        c.clear();
        c.setLenient(true); // Only the already validated local wall clock may need DST normalization.
        c.set(Integer.parseInt(date.substring(0,4)), Integer.parseInt(date.substring(5,7))-1,
            Integer.parseInt(date.substring(8,10)), Integer.parseInt(time.substring(0,2)), Integer.parseInt(time.substring(3,5)), 0);
        return c.getTimeInMillis();
    }
    static String nextDate(String date, String rule, int anchor) {
        validateDate(date);
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(at(date,"12:00"));
        if (rule.equals("monthly")) {
            c.set(Calendar.DAY_OF_MONTH,1); c.add(Calendar.MONTH,1);
            c.set(Calendar.DAY_OF_MONTH, Math.min(Math.max(1,anchor),c.getActualMaximum(Calendar.DAY_OF_MONTH)));
        } else {
            int days = rule.equals("weekly") ? 7 : rule.equals("daily") ? 1 : Integer.parseInt(rule);
            if(days<1||days>3650)throw new IllegalArgumentException("Repetición inválida");
            c.add(Calendar.DATE, days);
        }
        return DateUtil.fromMillis(c.getTimeInMillis());
    }
    static long nextAlarm(JSONObject o, long now) throws Exception {
        if (o.optBoolean("archived") || o.optBoolean("done")) return 0;
        String kind = o.optString("kind");
        if (kind.equals("habit")) {
            String time=o.optString("time"); if(time.isEmpty())return 0;
            String first = DateUtil.fromMillis(now), start=o.getString("start"); validateDate(start);
            if(start.compareTo(first)>0)first=start;
            Calendar c=Calendar.getInstance();c.setTimeInMillis(at(first,"12:00"));
            for(int n=0;n<8;n++,c.add(Calendar.DATE,1)) {
                String day=DateUtil.fromMillis(c.getTimeInMillis());
                String dow=String.valueOf(c.get(Calendar.DAY_OF_WEEK)-1);
                if(!java.util.Arrays.asList(o.optString("days","0,1,2,3,4,5,6").split(",")).contains(dow))continue;
                long alarm=at(day,time);if(alarm>now)return alarm;
            }
            return 0;
        }
        if(kind.equals("event")) {
            int reminder=o.optInt("reminder",-1);if(reminder<0)return 0;
            String day=o.getString("date"),time=o.getString("start"),rule=o.optString("repeat","none"),until=o.optString("until");
            int anchor=Integer.parseInt(day.substring(8));
            for(int n=0;n<40000;n++) {
                if(!until.isEmpty()&&day.compareTo(until)>0)return 0;
                long alarm=at(day,time)-reminder*60000L;if(alarm>now)return alarm;
                if(rule.equals("none"))return 0;
                day=nextDate(day,rule,anchor);
            }
            return 0;
        }
        if(kind.equals("task")) {
            String day=o.optString("date"),time=o.optString("time");
            if(day.isEmpty()||time.isEmpty())return 0;
            long alarm=at(day,time);return alarm>now?alarm:0;
        }
        return 0;
    }
}
