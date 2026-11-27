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
 private Spinner language,pageSpinner;private Button pick,run,save,toggle,stop,edit,batchSave,manual;
 private boolean showOriginal=false,updatingSpinner=false;
 private final String[] codes={"en","ja","ko","zh"};
 static final class Region {
  Rect rect;List<Rect> lines=new ArrayList<>();String source="",target="",reason="";float confidence,angle;int balloonId;boolean applied;Rect manualBox;
  Region(Rect r){rect=new Rect(r);}
 }
 static final class Page {
  final Uri uri;File output;String state="Bekliyor";List<Region> regions=new ArrayList<>();
  Page(Uri u){uri=u;}
 }
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(12),dp(8),dp(12),dp(8));root.setBackgroundColor(0xff111827);
  TextView title=new TextView(this);title.setText("QEDER / MANGA PRO • RC5");title.setTextSize(21);title.setTextColor(0xffe0e7ff);root.addView(title);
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
   for(Page p:pages)if(p.output!=null)p.output.delete();
   pages.clear();for(Uri u:selected)pages.add(new Page(u));active=0;refreshPages();preview(0);
  }else if(request==102&&uri!=null&&current()!=null&&current().output!=null){
   File source=current().output;busy=true;controls();
   worker.execute(()->{try{copyTo(source,uri);runOnUiThread(()->finish("PNG kaydedildi. Orijinal değişmedi."));}catch(Exception ex){runOnUiThread(()->finish("Kaydetme hatası: "+ex.getMessage()));}});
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
     checkCancel();Page p=batch.get(index);final int n=index;Bitmap src=null,out=null;
     try{
      stage("Sayfa "+(index+1)+"/"+batch.size()+" • OCR",100*index/batch.size());
      src=decode(p.uri);
      List<Region> found=detect(ocr,src,code);checkCancel();
      for(int j=0;j<found.size();j++){
       checkCancel();Region r=found.get(j);
       if(r.confidence>=.50f){
        try{r.target=Tasks.await(translator.translate(r.source),45,TimeUnit.SECONDS);}
        catch(ExecutionException|TimeoutException ex){r.reason="Çeviri alınamadı";}
       }else r.reason="OCR güveni düşük";
       stage("Sayfa "+(index+1)+"/"+batch.size()+" • Metin "+(j+1)+"/"+found.size(),(100*index+100*(j+1)/Math.max(1,found.size()))/batch.size());
      }
      checkCancel();out=render(src,found);checkCancel();
      int applied=0;for(Region r:found)if(r.applied)applied++;
      if(applied==0){
       // Keep previous successful output when a retry produces nothing.
       p.state="0/"+found.size()+" dizildi • kontrol gerekli";
       if(p.output==null)p.regions=found;else p.state+=" • önceki PNG korundu";failed++;
      }else{
       File file=store(out);if(p.output!=null)p.output.delete();p.output=file;p.regions=found;
       p.state=applied+"/"+found.size()+" dizildi";done++;
      }
     }catch(InterruptedException|CancellationException e){throw e;}
     catch(Exception ex){p.state="Hata: "+String.valueOf(ex.getMessage());failed++;}
     finally{if(src!=null)src.recycle();if(out!=null)out.recycle();}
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
  List<Region> found=new ArrayList<>();
  for(Text.TextBlock block:detected.getTextBlocks()){
   Region current=null;int count=0;float sum=0;Rect previous=null;
   for(Text.Line line:block.getLines()){
    Rect box=line.getBoundingBox();if(box==null||box.isEmpty()||line.getText().trim().isEmpty())continue;
    if(current==null||!near(previous,box)){
     if(current!=null){current.confidence=sum/Math.max(1,count);found.add(current);}
     current=new Region(box);count=0;sum=0;
    }
    current.rect.union(box);current.lines.add(new Rect(box));String word=line.getText().trim();
    if(current.source.endsWith("-")&&"en".equals(code)&&word.matches("^[A-Za-z].*"))current.source=current.source.substring(0,current.source.length()-1)+word;
    else current.source+=(current.source.isEmpty()?"":" ")+word;
    sum+=line.getConfidence();count++;current.angle=Math.max(current.angle,Math.abs(line.getAngle()));previous=box;
   }
   if(current!=null){current.confidence=sum/Math.max(1,count);found.add(current);}
  }
  // Merge OCR fragments across blocks only when a closed bright component agrees.
  BalloonMap map=new BalloonMap(src);
  Map<Integer,List<Region>> groups=new LinkedHashMap<>();List<Region> merged=new ArrayList<>();
  for(Region r:found){
   int id=map.identify(r.rect);
   if(id==0){int voted=0;boolean conflict=false;for(Rect line:r.lines){int v=map.identify(line);if(v>0){if(voted!=0&&voted!=v)conflict=true;voted=v;}}if(!conflict)id=voted;}
   if(id==0||r.angle>12){merged.add(r);continue;}
   groups.computeIfAbsent(id,k->new ArrayList<>()).add(r);
  }
  for(Map.Entry<Integer,List<Region>> entry:groups.entrySet()){
   List<Region> group=entry.getValue();
   group.sort(Comparator.comparingInt((Region r)->r.rect.top).thenComparingInt(r->r.rect.left));
   Region whole=new Region(group.get(0).rect);whole.balloonId=entry.getKey();
   float weighted=0;int count=0;
   for(Region part:group){
    whole.rect.union(part.rect);whole.lines.addAll(part.lines);
    if(whole.source.endsWith("-")&&"en".equals(code)&&part.source.matches("^[A-Za-z].*"))whole.source=whole.source.substring(0,whole.source.length()-1)+part.source;
    else whole.source+=(whole.source.isEmpty()?"":" ")+part.source;
    int weight=Math.max(1,part.source.length());weighted+=part.confidence*weight;count+=weight;
    whole.angle=Math.max(whole.angle,part.angle);
   }
   whole.confidence=weighted/Math.max(1,count);merged.add(whole);
  }
  found=merged;
  // Retry uncertain OCR with a crop; retain original coordinates for erasing.
  int retries=0;
  for(Region r:found){
   checkCancel();if((r.confidence>=.75f&&!r.source.endsWith("-"))||retries>=24||r.rect.width()<8||r.rect.height()<8||r.angle>12)continue;
   Rect crop=new Rect(r.rect);crop.inset(-3,-3);if(!crop.intersect(0,0,src.getWidth(),src.getHeight()))continue;
   if((long)crop.width()*crop.height()>250000)continue;
   retries++;Bitmap raw=Bitmap.createBitmap(src,crop.left,crop.top,crop.width(),crop.height());Bitmap scaled=null;
   try{
    scaled=Bitmap.createScaledBitmap(raw,crop.width()*2,crop.height()*2,true);
    Text retry=Tasks.await(ocr.process(InputImage.fromBitmap(scaled,0)),30,TimeUnit.SECONDS);
    float total=0;int lines=0;for(Text.TextBlock b:retry.getTextBlocks())for(Text.Line l:b.getLines()){total+=l.getConfidence();lines++;}
    String text=retry.getText().replace('\n',' ').trim();float confidence=lines==0?0:total/lines;
    if(!text.isEmpty()&&confidence>r.confidence&&confidence>=.50f){r.source=text;r.confidence=confidence;}
   }catch(ExecutionException|TimeoutException ignored){}
   finally{if(scaled!=null&&scaled!=raw&&scaled!=src)scaled.recycle();if(raw!=src)raw.recycle();}
  }
  return found;
 }
 static boolean near(Rect a,Rect b){
  int h=Math.max(a.height(),b.height());int gap=b.top-a.bottom;
  int overlap=Math.min(a.right,b.right)-Math.max(a.left,b.left);
  return gap>=-h/2&&gap<=h&&overlap>=Math.min(a.width(),b.width())/4;
 }
 Bitmap render(Bitmap src,List<Region> found){
  Bitmap out=src.copy(Bitmap.Config.ARGB_8888,true);if(out==null)throw new IllegalStateException("Yetersiz bellek");
  try{
   BalloonMap map=new BalloonMap(src);
   for(Region r:found){
    if(translating&&cancelled.get())throw new CancellationException();
    List<Rect> other=new ArrayList<>();for(Region x:found)if(x!=r)other.add(x.rect);
    r.applied=false;
    if(r.manualBox!=null){r.applied=ManualRenderer.apply(out,r.manualBox,r.target);r.reason=r.applied?"":"Elle seçilen alana metin sığmadı";continue;}
    if(!Quality.acceptable(r.confidence,r.angle,r.source,r.target)){if(r.reason.isEmpty())r.reason=Math.abs(r.angle)>12?"Eğimli metin: "+Math.round(r.angle)+"° • elle balon seçilebilir":"Çeviri veya güven kontrolü";continue;}
    Rect balloon=map.good(r.balloonId)?map.boxes.get(r.balloonId):null;
    r.reason=GlyphRenderer.apply(src,out,r.rect,r.lines,r.target,other,balloon);
    r.applied=r.reason.isEmpty();
   }
   return out;
  }catch(RuntimeException e){out.recycle();throw e;}
 }
 File store(Bitmap bitmap)throws IOException{
  File f=File.createTempFile("qeder_page_",".png",getCacheDir());boolean ok=false;
  try{try(OutputStream out=new FileOutputStream(f)){if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG yazılamadı");}ok=true;return f;}
  finally{if(!ok)f.delete();}
 }
 void report(Page p){
  StringBuilder s=new StringBuilder(p.state).append('\n');for(Region r:p.regions)s.append(r.applied?"✓ ":"! "+r.reason+" • ").append(String.format(Locale.ROOT,"%.0f%% ",r.confidence*100)).append(r.source).append(" → ").append(r.target).append('\n');log.setText(s);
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
    if(p.output!=null)p.output.delete();p.output=output;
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
    r.source=src.getText().toString();r.target=tr.getText().toString();r.confidence=1;r.reason="";busy=true;controls();Bitmap input=original;
    worker.execute(()->{try{
     Bitmap out=render(input,p.regions);int applied=0;for(Region x:p.regions)if(x.applied)applied++;
     if(applied==0){out.recycle();runOnUiThread(()->{report(p);finish("Dizgi güvenlik kontrolünü geçemedi");});return;}
     File file=store(out);if(p.output!=null)p.output.delete();p.output=file;p.state=applied+"/"+p.regions.size()+" dizildi";
     runOnUiThread(()->{if(isDestroyed())return;translated=out;showOriginal=false;refreshImage();report(p);refreshPages();finish("Düzenleme tamamlandı");});
    }catch(Exception ex){runOnUiThread(()->finish("Düzenleme hatası: "+ex.getMessage()));}});
   }).show();
  }).show();
 }
 @Override protected void onDestroy(){cancelled.set(true);worker.shutdownNow();super.onDestroy();}
}
