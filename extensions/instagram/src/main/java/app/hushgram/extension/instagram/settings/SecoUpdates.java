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
        if(status!=200){h.disconnect();if(status==403)throw new SecurityException();throw new IOException();}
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
        new AlertDialog.Builder(a).setTitle(title).setMessage(APK+" · "+size/1048576+" MB")
            .setNegativeButton("Sonra",null).setPositiveButton("İndir ve kur",(d,w)->{
                if(!a.getPackageManager().canRequestPackageInstalls()){
                    say(a,"Bu kaynağa izin verip tekrar kontrol et.");
                    try{a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+APP)));}
                    catch(Exception e){say(a,"Android ayarlarından yükleme iznini aç.");}
                    return;
                }
                if(!busy.compareAndSet(false,true))return;
                say(a,"İndiriliyor. SecoGram’ı açık tut.");
                new Thread(()->download(a,id,size),"SecoDownload").start();
            }).show();
    }

    private static void download(Activity a,long id,long size){
        File tmp=new File(a.getCacheDir(),"secogram.part");
        try{
            if(size<=0||size>1073741824L)throw new IOException();
            HttpURLConnection h=post("/download",secret(a,null),new JSONObject().put("id",id).put("apk",APK));
            try(InputStream in=h.getInputStream();OutputStream out=new FileOutputStream(tmp)){
                byte[] buf=new byte[65536];int n;long total=0;
                while((n=in.read(buf))!=-1){
                    total+=n;if(total>size)throw new IOException();
                    out.write(buf,0,n);
                }
                if(total!=size)throw new IOException();
            }finally{h.disconnect();}
            PackageManager pm=a.getPackageManager();
            PackageInfo local=pm.getPackageInfo(APP,PackageManager.GET_SIGNING_CERTIFICATES);
            PackageInfo next=pm.getPackageArchiveInfo(tmp.getPath(),PackageManager.GET_SIGNING_CERTIFICATES);
            if(next==null||!APP.equals(next.packageName)||next.getLongVersionCode()<local.getLongVersionCode()
                ||!java.util.Arrays.equals(local.signingInfo.getApkContentsSigners(),next.signingInfo.getApkContentsSigners())
                ||!prefs(a).contains("auth")||!tmp.renameTo(file(a)))throw new IOException();
            a.runOnUiThread(()->{
                try{
                    a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri(),"application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                }catch(Exception e){say(a,"Android yükleyicisi açılamadı.");}
            });
        }catch(Exception e){say(a,"İndirme veya paket doğrulaması başarısız. Kurulum durduruldu.");}
        finally{tmp.delete();busy.set(false);}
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
