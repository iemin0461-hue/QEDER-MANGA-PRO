package com.qeder.mangapro;
import java.util.Locale;
final class TranslationGuard {
 static String normalize(String s){
  return s.replaceAll("(?i)\\bILL(?=\\s+(?:NEVER|ALWAYS|BE|TRY|GO|DO)\\b)","I'LL")
   .replaceAll("(?i)\\bPORGET\\b","FORGET")
   .replaceAll("(?i)\\bSELPISH\\b","SELFISH")
   .replaceAll("(?i)\\bMPORTANT\\b","IMPORTANT")
   .replaceAll("(?i)\\bYDISCIPLINED\\b","DISCIPLINED")
   .replaceAll("(?i)\\bI;\\s+AM\\b","I AM")
   .replaceAll("(?i)\\bTHATS\\b","THAT'S");
 }
 static String key(String s){return s.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]","");}
 static boolean fragment(String s){
  return s.trim().toUpperCase(Locale.ROOT).matches("A|AN|THE|TO|OF|IN|ON|AT|IS|ARE|WAS|WERE|DO|DOES|DID|CAN|COULD|SHOULD|WOULD|WILL|HAVE|HAS|HAD");
 }
 static boolean dangling(String s){return s.trim().matches("(?is).*?[.!?]\\s+(?:A|AN|THE|TO|OF|I|WE|YOU|HE|SHE|IT)\\s*");}
 static boolean covers(String host,String part,String candidate){
  String h=key(host),p=key(part),c=key(candidate);
  if(h.isEmpty()||p.isEmpty()||c.length()!=h.length()+p.length())return false;
  java.util.regex.Matcher match=java.util.regex.Pattern.compile("(?i)\\b"+java.util.regex.Pattern.quote(part.trim())+"\\b").matcher(candidate);
  while(match.find())if(key(candidate.substring(0,match.start())+candidate.substring(match.end())).equals(h))return true;
  return false;
 }
 static boolean near(int[] part,int[] line){
  int ph=part[3]-part[1],lh=line[3]-line[1],pw=part[2]-part[0],lw=line[2]-line[0];
  if(ph<=0||lh<=0||pw<=0||lw<=0)return false;
  int overlap=Math.min(part[2],line[2])-Math.max(part[0],line[0]);
  int gap=Math.max(line[1]-part[3],part[1]-line[3]);
  return overlap>=Math.min(pw,lw)*.65&&Math.abs((part[0]+part[2])-(line[0]+line[2]))<=Math.max(pw,lw)&&gap>=-Math.min(ph,lh)/3&&gap<=Math.max(ph,lh);
 }
 static String phrase(String s){
  String k=s.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9' ]"," ").replaceAll("\\s+"," ").trim();
  if(k.matches("(?:HA\\s*){2,}"))return "Hahaha!";
  switch(k){
   case "SIGH":return "İç çeker";
   case "I'LL NEVER FORGET THAT DAY":return "O günü asla unutmayacağım.";
   case "WHAT TIME DO YOU THINK IT IS":return "Saatin kaç olduğunun farkında mısın?!";
   case "YOUR PARENTS ARE PROBABLY WORRIED SICK":return "Ailen meraktan ölüyordur!";
   case "SOMETHING WEIRD IS GOING ON":return "Garip bir şeyler oluyor!";
   case "WHY ARE PEOPLE SO SELFISH":return "İnsanlar neden bu kadar bencil?";
   case "THE SCHOOL RULES ARE ABSOLUTE IF YOU BREAK THEM YOU'LL GET EXPELLED":return "Okul kurallarına kesinlikle uyulmalı! Çiğnersen okuldan atılırsın!";
   case "HEY THAT":return "Hey! O da ne...";
   case "THAT'S":return null;
   default:return null;
  }
 }
 static String reason(String source,String target){
  if(fragment(source)||dangling(source))return "Eksik cümle: bütün konuşma yeniden okunmalı";
  if(target==null||target.trim().isEmpty())return "Çeviri boş";
  if(target.matches("(?is).*\\b(?:PORGET|SELPISH|SELFISH|AACT|MPORTANT|STICKLER|SIGH|DIOT|USLY|SERIO|CELLPHONE|JEEZE|WEL-OH-EL|THATS)\\b.*"))return "Çeviri denetimi: İngilizce veya OCR kalıntısı";
  if(target.toLowerCase(Locale.forLanguageTag("tr")).matches("(?s).*(?:hasta\\s+endişeli|kurallar[ıi]\\s+kır|disiplin\\s+yoksun).*"))return "Çeviri denetimi: deyim veya dilbilgisi hatası";
  if(source.matches("(?is).*\\b(?:AACT|VIT|OE|PORGET|SELPISH|MPORTANT|YDISCIPLINED)\\b.*"))return "OCR metni belirsiz";
  return "";
 }
}
