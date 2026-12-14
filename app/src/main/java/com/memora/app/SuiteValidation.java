package com.memora.app;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Arrays;

/** Validation at the native persistence boundary, shared by imports and UI writes. */
final class SuiteValidation {
    private SuiteValidation() {}

    static void range(JSONObject o, String key, double min, double max) throws Exception {
        if (!o.has(key)) return;
        Object value = o.get(key);
        if (!(value instanceof Number)) throw new IllegalArgumentException("Valor numérico inválido: " + key);
        double n = ((Number) value).doubleValue();
        if (!Double.isFinite(n) || n < min || n > max) throw new IllegalArgumentException("Valor fuera de rango: " + key);
    }
    static void integer(JSONObject o, String key, long min, long max) throws Exception {
        range(o, key, min, max);
        if (o.has(key) && o.getDouble(key) != Math.floor(o.getDouble(key))) throw new IllegalArgumentException("Debe ser un entero: " + key);
    }
    static void bool(JSONObject o, String key) throws Exception {
        if (o.has(key) && !(o.get(key) instanceof Boolean)) throw new IllegalArgumentException("Valor lógico inválido: " + key);
    }
    static void date(JSONObject o, String key, boolean optional) throws Exception {
        String d = o.optString(key, "");
        if (!optional || !d.isEmpty()) SuiteRecurrence.validateDate(d);
    }
    static void time(JSONObject o, String key, boolean optional) throws Exception {
        String t = o.optString(key, "");
        if (!optional || !t.isEmpty()) SuiteRecurrence.validateTime(t);
    }
    static void repeat(JSONObject o) throws Exception {
        String r = o.optString("repeat", "none");
        if (!Arrays.asList("none", "daily", "weekly", "monthly").contains(r)) {
            if (!r.matches("[1-9][0-9]{0,3}") || Integer.parseInt(r) > 3650) throw new IllegalArgumentException("Repetición inválida");
        }
    }
    static void item(JSONObject o) throws Exception {
        String id = o.getString("id"), kind = o.getString("kind");
        if (id.isEmpty() || id.length() > 512 || !Arrays.asList("task", "habit", "log", "event", "session", "project", "filter", "plan", "template").contains(kind)) throw new IllegalArgumentException("Registro inválido");
        if (Arrays.asList("task", "habit", "event", "project", "filter").contains(kind) && o.optString("title").trim().isEmpty()) throw new IllegalArgumentException("El título es obligatorio");
        if(kind.equals("template")) {
            if(o.getString("title").trim().isEmpty())throw new IllegalArgumentException("Escribe un nombre");
            JSONArray steps=o.getJSONArray("steps");
            if(steps.length()<1||steps.length()>100)throw new IllegalArgumentException("Incluye entre 1 y 100 tareas");
            for(int i=0;i<steps.length();i++)if(!(steps.get(i) instanceof String)||steps.getString(i).trim().isEmpty())throw new IllegalArgumentException("Tarea vacía");
            return;
        }
        if (kind.equals("plan")) {
            date(o,"date",false);
            String scope=o.getString("scope");
            if(!Arrays.asList("day","week").contains(scope) || !id.equals("plan-"+scope+"-"+o.getString("date"))) throw new IllegalArgumentException("Plan inválido");
            if(scope.equals("week")) {
                java.util.Calendar c=java.util.Calendar.getInstance();c.setTimeInMillis(SuiteRecurrence.at(o.getString("date"),"12:00"));
                if(c.get(java.util.Calendar.DAY_OF_WEEK)!=java.util.Calendar.MONDAY)throw new IllegalArgumentException("La semana empieza en lunes");
            }
            JSONArray goals=o.getJSONArray("goals"), priorities=o.getJSONArray("priorities");
            if(priorities.length()>3)throw new IllegalArgumentException("Elige hasta tres tareas");
            java.util.HashSet<String> seen=new java.util.HashSet<>();
            for(int i=0;i<priorities.length();i++) {
                Object value=priorities.get(i);
                if(!(value instanceof String)||((String)value).isEmpty()||!seen.add((String)value))throw new IllegalArgumentException("Prioridad inválida o repetida");
            }
            for(int i=0;i<goals.length();i++) {
                JSONObject goal=goals.getJSONObject(i);
                if(!(goal.get("title") instanceof String)||goal.getString("title").trim().isEmpty()||!(goal.get("done") instanceof Boolean))throw new IllegalArgumentException("Objetivo inválido");
            }
            for(String key:Arrays.asList("wins","next"))if(!(o.get(key) instanceof String))throw new IllegalArgumentException("Nota inválida");
            return;
        }
        if (kind.equals("task")) {
            if (!o.has("priority")) o.put("priority", 2);
            integer(o, "priority", 1, 4); bool(o, "done"); date(o, "date", true); time(o, "time", true); repeat(o);
            if ((!o.optString("time").isEmpty() || !o.optString("repeat", "none").equals("none")) && o.optString("date").isEmpty()) throw new IllegalArgumentException("Falta la fecha de la tarea");
            if (!o.has("subtasks")) o.put("subtasks", new JSONArray());
            JSONArray subtasks = o.getJSONArray("subtasks");
            for (int i = 0; i < subtasks.length(); i++) { JSONObject sub = subtasks.getJSONObject(i); if (sub.getString("title").trim().isEmpty()) throw new IllegalArgumentException("Subtarea vacía"); bool(sub, "done"); }
        } else if (kind.equals("habit")) {
            date(o, "start", false); time(o, "time", true); bool(o, "negative"); bool(o, "archived");
            if (!o.has("target")) throw new IllegalArgumentException("Falta la meta");
            range(o, "target", 0, 1000000000);
            if (!o.getString("days").matches("[0-6](,[0-6]){0,6}")) throw new IllegalArgumentException("Días del hábito inválidos");
            HabitRules.validate(o);
        } else if (kind.equals("event")) {
            date(o, "date", false); date(o, "until", true); time(o, "start", false); time(o, "end", false); repeat(o);
            if (o.getString("end").compareTo(o.getString("start")) <= 0 || (!o.optString("until").isEmpty() && o.getString("until").compareTo(o.getString("date")) < 0)) throw new IllegalArgumentException("Horario inválido");
            integer(o, "reminder", -1, 10080);
        } else if (kind.equals("log")) {
            if (o.getString("habit").isEmpty() || !o.has("value")) throw new IllegalArgumentException("Registro de hábito incompleto");
            date(o, "date", false); range(o, "value", 0, 1000000000);
        } else if (kind.equals("session")) {
            taskLink(o);
            if (!o.has("minutes")) throw new IllegalArgumentException("Falta la duración");
            integer(o, "minutes", 1, 240); date(o, "date", false); integer(o, "ended", 0, Long.MAX_VALUE);
        } else if (kind.equals("filter")) {
            if (!o.has("query") || !o.has("filter")) throw new IllegalArgumentException("Filtro incompleto");
        }
    }
    private static void taskLink(JSONObject value) throws Exception {
        if(value.has("taskId") && (!(value.get("taskId") instanceof String) || value.getString("taskId").length() > 512))
            throw new IllegalArgumentException("Vínculo de tarea inválido");
    }
    static void metadata(String key, JSONObject value) throws Exception {
        if (key.equals("settings")) {
            integer(value,"work",1,240); integer(value,"shortBreak",1,120); integer(value,"longBreak",1,240);
            integer(value,"cycles",1,12); integer(value,"daily",1,1000000); integer(value,"weekly",1,1000000);
            bool(value,"auto"); bool(value,"sound"); bool(value,"vibration");
            if(value.has("theme") && !Arrays.asList("light","dark").contains(value.getString("theme"))) throw new IllegalArgumentException("Tema inválido");
        } else if (key.equals("timer")) {
            taskLink(value);
            integer(value,"elapsedEnd",0,Long.MAX_VALUE);integer(value,"clockBoot",-1,Integer.MAX_VALUE);
            if(!value.has("duration")) throw new IllegalArgumentException("Falta la duración del temporizador");
            integer(value,"duration",1,240); integer(value,"count",0,1000000000); bool(value,"running");
            integer(value,"remaining",0,value.getLong("duration")*60000); integer(value,"start",0,Long.MAX_VALUE); integer(value,"end",0,Long.MAX_VALUE);
            if(!Arrays.asList("work","break").contains(value.optString("phase","work")))throw new IllegalArgumentException("Fase inválida");
            if(value.optBoolean("running") && (value.optLong("end")<=0 || value.optLong("start")>value.optLong("end")))throw new IllegalArgumentException("Temporizador activo inválido");
        }
    }
}
