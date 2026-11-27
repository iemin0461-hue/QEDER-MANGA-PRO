package com.qeder.mangapro;
final class CleanAudit {
 static int luminance(int p){return (((p>>>16)&255)+((p>>>8)&255)+(p&255))/3;}
 static boolean dark(int p){return (p>>>24)!=255||luminance(p)<225;}
 // Check original OCR footprint, not the footprint after overlap clipping.
 static int residual(int[] source,int[] clean,boolean[] footprint){
  if(source.length!=clean.length||source.length!=footprint.length)return -1;
  int originalInk=0,remaining=0;
  for(int i=0;i<source.length;i++)if(footprint[i]&&dark(source[i])){originalInk++;if(dark(clean[i]))remaining++;}
  return originalInk<2?-1:remaining;
 }
 static boolean verified(int[] source,int[] clean,boolean[] footprint){return residual(source,clean,footprint)==0;}
}
