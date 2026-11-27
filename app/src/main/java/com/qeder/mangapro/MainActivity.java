package com.qeder.mangapro;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.common.model.DownloadConditions;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private final AtomicBoolean cancelled=new AtomicBoolean();
 private volatile boolean busy=false, translating=false;
 private Bitmap original, translated;
 private ImageView image;private TextView status,log;private ProgressBar progress;
 private Spinner language;private Button pick,run,save,toggle,stop,edit;
 private boolean showOriginal=false;
 private final List<Region> regions=new ArrayList<>();
 private final String[] codes={"en","ja","ko","zh"};
 static final class Region {
  Rect rect;String source,target;float confidence,angle;boolean applied;
  Region(Rect r,String s,String t,float c,float a){rect=r;source=s;target=t;confidence=c;angle=a;}
 }
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(12),dp(10),dp(12),dp(10));root.setBackgroundColor(0xff111827);
  TextView title=new TextView(this);title.setText("QEDER  /  MANGA PRO");title.setTextSize(23);title.setTextColor(0xffe0e7ff);root.addView(title);
  status=new TextView(this);status.setTextColor(0xffd1d5db);status.setText("Android RC1 • Görsel seçin");root.addView(status);
  language=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"İngilizce → Türkçe","Japonca → Türkçe","Korece → Türkçe","Çince → Türkçe"});language.setAdapter(adapter);root.addView(language);
  LinearLayout actions=new LinearLayout(this);root.addView(actions);
  pick=button(actions,"Görsel seç",v->open());run=button(actions,"Çevir",v->start());stop=button(actions,"İptal",v->{cancelled.set(true);status.setText("İptal isteniyor…");});
  LinearLayout actions2=new LinearLayout(this);root.addView(actions2);
  toggle=button(actions2,"Önce / sonra",v->{showOriginal=!showOriginal;refreshImage();});
  edit=button(actions2,"Metin düzenle",v->editRegion());
  save=button(actions2,"PNG kaydet",v->export());
  progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);root.addView(progress);
  image=new ImageView(this);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackgroundColor(0xff080b11);
  root.addView(image,new LinearLayout.LayoutParams(-1,0,1));
  log=new TextView(this);log.setTextColor(0xffa5b4fc);log.setTextSize(12);
  ScrollView scroll=new ScrollView(this);scroll.addView(log);root.addView(scroll,new LinearLayout.LayoutParams(-1,dp(100)));
  setContentView(root);controls();
 }
 int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 Button button(LinearLayout row,String label,View.OnClickListener listener){
  Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setOnClickListener(listener);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));return b;
 }
 void controls(){pick.setEnabled(!busy);run.setEnabled(!busy&&original!=null);stop.setEnabled(busy&&translating);save.setEnabled(!busy&&translated!=null);toggle.setEnabled(!busy&&translated!=null);edit.setEnabled(!busy&&!regions.isEmpty());language.setEnabled(!busy);}
 void refreshImage(){image.setImageBitmap(showOriginal||translated==null?original:translated);}
 void open(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("image/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,101);}
 void export(){Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("image/png");i.putExtra(Intent.EXTRA_TITLE,"QEDER_Turkce.png");startActivityForResult(i,102);}
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(result!=RESULT_OK||data==null||data.getData()==null||busy)return;
  Uri uri=data.getData();
  if(request==101){
   busy=true;controls();status.setText("Görsel yükleniyor…");
   worker.execute(()->{
    try{
     Bitmap b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),(decoder,info,src)->{
      long px=(long)info.getSize().getWidth()*info.getSize().getHeight();
      long limit=Math.min(12_000_000L,Runtime.getRuntime().maxMemory()/20);
      if(px>limit)throw new IllegalArgumentException("Görsel cihazın güvenli bellek sınırını aşıyor; küçültülmedi.");
      decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
     });
     runOnUiThread(()->{if(isDestroyed())return;original=b;translated=null;regions.clear();showOriginal=true;refreshImage();log.setText("");finish("Görsel hazır: "+b.getWidth()+" × "+b.getHeight());});
    }catch(Exception e){runOnUiThread(()->finish("Görsel açılamadı: "+e.getMessage()));}
   });
  }else if(request==102){
   busy=true;controls();Bitmap snapshot=translated;
   worker.execute(()->{try(OutputStream out=getContentResolver().openOutputStream(uri)){
    if(out==null||!snapshot.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG yazılamadı");
    runOnUiThread(()->finish("PNG kaydedildi. Orijinal dosya değişmedi."));
   }catch(Exception e){runOnUiThread(()->finish("Kaydetme hatası: "+e.getMessage()));}});
  }
 }
 TextRecognizer recognizer(String code){
  switch(code){
   case "ja":return TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
   case "ko":return TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
   case "zh":return TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
   default:return TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
  }
 }
 void checkCancel() throws InterruptedException {if(cancelled.get()||Thread.currentThread().isInterrupted())throw new InterruptedException("İptal edildi");}
 void finish(String message){if(isDestroyed())return;busy=false;translating=false;status.setText(message);controls();}
 void stage(String message,int percent){runOnUiThread(()->{if(!isDestroyed()){status.setText(message);progress.setProgress(percent);}});}
 void start(){
  if(busy||original==null)return;
  String code=codes[language.getSelectedItemPosition()];Bitmap input=original;
  busy=true;translating=true;cancelled.set(false);controls();progress.setProgress(0);
  worker.execute(()->{
   TextRecognizer ocr=null;Translator translator=null;
   long start=System.nanoTime();
   try{
    stage("OCR çalışıyor…",5);ocr=recognizer(code);
    Text detected=Tasks.await(ocr.process(InputImage.fromBitmap(input,0)),120,TimeUnit.SECONDS);
    checkCancel();
    if(detected.getTextBlocks().isEmpty())throw new IllegalStateException("Metin bulunamadı; orijinal korundu.");
    stage("Dil modeli hazırlanıyor (ilk indirmede Wi-Fi veya mobil veri kullanılabilir)…",20);
    translator=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(code).setTargetLanguage(TranslateLanguage.TURKISH).build());
    Tasks.await(translator.downloadModelIfNeeded(new DownloadConditions.Builder().build()),300,TimeUnit.SECONDS);
    checkCancel();
    List<Region> found=new ArrayList<>();
    List<Text.TextBlock> blocks=detected.getTextBlocks();int i=0;
    for(Text.TextBlock block:blocks){
     checkCancel();Rect r=block.getBoundingBox();i++;
     if(r==null||block.getText().trim().isEmpty())continue;
     float conf=1,angle=0;
     for(Text.Line line:block.getLines()){conf=Math.min(conf,line.getConfidence());angle=Math.max(angle,Math.abs(line.getAngle()));}
     if(block.getLines().isEmpty())conf=0;
     String source=block.getText().replace('\n',' ').trim();
     String target="";
     if(conf>=.75f&&angle<=8){try{target=Tasks.await(translator.translate(source),45,TimeUnit.SECONDS);}catch(ExecutionException ex){target="";}}
     found.add(new Region(new Rect(r),source,target,conf,angle));
     stage("Çeviri "+i+"/"+blocks.size(),20+65*i/blocks.size());
    }
    checkCancel();Bitmap out=render(input,found);
    checkCancel();long sec=(System.nanoTime()-start)/1_000_000_000;
    runOnUiThread(()->{if(isDestroyed())return;regions.clear();regions.addAll(found);translated=out;showOriginal=false;refreshImage();report();progress.setProgress(100);finish("İşlem bitti • "+sec+" sn");});
   }catch(Exception e){runOnUiThread(()->finish(cancelled.get()?"İptal edildi; önceki sonuç korundu.":"İşlem durdu: "+e.getMessage()));}
   finally{if(ocr!=null)ocr.close();if(translator!=null)translator.close();}
  });
 }
 Bitmap render(Bitmap input,List<Region> found){
  Bitmap out=input.copy(Bitmap.Config.ARGB_8888,true);
  if(out==null)throw new IllegalStateException("Yetersiz bellek");
  for(Region r:found){
   if(translating&&cancelled.get())throw new CancellationException();
   List<Rect> others=new ArrayList<>();
   for(Region other:found)if(other!=r)others.add(other.rect);
   r.applied=Quality.acceptable(r.confidence,r.angle,r.source,r.target)&&Renderer.apply(input,out,r.rect,r.target,others);
  }return out;
 }
 void report(){StringBuilder s=new StringBuilder();int done=0;
  for(Region r:regions){if(r.applied)done++;s.append(r.applied?"✓ ":"! Korundu: ").append(r.source).append(" → ").append(r.target).append('\n');}
  log.setText("Dizildi: "+done+"/"+regions.size()+" | Korunan alanları elle inceleyin.\n"+s);
 }
 void editRegion(){
  if(busy||regions.isEmpty())return;
  String[] labels=new String[regions.size()];for(int i=0;i<labels.length;i++)labels[i]=(i+1)+". "+regions.get(i).source;
  new android.app.AlertDialog.Builder(this).setTitle("Metin bölgesi").setItems(labels,(d,n)->{
   Region r=regions.get(n);LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
   EditText src=new EditText(this);src.setHint("OCR");src.setText(r.source);form.addView(src);
   EditText tr=new EditText(this);tr.setHint("Türkçe");tr.setText(r.target);form.addView(tr);
   new android.app.AlertDialog.Builder(this).setTitle("OCR ve Türkçe metin").setView(form).setNegativeButton("Vazgeç",null).setPositiveButton("Uygula",(dialog,w)->{
    r.source=src.getText().toString();r.target=tr.getText().toString();
    // User-reviewed text still passes geometry/white-area guards.
    r.confidence=1;busy=true;controls();
    worker.execute(()->{try{Bitmap out=render(original,regions);runOnUiThread(()->{translated=out;showOriginal=false;refreshImage();report();finish("Düzenleme tamamlandı.");});}catch(Exception ex){runOnUiThread(()->finish("Düzenleme başarısız: "+ex.getMessage()));}});
   }).show();
  }).show();
 }
 @Override protected void onDestroy(){cancelled.set(true);worker.shutdownNow();super.onDestroy();}
}
