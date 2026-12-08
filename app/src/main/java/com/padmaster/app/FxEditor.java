package com.padmaster.app;
import android.app.*;import android.graphics.*;import android.view.*;import android.widget.*;import java.io.*;import java.util.*;
final class FxEditor {
 static int[] defaults(){return new int[]{0,10000,0,25,65};}
 static int[] parse(String s){try{String[] x=s.split(",");int[] p=new int[5];for(int j=0;j<5;j++)p[j]=Integer.parseInt(x[j]);if(p[0]<0||p[1]>10000||p[1]<=p[0]||p[2]<0||p[2]>100||p[3]<2||p[3]>80||p[4]<0||p[4]>100)return defaults();return p;}catch(Exception e){return defaults();}}
 static String encode(int[] p){return p[0]+","+p[1]+","+p[2]+","+p[3]+","+p[4];}
 static boolean original(int[] p){return p[0]==0&&p[1]==10000&&p[2]==0;}
 static Sf.Sample render(Sf.Sample in,int[] p)throws IOException{
  if(in.data.length<48||in.rate<=0)throw new IOException("Áudio muito curto");if(original(p))return in;
  int a=(int)((long)in.data.length*p[0]/10000),b=(int)((long)in.data.length*p[1]/10000),n=b-a;if(n<48)throw new IOException("Selecione um trecho maior");
  Sf.Sample out=new Sf.Sample();out.rate=in.rate;if(p[2]==0){out.data=Arrays.copyOfRange(in.data,a,b);return out;}
  double decay=p[3]/10.0,scale=.55+1.15*p[4]/100.0,wet=p[2]/100.0;int tail=(int)(in.rate*(decay+.15));if((long)n+tail>12000000)throw new IOException("Áudio muito longo para reverb");
  float[] result=new float[n+tail];double[] times={.0297,.0371,.0411,.0437,.0531,.0613};float[][] d=new float[6][];int[] pos=new int[6];float[] fb=new float[6],low=new float[6];
  for(int j=0;j<6;j++){int len=Math.max(1,(int)(times[j]*scale*in.rate));d[j]=new float[len];fb[j]=(float)Math.pow(.001,(double)len/in.rate/decay);}
  float[][] ap={new float[Math.max(1,(int)(in.rate*.005*scale))],new float[Math.max(1,(int)(in.rate*.0017*scale))]};int[] pp={0,0};float peak=1;
  for(int k=0;k<result.length;k++){float x=k<n?in.data[a+k]/32768f:0,sum=0;for(int j=0;j<6;j++){float v=d[j][pos[j]];low[j]=.75f*v+.25f*low[j];d[j][pos[j]]=x+fb[j]*low[j];if(++pos[j]==d[j].length)pos[j]=0;sum+=v;}float r=sum/6;for(int j=0;j<2;j++){float v=ap[j][pp[j]],z=r;r=v-.5f*z;ap[j][pp[j]]=z+.5f*r;if(++pp[j]==ap[j].length)pp[j]=0;}float fade=Math.min(1f,(result.length-k)/Math.max(1,in.rate*.035f));result[k]=(float)((1-wet)*x+wet*r*fade);peak=Math.max(peak,Math.abs(result[k]));}
  out.data=new short[result.length];for(int k=0;k<result.length;k++)out.data[k]=(short)Math.round(result[k]/peak*32767);return out;
 }
 static void wav(Sf.Sample s,File f)throws IOException{try(OutputStream o=new BufferedOutputStream(new FileOutputStream(f))){Sf.B h=new Sf.B();int n=s.data.length*2;h.s("RIFF");h.l(36+n);h.s("WAVEfmt ");h.l(16);h.u(1);h.u(1);h.l(s.rate);h.l(s.rate*2);h.u(2);h.u(16);h.s("data");h.l(n);o.write(h.toByteArray());for(short v:s.data){o.write(v&255);o.write((v>>8)&255);}}}
 static void open(MainActivity a,int i){a.stop();ProgressDialog d=new ProgressDialog(a);d.setMessage("Carregando áudio…");d.setCancelable(false);d.show();new Thread(()->{try{Sf.Sample s=Sf.decode(a.file(i));a.runOnUiThread(()->{if(a.isFinishing()||a.isDestroyed())return;d.dismiss();if(s.data.length<48){a.msg("Áudio muito curto");return;}show(a,i,s);});}catch(Exception e){a.runOnUiThread(()->{if(!a.isFinishing()&&!a.isDestroyed()){d.dismiss();a.msg(e.toString());}});}}).start();}
 static String time(Sf.Sample s,int x){long ms=(long)s.data.length*x*1000/10000/s.rate;return String.format(Locale.ROOT,"%02d:%02d.%03d",ms/60000,ms/1000%60,ms%1000);}
 static void show(MainActivity a,int i,Sf.Sample s){
  int[] p=a.fx(i);int gap=Math.max(1,(int)Math.ceil(480000.0/s.data.length));if(p[1]-p[0]<gap){p[0]=0;p[1]=10000;}
  ScrollView scroll=new ScrollView(a);LinearLayout body=new LinearLayout(a);body.setOrientation(1);body.setPadding(a.dp(20),a.dp(8),a.dp(20),a.dp(8));scroll.addView(body);
  body.addView(a.label("Recorte de áudio",16,a.accent));Wave wave=new Wave(a,s,p);body.addView(wave,new LinearLayout.LayoutParams(-1,a.dp(100)));
  String[] titles={"Início","Fim","Reverb • intensidade","Decay • duração","Tamanho da sala"};int[] max={10000,10000,100,78,100};SeekBar[] bars=new SeekBar[5];TextView[] labels=new TextView[5];
  for(int j=0;j<5;j++){if(j==2)body.addView(a.label("Reverb",16,a.accent));labels[j]=a.label("",13,0xff888888);labels[j].setGravity(3);body.addView(labels[j]);bars[j]=new SeekBar(a);bars[j].setMax(max[j]);body.addView(bars[j]);}
  Runnable refresh=()->{for(int j=0;j<5;j++){bars[j].setProgress(j==3?p[j]-2:p[j]);labels[j].setText(titles[j]+": "+(j<2?time(s,p[j]):j==3?String.format(Locale.ROOT,"%.1f s",p[j]/10f):p[j]+"%"));}wave.invalidate();};
  for(int j=0;j<5;j++){final int k=j;bars[j].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int x,boolean user){if(!user)return;if(k==0)p[0]=Math.min(x,p[1]-gap);else if(k==1)p[1]=Math.max(x,p[0]+gap);else p[k]=k==3?x+2:x;refresh.run();}});}
  wave.move=(k,x)->{if(k==0)p[0]=Math.min(x,p[1]-gap);else p[1]=Math.max(x,p[0]+gap);refresh.run();};
  LinearLayout row=new LinearLayout(a);body.addView(row);a.button(row,"▶ Ouvir",()->a.preview(i,s,p.clone()));a.button(row,"■ Parar",a::stop);a.button(body,"Restaurar original",()->{a.stop();System.arraycopy(defaults(),0,p,0,5);refresh.run();});refresh.run();
  AlertDialog dialog=new AlertDialog.Builder(a).setTitle(a.names[i]).setView(scroll).setNegativeButton("Cancelar",null).setPositiveButton("Salvar",(d,w)->{a.getPreferences(0).edit().putString("fx"+i,encode(p)).apply();a.msg("Edição salva");}).create();dialog.setOnDismissListener(d->a.stop());dialog.show();
 }
 interface Move{void set(int k,int x);}
 static class Wave extends View{final int[] p;final float[] peaks=new float[200];final Paint paint=new Paint(3);int handle;Move move;
 Wave(MainActivity a,Sf.Sample s,int[] p){super(a);this.p=p;for(int j=0;j<200;j++)for(int k=(int)((long)s.data.length*j/200);k<(int)((long)s.data.length*(j+1)/200);k++)peaks[j]=Math.max(peaks[j],Math.abs((int)s.data[k])/32768f);}
 protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight(),l=w*p[0]/10000f,r=w*p[1]/10000f;c.drawColor(0xff14202e);paint.setColor(0xff233e54);c.drawRect(l,0,r,h,paint);paint.setStrokeWidth(Math.max(1,w/200*.7f));for(int j=0;j<200;j++){float x=(j+.5f)*w/200,y=Math.max(1,peaks[j]*h*.45f);paint.setColor(x>=l&&x<=r?0xff58baff:0xff526779);c.drawLine(x,h/2-y,x,h/2+y,paint);}paint.setColor(0xfff5f8ff);paint.setStrokeWidth(3);c.drawLine(l,0,l,h,paint);c.drawLine(r,0,r,h,paint);}
 public boolean onTouchEvent(MotionEvent e){if(move==null||getWidth()==0)return false;int x=Math.max(0,Math.min(10000,Math.round(e.getX()*10000/getWidth())));switch(e.getActionMasked()){case MotionEvent.ACTION_DOWN:handle=Math.abs(x-p[0])<=Math.abs(x-p[1])?0:1;getParent().requestDisallowInterceptTouchEvent(true);move.set(handle,x);return true;case MotionEvent.ACTION_MOVE:move.set(handle,x);return true;case MotionEvent.ACTION_UP:move.set(handle,x);getParent().requestDisallowInterceptTouchEvent(false);performClick();return true;case MotionEvent.ACTION_CANCEL:getParent().requestDisallowInterceptTouchEvent(false);return true;default:return false;}}
 public boolean performClick(){super.performClick();return true;}}
}
