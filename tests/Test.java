package app.localclip.mp4;
class Test {
public static void main(String[] a){
 assert Links.mp4("https://test.example/clip.MP4?sig=a&b=1");
 assert Links.valid("https://example.com/watch/1");
 for(String s:new String[]{"javascript:alert(1)","file:///a.mp4","http://example.org/a.mp4","https://bad@example.org/a.mp4","https://example.org/a.m3u8","https://example.org/?file=a.mp4","blob:https://test.org/a.mp4"})assert !Links.mp4(s);
 System.out.println("9 checks passed");
}}
