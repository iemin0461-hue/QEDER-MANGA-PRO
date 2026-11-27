package com.qeder.mangapro;

final class Quality {
 static boolean acceptable(float confidence, float angle, String source, String target) {
  return Float.isFinite(confidence) && confidence >= .50f && Float.isFinite(angle)
   && Math.abs(angle) <= 12 && source != null && !source.trim().isEmpty()
   && target != null && !target.trim().isEmpty() && !target.contains("\uFFFD")
   && (!source.trim().equalsIgnoreCase(target.trim())||Dialogue.sharedExpression(source,target)) && target.length() <= 500;
 }
 static boolean white(int pixel) {
  return ((pixel >>> 24)&255) == 255 && ((pixel >>> 16)&255)>=248 && ((pixel >>> 8)&255)>=248 && (pixel&255)>=248;
 }
 static boolean neutral(int pixel) {
  int r=(pixel>>>16)&255,g=(pixel>>>8)&255,b=pixel&255;
  return (pixel>>>24)==255&&Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<=22;
 }
 static boolean lightBackground(int pixel) {
  return neutral(pixel)&&(((pixel>>>16)&255)+((pixel>>>8)&255)+(pixel&255))/3>=225;
 }
 static boolean safeArea(int width,int height,long pagePixels) {
  return width>=14 && height>=14 && (long)width*height<=pagePixels/8 && (long)width*height<=1_000_000;
 }
}
