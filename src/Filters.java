package app.localclip.mp4;
import java.io.*;
import java.util.*;

/** Rules from assets/easylist.txt, see tools/filters.py. */
final class Filters {
 private static volatile Set<String> block=Collections.emptySet(),third=Collections.emptySet(),allow=Collections.emptySet();
 private static volatile String[] paths=new String[0];
 static volatile String css="";
 static void load(InputStream stream)throws IOException{
  Set<String> b=new HashSet<>(),t=new HashSet<>(),a=new HashSet<>();
  List<String> p=new ArrayList<>();StringBuilder c=new StringBuilder();
  BufferedReader r=new BufferedReader(new InputStreamReader(stream,"UTF-8"));
  String line;while((line=r.readLine())!=null){
   if(line.length()<3||line.charAt(1)!=' ')continue;
   String v=line.substring(2);
   switch(line.charAt(0)){
    case 'D':b.add(v);break;
    case 'T':t.add(v);break;
    case 'A':a.add(v);break;
    case 'P':p.add(v);break;
    case 'C':c.append(v).append("{display:none!important}\n");break;
   }
  }
  block=b;third=t;allow=a;paths=p.toArray(new String[0]);css=c.toString();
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
  if(path!=null)for(String part:paths)if(path.contains(part))return true;
  return false;
 }
}
