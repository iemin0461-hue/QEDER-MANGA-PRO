package com.qeder.mangapro;
import android.content.Context;
import android.graphics.*;
import android.view.*;

final class SelectionView extends View {
 private final Bitmap bitmap;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final RectF display=new RectF();
 private float sx,sy,ex,ey;private boolean selected;
 SelectionView(Context context,Bitmap b){super(context);bitmap=b;setContentDescription("Eski yazı alanı seçimi");}
 @Override protected void onDraw(Canvas c){super.onDraw(c);float scale=Math.min((float)getWidth()/bitmap.getWidth(),(float)getHeight()/bitmap.getHeight());
  float w=bitmap.getWidth()*scale,h=bitmap.getHeight()*scale;display.set((getWidth()-w)/2,(getHeight()-h)/2,(getWidth()+w)/2,(getHeight()+h)/2);
  paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);c.drawBitmap(bitmap,null,display,paint);
  if(selected){paint.setColor(0x5533ddff);c.drawRect(Math.min(sx,ex),Math.min(sy,ey),Math.max(sx,ex),Math.max(sy,ey),paint);
   paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2);paint.setColor(Color.CYAN);c.drawRect(Math.min(sx,ex),Math.min(sy,ey),Math.max(sx,ex),Math.max(sy,ey),paint);}
 }
 @Override public boolean onTouchEvent(MotionEvent event){
  if(display.isEmpty())return false;
  float x=Math.max(display.left,Math.min(display.right,event.getX())),y=Math.max(display.top,Math.min(display.bottom,event.getY()));
  switch(event.getActionMasked()){
   case MotionEvent.ACTION_DOWN:if(!display.contains(event.getX(),event.getY()))return false;sx=ex=x;sy=ey=y;selected=true;invalidate();return true;
   case MotionEvent.ACTION_MOVE:ex=x;ey=y;invalidate();return true;
   case MotionEvent.ACTION_UP:ex=x;ey=y;invalidate();performClick();return true;
   case MotionEvent.ACTION_CANCEL:selected=false;invalidate();return true;
   default:return false;
  }
 }
 @Override public boolean performClick(){super.performClick();return true;}
 Rect selection(){if(!selected||display.isEmpty())return null;
  float fx=bitmap.getWidth()/display.width(),fy=bitmap.getHeight()/display.height();
  Rect r=new Rect((int)Math.ceil((Math.min(sx,ex)-display.left)*fx),(int)Math.ceil((Math.min(sy,ey)-display.top)*fy),(int)Math.floor((Math.max(sx,ex)-display.left)*fx),(int)Math.floor((Math.max(sy,ey)-display.top)*fy));
  return r.width()>=14&&r.height()>=14?r:null;
 }
}
