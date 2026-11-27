package com.qeder.mangapro;
import java.util.Locale;
final class Dialogue {
 static String normalize(String text){
  return text.replaceAll("(?i)\\bDIOT\\b","IDIOT")
   .replaceAll("(?i)\\bJEEZE\\b","JEEZ")
   .replaceAll("(?i)\\bSERIO-\\s*USLY\\b","SERIOUSLY")
   .replaceAll("\\s+"," ").trim();
 }
 static String join(String a,String b){
  if(a.endsWith("-")&&b.matches("^[A-Za-z].*"))return a.substring(0,a.length()-1)+b;
  return (a+" "+b).trim();
 }
 static boolean residualText(String text){
  return text!=null&&text.codePoints().anyMatch(c->Character.isLetterOrDigit(c)||c=='!'||c=='?'||c=='.');
 }
 static boolean sharedExpression(String source,String target){
  if(source==null||target==null||!source.trim().equalsIgnoreCase(target.trim()))return false;
  String key=source.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]","");
  return key.equals("HEY")||key.equals("AH")||key.equals("OH")||key.matches("(?:HA){2,}");
 }
 static String shortTranslation(String text){
  String key=text.toUpperCase(Locale.ROOT).replaceAll("[^A-Z ]","").trim();
  switch(key){
   case "HEY":return "Hey!";
   case "AH":return "Ah!";
   case "HUH":return "Ha?";
   case "WHAT":return "Ne?";
   case "JEEZ":return "Of ya!";
   case "HA HA":case "HAHA":return "Hahaha!";
   case "TCH":return "Tüh!";
   case "YOU IDIOT":return "Aptal!";
   case "YOU":return "Sen!";
   case "HEY YOU":return "Hey, sen!";
   default:return null;
  }
 }
 static boolean suspicious(String source,String target){
  if(target==null||target.trim().isEmpty()||source.trim().endsWith("-"))return true;
  return target.matches("(?is).*\\b(?:DIOT|IDIOT|STICKLER|USLY|SERIO|CELLPHONE|JEEZE|JEEZ)\\b.*");
 }
 static String polish(String target){
  return target.replaceAll("(?i)\\bcep telefonundan konuşmak\\b","cep telefonuyla konuşmak")
   .replaceAll("(?i)\\*\\s*TCH\\s*\\*","Cık!")
   .replaceAll("(?i)\\bcep telefonuyla konuşmak için kurallara aykırı olduğunu\\b","cep telefonuyla konuşmanın kurallara aykırı olduğunu")
   .replaceAll("(?i)\\bkurallar için böyle bir stickler\\b","Kurallara ne kadar da takıntılı")
   .replaceAll("(?i)\\beylemlerinizi yansıtan bir makale\\b","davranışlarınızı değerlendiren bir yazı");
 }
 static boolean sameColumn(int al,int ar,int bl,int br){
  int overlap=Math.min(ar,br)-Math.max(al,bl);
  int min=Math.min(ar-al,br-bl);
  return min>0&&overlap>=min*.45&&Math.abs((al+ar)-(bl+br))<=Math.max(ar-al,br-bl);
 }
 static int[] sizes(int preferred){
  int top=Math.max(8,Math.min(80,preferred)),n=top-7;int[] out=new int[n];for(int i=0;i<n;i++)out[i]=top-i;return out;
 }
}
