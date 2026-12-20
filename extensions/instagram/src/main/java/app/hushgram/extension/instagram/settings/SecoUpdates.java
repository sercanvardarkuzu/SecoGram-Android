package app.hushgram.extension.instagram.settings;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.*;
import android.net.Uri;
import android.os.*;

import android.security.keystore.*;
import android.util.Base64;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

@SuppressWarnings("deprecation")
public final class SecoUpdates extends ContentProvider {
    private static final String APP="com.secogram.android", KEY="seco_invites_v1";
    private static final String API="https://secogram.sercankuzuflex.workers.dev";
    private static final String APK="SecoGram-ARM"+(android.os.Process.is64Bit()?"64":"32")+".apk";
    private static final AtomicBoolean busy=new AtomicBoolean();
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(KEY,0);}
    private static File file(Context c){return new File(c.getCacheDir(),"secogram-update.apk");}
    private static Uri uri(){return Uri.parse("content://"+APP+".updates/"+APK);}
    private static void say(Activity a,String s){a.runOnUiThread(()->Toast.makeText(a,s,Toast.LENGTH_LONG).show());}
    private static boolean alive(Activity a){return !a.isFinishing()&&!a.isDestroyed();}

    private static String secret(Context c,String value) throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if(!ks.containsAlias(KEY)){
            KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
            gen.generateKey();
        }
        Key k=ks.getKey(KEY,null);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        if(value!=null){
            cipher.init(Cipher.ENCRYPT_MODE,k);
            return Base64.encodeToString(cipher.getIV(),2)+"."+Base64.encodeToString(cipher.doFinal(value.getBytes("UTF-8")),2);
        }
        String[] parts=prefs(c).getString("auth","").split("[.]");
        cipher.init(Cipher.DECRYPT_MODE,k,new GCMParameterSpec(128,Base64.decode(parts[0],2)));
        return new String(cipher.doFinal(Base64.decode(parts[1],2)),"UTF-8");
    }

    static void notes(Activity a){
        if(a==null||!alive(a))return;
        String encoded="SECOGRAM_RELEASE_NOTES_B64";
        String message="Bu önizleme için sürüm raporu bulunmuyor.";
        if(!encoded.startsWith("SECOGRAM_")){
            message=new String(Base64.decode(encoded,Base64.DEFAULT),java.nio.charset.StandardCharsets.UTF_8);
        }
        new AlertDialog.Builder(a).setTitle("Sürüm ve hata notları")
            .setMessage(message).setPositiveButton("Kapat",null).show();
    }

    static void menu(Activity a){
        if(a==null||!alive(a))return;
        boolean enabled=prefs(a).contains("auth");
        EditText input=new EditText(a);
        input.setInputType(129);
        input.setImportantForAutofill(8);
        input.setHint("Davet kodu");
        AlertDialog.Builder dialog=new AlertDialog.Builder(a).setTitle("SecoGram · "+APK);
        if(enabled){
            dialog.setMessage("Cihaz kaydı mevcut. Uygulama açıldığında 6 saatte bir kontrol edilir.")
                .setPositiveButton("Kontrol et",(d,w)->check(a,true,""))
                .setNeutralButton("Kaydı sil",(d,w)->new AlertDialog.Builder(a)
                  .setMessage("Tekrar bağlanmak için yeni davet gerekir.")
                  .setPositiveButton("Sil",(x,y)->{prefs(a).edit().clear().apply();a.getSystemService(NotificationManager.class).cancel(7712);})
                  .setNegativeButton("Vazgeç",null).show());
        }else{
            dialog.setView(input).setMessage("Güncellemeler için tek kullanımlık davet kodunu gir.")
              .setPositiveButton("Etkinleştir",(d,w)->{
                String code=input.getText().toString().trim().replace("-","");
                if(!code.matches("[a-fA-F0-9]{32}")){say(a,"Kodu eksiksiz yapıştır.");return;}
                check(a,true,code);
              });
        }
        dialog.setNegativeButton("Kapat",null).show();
    }

    static void resume(Activity a){
        if(APP.equals(a.getPackageName())&&a.getSharedPreferences("seco_updates_v1",0).contains("auth"))a.getSharedPreferences("seco_updates_v1",0).edit().clear().apply();
        if(!APP.equals(a.getPackageName())||!prefs(a).contains("auth"))return;
        long elapsed=System.currentTimeMillis()-prefs(a).getLong("last",0);
        if(elapsed>=0&&elapsed<21600000L)return;
        check(a,false,"");
    }

    private static HttpURLConnection post(String path,String token,JSONObject data)throws Exception{
        HttpURLConnection h=(HttpURLConnection)new URL(API+path).openConnection();
        h.setInstanceFollowRedirects(false);
        h.setConnectTimeout(15000);h.setReadTimeout(60000);
        h.setRequestMethod("POST");h.setDoOutput(true);
        h.setRequestProperty("Content-Type","application/json");
        if(token!=null)h.setRequestProperty("Authorization","Bearer "+token);
        byte[] bytes=data.toString().getBytes("UTF-8");
        h.setFixedLengthStreamingMode(bytes.length);
        try(OutputStream out=h.getOutputStream()){out.write(bytes);}
        int status=h.getResponseCode();
        if(status!=200){h.disconnect();if(status==403)throw new SecurityException("HTTP 403");throw new IOException("HTTP "+status);}
        return h;
    }
    private static JSONObject read(HttpURLConnection h)throws Exception{
        StringBuilder data=new StringBuilder();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(h.getInputStream(),"UTF-8"))){
            String line;while((line=in.readLine())!=null)data.append(line);
        }finally{h.disconnect();}
        return new JSONObject(data.toString());
    }

    private static void check(Activity a,boolean manual,String entered){
        if(!busy.compareAndSet(false,true)){if(manual)say(a,"İşlem devam ediyor.");return;}
        if(manual)say(a,"Sürümler kontrol ediliyor…");
        new Thread(()->{
            try{
                if(!entered.isEmpty()){
                    secret(a,"test");
                    String t=read(post("/activate",null,new JSONObject().put("code",entered).put("device",APK))).getString("token");
                    if(!t.matches("[0-9a-f]{64}")||!prefs(a).edit().putString("auth",secret(a,t)).commit())throw new IOException();
                    say(a,"Cihaz etkinleştirildi.");
                }
                JSONObject response=read(post("/check",secret(a,null),new JSONObject().put("apk",APK)));
                if(!response.optBoolean("active"))throw new SecurityException();
                JSONArray releases=response.optJSONArray("releases");
                if(releases==null){if(manual)say(a,"Kayıt aktif. Güncelleme servisi henüz hazır değil.");return;}
                prefs(a).edit().putLong("last",System.currentTimeMillis()).apply();
                long installed=a.getPackageManager().getPackageInfo(APP,0).lastUpdateTime;
                long latest=0,id=0,size=0;String tag="";
                for(int i=0;i<releases.length();i++){
                    JSONObject r=releases.getJSONObject(i);
                    if(r.optBoolean("draft")||r.optBoolean("prerelease")||!r.optString("tag_name").matches("apk-[0-9a-f]{40}"))continue;
                    long date=java.time.Instant.parse(r.getString("published_at")).toEpochMilli();
                    JSONArray assets=r.getJSONArray("assets");
                    for(int j=0;j<assets.length();j++){
                        JSONObject x=assets.getJSONObject(j);
                        if(date>latest&&APK.equals(x.getString("name"))&&"uploaded".equals(x.optString("state"))){
                            latest=date;id=x.getLong("id");size=x.getLong("size");tag=r.getString("tag_name").substring(4,12);
                        }
                    }
                }
                if(id==0||latest<=installed){
                    if(manual)say(a,id==0?"Henüz yayımlanmış uygun APK yok.":"Kurulumundan sonra yeni APK yayımlanmadı.");
                    return;
                }
                long asset=id,bytes=size;String label=tag;
                a.runOnUiThread(()->offer(a,asset,bytes,label,manual));
            }catch(SecurityException denied){
                prefs(a).edit().putLong("last",System.currentTimeMillis()).apply();
                if(manual)say(a,"Kod geçersiz, kullanılmış veya erişim kapalı.");
            }catch(Exception e){
                prefs(a).edit().putLong("last",System.currentTimeMillis()-20700000L).apply();
                if(manual)say(a,"Kontrol başarısız. İnterneti ve güncelleme servisini kontrol et.");
            }finally{busy.set(false);}
        },"SecoCheck").start();
    }

    private static void offer(Activity a,long id,long size,String tag,boolean manual){
        if(!prefs(a).contains("auth"))return;
        String title="SecoGram güncellemesi · "+tag;
        if(!manual){
            try{
                NotificationManager nm=a.getSystemService(NotificationManager.class);
                nm.createNotificationChannel(new NotificationChannel(KEY,"SecoGram",3));
                Intent intent=a.getPackageManager().getLaunchIntentForPackage(APP);
                intent.putExtra(SettingsEntry.EXTRA_OPEN_SETTINGS,true);
                nm.notify(7712,new Notification.Builder(a,KEY).setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(title).setContentText("Hakkında → SecoGram güncellemeleri")
                    .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(a,7712,intent,
                        PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE)).build());
            }catch(Exception ignored){}
        }
        if(!alive(a)||(!manual&&!a.hasWindowFocus()))return;
        boolean cached=ready(a,id,size);
        new AlertDialog.Builder(a).setTitle(title).setMessage(APK+" · "+size/1048576+" MB")
            .setNegativeButton("Sonra",null)
            .setPositiveButton(cached?"Kurulumu aç":"İndir ve kur",(d,w)->startDownload(a,id,size)).show();
    }

    private static boolean ready(Activity a,long id,long size){
        return size>0 && prefs(a).getLong("readyAsset",-1)==id && file(a).length()==size;
    }

    private static void startDownload(Activity a,long id,long size){
        if(!alive(a)||!prefs(a).contains("auth"))return;
        if(!a.getPackageManager().canRequestPackageInstalls()){
            say(a,"Bu kaynağa izin verip tekrar kontrol et.");
            try{a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+APP)));}
            catch(Exception e){say(a,"Android ayarlarından yükleme iznini aç.");}
            return;
        }
        if(!busy.compareAndSet(false,true)){say(a,"İşlem devam ediyor.");return;}
        ProgressDialog dialog=new ProgressDialog(a);
        dialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        dialog.setTitle("SecoGram güncellemesi");
        dialog.setMessage(ready(a,id,size)?"APK doğrulanıyor…":"Bağlanıyor…");
        dialog.setMax(100);
        dialog.setCancelable(false);
        AtomicBoolean cancelled=new AtomicBoolean();
        dialog.setButton(DialogInterface.BUTTON_NEGATIVE,"İptal",(d,w)->cancelled.set(true));
        try{
            dialog.show();
            new Thread(()->download(a,id,size,dialog,cancelled),"SecoDownload").start();
        }catch(RuntimeException e){
            busy.set(false);
            if(dialog.isShowing())dialog.dismiss();
            say(a,"İndirme başlatılamadı.");
        }
    }

    private static void download(Activity a,long id,long size,ProgressDialog dialog,AtomicBoolean cancelled){
        File tmp=new File(a.getCacheDir(),"secogram-part.apk");
        String stage="Sunucuya bağlanılamadı";
        String failure=null;
        try{
            if(size<=0||size>1073741824L)throw new IOException("Geçersiz dosya boyutu");
            boolean cached=ready(a,id,size);
            if(!cached){
                HttpURLConnection h=post("/download",secret(a,null),new JSONObject().put("id",id).put("apk",APK));
                stage="İndirme tamamlanamadı. Bağlantıyı ve boş alanı kontrol et";
                try(InputStream in=h.getInputStream();OutputStream out=new FileOutputStream(tmp)){
                    byte[] buf=new byte[65536];int n,last=-1;long total=0;
                    while((n=in.read(buf))!=-1){
                        if(cancelled.get())return;
                        total+=n;if(total>size)throw new IOException();
                        out.write(buf,0,n);
                        int percent=(int)(100L*total/size);
                        if(percent!=last){
                            last=percent;
                            String msg=java.lang.String.format(java.util.Locale.getDefault(),"Kalan %.1f MB",(size-total)/1048576.0);
                            a.runOnUiThread(()->{
                                if(alive(a)&&dialog.isShowing()){dialog.setProgress(percent);dialog.setMessage(msg);}
                            });
                        }
                    }
                    if(total!=size)throw new EOFException();
                }finally{h.disconnect();}
            }
            if(cancelled.get())return;
            a.runOnUiThread(()->{
                if(alive(a)&&dialog.isShowing()){dialog.setProgress(100);dialog.setMessage("APK doğrulanıyor…");}
            });
            stage="Android APK dosyasını okuyamadı";
            PackageManager pm=a.getPackageManager();
            PackageInfo local=pm.getPackageInfo(APP,PackageManager.GET_SIGNING_CERTIFICATES);
            File candidate=cached?file(a):tmp;
            PackageInfo next=pm.getPackageArchiveInfo(candidate.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
            if(next==null)throw new IOException();
            stage="Paket adı SecoGram ile eşleşmiyor";
            if(!APP.equals(next.packageName))throw new IOException();
            stage="İndirilen sürüm kurulu sürümden eski";
            if(next.getLongVersionCode()<local.getLongVersionCode())throw new IOException();
            stage="APK imzası kurulu SecoGram ile eşleşmiyor";
            if(local.signingInfo==null||next.signingInfo==null
                ||local.signingInfo.getApkContentsSigners()==null||local.signingInfo.getApkContentsSigners().length==0
                ||!java.util.Arrays.equals(local.signingInfo.getApkContentsSigners(),next.signingInfo.getApkContentsSigners()))
                throw new IOException();
            stage="Cihaz kaydı bulunamadı";
            if(!prefs(a).contains("auth"))throw new IOException();
            if(!cached){
                stage="APK kaydedilemedi";
                if(!tmp.renameTo(file(a)))throw new IOException();
                prefs(a).edit().putLong("readyAsset",id).apply();
            }
        }catch(Exception e){
            prefs(a).edit().remove("readyAsset").apply();
            String detail=String.valueOf(e.getMessage());
            failure=stage+" ("+(detail.matches("HTTP [0-9]{3}")?detail:e.getClass().getSimpleName())+")";
        }finally{
            tmp.delete();
            busy.set(false);
            String error=failure;
            a.runOnUiThread(()->{
                if(!alive(a))return;
                boolean focused=dialog.isShowing()&&dialog.getWindow()!=null&&dialog.getWindow().getDecorView().hasWindowFocus();
                if(dialog.isShowing())dialog.dismiss();
                if(cancelled.get()||!prefs(a).contains("auth"))return;
                if(error!=null){
                    new AlertDialog.Builder(a).setTitle("Güncelleme durdu").setMessage(error)
                        .setPositiveButton("Tekrar dene",(d,w)->startDownload(a,id,size))
                        .setNegativeButton("Kapat",null).show();
                    return;
                }
                boolean foreground=a.hasWindowFocus()||focused;
                new AlertDialog.Builder(a).setTitle("APK doğrulandı")
                    .setMessage("Android ekranında güncellemeyi onayla. Ekran açılmazsa aşağıdan tekrar deneyebilirsin.")
                    .setPositiveButton("Kurulumu aç",(d,w)->startDownload(a,id,size))
                    .setNegativeButton("Kapat",null).show();
                if(!foreground)return;
                try{
                    Uri source=uri();
                    Intent install=new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(source,"application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    install.setClipData(ClipData.newRawUri("SecoGram",source));
                    a.startActivity(install);
                }catch(RuntimeException e){
                    new AlertDialog.Builder(a).setTitle("Android yükleyicisi açılamadı")
                        .setMessage("SecoGram için bilinmeyen uygulama yükleme iznini kontrol et. ("+e.getClass().getSimpleName()+")")
                        .setPositiveButton("Tamam",null).show();
                }
            });
        }
    }

    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri u){return uri().equals(u)?"application/vnd.android.package-archive":null;}
    @Override public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{
        if(!uri().equals(u)||!"r".equals(mode))throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file(getContext()),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri u,String[] p,String s,String[] args,String sort){
        if(!uri().equals(u))return null;
        MatrixCursor c=new MatrixCursor(new String[]{"_display_name","_size"});
        c.addRow(new Object[]{APK,file(getContext()).length()});return c;
    }
    @Override public Uri insert(Uri u,ContentValues values){throw new UnsupportedOperationException();}
    @Override public int delete(Uri u,String s,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri u,ContentValues v,String s,String[] args){throw new UnsupportedOperationException();}
}
