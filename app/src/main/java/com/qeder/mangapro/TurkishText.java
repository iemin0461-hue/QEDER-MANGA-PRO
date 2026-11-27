package com.qeder.mangapro;
import java.util.Locale;
final class TurkishText {
 static String normalize(String text){
  return text.replaceAll("(?i)\\bAPPOLOGIZE\\b","APOLOGIZE");
 }
 static String phrase(String source){
  String key=source.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9' ]"," ").replaceAll("\\s+"," ").trim();
  switch(key){
   case "NO WAY":return "Yok artık!";
   case "THERE'S NO RETURN ADDRESS":return "Gönderenin adresi yok.";
   case "A LETTER CAME FOR YOU":return "Sana bir mektup geldi.";
   case "I WENT TO APOLOGIZE TO HER":return "Ondan özür dilemeye gittim.";
   case "WHAT'S WITH THE DELAY HURRY UP":return "Neden geciktin? Acele et!";
   case "I'M SCARED AND UNEASY":return "Korkuyorum, içim hiç rahat değil.";
   case "READY":return source.contains("?")?"Hazır mısın?":null;
   case "MY SPIRITS WERE DASHED":return "Moralim çöktü.";
   case "MY LAST RESORT":return "Son çarem.";
   default:return null;
  }
 }
 static String polish(String target){
  String s=target.trim();
  if(s.isEmpty())return s;
  long open=s.chars().filter(c->c=='(').count(),close=s.chars().filter(c->c==')').count();
  if(open==1&&close==0&&s.startsWith("("))s=s.substring(1).trim();
  else if(close==1&&open==0&&s.endsWith(")"))s=s.substring(0,s.length()-1).trim();
  if(s.isEmpty())return s;
  return s.replaceAll("\\s+([,!?;:])","$1").replaceAll("\\s*\\.{2,}","…");
 }
 static boolean literalIdiom(String source,String target){
  String a=source.toUpperCase(Locale.ROOT).replaceAll("[^A-Z ]"," ").replaceAll("\\s+"," ");
  String b=target.toLowerCase(Locale.forLanguageTag("tr"));
  return (a.contains("SPIRITS WERE DASHED")&&b.contains("ruh"))||(a.trim().equals("NO WAY")&&b.contains("yol"));
 }
}
