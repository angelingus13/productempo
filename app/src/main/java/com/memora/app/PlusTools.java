package com.memora.app;

import org.json.*;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;

/** Scheduling and batch creation are validated again inside their write transaction. */
final class PlusTools {
 static int minute(String value){SuiteRecurrence.validateTime(value);return Integer.parseInt(value.substring(0,2))*60+Integer.parseInt(value.substring(3));}
 static String clock(int n){return String.format(Locale.US,"%02d:%02d",n/60,n%60);}
 static boolean occurs(JSONObject e,String date)throws Exception{
  String start=e.getString("date"),rule=e.optString("repeat","none"),until=e.optString("until");
  if(date.compareTo(start)<0||(!until.isEmpty()&&date.compareTo(until)>0))return false;
  if(date.equals(start))return true;if(rule.equals("none"))return false;
  if(rule.equals("monthly")){Calendar c=Calendar.getInstance();c.setTimeInMillis(SuiteRecurrence.at(date,"12:00"));return c.get(Calendar.DAY_OF_MONTH)==Math.min(Integer.parseInt(start.substring(8)),c.getActualMaximum(Calendar.DAY_OF_MONTH));}
  java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.US);f.setTimeZone(TimeZone.getTimeZone("UTC"));
  long days=(f.parse(date).getTime()-f.parse(start).getTime())/86400000;
  int interval=rule.equals("daily")?1:rule.equals("weekly")?7:Integer.parseInt(rule);return days%interval==0;
 }
 static JSONObject propose(SuiteStore store,JSONObject request,long now)throws Exception{
  String date=request.getString("date");SuiteRecurrence.validateDate(date);
  if(date.compareTo(DateUtil.fromMillis(now))<0)throw new IllegalArgumentException("Elige hoy o una fecha futura");
  int start=minute(request.getString("start")),end=minute(request.getString("end")),gap=request.getInt("gap");
  if(end<=start||gap<0||gap>60)throw new IllegalArgumentException("Horario o descanso inválido");
  if(date.equals(DateUtil.fromMillis(now))){Calendar c=Calendar.getInstance();c.setTimeInMillis(now);start=Math.max(start,c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE)+1);}
  JSONArray selected=request.getJSONArray("tasks");if(selected.length()<1||selected.length()>50)throw new IllegalArgumentException("Elige entre 1 y 50 tareas");
  List<int[]> busy=new ArrayList<>();Set<String> booked=new HashSet<>(),seen=new HashSet<>();
  JSONArray items=store.reminders();
  for(int i=0;i<items.length();i++){JSONObject item=items.getJSONObject(i);if(item.optString("kind").equals("event")&&occurs(item,date)){busy.add(new int[]{minute(item.getString("start")),minute(item.getString("end"))});booked.add(item.optString("link"));}}
  busy.sort(Comparator.comparingInt(a->a[0]));JSONArray blocks=new JSONArray(),unplaced=new JSONArray();int cursor=start;
  for(int i=0;i<selected.length();i++){
   JSONObject choice=selected.getJSONObject(i);String id=choice.getString("id");int duration=choice.getInt("minutes");
   if(duration<5||duration>240||!seen.add(id))throw new IllegalArgumentException("Duración inválida o tarea repetida");
   JSONObject task=store.item(id);if(task==null||!task.optString("kind").equals("task")||task.optBoolean("done"))throw new IllegalArgumentException("Una tarea ha cambiado. Vuelve a preparar el plan.");
   if(booked.contains("task:"+id)){unplaced.put(new JSONObject().put("title",task.getString("title")).put("reason","Ya tiene un bloque ese día"));continue;}
   int candidate=cursor;for(int[] event:busy)if(candidate<event[1]&&candidate+duration>event[0])candidate=event[1]+gap;
   if(candidate+duration>end){unplaced.put(new JSONObject().put("title",task.getString("title")).put("reason","No cabe en el horario elegido"));continue;}
   blocks.put(new JSONObject().put("id","plusblock-"+date+"-"+id).put("kind","event").put("title",task.getString("title")).put("date",date).put("start",clock(candidate)).put("end",clock(candidate+duration)).put("repeat","none").put("reminder",-1).put("category","Plan Plus").put("color","#a34830").put("link","task:"+id).put("notes","Bloque creado con el planificador Plus"));cursor=candidate+duration+gap;
  }
  return new JSONObject().put("blocks",blocks).put("unplaced",unplaced);
 }
 static int apply(SuiteStore store,JSONObject request,long now)throws Exception{
  SQLiteDatabase db=store.helper.getWritableDatabase();db.beginTransaction();try{
   JSONObject plan=propose(store,request,now);JSONArray blocks=plan.getJSONArray("blocks");
   if(!blocks.toString().equals(request.getJSONArray("preview").toString()))throw new IllegalStateException("La agenda o la hora ha cambiado. Genera una propuesta nueva.");
   for(int i=0;i<blocks.length();i++)store.save(blocks.getJSONObject(i));db.setTransactionSuccessful();return blocks.length();
  }finally{db.endTransaction();}
 }
 static int instantiate(SuiteStore store,JSONObject request)throws Exception{
  String token=request.getString("token"),date=request.getString("date");
  if(!token.matches("[a-zA-Z0-9-]{8,100}"))throw new IllegalArgumentException("Solicitud inválida");SuiteRecurrence.validateDate(date);
  SQLiteDatabase db=store.helper.getWritableDatabase();db.beginTransaction();try{
   JSONObject template=store.item(request.getString("id"));if(template==null||!template.optString("kind").equals("template"))throw new IllegalArgumentException("Plantilla no disponible");
   JSONArray steps=template.getJSONArray("steps");int existing=0;
   for(int i=0;i<steps.length();i++)if(store.item("batch-"+token+"-"+i)!=null)existing++;
   if(existing!=0){if(existing!=steps.length())throw new IllegalStateException("Lote incompleto");db.setTransactionSuccessful();return 0;}
   for(int i=0;i<steps.length();i++)store.save(new JSONObject().put("id","batch-"+token+"-"+i).put("kind","task").put("title",steps.getString(i)).put("date",date).put("priority",2).put("repeat","none").put("subtasks",new JSONArray()).put("notes","Plantilla: "+template.getString("title")));
   db.setTransactionSuccessful();return steps.length();
  }finally{db.endTransaction();}
 }
 static JSONObject report(SuiteStore store,String end)throws Exception{
  SuiteRecurrence.validateDate(end);String first=DateUtil.addDays(end,-13),split=DateUtil.addDays(end,-6);int current=0,previous=0,count=0;Map<String,Integer> daily=new TreeMap<>();
  for(int i=0;i<14;i++)daily.put(DateUtil.addDays(first,i),0);
  JSONArray items=store.snapshot().getJSONArray("items");
  for(int i=0;i<items.length();i++){JSONObject s=items.getJSONObject(i);if(!s.optString("kind").equals("session"))continue;String date=s.getString("date");if(!daily.containsKey(date))continue;int minutes=s.getInt("minutes");daily.put(date,daily.get(date)+minutes);if(date.compareTo(split)>=0){current+=minutes;count++;}else previous+=minutes;}
  JSONArray days=new JSONArray();for(Map.Entry<String,Integer> row:daily.entrySet())days.put(new JSONObject().put("date",row.getKey()).put("value",row.getValue()));
  return new JSONObject().put("start",first).put("end",end).put("current",current).put("previous",previous).put("sessions",count).put("days",days);
 }
}
