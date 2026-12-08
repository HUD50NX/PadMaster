package com.padmaster.app;
import android.app.*;import android.content.*;import android.content.pm.*;import android.net.Uri;import android.os.*;import android.provider.Settings;import android.widget.Toast;
import java.io.*;import java.net.*;import java.security.*;import java.util.*;import org.json.*;
final class Updater {
 final Activity a; volatile boolean checking,downloading; boolean prompt; String pendingUrl,pendingHash;
 static final String BASE="https://github.com/HUD50NX/PadMaster/releases/download/";
 Updater(Activity a){this.a=a;new File(a.getCacheDir(),"update.apk").delete();}
 void msg(String s){a.runOnUiThread(()->{if(alive())Toast.makeText(a,s,Toast.LENGTH_LONG).show();});}
 boolean alive(){return !a.isFinishing()&&!a.isDestroyed();}
 void check(boolean manual){if(checking||downloading||prompt||pendingUrl!=null)return;checking=true;new Thread(()->{try{
 JSONObject j=new JSONObject(new String(fetch("https://api.github.com/repos/HUD50NX/PadMaster/releases/latest",1024*1024),java.nio.charset.StandardCharsets.UTF_8));String tag=j.getString("tag_name");
 String local=a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionName;
 if(!newer(tag,local)){if(manual)msg("Você já está na versão mais recente.");return;}
 String url=null,digest=null;JSONArray assets=j.getJSONArray("assets");for(int i=0;i<assets.length();i++){JSONObject x=assets.getJSONObject(i);if("PadMaster.apk".equals(x.optString("name"))){url=x.getString("browser_download_url");digest=x.optString("digest");}}
 if(url==null||!url.startsWith(BASE)||digest==null||!digest.matches("sha256:[0-9a-fA-F]{64}"))throw new IOException("APK oficial sem hash verificável");
 final String u=url,h=digest.substring(7);
 a.runOnUiThread(()->{if(alive()&&!prompt&&!downloading){prompt=true;AlertDialog d=new AlertDialog.Builder(a).setTitle("PadMaster "+tag).setMessage("Atualize por cima da versão atual. Nenhum APK será salvo em Downloads. Confirme a instalação pelo Android.").setNegativeButton("Agora não",null).setPositiveButton("Atualizar",(x,w)->{pendingUrl=u;pendingHash=h;resumeInstall();}).create();d.setOnDismissListener(x->prompt=false);d.show();}});
 }catch(Exception e){if(manual)msg("Não foi possível verificar: "+e.getMessage());}finally{checking=false;}}).start();}
 static boolean newer(String x,String y){String[] p=x.replaceFirst("^v","").split("\\."),q=y.split("\\.");for(int i=0;i<Math.max(p.length,q.length);i++){int m=i<p.length?Integer.parseInt(p[i]):0,n=i<q.length?Integer.parseInt(q[i]):0;if(m!=n)return m>n;}return false;}
 static HttpURLConnection connection(String u)throws Exception{HttpURLConnection c=(HttpURLConnection)new URL(u).openConnection();c.setConnectTimeout(10000);c.setReadTimeout(30000);c.setRequestProperty("User-Agent","PadMaster-Android");return c;}
 static byte[] fetch(String u,int lim)throws Exception{HttpURLConnection c=connection(u);try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>lim)throw new IOException("Limite de tamanho");out.write(b,0,n);}return out.toByteArray();}finally{c.disconnect();}}
 static String hex(byte[] d){StringBuilder s=new StringBuilder();for(byte b:d)s.append(String.format(Locale.US,"%02x",b&255));return s.toString();}
 void resumeInstall(){if(pendingUrl==null||!alive()||downloading)return;try{if(Build.VERSION.SDK_INT>=26&&!a.getPackageManager().canRequestPackageInstalls()){a.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())),801);return;}
 String u=pendingUrl,h=pendingHash;pendingUrl=null;pendingHash=null;download(u,h);
 }catch(Exception e){pendingUrl=null;pendingHash=null;msg("Instalação: "+e.getMessage());}}
 void permissionResult(){if(Build.VERSION.SDK_INT>=26&&a.getPackageManager().canRequestPackageInstalls())resumeInstall();else{pendingUrl=null;pendingHash=null;msg("Permissão de instalação não concedida.");}}
 void download(String url,String hash){if(downloading)return;downloading=true;ProgressDialog p=new ProgressDialog(a);p.setTitle("Atualizando");p.setMessage("Preparando instalação…");p.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);p.setMax(100);p.setCancelable(false);p.show();
 new Thread(()->{PackageInstaller pi=a.getPackageManager().getPackageInstaller();int id=-1;boolean committed=false;HttpURLConnection c=null;try{
 // Stream into Android's own temporary installer session, never Downloads or an APK cache.
 PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);params.setAppPackageName(a.getPackageName());if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
 c=connection(url);long size=c.getContentLengthLong();if(size>60L*1024*1024)throw new IOException("APK grande demais");if(size>0)params.setSize(size);id=pi.createSession(params);
 MessageDigest md=MessageDigest.getInstance("SHA-256");
 try(PackageInstaller.Session s=pi.openSession(id);InputStream in=c.getInputStream()){try(OutputStream out=s.openWrite("base.apk",0,size>0?size:-1)){byte[] buf=new byte[16384];int n;long total=0;while((n=in.read(buf))!=-1){total+=n;if(total>60L*1024*1024)throw new IOException("APK grande demais");md.update(buf,0,n);out.write(buf,0,n);if(size>0){int pct=(int)Math.min(100,total*100/size);a.runOnUiThread(()->{if(alive())p.setProgress(pct);});}}if(size>0&&total!=size)throw new IOException("Download incompleto");s.fsync(out);}
 if(!hex(md.digest()).equalsIgnoreCase(hash))throw new IOException("Hash do APK incorreto");
 if(!alive())throw new IOException("Abra o aplicativo para tentar novamente");
 // Android enforces the target package, matching installed signature and valid upgrade.
 PendingIntent reply=PendingIntent.getBroadcast(a,id,new Intent(a,UpdateReceiver.class),PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0));s.commit(reply.getIntentSender());committed=true;
 }
 }catch(Exception e){msg("Atualização: "+e.getMessage());}finally{if(c!=null)c.disconnect();if(!committed&&id>=0)try{pi.abandonSession(id);}catch(Exception ignored){}a.runOnUiThread(()->{if(alive())p.dismiss();downloading=false;});}}).start();}
}