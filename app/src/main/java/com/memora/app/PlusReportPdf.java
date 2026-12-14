package com.memora.app;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import org.json.*;
import java.io.OutputStream;
final class PlusReportPdf {
 static void write(JSONObject report,OutputStream out)throws Exception{
  PdfDocument pdf=new PdfDocument();try{
   PdfDocument.Page page=pdf.startPage(new PdfDocument.PageInfo.Builder(595,842,1).create());Canvas c=page.getCanvas();Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
   c.drawColor(Color.rgb(245,242,236));p.setColor(Color.rgb(41,45,48));p.setTextSize(28);p.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));c.drawText("Productempo Plus",42,66,p);
   p.setTextSize(16);c.drawText("Informe de enfoque",42,98,p);p.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));p.setTextSize(11);c.drawText(report.getString("start")+" — "+report.getString("end"),42,119,p);
   p.setTextSize(18);c.drawText(report.getInt("current")+" min · últimos 7 días",42,165,p);p.setTextSize(12);c.drawText(report.getInt("previous")+" min en los 7 anteriores · "+report.getInt("sessions")+" sesiones recientes",42,190,p);
   JSONArray days=report.getJSONArray("days");int max=1;for(int i=0;i<days.length();i++)max=Math.max(max,days.getJSONObject(i).getInt("value"));
   for(int i=0;i<days.length();i++){JSONObject d=days.getJSONObject(i);float y=240+i*31;p.setColor(Color.rgb(41,45,48));c.drawText(d.getString("date"),42,y,p);p.setColor(Color.rgb(163,72,48));c.drawRect(145,y-12,145+320f*d.getInt("value")/max,y+2,p);p.setColor(Color.rgb(41,45,48));c.drawText(d.getInt("value")+" min",485,y,p);}
   p.setTextSize(10);c.drawText("Sesiones completadas registradas en este dispositivo. No incluye pausas.",42,727,p);c.drawText("El informe no evalúa ni compara tu rendimiento con otras personas.",42,746,p);
   pdf.finishPage(page);pdf.writeTo(out);
  }finally{pdf.close();}
 }
}
