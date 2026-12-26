import forge.util.*; import java.nio.file.*; import java.util.*; import java.util.regex.*;
public class SagaCheck { public static void main(String[] a) throws Exception {
  CardTranslation.preloadTranslation("it-IT", a[0]);
  Lang.createInstance("it-IT");
  int n=0,bad=0,none=0,nl=0;
  List<Path> fs; try (var s=Files.walk(Path.of(a[1]))) { fs=s.filter(p->p.toString().endsWith(".txt")).sorted().toList(); }
  Pattern num=Pattern.compile("^([IVX]+(?:, [IVX]+)*)\\s*[—-]");
  for (Path p: fs) { String t=Files.readString(p); if(!t.contains("K:Chapter")) continue;
    for (String face: t.split("\nALTERNATE\n")) { if(!face.contains("K:Chapter")) continue;
      Matcher m=Pattern.compile("(?m)^Name:(.*)$").matcher(face), o=Pattern.compile("(?m)^Oracle:(.*)$").matcher(face); if(!m.find()||!o.find()) continue;
      String nm=m.group(1).trim(), or=o.group(1).trim(); n++;
      if (CardTranslation.getTranslatedOracle(nm).isEmpty()) { none++; continue; }
      CardTranslation.buildOracleMapping(nm, or, null);
      ITranslatable c=(ITranslatable)java.lang.reflect.Proxy.newProxyInstance(SagaCheck.class.getClassLoader(), new Class[]{ITranslatable.class},(x,me,ar)-> me.getReturnType()==String.class? nm : null);
      for (String l: or.split("\\\\n")) { Matcher k=num.matcher(l); if(!k.find()) continue; nl++;
        String tr=CardTranslation.translateSingleDescriptionText(l.replaceAll("\\(.*\\)",""), c); Matcher j=num.matcher(tr.trim());
        if(tr.contains("NICKNAME")) continue; if(!j.find()||!j.group(1).equals(k.group(1))) { bad++; System.out.println("BAD "+nm+" | "+l.substring(0,Math.min(60,l.length()))+" => "+tr.substring(0,Math.min(90,tr.length()))); } } } }
  System.out.println("saghe "+n+" senza italiano "+none+" capitoli "+nl+" sbagliati "+bad); System.exit(0);
}}
