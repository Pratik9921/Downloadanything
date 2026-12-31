package app.localclip.mp4;
import java.io.*;
import java.util.*;

/** Rules from assets/easylist.txt and assets/ublock.txt (see tools/filters.py and tools/ublock.py). */
final class Filters {
 private static volatile Set<String> block=Collections.emptySet(),third=Collections.emptySet(),allow=Collections.emptySet();
 private static volatile List<String> pathRules=Collections.emptyList();
 private static volatile Map<String,String> siteCssMap=Collections.emptyMap();
 private static volatile java.util.regex.Pattern pathPattern;
 static volatile String css="";
 static synchronized void load(InputStream stream)throws IOException{
  Set<String> b=new HashSet<>(),t=new HashSet<>(),a=new HashSet<>();
  List<String> p=new ArrayList<>();StringBuilder c=new StringBuilder();
  Map<String,StringBuilder> s=new HashMap<>();
  parse(stream,b,t,a,p,c,s);
  commit(b,t,a,p,c.toString(),s);
 }
 static synchronized void loadMore(InputStream stream)throws IOException{
  Set<String> b=new HashSet<>(block),t=new HashSet<>(third),a=new HashSet<>(allow);
  List<String> p=new ArrayList<>(pathRules);StringBuilder c=new StringBuilder(css);
  Map<String,StringBuilder> s=new HashMap<>();
  for(Map.Entry<String,String> e:siteCssMap.entrySet())s.put(e.getKey(),new StringBuilder(e.getValue()));
  parse(stream,b,t,a,p,c,s);
  commit(b,t,a,p,c.toString(),s);
 }
 private static void parse(InputStream stream,Set<String> b,Set<String> t,Set<String> a,List<String> p,StringBuilder c,Map<String,StringBuilder> s)throws IOException{
  BufferedReader r=new BufferedReader(new InputStreamReader(stream,"UTF-8"));
  String line;while((line=r.readLine())!=null){
   if(line.length()<3||line.charAt(1)!=' ')continue;
   String v=line.substring(2);
   switch(line.charAt(0)){
    case 'D':b.add(v);break;
    case 'T':t.add(v);break;
    case 'A':a.add(v);break;
    case 'P':if(!p.contains(v))p.add(v);break;
    case 'C':c.append(v).append("{display:none!important}\n");break;
    case 'S':
     int sp=v.indexOf(' ');
     if(sp>0&&sp+1<v.length()){
      String h=v.substring(0,sp).toLowerCase(Locale.ROOT),sel=v.substring(sp+1);
      StringBuilder sb=s.get(h);if(sb==null){sb=new StringBuilder();s.put(h,sb);}
      sb.append(sel).append("{display:none!important}\n");
     }
     break;
   }
  }
 }
 private static void commit(Set<String> b,Set<String> t,Set<String> a,List<String> p,String globalCss,Map<String,StringBuilder> s){
  java.util.regex.Pattern compiled=null;
  if(!p.isEmpty()){
   StringBuilder re=new StringBuilder();
   for(int i=0;i<p.size();i++){
    if(i>0)re.append('|');
    re.append(java.util.regex.Pattern.quote(p.get(i)));
   }
   compiled=java.util.regex.Pattern.compile(re.toString());
  }
  Map<String,String> frozenSite=new HashMap<>(s.size());
  for(Map.Entry<String,StringBuilder> e:s.entrySet())frozenSite.put(e.getKey(),e.getValue().toString());
  block=b;third=t;allow=a;pathRules=p;pathPattern=compiled;css=globalCss;siteCssMap=frozenSite;
 }
 static String siteCss(String host){
  if(host==null||host.isEmpty())return "";
  Map<String,String> map=siteCssMap;
  if(map.isEmpty())return "";
  String h=host.toLowerCase(Locale.ROOT).replaceFirst("\\.$","");
  StringBuilder out=new StringBuilder();
  for(String part=h;part.contains(".");part=part.substring(part.indexOf('.')+1)){
   String rule=map.get(part);
   if(rule!=null)out.append(rule);
  }
  return out.toString();
 }
 private static boolean listed(Set<String> set,String h){
  for(String part=h;part.contains(".");part=part.substring(part.indexOf('.')+1))if(set.contains(part))return true;
  return false;
 }
 private static String site(String h){
  if(h==null)return "";
  String[] x=h.split("\\.");
  if(x.length<3)return h;
  int i=x.length-2;
  if(x[i+1].length()==2&&Arrays.asList("co","com","org","net","gov","ac","edu").contains(x[i]))i--;
  return String.join(".",Arrays.copyOfRange(x,i,x.length));
 }
 static boolean allowed(String h){return h!=null&&listed(allow,h.toLowerCase(Locale.ROOT));}
 static boolean blocked(String h,String path,String page){
  if(h==null)return false;
  h=h.toLowerCase(Locale.ROOT);
  if(listed(allow,h))return false;
  if(Links.ad(h,path))return true;
  if(listed(block,h))return true;
  if(!site(h).equals(site(page))&&listed(third,h))return true;
  java.util.regex.Pattern pat=pathPattern;
  if(path!=null&&pat!=null&&pat.matcher(path).find())return true;
  return false;
 }
}
