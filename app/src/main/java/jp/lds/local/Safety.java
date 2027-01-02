package jp.lds.local;
import java.util.Locale;
final class Safety {
    static final long SETTLE=120_000;
    static boolean eligible(String name,String mime,long size,long modified,long cutoff,long now){
        if(name==null||name.startsWith(".")||name.contains("/")||name.contains("\\")||size<=0||modified<=0||modified<cutoff||modified>now-SETTLE)return false;
        String n=name.toLowerCase(Locale.ROOT),m=mime==null?"":mime.toLowerCase(Locale.ROOT);
        return (m.startsWith("image/")&&!m.equals("image/svg+xml")||m.startsWith("video/"))&&n.matches(".*\\.(jpe?g|jpe|png|gif|webp|heic|heif|avif|bmp|tiff?|mp4|m4v|mov|3gp|3g2|webm|mkv|avi)$");
    }
    static String unique(String name,int count){
        if(count==0)return name;
        int dot=name.lastIndexOf('.');
        return dot>0?name.substring(0,dot)+" ("+count+")"+name.substring(dot):name+" ("+count+")";
    }
    static boolean same(long a,long b,long x,long y){return a>0&&a==b&&x>0&&x==y;}
}
