package com.qeder.mangapro;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.content.*;
import android.net.Uri;
import android.graphics.*;
import android.provider.DocumentsContract;
import android.view.*;
import android.widget.*;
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
 private volatile boolean busy=false,translating=false;
 private final List<Page> pages=new ArrayList<>();
 private int active=0;
 private Bitmap original,translated;
 private ImageView image;private TextView status,log;private ProgressBar progress;
 private Spinner language,pageSpinner;private Button pick,run,save,toggle,stop,edit,batchSave,manual,cleanView,diagnostic;
 private boolean showOriginal=false,updatingSpinner=false;
 private final String[] codes={"en","ja","ko","zh"};
 static final class Region {
  Rect rect;List<Rect> lines=new ArrayList<>();List<int[]> polygons=new ArrayList<>();String source="",target="",reason="",rawSource="",reviewReason="",cleanCheck="";float confidence,angle;int balloonId,fontPx,minFontPx;boolean applied,geometryReview;Rect manualBox;
  Region(Rect r){rect=new Rect(r);}
 }
 static final class Page {
  final Uri uri;File output,cleanOutput;String state="Bekliyor",languageCode;List<Region> regions=new ArrayList<>();
  Page(Uri u){uri=u;}
 }
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(12),dp(8),dp(12),dp(8));root.setBackgroundColor(0xff111827);
  TextView title=new TextView(this);title.setText("QEDER / MANGA PRO • RC15");title.setTextSize(21);title.setTextColor(0xffe0e7ff);root.addView(title);
  status=new TextView(this);status.setTextColor(0xffd1d5db);status.setText("Bir veya daha fazla görsel seçin");root.addView(status);
  language=new Spinner(this);language.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"İngilizce → Türkçe","Japonca → Türkçe","Korece → Türkçe","Çince → Türkçe"}));root.addView(language);
  pageSpinner=new Spinner(this);root.addView(pageSpinner);
  pageSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
   public void onNothingSelected(android.widget.AdapterView<?> p){}
   public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){if(!updatingSpinner&&!busy&&position!=active&&position<pages.size())preview(position);}
  });
  LinearLayout actions=new LinearLayout(this);root.addView(actions);
  pick=button(actions,"Görseller",v->open());run=button(actions,"Tümünü çevir",v->start());stop=button(actions,"İptal",v->{cancelled.set(true);status.setText("İptal isteniyor…");});
  LinearLayout actions2=new LinearLayout(this);root.addView(actions2);
  toggle=button(actions2,"Önce / sonra",v->{showOriginal=!showOriginal;refreshImage();});
  edit=button(actions2,"Metin düzenle",v->editRegion());save=button(actions2,"PNG kaydet",v->export());
  LinearLayout actions3=new LinearLayout(this);root.addView(actions3);batchSave=button(actions3,"Tüm PNG kaydet",v->exportAll());manual=button(actions3,"Balon elle seç",v->manualSelect());
  LinearLayout diagnostics=new LinearLayout(this);root.addView(diagnostics);cleanView=button(diagnostics,"Temizliği gör",v->showClean());diagnostic=button(diagnostics,"OCR raporu",v->exportDiagnostic());
  progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);root.addView(progress);
  image=new ImageView(this);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackgroundColor(0xff080b11);
  root.addView(image,new LinearLayout.LayoutParams(-1,0,1));
  log=new TextView(this);log.setTextColor(0xffa5b4fc);log.setTextSize(12);log.setTextIsSelectable(true);
  ScrollView scroll=new ScrollView(this);scroll.addView(log);root.addView(scroll,new LinearLayout.LayoutParams(-1,dp(110)));
  setContentView(root);controls();
 }
 int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
 Button button(LinearLayout row,String label,View.OnClickListener listener){Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setOnClickListener(listener);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));return b;}
 Page current(){return pages.isEmpty()?null:pages.get(active);}
 void controls(){
  Page p=current();boolean ready=p!=null&&p.output!=null&&p.output.isFile();
  pick.setEnabled(!busy);run.setEnabled(!busy&&!pages.isEmpty());stop.setEnabled(busy&&translating);
  save.setEnabled(!busy&&ready);toggle.setEnabled(!busy&&translated!=null);edit.setEnabled(!busy&&p!=null&&original!=null&&!p.regions.isEmpty());
  diagnostic.setEnabled(!busy&&p!=null&&original!=null&&!p.regions.isEmpty());
  cleanView.setEnabled(!busy&&p!=null&&p.cleanOutput!=null&&p.cleanOutput.isFile());
  manual.setEnabled(!busy&&p!=null&&original!=null);language.setEnabled(!busy);pageSpinner.setEnabled(!busy&&!pages.isEmpty());
  boolean any=false;for(Page x:pages)if(x.output!=null&&x.output.isFile()){any=true;break;}batchSave.setEnabled(!busy&&any);
 }
 void refreshImage(){image.setImageBitmap(showOriginal||translated==null?original:translated);}
 void clearPreview(){image.setImageDrawable(null);original=null;translated=null;}
 void refreshPages(){
  updatingSpinner=true;
  List<String> labels=new ArrayList<>();for(int i=0;i<pages.size();i++)labels.add("Sayfa "+(i+1)+"/"+pages.size()+" • "+pages.get(i).state);
  pageSpinner.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels));
  if(!pages.isEmpty())pageSpinner.setSelection(active,false);updatingSpinner=false;
 }
 void open(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("image/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(i,101);}
 void export(){Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("image/png");i.putExtra(Intent.EXTRA_TITLE,String.format(Locale.ROOT,"QEDER_%04d.png",active+1));startActivityForResult(i,102);}
 void exportAll(){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),103);}
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(result!=RESULT_OK||data==null||busy)return;
  Uri uri=data.getData();
  if(request==101){
   LinkedHashSet<Uri> selected=new LinkedHashSet<>();
   if(data.getClipData()!=null)for(int i=0;i<data.getClipData().getItemCount();i++){Uri u=data.getClipData().getItemAt(i).getUri();if(u!=null)selected.add(u);}
   if(uri!=null)selected.add(uri);if(selected.isEmpty())return;
   clearPreview();
   for(Page p:pages){if(p.output!=null)p.output.delete();if(p.cleanOutput!=null)p.cleanOutput.delete();}
   pages.clear();for(Uri u:selected)pages.add(new Page(u));active=0;refreshPages();preview(0);
  }else if(request==102&&uri!=null&&current()!=null&&current().output!=null){
   File source=current().output;busy=true;controls();
   worker.execute(()->{try{copyTo(source,uri);runOnUiThread(()->finish("PNG kaydedildi. Orijinal değişmedi."));}catch(Exception ex){runOnUiThread(()->finish("Kaydetme hatası: "+ex.getMessage()));}});
  }else if(request==104&&uri!=null&&current()!=null&&current().cleanOutput!=null){
   File source=current().cleanOutput;busy=true;controls();
   worker.execute(()->{try{copyTo(source,uri);runOnUiThread(()->finish("Temizleme görüntüsü kaydedildi"));}catch(Exception ex){runOnUiThread(()->finish("Kaydetme hatası: "+ex.getMessage()));}});
  }else if(request==105&&uri!=null&&current()!=null&&original!=null){
   final Page p=current();final int w=original.getWidth(),h=original.getHeight();busy=true;controls();
   worker.execute(()->{
    try{
     org.json.JSONObject root=new org.json.JSONObject();root.put("version","RC15");root.put("width",w);root.put("height",h);root.put("language",p.languageCode);root.put("state",p.state);
     org.json.JSONArray items=new org.json.JSONArray();
     for(Region r:p.regions){
      org.json.JSONObject item=new org.json.JSONObject();item.put("bounds",rectJson(r.rect));item.put("source",r.source);item.put("rawSource",r.rawSource);item.put("reviewReason",r.reviewReason);item.put("cleanCheck",r.cleanCheck);item.put("target",r.target);item.put("confidence",Float.isFinite(r.confidence)?r.confidence:0);item.put("angle",Float.isFinite(r.angle)?r.angle:0);item.put("balloonId",r.balloonId);item.put("applied",r.applied);item.put("fontPx",r.fontPx);item.put("minFontPx",r.minFontPx);item.put("reason",r.reason);
      org.json.JSONArray lines=new org.json.JSONArray(),words=new org.json.JSONArray();for(Rect line:r.lines)lines.put(rectJson(line));for(int[] poly:r.polygons){org.json.JSONArray points=new org.json.JSONArray();for(int point:poly)points.put(point);words.put(points);}item.put("lines",lines);item.put("wordPolygons",words);items.put(item);
     }
     root.put("regions",items);
     try(OutputStream os=getContentResolver().openOutputStream(uri)){if(os==null)throw new IOException("Rapor açılamadı");os.write(root.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
     runOnUiThread(()->finish("OCR koordinat raporu kaydedildi"));
    }catch(Exception ex){runOnUiThread(()->finish("Rapor hatası: "+ex.getMessage()));}
   });
  }else if(request==103&&uri!=null){
   List<Page> batch=new ArrayList<>(pages);busy=true;controls();
   worker.execute(()->{
    int count=0,failed=0;
    try{
     Uri parent=DocumentsContract.buildDocumentUriUsingTree(uri,DocumentsContract.getTreeDocumentId(uri));
     for(int i=0;i<batch.size();i++){
      Page p=batch.get(i);if(p.output==null||!p.output.isFile())continue;
      Uri dest=null;
      try{dest=DocumentsContract.createDocument(getContentResolver(),parent,"image/png",String.format(Locale.ROOT,"QEDER_%04d.png",i+1));if(dest==null)throw new IOException("Dosya oluşturulamadı");copyTo(p.output,dest);count++;}
      catch(Exception e){failed++;if(dest!=null)try{DocumentsContract.deleteDocument(getContentResolver(),dest);}catch(Exception ignored){}}
     }
    }catch(Exception e){failed++;}
    final String message="Toplu kayıt: "+count+" PNG, "+failed+" hata";
    runOnUiThread(()->finish(message));
   });
  }
 }
 static org.json.JSONArray rectJson(Rect r){org.json.JSONArray a=new org.json.JSONArray();a.put(r.left);a.put(r.top);a.put(r.right);a.put(r.bottom);return a;}
 void exportDiagnostic(){
  Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("application/json");i.putExtra(Intent.EXTRA_TITLE,"QEDER_RC15_OCR_"+(active+1)+".json");startActivityForResult(i,105);
 }
 static int[] polygon(Point[] points,Rect fallback){
  if(points!=null&&points.length==4){int[] a=new int[8];for(int i=0;i<4;i++){a[i*2]=points[i].x;a[i*2+1]=points[i].y;}return a;}
  if(fallback==null||fallback.isEmpty())return null;
  return new int[]{fallback.left,fallback.top,fallback.right,fallback.top,fallback.right,fallback.bottom,fallback.left,fallback.bottom};
 }
 static Rect polygonBounds(int[] p){
  int l=p[0],r=l,t=p[1],b=t;for(int i=2;i<8;i+=2){l=Math.min(l,p[i]);r=Math.max(r,p[i]);t=Math.min(t,p[i+1]);b=Math.max(b,p[i+1]);}
  return new Rect(l,t,r,b);
 }
 void showClean(){
  Page p=current();if(busy||p==null||p.cleanOutput==null)return;
  busy=true;controls();
  worker.execute(()->{
   Bitmap b=BitmapFactory.decodeFile(p.cleanOutput.getAbsolutePath());
   runOnUiThread(()->{
    if(isDestroyed()){if(b!=null)b.recycle();return;}
    if(b==null){finish("Temizleme görüntüsü açılamadı");return;}
    ImageView view=new ImageView(this);view.setScaleType(ImageView.ScaleType.FIT_CENTER);view.setAdjustViewBounds(true);view.setImageBitmap(b);
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Türkçe dizgiden önce • temizleme").setMessage("Yalnızca başarılı otomatik bölgeler temizlenir. Kalan İngilizce metinler başarısız veya OCR tarafından bulunmamış olabilir.").setView(view).setNegativeButton("Kapat",null).setPositiveButton("PNG kaydet",(d,n)->{
     Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.setType("image/png");i.putExtra(Intent.EXTRA_TITLE,"QEDER_Temiz_"+(active+1)+".png");startActivityForResult(i,104);
    }).create();
    dialog.setOnDismissListener(d->{view.setImageDrawable(null);b.recycle();finish("Temizleme önizlemesi kapandı");});dialog.show();
   });
  });
 }
 void copyTo(File source,Uri dest)throws IOException{
  try(InputStream in=new FileInputStream(source);OutputStream out=getContentResolver().openOutputStream(dest)){
   if(out==null)throw new IOException("Dosya açılamadı");byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
  }
 }
 Bitmap decode(Uri uri)throws IOException{
  return ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),(decoder,info,src)->{
   long px=(long)info.getSize().getWidth()*info.getSize().getHeight();long limit=Math.min(12_000_000L,Runtime.getRuntime().maxMemory()/20);
   if(px>limit)throw new IllegalArgumentException("Görsel bellek sınırını aşıyor; küçültülmedi.");decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
  });
 }
 void preview(int index){
  if(index<0||index>=pages.size()||isDestroyed())return;
  active=index;Page p=pages.get(index);clearPreview();busy=true;controls();status.setText("Sayfa "+(index+1)+" açılıyor…");
  worker.execute(()->{
   try{
    Bitmap src=decode(p.uri);Bitmap out=p.output==null?null:BitmapFactory.decodeFile(p.output.getAbsolutePath());
    if(p.output!=null&&out==null)throw new IOException("Geçici çıktı okunamadı");
    runOnUiThread(()->{if(isDestroyed())return;original=src;translated=out;showOriginal=out==null;refreshImage();report(p);finish("Sayfa "+(index+1)+"/"+pages.size()+" • "+p.state);});
   }catch(Exception e){runOnUiThread(()->{log.setText("Önizleme açılamadı: "+e.getMessage());finish("Sayfa açılamadı");});}
  });
 }
 TextRecognizer recognizer(String code){
  switch(code){case "ja":return TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());case "ko":return TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());case "zh":return TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());default:return TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);}
 }
 void checkCancel()throws InterruptedException{if(cancelled.get()||Thread.currentThread().isInterrupted())throw new InterruptedException("İptal");}
 void finish(String message){if(isDestroyed())return;busy=false;translating=false;status.setText(message);controls();}
 void stage(String message,int percent){runOnUiThread(()->{if(!isDestroyed()){status.setText(message);progress.setProgress(percent);}});}
 void start(){
  if(busy||pages.isEmpty())return;
  boolean hasManual=false;for(Page p:pages)for(Region r:p.regions)if(r.manualBox!=null)hasManual=true;
  if(hasManual){new AlertDialog.Builder(this).setTitle("Yeniden çevir").setMessage("Elle düzenlemeler yeni otomatik çıktı ile değişebilir. Önce PNG kaydetmeniz önerilir.").setNegativeButton("Vazgeç",null).setPositiveButton("Yeniden çevir",(d,w)->startConfirmed()).show();return;}
  startConfirmed();
 }
 void startConfirmed(){
  if(busy||pages.isEmpty())return;
  String code=codes[language.getSelectedItemPosition()];List<Page> batch=new ArrayList<>(pages);
  clearPreview();busy=true;translating=true;cancelled.set(false);controls();progress.setProgress(0);
  worker.execute(()->{
   TextRecognizer ocr=null;Translator translator=null;long start=System.nanoTime();int done=0,failed=0;
   try{
    stage("Dil modeli hazırlanıyor • Wi-Fi veya mobil veri",0);
    ocr=recognizer(code);translator=Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(code).setTargetLanguage(TranslateLanguage.TURKISH).build());
    Tasks.await(translator.downloadModelIfNeeded(new DownloadConditions.Builder().build()),300,TimeUnit.SECONDS);checkCancel();
    for(int index=0;index<batch.size();index++){
     checkCancel();Page p=batch.get(index);final int n=index;Bitmap src=null,out=null,cleanPage=null;
     try{
      stage("Sayfa "+(index+1)+"/"+batch.size()+" • OCR",100*index/batch.size());
      src=decode(p.uri);
      List<Region> found=detect(ocr,src,code);checkCancel();
      for(int j=0;j<found.size();j++){
       checkCancel();Region r=found.get(j);
       if(r.rawSource.isEmpty())r.rawSource=r.source;
       if(!r.reviewReason.isEmpty()){r.reason=r.reviewReason;continue;}
       if(r.confidence>=.50f){
        try{
         if("en".equals(code))r.source=TurkishText.normalize(TranslationGuard.normalize(Dialogue.normalize(r.source)));
         String shortText="en".equals(code)?TurkishText.phrase(r.source):null;
         if(shortText==null&&"en".equals(code))shortText=TranslationGuard.phrase(r.source);
         if(shortText==null&&"en".equals(code))shortText=Dialogue.shortTranslation(r.source);
         r.target=shortText!=null?shortText:Tasks.await(translator.translate(r.source),45,TimeUnit.SECONDS);
         if("en".equals(code)){
          r.target=TurkishText.polish(Dialogue.polish(r.target));
          r.reviewReason=TranslationGuard.reason(r.source,r.target);
          if(r.reviewReason.isEmpty()&&TurkishText.literalIdiom(r.source,r.target))r.reviewReason="Çeviri denetimi: deyim kelimesi kelimesine çevrildi";
          if(r.reviewReason.isEmpty()&&Dialogue.suspicious(r.source,r.target))r.reviewReason="Çeviri denetimi: eksik/İngilizce kalıntı";
          if(!r.reviewReason.isEmpty())r.reason=r.reviewReason;
         }
        }
        catch(ExecutionException|TimeoutException ex){r.reason="Çeviri alınamadı";}
       }else r.reason="OCR güveni düşük";
       stage("Sayfa "+(index+1)+"/"+batch.size()+" • Metin "+(j+1)+"/"+found.size(),(100*index+100*(j+1)/Math.max(1,found.size()))/batch.size());
      }
      checkCancel();cleanPage=src.copy(Bitmap.Config.ARGB_8888,true);if(cleanPage==null)throw new IOException("Temizleme görüntüsü için bellek yetersiz");out=render(src,found,cleanPage,ocr);checkCancel();
      int applied=0;for(Region r:found)if(r.applied)applied++;
      if(applied==0){
       // Keep previous successful output when a retry produces nothing.
       p.state="0/"+found.size()+" dizildi • kontrol gerekli";
       if(p.output==null){p.regions=found;p.languageCode=code;}else p.state+=" • önceki PNG korundu";failed++;
      }else{
       File file=store(out),cleanFile;
       try{cleanFile=store(cleanPage);}catch(IOException ex){file.delete();throw ex;}
       if(p.output!=null)p.output.delete();if(p.cleanOutput!=null)p.cleanOutput.delete();p.output=file;p.cleanOutput=cleanFile;p.regions=found;p.languageCode=code;
       p.state=applied+"/"+found.size()+" OCR alanı temizlendi+dizildi";done++;
      }
     }catch(InterruptedException|CancellationException e){throw e;}
     catch(Exception ex){p.state="Hata: "+String.valueOf(ex.getMessage());failed++;}
     finally{if(src!=null)src.recycle();if(out!=null)out.recycle();if(cleanPage!=null)cleanPage.recycle();}
     runOnUiThread(()->{if(!isDestroyed()){active=n;refreshPages();report(batch.get(n));}});
    }
   }catch(Exception e){final String msg=cancelled.get()?"İptal edildi; tamamlanan sayfalar korundu.":"İşlem durdu: "+e.getMessage();runOnUiThread(()->{if(!isDestroyed()){finish(msg);refreshPages();if(!pages.isEmpty())preview(active);}});return;}
   finally{if(ocr!=null)ocr.close();if(translator!=null)translator.close();}
   final String msg="Bitti • "+done+" çıktı / "+failed+" kontrol • "+((System.nanoTime()-start)/1_000_000_000)+" sn";
   runOnUiThread(()->{if(!isDestroyed()){progress.setProgress(100);finish(msg);refreshPages();preview(active);}});
  });
 }
 List<Region> detect(TextRecognizer ocr,Bitmap src,String code)throws Exception{
  Text detected=Tasks.await(ocr.process(InputImage.fromBitmap(src,0)),120,TimeUnit.SECONDS);
  List<Region> found=new ArrayList<>();BalloonMap map=new BalloonMap(src);
  Map<Integer,List<Region>> groups=new LinkedHashMap<>();
  int[] splitBudget={8};
  for(Text.TextBlock block:detected.getTextBlocks()){
   Region pending=null;Rect previous=null;
   for(Text.Line line:block.getLines()){
    Rect raw=line.getBoundingBox();if(raw==null||line.getText().trim().isEmpty())continue;
    Rect box=new Rect(raw);if(!box.intersect(0,0,src.getWidth(),src.getHeight()))continue;
    Region single=new Region(box);single.lines.add(box);single.source=line.getText().trim();single.confidence=line.getConfidence();single.angle=line.getAngle();
    for(Text.Element e:line.getElements()){int[] poly=polygon(e.getCornerPoints(),e.getBoundingBox());if(poly!=null)single.polygons.add(poly);}
    if(single.polygons.isEmpty()){int[] poly=polygon(line.getCornerPoints(),box);if(poly!=null)single.polygons.add(poly);}
    List<Region> separated=Collections.emptyList();
    if("en".equals(code)&&splitBudget[0]>0&&Math.abs(single.angle)<15&&box.width()>box.height()*1.5f){
     separated=splitLine(ocr,src,map,single,splitBudget);
    }
    if(!separated.isEmpty()){
     if(pending!=null){found.add(pending);pending=null;}previous=null;
     for(Region part:separated)groups.computeIfAbsent(part.balloonId,k->new ArrayList<>()).add(part);
     continue;
    }
    int id=map.identify(box);
    if(id>0){
     if(pending!=null){found.add(pending);pending=null;}previous=null;
     single.balloonId=id;groups.computeIfAbsent(id,k->new ArrayList<>()).add(single);
    }else{
     if(pending==null||!near(previous,box)){if(pending!=null)found.add(pending);pending=single;}
     else append(pending,single,code);
     previous=box;
    }
   }
   if(pending!=null)found.add(pending);
  }
  // One connected white area may contain two speech columns. Merge rows only if horizontally aligned.
  for(List<Region> rows:groups.values()){
   rows.sort(Comparator.comparingInt((Region r)->r.rect.top).thenComparingInt(r->r.rect.left));
   List<Region> columns=new ArrayList<>();
   for(Region row:rows){
    Region best=null;float score=0;
    for(Region col:columns){
     int overlap=Math.min(col.rect.right,row.rect.right)-Math.max(col.rect.left,row.rect.left);
     float ratio=(float)overlap/Math.max(1,Math.min(col.rect.width(),row.rect.width()));
     if(Dialogue.sameColumn(col.rect.left,col.rect.right,row.rect.left,row.rect.right)&&ratio>score){score=ratio;best=col;}
    }
    if(best==null)columns.add(row);else append(best,row,code);
   }
   found.addAll(columns);
  }
  // Rejoin adjacent split rows even when the white component was clipped or missed.
  found.sort(Comparator.comparingInt((Region r)->r.rect.top).thenComparingInt(r->r.rect.left));
  if("en".equals(code)){
   for(int i=0;i<found.size();i++){
    Region first=found.get(i);if(!first.source.endsWith("-"))continue;
    int best=-1,gapBest=Integer.MAX_VALUE;
    for(int j=i+1;j<found.size();j++){
     Region next=found.get(j);int gap=next.rect.top-first.rect.bottom;
     if(gap>Math.min(45,Math.max(8,first.rect.height()/2)))break;
     if(gap<-Math.max(4,next.rect.height()/2)||!Dialogue.sameColumn(first.rect.left,first.rect.right,next.rect.left,next.rect.right))continue;
     if(first.balloonId>0&&next.balloonId>0&&first.balloonId!=next.balloonId)continue;
     if(!next.source.matches("^[A-Za-z].*"))continue;
     if(Math.abs(gap)<gapBest){best=j;gapBest=Math.abs(gap);}
    }
    if(best>=0){Region next=found.remove(best);append(first,next,code);if(first.balloonId!=next.balloonId)first.balloonId=0;}
   }
  }
  // Retry each dialogue in a high-resolution isolated crop. Map word polygons
  // back through the inverse transform, rather than retaining stale boxes.
  int retries=0;Map<Integer,Integer> occupants=new HashMap<>();
  for(Region r:found)if(r.balloonId>0)occupants.put(r.balloonId,occupants.getOrDefault(r.balloonId,0)+1);
  for(Region r:found){
   checkCancel();if(retries>=24||r.rect.width()<8||r.rect.height()<8)continue;
   Rect crop=new Rect(r.rect);crop.inset(-6,-6);
   if(map.good(r.balloonId)&&occupants.getOrDefault(r.balloonId,0)==1&&Math.abs(r.angle)<=12){
    Rect candidate=map.boxes.get(r.balloonId);
    if((long)candidate.width()*candidate.height()<=3L*r.rect.width()*r.rect.height())crop.union(candidate);
   }
   if(!crop.intersect(0,0,src.getWidth(),src.getHeight())||(long)crop.width()*crop.height()>180000)continue;
   retries++;
   Bitmap raw=Bitmap.createBitmap(src,crop.left,crop.top,crop.width(),crop.height()),upright=null;
   try{
    Matrix transform=new Matrix();transform.postScale(2f,2f);if(Math.abs(r.angle)>12)transform.postRotate(-r.angle);
    RectF extent=new RectF(0,0,raw.getWidth(),raw.getHeight());transform.mapRect(extent);transform.postTranslate(-extent.left,-extent.top);
    Matrix inverse=new Matrix();if(!transform.invert(inverse))continue;
    int cw=(int)Math.ceil(extent.width()),ch=(int)Math.ceil(extent.height());if(cw<1||ch<1||(long)cw*ch>1800000)continue;
    upright=Bitmap.createBitmap(cw,ch,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(upright);canvas.drawColor(Color.WHITE);canvas.drawBitmap(raw,transform,new Paint(Paint.FILTER_BITMAP_FLAG));
    Text retry=Tasks.await(ocr.process(InputImage.fromBitmap(upright,0)),30,TimeUnit.SECONDS);
    List<int[]> newPolys=new ArrayList<>();List<Rect> newLines=new ArrayList<>();Rect union=new Rect();float total=0;int count=0;
    for(Text.TextBlock block:retry.getTextBlocks())for(Text.Line line:block.getLines()){
     int[] corners=polygon(line.getCornerPoints(),line.getBoundingBox());if(corners==null)continue;
     corners=unmap(corners,inverse,crop);Rect lineBox=polygonBounds(corners);
     Rect check=new Rect(lineBox);if(!check.intersect(crop)||!Rect.intersects(r.rect,lineBox))continue;
     newLines.add(check);union.union(check);total+=line.getConfidence();count++;
     int before=newPolys.size();for(Text.Element e:line.getElements()){int[] poly=polygon(e.getCornerPoints(),e.getBoundingBox());if(poly!=null)newPolys.add(unmap(poly,inverse,crop));}if(newPolys.size()==before)newPolys.add(corners);
    }
    String txt=retry.getText().replace('\n',' ').trim();float conf=count==0?0:total/count;
    boolean similar=txt.equalsIgnoreCase(r.source.trim());
    boolean lengthOk=txt.length()>=r.source.length()*.90&&txt.length()<=r.source.length()*1.25;
    boolean geometryOk=!union.isEmpty()&&!newPolys.isEmpty()&&crop.contains(union);
    for(int[] poly:newPolys)if(!crop.contains(polygonBounds(poly)))geometryOk=false;
    for(Rect oldLine:r.lines){boolean seen=false;for(Rect newLine:newLines)if(Rect.intersects(oldLine,newLine)){seen=true;break;}if(!seen)geometryOk=false;}
    for(Region neighbor:found)if(neighbor!=r){for(int[] poly:newPolys){Rect pbox=polygonBounds(poly);for(int[] np:neighbor.polygons){Rect nb=polygonBounds(np),overlap=new Rect(pbox);if(overlap.intersect(nb)&&(long)overlap.width()*overlap.height()>(long)pbox.width()*pbox.height()/3)geometryOk=false;}}}
    int observed=0;for(Text.TextBlock block:retry.getTextBlocks())observed+=block.getLines().size();
    if(geometryOk&&count==observed&&lengthOk&&(conf>r.confidence&&conf>=.50f||similar&&conf>=r.confidence-.08f)){
     r.source=txt;r.confidence=Math.max(conf,similar?r.confidence:0);r.rect.union(union);r.lines=newLines;r.polygons=newPolys;
     // Retain the original angle for residual OCR verification on page pixels.
     r.balloonId=map.identify(r.rect);
    }
   }catch(ExecutionException|TimeoutException ignored){}
   finally{if(upright!=null)upright.recycle();if(raw!=src)raw.recycle();}
  }
  if("en".equals(code)){
   int repairBudget=8;
   for(Region r:found){checkCancel();if(repairBudget<=0)break;
    if(r.source.length()<=6&&r.confidence<.70f&&Math.abs(r.angle)<12&&map.good(r.balloonId)&&Dialogue.shortTranslation(r.source)==null){
     repairBudget--;repairShort(ocr,src,map,r);
    }
   }
  }
  if("en".equals(code))repairFragments(ocr,src,map,found);
  return found;
 }
 static int[] coordinates(Rect r){return new int[]{r.left,r.top,r.right,r.bottom};}
 void repairFragments(TextRecognizer ocr,Bitmap src,BalloonMap map,List<Region> found)throws InterruptedException{
  int budget=8;
  for(Region part:new ArrayList<>(found)){
   checkCancel();if(!found.contains(part)||!TranslationGuard.fragment(part.source))continue;
   List<Region> candidates=new ArrayList<>();
   for(Region host:found){
    if(host==part||TranslationGuard.fragment(host.source)||host.source.length()<8)continue;
    if(part.balloonId>0&&part.balloonId!=host.balloonId)continue;
    for(Rect line:host.lines)if(TranslationGuard.near(coordinates(part.rect),coordinates(line))){candidates.add(host);break;}
   }
   part.geometryReview=true;part.reviewReason="Bağımsız yardımcı sözcük: konuşma tamamı gerekli";
   if(candidates.size()!=1){
    for(Region host:candidates){host.geometryReview=true;host.reviewReason="Komşu cümle parçası belirsiz";}
    continue;
   }
   Region host=candidates.get(0);
   host.geometryReview=true;
   if(!map.good(host.balloonId)||!map.boxes.get(host.balloonId).contains(part.rect.centerX(),part.rect.centerY())||!host.reviewReason.isEmpty()||budget<=0){host.reviewReason="Komşu cümle parçası doğrulanmadı";continue;}
   budget--;
   Rect crop=new Rect(host.rect);crop.union(part.rect);crop.inset(-4,-4);
   if(!crop.intersect(0,0,src.getWidth(),src.getHeight())||(long)crop.width()*crop.height()>90000){
    host.reviewReason="Cümle parçaları yeniden okunamadı";continue;
   }
   boolean overlap=false;for(Region other:found)if(other!=part&&other!=host&&Rect.intersects(crop,other.rect)){overlap=true;break;}
   if(overlap){host.reviewReason="Cümle parçası komşu bölgeyle çakışıyor";continue;}
   int[] pixels=new int[crop.width()*crop.height()];src.getPixels(pixels,0,crop.width(),crop.left,crop.top,crop.width(),crop.height());
   Region read=readCrop(ocr,pixels,crop,host.balloonId);
   if(read==null||read.confidence<.50f||!TranslationGuard.covers(host.source,part.source,read.source)||!Rect.intersects(read.rect,part.rect)||!Rect.intersects(read.rect,host.rect)){
    host.reviewReason="Cümle bütünlüğü yeniden OCR ile doğrulanamadı";continue;
   }
   boolean covered=true;for(Rect old:host.lines){boolean hit=false;for(Rect line:read.lines)if(Rect.intersects(old,line)){hit=true;break;}if(!hit)covered=false;}
   if(!covered){host.reviewReason="Yeniden OCR bazı satırları atladı";continue;}
   host.rawSource=host.source+" | "+part.source;host.source=read.source;host.confidence=read.confidence;host.lines=read.lines;host.polygons=read.polygons;host.rect.union(part.rect);host.rect.union(read.rect);
   host.geometryReview=false;found.remove(part);
  }
 }
 List<Region> splitLine(TextRecognizer ocr,Bitmap src,BalloonMap map,Region single,int[] budget)throws InterruptedException{
  Rect crop=single.rect;int w=crop.width(),h=crop.height();
  if(w<8||h<5||(long)w*h>90000)return Collections.emptyList();
  int[] labels=new int[w*h],pixels=new int[w*h];boolean[] valid=new boolean[map.valid.size()];
  for(int i=0;i<valid.length;i++)valid[i]=map.good(i);
  for(int y=0;y<h;y++)for(int x=0;x<w;x++)labels[y*w+x]=map.at(crop.left+x,crop.top+y);
  int[] ids=BalloonSplit.competing(labels,w,h,valid);if(ids.length!=2||budget[0]<=0)return Collections.emptyList();budget[0]--;
  int[] owners=BalloonSplit.owners(labels,w,h,ids[0],ids[1]);src.getPixels(pixels,0,w,crop.left,crop.top,w,h);
  List<Region> parts=new ArrayList<>();
  for(int id:ids){
   checkCancel();int[] isolated=pixels.clone();for(int k=0;k<isolated.length;k++)if(owners[k]!=id)isolated[k]=Color.WHITE;
   Region read=readCrop(ocr,isolated,crop,id);
   if(read==null||read.confidence<.45f)return Collections.emptyList();
   parts.add(read);
  }
  if(Rect.intersects(parts.get(0).rect,parts.get(1).rect))return Collections.emptyList();
  String original=OcrFrame.key(single.source),first=OcrFrame.key(parts.get(0).source),second=OcrFrame.key(parts.get(1).source);
  if(first.length()<2||second.length()<2||(!original.equals(first+second)&&!original.equals(second+first)))return Collections.emptyList();
  return parts;
 }
 void repairShort(TextRecognizer ocr,Bitmap src,BalloonMap map,Region r)throws InterruptedException{
  Rect crop=new Rect(map.boxes.get(r.balloonId));crop.union(r.rect);crop.inset(-8,-8);
  if(!crop.intersect(0,0,src.getWidth(),src.getHeight())||crop.width()<3||crop.height()<3||(long)crop.width()*crop.height()>25000)return;
  int[] pixels=new int[crop.width()*crop.height()];src.getPixels(pixels,0,crop.width(),crop.left,crop.top,crop.width(),crop.height());
  Region read=readCrop(ocr,OcrFrame.clear(pixels,crop.width(),crop.height()),crop,r.balloonId);
  if(read==null||read.confidence<.50f||Dialogue.shortTranslation(read.source)==null||!OcrFrame.oneEdit(r.source,read.source)||!Rect.intersects(r.rect,read.rect))return;
  r.source=read.source;r.confidence=read.confidence;r.lines=read.lines;r.polygons=read.polygons;r.rect.union(read.rect);
 }
 Region readCrop(TextRecognizer ocr,int[] pixels,Rect crop,int id)throws InterruptedException{
  int w=crop.width(),h=crop.height();Bitmap raw=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888),scaled=null;
  try{
   scaled=Bitmap.createScaledBitmap(raw,w*3,h*3,true);
   Text text=Tasks.await(ocr.process(InputImage.fromBitmap(scaled,0)),20,TimeUnit.SECONDS);
   Region out=new Region(new Rect());float sum=0;int count=0;
   Matrix inverse=new Matrix();inverse.setScale(1f/3,1f/3);
   for(Text.TextBlock block:text.getTextBlocks())for(Text.Line line:block.getLines()){
    int[] poly=polygon(line.getCornerPoints(),line.getBoundingBox());if(poly==null)continue;
    poly=unmap(poly,inverse,crop);Rect r=polygonBounds(poly);if(r.isEmpty()||!crop.contains(r))return null;
    out.lines.add(r);out.rect.union(r);sum+=line.getConfidence();count++;if(Math.abs(line.getAngle())>Math.abs(out.angle))out.angle=line.getAngle();
    int before=out.polygons.size();for(Text.Element e:line.getElements()){
     int[] word=polygon(e.getCornerPoints(),e.getBoundingBox());if(word!=null){word=unmap(word,inverse,crop);if(!crop.contains(polygonBounds(word)))return null;out.polygons.add(word);}
    }if(out.polygons.size()==before)out.polygons.add(poly);
   }
   out.source=text.getText().replace('\n',' ').trim();out.confidence=count==0?0:sum/count;out.balloonId=id;
   return out.source.isEmpty()||out.rect.isEmpty()||!Float.isFinite(out.confidence)?null:out;
  }catch(ExecutionException|TimeoutException ex){return null;}
  finally{if(scaled!=null&&scaled!=raw)scaled.recycle();raw.recycle();}
 }
 static int[] unmap(int[] p,Matrix inverse,Rect crop){
  float[] f=new float[8];for(int i=0;i<8;i++)f[i]=p[i];inverse.mapPoints(f);
  int[] out=new int[8];for(int i=0;i<8;i+=2){out[i]=Math.round(f[i])+crop.left;out[i+1]=Math.round(f[i+1])+crop.top;}return out;
 }
 static boolean near(Rect a,Rect b){
  int h=Math.max(a.height(),b.height());int gap=b.top-a.bottom;
  int overlap=Math.min(a.right,b.right)-Math.max(a.left,b.left);
  return gap>=-h/2&&gap<=h&&overlap>=Math.min(a.width(),b.width())/4;
 }
 Bitmap render(Bitmap src,List<Region> found){return render(src,found,null,null);}
 Bitmap render(Bitmap src,List<Region> found,Bitmap cleanPage,TextRecognizer verifier){
  Bitmap out=src.copy(Bitmap.Config.ARGB_8888,true);if(out==null)throw new IllegalStateException("Yetersiz bellek");
  try{
   BalloonMap map=new BalloonMap(src);
   for(Region r:found){
    if(translating&&cancelled.get())throw new CancellationException();
    List<Rect> other=new ArrayList<>();for(Region x:found)if(x!=r){if(!x.polygons.isEmpty()){for(int[] poly:x.polygons)other.add(polygonBounds(poly));}else if(x.lines.isEmpty())other.add(x.rect);else other.addAll(x.lines);}
    r.applied=false;r.fontPx=0;r.minFontPx=0;r.cleanCheck="Çalıştırılmadı";
    if(r.manualBox!=null){r.applied=ManualRenderer.apply(out,r.manualBox,r.target);r.reason=r.applied?"":"Elle seçilen alana metin sığmadı";continue;}
    if(!r.reviewReason.isEmpty()){r.reason=r.reviewReason;continue;}
    if(!Float.isFinite(r.confidence)||r.confidence<.50f){r.reason="OCR güveni düşük";continue;}
    if(!map.good(r.balloonId)){r.reason="Balon sınırı belirsiz / çizim üzeri yazı: otomatik silme yapılmadı";continue;}
    if(!Quality.acceptable(r.confidence,(map.good(r.balloonId)||r.source.length()<=8)?0:r.angle,r.source,r.target)){if(r.reason.isEmpty())r.reason=r.target.trim().equalsIgnoreCase(r.source.trim())?"Çeviri kaynakla aynı":r.confidence<.50f?"OCR güveni düşük":Math.abs(r.angle)>12&&r.source.length()>8&&!map.good(r.balloonId)?"Eğimli metin: "+Math.round(Math.abs(r.angle))+"°":"Çeviri veya güven kontrolü";continue;}
    Rect balloon=map.good(r.balloonId)?map.boxes.get(r.balloonId):null;
    int[] fontInfo=new int[2];
    r.reason=GlyphRenderer.apply(src,out,cleanPage,r.rect,r.lines,r.polygons,r.target,other,balloon,map,r.balloonId,
     verifier==null?null:(pixels,w,h,box)->verifyClean(verifier,pixels,w,h,box,r.angle,r),fontInfo);
    r.fontPx=fontInfo[0];r.minFontPx=fontInfo[1];r.applied=r.reason.isEmpty();
    if(!r.applied&&r.reason.startsWith("Temizleme sonrası OCR"))r.reason="Temizleme sonrası OCR: "+r.cleanCheck;
   }
   return out;
  }catch(RuntimeException e){out.recycle();throw e;}
 }
 boolean verifyClean(TextRecognizer verifier,int[] pixels,int w,int h,Rect box,float angle,Region region){
  if(translating&&cancelled.get()){region.cleanCheck="İptal";return false;}
  if(box.isEmpty()||box.left<0||box.top<0||box.right>w||box.bottom>h){region.cleanCheck="Geçersiz doğrulama alanı";return false;}
  int cw=box.width(),ch=box.height();if((long)cw*ch>250000){region.cleanCheck="Doğrulama alanı boyut sınırı";return false;}
  int[] crop=new int[cw*ch];
  for(int y=0;y<ch;y++)System.arraycopy(pixels,(box.top+y)*w+box.left,crop,y*cw,cw);
  Bitmap raw=Bitmap.createBitmap(crop,cw,ch,Bitmap.Config.ARGB_8888),rot=null;
  try{
   Matrix matrix=new Matrix();matrix.postScale(2f,2f);if(Math.abs(angle)>12)matrix.postRotate(-angle);
   rot=Bitmap.createBitmap(raw,0,0,cw,ch,matrix,true);
   Bitmap white=Bitmap.createBitmap(rot.getWidth(),rot.getHeight(),Bitmap.Config.ARGB_8888);
   try{Canvas canvas=new Canvas(white);canvas.drawColor(Color.WHITE);canvas.drawBitmap(rot,0,0,null);
    Text result=Tasks.await(verifier.process(InputImage.fromBitmap(white,0)),20,TimeUnit.SECONDS);
    boolean clear=!Dialogue.residualText(result.getText());
    region.cleanCheck=clear?"OCR metin bulmadı":"OCR kalıntı adayı algıladı";return clear;
   }finally{white.recycle();}
  }catch(InterruptedException ex){Thread.currentThread().interrupt();region.cleanCheck="Doğrulama kesildi";return false;}
  catch(TimeoutException ex){region.cleanCheck="OCR zaman aşımı";return false;}
  catch(ExecutionException ex){region.cleanCheck="OCR motoru hata verdi";return false;}
  finally{if(rot!=null&&rot!=raw)rot.recycle();raw.recycle();}
 }
 File store(Bitmap bitmap)throws IOException{
  File f=File.createTempFile("qeder_page_",".png",getCacheDir());boolean ok=false;
  try{try(OutputStream out=new FileOutputStream(f)){if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG yazılamadı");}ok=true;return f;}
  finally{if(!ok)f.delete();}
 }
 static void append(Region a,Region b,String code){
  int al=Math.max(1,a.source.length()),bl=Math.max(1,b.source.length());
  a.confidence=(a.confidence*al+b.confidence*bl)/(al+bl);
  a.rect.union(b.rect);a.lines.addAll(b.lines);a.polygons.addAll(b.polygons);if(Math.abs(b.angle)>Math.abs(a.angle))a.angle=b.angle;
  if("en".equals(code))a.source=Dialogue.join(a.source,b.source);
  else a.source+=(a.source.isEmpty()?"":" ")+b.source;
 }
 void report(Page p){
  StringBuilder s=new StringBuilder(p.state).append('\n');for(Region r:p.regions)s.append(r.applied?"✓ ":"! "+r.reason+" • ").append(String.format(Locale.ROOT,"%.0f%% ",r.confidence*100)).append(r.source).append(" → ").append(r.target).append(r.fontPx>0?" • yazı "+r.fontPx+" px (alt sınır "+r.minFontPx+" px)":"").append('\n');log.setText(s);
 }
 void manualSelect(){
  Page p=current();if(busy||p==null||original==null)return;
  Bitmap shown=translated==null?original:translated;
  SelectionView view=new SelectionView(this,shown);
  LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
  TextView help=new TextView(this);help.setText("Yalnızca eski yazı ve boş beyaz balon içini sürükleyerek seç. Çizim veya balon kenarını seçme.");form.addView(help);
  form.addView(view,new LinearLayout.LayoutParams(-1,dp(350)));
  EditText tr=new EditText(this);tr.setHint("Türkçe metin");form.addView(tr);
  AlertDialog d=new AlertDialog.Builder(this).setTitle("Elle balon düzelt").setView(form).setNegativeButton("Vazgeç",null).setPositiveButton("Önizle",null).create();
  d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
   Rect box=view.selection();String target=tr.getText().toString().trim();
   if(box==null||target.isEmpty()||target.length()>500){tr.setError("Bir alan ve 1–500 karakter metin gerekli");return;}
   // Do not allow a manual rectangle to cover a previously saved manual edit.
   for(Region x:p.regions)if(Rect.intersects(x.rect,box)&&(x.manualBox!=null||!box.contains(x.rect))){tr.setError("Başka bir OCR alanını kısmen kapatıyor; alanı tam seç veya daralt.");return;}
   d.dismiss();manualPreview(p,box,target);
  }));d.show();
 }
 void manualPreview(Page p,Rect box,String target){
  Bitmap input=translated==null?original:translated;
  busy=true;controls();
  worker.execute(()->{
   Bitmap candidate=null;
   try{
    candidate=input.copy(Bitmap.Config.ARGB_8888,true);
    if(candidate==null||!ManualRenderer.apply(candidate,box,target))throw new IOException("Metin alana sığmadı veya alan geçersiz.");
    Bitmap shown=candidate;
    runOnUiThread(()->{
     if(isDestroyed()){shown.recycle();return;}
     ImageView preview=new ImageView(this);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);preview.setImageBitmap(shown);
     new AlertDialog.Builder(this).setTitle("Önizleme • seçilen alan silindi").setMessage("Balon sınırları ve Türkçe metin doğruysa uygula.").setView(preview)
      .setNegativeButton("Vazgeç",(d,w)->{shown.recycle();finish("Düzenleme iptal edildi");})
      .setPositiveButton("Uygula",(d,w)->saveManual(p,box,target,shown))
      .setOnCancelListener(d->{shown.recycle();finish("Düzenleme iptal edildi");}).show();
    });
   }catch(Exception e){if(candidate!=null)candidate.recycle();runOnUiThread(()->finish("Elle düzenleme: "+e.getMessage()));}
  });
 }
 void saveManual(Page p,Rect box,String target,Bitmap candidate){
  worker.execute(()->{
   try{
    File output=store(candidate);
    if(p.output!=null)p.output.delete();p.output=output;if(p.cleanOutput!=null){p.cleanOutput.delete();p.cleanOutput=null;}
    p.regions.removeIf(x->x.manualBox==null&&box.contains(x.rect));
    Region region=new Region(box);region.manualBox=new Rect(box);region.source="[Elle seçildi]";region.target=target;region.confidence=1;region.applied=true;p.regions.add(region);
    int applied=0;for(Region x:p.regions)if(x.applied)applied++;
    p.state=applied+"/"+p.regions.size()+" dizildi • elle düzenlendi";
    runOnUiThread(()->{if(isDestroyed()){candidate.recycle();return;}translated=candidate;showOriginal=false;refreshImage();report(p);refreshPages();finish("Elle düzenleme kaydedildi");});
   }catch(Exception ex){candidate.recycle();runOnUiThread(()->finish("Kayıt hatası: "+ex.getMessage()));}
  });
 }
 void editRegion(){
  Page p=current();if(busy||p==null||p.regions.isEmpty()||original==null)return;
  String[] labels=new String[p.regions.size()];for(int i=0;i<labels.length;i++)labels[i]=p.regions.get(i).source;
  new AlertDialog.Builder(this).setTitle("Metin bölgesi").setItems(labels,(d,n)->{
   Region r=p.regions.get(n);LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);
   EditText src=new EditText(this);src.setHint("OCR");src.setText(r.source);form.addView(src);
   EditText tr=new EditText(this);tr.setHint("Türkçe");tr.setText(r.target);form.addView(tr);
   new AlertDialog.Builder(this).setTitle("OCR ve Türkçe").setView(form).setNegativeButton("Vazgeç",null).setPositiveButton("Uygula",(dialog,w)->{
    r.source=src.getText().toString();r.target=tr.getText().toString();r.confidence=1;r.reason="";if(!r.geometryReview)r.reviewReason="";busy=true;controls();Bitmap input=original;
    String code=p.languageCode==null?codes[language.getSelectedItemPosition()]:p.languageCode;
    worker.execute(()->{TextRecognizer editOcr=null;try{
     editOcr=recognizer(code);Bitmap out=render(input,p.regions,null,editOcr);int applied=0;for(Region x:p.regions)if(x.applied)applied++;
     if(applied==0){out.recycle();runOnUiThread(()->{report(p);finish("Dizgi güvenlik kontrolünü geçemedi");});return;}
     File file=store(out);if(p.output!=null)p.output.delete();p.output=file;if(p.cleanOutput!=null){p.cleanOutput.delete();p.cleanOutput=null;}p.state=applied+"/"+p.regions.size()+" dizildi";
     runOnUiThread(()->{if(isDestroyed())return;translated=out;showOriginal=false;refreshImage();report(p);refreshPages();finish("Düzenleme tamamlandı");});
    }catch(Exception ex){runOnUiThread(()->finish("Düzenleme hatası: "+ex.getMessage()));}finally{if(editOcr!=null)editOcr.close();}});
   }).show();
  }).show();
 }
 @Override protected void onDestroy(){cancelled.set(true);worker.shutdownNow();super.onDestroy();}
}
