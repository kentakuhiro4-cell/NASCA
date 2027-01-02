package jp.lds.local;
public class SafetyTest{
 public static void main(String[] args){
  long now=1_000_000L;
  assert Safety.eligible("line.jpg","image/jpeg",123,now-130000,0,now);
  assert Safety.eligible("LINE.MP4","video/mp4",200,now-130000,0,now);
  assert !Safety.eligible("line.jpg","image/jpeg",123,now-2000,0,now);
  assert !Safety.eligible("line.jpg","image/jpeg",123,0,0,now);
  assert !Safety.eligible("line.jpg","image/jpeg",123,now-130000,now-100000,now);
  assert !Safety.eligible(".partial.jpg","image/jpeg",123,now-130000,0,now);
  assert !Safety.eligible("file.apk","application/vnd.android.package-archive",123,now-130000,0,now);
  assert !Safety.eligible("line.jpg","image/jpeg",0,now-130000,0,now);
  assert Safety.unique("LINE.jpg",2).equals("LINE (2).jpg");
  assert Safety.same(10,10,20,20)&&!Safety.same(10,11,20,20)&&!Safety.same(10,10,20,21);
  System.out.println("PASS: eligibility, settle time, cutoff, duplicate name and source identity checks");
 }
}
