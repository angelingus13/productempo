package com.memora.app;

import android.app.Activity;
import com.android.billingclient.api.*;
import org.json.*;
import java.util.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.nio.charset.StandardCharsets;


/** One non-consumable unlock. Debug preview can never be enabled in a release build. */
final class PlusBilling {
 static final String PRODUCT="productempo_plus_lifetime";
 final Activity activity;
 final Runnable changed;
 BillingClient client;
 volatile ProductDetails product;
 volatile boolean owned=false, preview=false, pending=false;
 volatile String price="", message="Plus todavía no está a la venta.";
 boolean connecting=false,closed=false;
 PlusBilling(Activity a,Runnable changed){this.activity=a;this.changed=changed;readCache();}
 boolean configured(){return !BuildConfig.PLAY_BILLING_KEY.isEmpty();}
 static boolean access(boolean debug,boolean owned,boolean preview){return owned||(debug&&preview);}
 boolean allowed(){return access(BuildConfig.DEBUG,owned,preview);}
 void require(){if(!allowed())throw new IllegalStateException("Esta herramienta necesita Productempo Plus.");}
 JSONObject status() throws Exception{return new JSONObject().put("active",allowed()).put("owned",owned).put("preview",BuildConfig.DEBUG&&preview).put("debug",BuildConfig.DEBUG).put("configured",configured()).put("canBuy",configured()&&product!=null&&!owned&&!pending).put("price",price).put("pending",pending).put("message",message);}
 void preview(boolean on){if(!BuildConfig.DEBUG)throw new IllegalStateException("Vista previa no disponible");preview=on;changed.run();}
 java.io.File cache(){return new java.io.File(activity.getNoBackupFilesDir(),"plus-purchase.json");}
 static boolean verify(String key,String data,String signature){
  try {Signature verifier=Signature.getInstance("SHA1withRSA");verifier.initVerify(KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(android.util.Base64.decode(key,android.util.Base64.DEFAULT))));verifier.update(data.getBytes(StandardCharsets.UTF_8));return verifier.verify(android.util.Base64.decode(signature,android.util.Base64.DEFAULT));}catch(Exception e){return false;}
 }
 static boolean validReceipt(Purchase p,String key,String packageName){return p.getPurchaseState()==Purchase.PurchaseState.PURCHASED&&p.getProducts().contains(PRODUCT)&&packageName.equals(p.getPackageName())&&verify(key,p.getOriginalJson(),p.getSignature());}
 boolean valid(Purchase p){return validReceipt(p,BuildConfig.PLAY_BILLING_KEY,activity.getPackageName());}
 void readCache(){
  owned=false;if(!configured())return;
  try(java.io.FileInputStream in=new java.io.FileInputStream(cache());java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
   byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1){if(out.size()+n>65536)return;out.write(bytes,0,n);}
   JSONObject saved=new JSONObject(out.toString("UTF-8"));long age=System.currentTimeMillis()-saved.getLong("checked");
   Purchase p=new Purchase(saved.getString("data"),saved.getString("signature"));owned=age>=0&&age<=7L*86400000&&valid(p)&&p.isAcknowledged();
  }catch(Exception ignored){}
 }
 void store(Purchase p){
  try {JSONObject saved=new JSONObject().put("data",p.getOriginalJson()).put("signature",p.getSignature()).put("checked",System.currentTimeMillis());android.util.AtomicFile file=new android.util.AtomicFile(cache());java.io.FileOutputStream out=file.startWrite();try{out.write(saved.toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(out);}catch(Exception e){file.failWrite(out);throw e;}}catch(Exception e){message="Plus activado. Conecta con Google Play al volver a abrir la app.";}
 }
 void connect(){
  if(closed||!configured())return;readCache();
  if(client==null)client=BillingClient.newBuilder(activity).setListener((result,purchases)->{
   if(result.getResponseCode()==BillingClient.BillingResponseCode.OK){process(purchases,false);}
   else if(result.getResponseCode()==BillingClient.BillingResponseCode.USER_CANCELED){message="Compra cancelada. No se ha activado Plus.";changed.run();}
   else if(result.getResponseCode()==BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED){restore();}
   else{message="No se pudo completar la compra. Inténtalo de nuevo desde Google Play.";changed.run();}
  }).enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()).enableAutoServiceReconnection().build();
  if(client.isReady()){restore();return;}if(connecting)return;connecting=true;
  client.startConnection(new BillingClientStateListener(){public void onBillingSetupFinished(BillingResult result){connecting=false;if(closed)return;if(result.getResponseCode()==0){queryProduct();restore();}else{message="Google Play no está disponible. Puedes seguir usando la versión gratis.";changed.run();}}public void onBillingServiceDisconnected(){}});
 }
 void queryProduct(){
  client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(Collections.singletonList(QueryProductDetailsParams.Product.newBuilder().setProductId(PRODUCT).setProductType(BillingClient.ProductType.INAPP).build())).build(),(result,details)->{
   if(closed)return;product=null;price="";
   if(result.getResponseCode()==0)for(ProductDetails p:details.getProductDetailsList())if(p.getProductId().equals(PRODUCT)&&p.getOneTimePurchaseOfferDetails()!=null){product=p;price=p.getOneTimePurchaseOfferDetails().getFormattedPrice();}
   message=product==null?"Plus aún no está disponible en esta cuenta de Google Play.":"Pago único. Sin renovación automática.";changed.run();
  });
 }
 void restore(){
  if(!configured()){message="Las compras se habilitarán cuando Productempo esté disponible en Google Play.";changed.run();return;}
  if(client==null||!client.isReady()){connect();return;}
  queryProduct();
  client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),(result,purchases)->{if(closed)return;if(result.getResponseCode()==0)process(purchases,true);else{message="No se han podido consultar tus compras. Inténtalo cuando tengas conexión.";changed.run();}});
 }
 void process(List<Purchase> purchases,boolean authoritative){
  if(closed)return;boolean found=false;pending=false;
  if(purchases!=null)for(Purchase p:purchases){if(!p.getProducts().contains(PRODUCT))continue;
   if(p.getPurchaseState()==Purchase.PurchaseState.PENDING){pending=true;message="Pago pendiente de Google Play. Plus se activará cuando se confirme.";continue;}
   if(!valid(p)){message="No se ha podido verificar esta compra.";continue;}found=true;
   if(p.isAcknowledged()){owned=true;store(p);message="Productempo Plus está activo.";}
   else client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.getPurchaseToken()).build(),r->{if(closed)return;if(r.getResponseCode()==0){owned=true;message="Productempo Plus está activo.";restore();}else message="Compra recibida. Falta confirmar su activación; usa Restaurar compras.";changed.run();});
  }
  if(authoritative&&!found){owned=false;cache().delete();if(!pending)message="No hay una compra Plus activa en esta cuenta.";}
  changed.run();
 }
 void buy(){
  if(product==null||!configured()||pending||owned){restore();return;}
  BillingFlowParams.ProductDetailsParams.Builder item=BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product);
  String token=product.getOneTimePurchaseOfferDetails().getOfferToken();if(token!=null&&!token.isEmpty())item.setOfferToken(token);
  BillingResult result=client.launchBillingFlow(activity,BillingFlowParams.newBuilder().setProductDetailsParamsList(Collections.singletonList(item.build())).build());
  if(result.getResponseCode()!=0){message="No se pudo abrir el pago de Google Play.";changed.run();}
 }
 void close(){closed=true;if(client!=null)client.endConnection();}
}
