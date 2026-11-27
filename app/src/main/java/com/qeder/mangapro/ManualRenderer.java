package com.qeder.mangapro;
import android.graphics.*;
import android.graphics.text.LineBreaker;
import android.text.*;

final class ManualRenderer {
 static boolean apply(Bitmap dst,Rect area,String text){
  if(area.left<0||area.top<0||area.right>dst.getWidth()||area.bottom>dst.getHeight()||area.width()<14||area.height()<14||text==null||text.trim().isEmpty()||text.length()>500)return false;
  TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.BLACK);paint.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
  int width=area.width()-6;
  for(int size=Math.min(100,area.height()-6);size>=8;size--){
   paint.setTextSize(size);
   StaticLayout layout=StaticLayout.Builder.obtain(text,0,text.length(),paint,width).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(true).setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).build();
   if(layout.getHeight()>area.height()-4)continue;
   boolean ok=true;for(int i=0;i<layout.getLineCount();i++){int end=layout.getLineEnd(i);if(layout.getLineWidth(i)>width||(end>0&&end<text.length()&&!Character.isWhitespace(text.charAt(end-1))&&!Character.isWhitespace(text.charAt(end))))ok=false;}
   if(!ok)continue;
   Canvas canvas=new Canvas(dst);int s=canvas.save();canvas.clipRect(area);canvas.drawColor(Color.WHITE);canvas.translate(area.left+3,area.top+(area.height()-layout.getHeight())/2f);layout.draw(canvas);canvas.restoreToCount(s);return true;
  }
  return false;
 }
}
