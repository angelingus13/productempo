package com.memora.app;
import android.app.*;
import android.os.*;
import android.content.*;
import android.webkit.*;
import android.view.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

public class SuiteActivity extends Activity {
 WebView web; SuiteStore store; PlusBilling billing; DrivePanel drivePanel; FocusBackupUi focusBackupUi;
 @Override public void onCreate(Bundle b){super.onCreate(b);store=new SuiteStore(this);web=new WebView(this);android.widget.FrameLayout root=new android.widget.FrameLayout(this);root.addView(web,new android.widget.FrameLayout.LayoutParams(-1,-1));setContentView(root);
  web.setBackgroundColor(0xfff5f2ec);root.setOnApplyWindowInsetsListener((v,i)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());android.graphics.Insets keyboard=i.getInsets(WindowInsets.Type.ime());v.setPadding(bars.left,bars.top,bars.right,Math.max(bars.bottom,keyboard.bottom));}else v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
  WebSettings s=web.getSettings();s.setTextZoom(Math.round(getResources().getConfiguration().fontScale * 100));s.setJavaScriptEnabled(true);s.setBlockNetworkLoads(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setDomStorageEnabled(false);
  web.setWebViewClient(new WebViewClient(){@Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}@Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){if(!r.getUrl().toString().startsWith("file:///android_asset/"))return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));return null;}});
  if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,()->web.evaluateJavascript("if(window.handleBack)handleBack()",null));
  billing=new PlusBilling(this,()->runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()&&web!=null)web.evaluateJavascript("if(window.plusChanged)plusChanged()",null);}));
  web.addJavascriptInterface(new Bridge(),"Native");web.loadUrl("file:///android_asset/index.html");

 }
 @Override public void onBackPressed(){if(web!=null)web.evaluateJavascript("if(window.handleBack)handleBack()",null);else super.onBackPressed();}
 @Override protected void onResume(){super.onResume();if(billing!=null)billing.connect();SuiteAlarm.tick(this);SuiteAlarm.restore(this);SyncAlarms.request(this);if(web!=null)web.evaluateJavascript("if(window.refresh)refresh()",null);}
 void openFocusBackup(){if(focusBackupUi==null)focusBackupUi=new FocusBackupUi(this);focusBackupUi.open();}
 @Override protected void onDestroy(){if(focusBackupUi!=null)focusBackupUi.close();if(drivePanel!=null)drivePanel.close();if(billing!=null)billing.close();if(web!=null){web.removeJavascriptInterface("Native");web.destroy();}store.helper.close();super.onDestroy();}
 class Bridge {
  private DatabaseHelper.Review lastReview;

  private JSONObject reviewResult(Topic topic) throws JSONException {
   JSONObject result = new JSONObject().put("ok", true).put("id", topic.id)
       .put("nextDue", topic.nextDue).put("active", topic.active);
   if (!NotificationScheduler.replace(SuiteActivity.this, topic))
    result.put("reminderWarning", "No se pudo actualizar el aviso de repaso.");
   return result;
  }

  @JavascriptInterface public String call(String action,String raw){try{
   JSONObject p=new JSONObject(raw);
   switch(action){
    case "editorDrafts":return EditorDrafts.handle(SuiteActivity.this,p).toString();
    case "saveEditor":{JSONObject item=p.getJSONObject("item");EditorDrafts.save(store,item,p.get("expected"));SuiteAlarm.schedule(SuiteActivity.this,item.getString("id"),item.optString("title","Recordatorio"),item.optLong("alarm"));if(item.optLong("alarm")>0)ensureNotificationPermission();return store.item(item.getString("id")).toString();}
    case "quickDraft":return QuickDraft.handle(SuiteActivity.this,p).toString();
    case "driveOpen":runOnUiThread(()->{if(drivePanel==null)drivePanel=new DrivePanel(SuiteActivity.this);drivePanel.show();});break;
    case "plusStatus":return billing.status().toString();
    case "plusPreview":billing.preview(p.getBoolean("on"));break;
    case "plusBuy":runOnUiThread(()->billing.buy());break;
    case "plusRestore":runOnUiThread(()->billing.restore());break;
    case "plusPlan":billing.require();return PlusTools.propose(store,p,System.currentTimeMillis()).toString();
    case "plusApply":billing.require();return new JSONObject().put("count",PlusTools.apply(store,p,System.currentTimeMillis())).toString();
    case "plusTemplate":billing.require();return new JSONObject().put("count",PlusTools.instantiate(store,p)).toString();
    case "plusReport":billing.require();return PlusTools.report(store,DateUtil.today()).toString();
    case "plusPdf":billing.require();runOnUiThread(()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/pdf").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"productempo-informe.pdf"),22));break;
    case "load": SuiteAlarm.tick(SuiteActivity.this);JSONObject root=store.snapshot();if(!root.getJSONObject("meta").has("settings")){JSONObject initial=new JSONObject().put("theme",getSharedPreferences("settings",MODE_PRIVATE).getBoolean("dark",false)?"dark":"light");store.meta("settings",initial);root.getJSONObject("meta").put("settings",initial);}return root.toString();
    case "save": if(p.optString("kind").equals("template"))billing.require(); if(p.optString("kind").equals("habit")||p.optString("kind").equals("event"))p.put("alarm",SuiteRecurrence.nextAlarm(p,System.currentTimeMillis()));if(p.optString("kind").equals("log"))store.saveHabitLog(p);else if(p.optString("kind").equals("habit"))HabitRules.save(store,p,DateUtil.today());else store.save(p);SuiteAlarm.schedule(SuiteActivity.this,p.getString("id"),p.optString("title","Recordatorio"),p.optLong("alarm"));if(p.optLong("alarm")>0)ensureNotificationPermission();break;
    case "trashList":return SuiteTrash.list(store).toString();
    case "trashRestore":{String restoredId=p.getString("id");JSONObject restored=SuiteTrash.restore(store,restoredId);SuiteAlarm.restore(SuiteActivity.this);if(restored.optString("kind").equals("topic")){Topic topic=store.helper.getTopic(restored.getJSONObject("topicRow").getLong("id"));if(topic!=null&&DateUtil.alarmMillis(topic.nextDue,topic.reminderHour,topic.reminderMinute)>System.currentTimeMillis())NotificationScheduler.schedule(SuiteActivity.this,topic);}break;}
    case "trashPurge":SuiteTrash.purge(store,p.getString("id"));break;
    case "delete":SuiteTrash.delete(store,p.getString("id"));SuiteAlarm.schedule(SuiteActivity.this,p.getString("id"),"",0);break;
    case "meta":{String key=p.getString("key");JSONObject value=p.getJSONObject("value");if(!key.equals("settings")&&!key.equals("timer"))throw new IllegalArgumentException("Ajuste no permitido");if(key.equals("timer"))SuiteAlarm.configureTimer(SuiteActivity.this,store,value);else{store.meta(key,value);getSharedPreferences("settings",MODE_PRIVATE).edit().putBoolean("dark",value.optString("theme").equals("dark")).apply();}break;}
    case "timerCommand":SuiteAlarm.timerCommand(SuiteActivity.this,p.getString("command"));if(p.getString("command").equals("start"))ensureNotificationPermission();break;
    case "taskComplete":SuiteTasks.setCompleted(store,p.getString("id"),p.getBoolean("done"),System.currentTimeMillis());SuiteAlarm.restore(SuiteActivity.this);break;
    case "exit":runOnUiThread(()->finish());break;
    case "chrome":runOnUiThread(()->{boolean dark=p.optBoolean("dark");int color=dark?0xff1b1c1e:0xfff5f2ec;web.setBackgroundColor(color);getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(color));getWindow().setStatusBarColor(color);getWindow().setNavigationBarColor(color);int flags=dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;if(Build.VERSION.SDK_INT>=26&&!dark)flags|=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;getWindow().getDecorView().setSystemUiVisibility(flags);});break;
    case "notifications":runOnUiThread(()->startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName()))));break;
    case "saveTopicEditor":{JSONObject saved=TopicEdits.save(store,p);Topic t=store.helper.getTopic(saved.getLong("id"));NotificationScheduler.cancel(SuiteActivity.this,t.id);NotificationScheduler.schedule(SuiteActivity.this,t);if(t.active)ensureNotificationPermission();return saved.toString();}
    case "saveTopic":saveTopic(p);break;
    case "addCategory":if(p.getString("name").trim().isEmpty())throw new Exception("Escribe un nombre");store.helper.addCategory(p.getString("name"));break;
    case "renameCategory":if(p.getString("name").trim().isEmpty())throw new Exception("Escribe un nombre");store.helper.renameCategory(p.getString("oldName"),p.getString("name"));break;
    case "deleteCategory":store.helper.deleteCategory(p.getString("oldName"));break;
    case "deleteTopic":{long id=p.getLong("id");android.database.sqlite.SQLiteDatabase database=store.helper.getWritableDatabase();database.beginTransaction();try{store.helper.deleteTopic(id);database.setTransactionSuccessful();}finally{database.endTransaction();}NotificationScheduler.cancel(SuiteActivity.this,id);break;}
    case "legacy":runOnUiThread(()->startActivity(new Intent(SuiteActivity.this,MainActivity.class)));break;
    case "editTopic":runOnUiThread(()->{Intent i=new Intent(SuiteActivity.this,TopicEditorActivity.class);if(p.optLong("id")>0)i.putExtra("topic_id",p.optLong("id"));startActivity(i);});break;
    case "review": {
     DatabaseHelper.Review review = store.helper.recordReview(p.getLong("id"), p.optString("grade", "good"));
     if (review == null) throw new IllegalStateException("El tema ya no existe.");
     lastReview = review;
     return reviewResult(review.topic).put("undoToken", review.token).toString();
    }
    case "undoReview": {
     Topic topic = store.helper.undoReview(lastReview, p.getLong("id"), p.optString("undoToken"));
     if (topic == null) throw new IllegalStateException("El repaso ha cambiado o ya no se puede deshacer.");
     lastReview = null;
     return reviewResult(topic).toString();
    }
    case "recover":runOnUiThread(()->new AlertDialog.Builder(SuiteActivity.this).setTitle("Recuperar datos anteriores").setMessage("¿Restaurar el estado anterior a la última importación? Se vaciará la papelera. Recupera antes lo que quieras conservar.").setNegativeButton("Cancelar",null).setPositiveButton("Recuperar",(d,w)->{try(android.database.Cursor c=store.helper.getReadableDatabase().rawQuery("SELECT value FROM suite_meta WHERE key='recovery'",null)){if(!c.moveToFirst())throw new Exception("No existe una copia anterior");restoreBackup(new JSONObject(c.getString(0)).getString("backup"));web.evaluateJavascript("refresh()",null);}catch(Exception e){android.widget.Toast.makeText(SuiteActivity.this,e.getMessage(),android.widget.Toast.LENGTH_LONG).show();}}).show());break;
    case "export":runOnUiThread(()->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"productempo-backup.json"),20));break;
    case "import":runOnUiThread(()->new AlertDialog.Builder(SuiteActivity.this).setTitle("Restaurar copia").setMessage("Reemplazará los datos incluidos en la copia. Se vaciará la papelera. Recupera antes lo que quieras conservar. Se guardará una copia de recuperación local. Exporta primero para conservar una copia externa.").setNegativeButton("Cancelar",null).setPositiveButton("Elegir copia",(d,w)->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),21)).show());break;
    case "exact":runOnUiThread(()->{if(Build.VERSION.SDK_INT>=31)startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:"+getPackageName())));});break;
    case "focusShield":runOnUiThread(()->FocusShield.open(SuiteActivity.this));break;
    case "focus":runOnUiThread(()->{if(p.optBoolean("on"))getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);});break;
   }
   return "{\"ok\":true}";
  }catch(Exception e){return "{\"error\":"+JSONObject.quote(e.getMessage()==null?"Error":e.getMessage())+"}";}}
 }
 void ensureNotificationPermission(){if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED&&!getSharedPreferences("settings",MODE_PRIVATE).getBoolean("notification_requested",false))runOnUiThread(()->{getSharedPreferences("settings",MODE_PRIVATE).edit().putBoolean("notification_requested",true).apply();requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},12);});}
 void saveTopic(JSONObject p) throws Exception {
  String title=p.getString("title").trim();if(title.isEmpty()||title.length()>180)throw new Exception("Escribe un título de hasta 180 caracteres");
  String intervals=p.getString("intervals");for(String part:intervals.split(",",-1)){int n=Integer.parseInt(part.trim());if(n<1||n>36500)throw new Exception("Intervalo inválido");}
  String due=p.getString("nextDue"),time=p.getString("time");SuiteRecurrence.at(due,time);
  long id=p.optLong("id");Topic t=id>0?store.helper.getTopic(id):new Topic();if(t==null)throw new Exception("El tema ya no existe");
  t.title=title;t.category=p.optString("category");t.notes=p.optString("notes");t.intervals=intervals;t.nextDue=due;t.color=p.optString("color","#28624e");t.active=p.optBoolean("active",true);
  t.reminderHour=Integer.parseInt(time.split(":")[0]);t.reminderMinute=Integer.parseInt(time.split(":")[1]);if(t.icon==null)t.icon="●";
  if(id>0)store.helper.updateTopic(t);else t.id=store.helper.insertTopic(t);
  NotificationScheduler.cancel(this,t.id);NotificationScheduler.schedule(this,t);if(t.active)ensureNotificationPermission();
 }
 void restoreBackup(String raw) throws Exception {
  JSONObject old=store.snapshot();store.restore(raw);
  if (web != null) web.evaluateJavascript("if(window.resetStudy)resetStudy()",null);
  JSONArray items=old.getJSONArray("items");for(int n=0;n<items.length();n++)SuiteAlarm.schedule(this,items.getJSONObject(n).getString("id"),"",0);
  JSONArray topics=old.getJSONArray("topics");for(int n=0;n<topics.length();n++)NotificationScheduler.cancel(this,topics.getJSONObject(n).getLong("id"));
  SuiteAlarm.restore(this);NotificationScheduler.rescheduleAll(this);
  JSONObject settings=store.snapshot().getJSONObject("meta").optJSONObject("settings");if(settings!=null)getSharedPreferences("settings",MODE_PRIVATE).edit().putBoolean("dark",settings.optString("theme").equals("dark")).apply();
 }
 @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==FocusBackupUi.EXPORT||request==FocusBackupUi.IMPORT){if(focusBackupUi==null)focusBackupUi=new FocusBackupUi(this);focusBackupUi.result(request,result,data);return;}if(request==DriveAuthorization.REQUEST){if(drivePanel!=null)drivePanel.result(request,result,data);else android.widget.Toast.makeText(this,"La conexión se interrumpió al cerrar la pantalla. Vuelve a conectar Drive.",android.widget.Toast.LENGTH_LONG).show();return;}if(result!=RESULT_OK||data==null)return;
  try{
   if(request==22){billing.require();try(OutputStream out=getContentResolver().openOutputStream(data.getData())){PlusReportPdf.write(PlusTools.report(store,DateUtil.today()),out);}android.widget.Toast.makeText(this,"Informe guardado",android.widget.Toast.LENGTH_LONG).show();return;}
   if(request==20){try(OutputStream out=getContentResolver().openOutputStream(data.getData())){out.write(store.snapshot().toString(2).getBytes(StandardCharsets.UTF_8));}}
   else if(request==21){String raw;try(InputStream in=getContentResolver().openInputStream(data.getData());ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>20*1024*1024)throw new Exception("Copia demasiado grande (máximo 20 MB)");out.write(b,0,n);}raw=out.toString("UTF-8");}restoreBackup(raw);web.evaluateJavascript("refresh()",null);}
   android.widget.Toast.makeText(this,"Copia procesada correctamente",android.widget.Toast.LENGTH_LONG).show();
  }catch(Exception e){new AlertDialog.Builder(this).setMessage("No se pudo procesar la copia: "+e.getMessage()).setPositiveButton("Aceptar",null).show();}
 }
}
