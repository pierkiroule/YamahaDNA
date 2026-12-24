package fr.yamahadna;
import android.media.*;
import android.content.Context;
import org.json.JSONObject;
public final class Acoustic {
 private int channelCount=1; private volatile boolean running; private Thread worker; private AudioRecord record; private volatile JSONObject result;
 public boolean start(Context context){
 if(worker!=null)return false;
 AudioManager am=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
 AudioDeviceInfo usb=null;
 for(AudioDeviceInfo d:am.getDevices(AudioManager.GET_DEVICES_INPUTS))if(d.getType()==AudioDeviceInfo.TYPE_USB_DEVICE||d.getType()==AudioDeviceInfo.TYPE_USB_HEADSET||d.getType()==AudioDeviceInfo.TYPE_USB_ACCESSORY){usb=d;break;}
 if(usb==null)return false;
 try{
 int rate=48000, channels=AudioFormat.CHANNEL_IN_MONO; for(int n:usb.getChannelCounts())if(n==2)channels=AudioFormat.CHANNEL_IN_STEREO; channelCount=channels==AudioFormat.CHANNEL_IN_STEREO?2:1;
 int size=AudioRecord.getMinBufferSize(rate,channels,AudioFormat.ENCODING_PCM_16BIT);
 if(size<=0)return false;
 record=new AudioRecord(MediaRecorder.AudioSource.UNPROCESSED,rate,channels,AudioFormat.ENCODING_PCM_16BIT,Math.max(size,8192));
 if(record.getState()!=AudioRecord.STATE_INITIALIZED||!record.setPreferredDevice(usb)){record.release();record=null;return false;}
 record.startRecording();running=true;result=null;final int id=usb.getId();
 worker=new Thread(()->measure(id));worker.start();return true;
 }catch(Exception e){if(record!=null)record.release();record=null;return false;}
 }
 private void measure(int id){
 short[] b=new short[1024];double sum=0,peak=0,diff=0,prev=0;long n=0;int clipped=0;boolean routed=false;double[] bands=new double[8];double[] freqs={125,250,500,1000,2000,4000,8000,12000};long blocks=0; double left=0,right=0,cross=0; long pairs=0; double[] pitchBuffer=new double[8192];int pitchN=0; ArrayListDouble pitches=new ArrayListDouble();
 try{while(running){int count=record.read(b,0,b.length);if(count<=0)break;AudioDeviceInfo route=record.getRoutedDevice();if(route==null||route.getId()!=id)continue;routed=true; if(channelCount==2){for(int i=0;i+1<count;i+=2){double l=b[i]/32768.0,r=b[i+1]/32768.0;left+=l*l;right+=r*r;cross+=l*r;pairs++;b[i/2]=(short)((b[i]+b[i+1])/2);}count/=2;}
 for(int i=0;i<count;i++){double x=b[i]/32768.0;pitchBuffer[pitchN++]=x;if(pitchN==pitchBuffer.length){double hz=pitch(pitchBuffer);if(hz>0)pitches.add(hz);pitchN=0;}sum+=x*x;peak=Math.max(peak,Math.abs(x));diff+=(x-prev)*(x-prev);prev=x;n++;if(Math.abs(x)>.999)clipped++;}
 if(count>=512){for(int k=0;k<8;k++){double a=0,z=0,coef=2*Math.cos(2*Math.PI*freqs[k]/48000);for(int i=0;i<count;i++){double t=b[i]/32768.0*(.5-.5*Math.cos(2*Math.PI*i/(count-1.0)))+coef*a-z;z=a;a=t;}bands[k]+=Math.max(0,a*a+z*z-coef*a*z)/((double)count*count);}blocks++;}
 }}catch(Exception ignored){}
 try{JSONObject j=new JSONObject();j.put("usbVerified",routed);j.put("samples",n);if(pitches.n>0){double hz=pitches.median();j.put("estimatedA4Hz",hz);j.put("centsFrom440",1200*Math.log(hz/440)/Math.log(2));j.put("pitchWindows",pitches.n);}j.put("channels",channelCount);if(pairs>0){j.put("leftRms",Math.sqrt(left/pairs));j.put("rightRms",Math.sqrt(right/pairs));if(left*right>0)j.put("stereoCorrelation",cross/Math.sqrt(left*right));}j.put("rms",n>0?Math.sqrt(sum/n):0);j.put("peak",peak);j.put("differenceEnergy",n>0?diff/n:0);j.put("clipped",clipped);JSONObject spectrum=new JSONObject();for(int k=0;k<8;k++)spectrum.put(""+(int)freqs[k],blocks>0?bands[k]/blocks:0);j.put("spectralProbes",spectrum);result=j;}catch(Exception ignored){}
 }
 static class ArrayListDouble {double[] a=new double[128];int n;void add(double x){if(n<a.length)a[n++]=x;}double median(){java.util.Arrays.sort(a,0,n);return a[n/2];}}
 static double pitch(double[] x){double energy=0;for(double v:x)energy+=v*v;if(energy/x.length<1e-7)return 0;double best=0;int lag=0;double[] scores=new double[125];for(int k=96;k<=124;k++){double a=0,b=0,c=0;for(int i=0;i<x.length-k;i++){a+=x[i]*x[i+k];b+=x[i]*x[i];c+=x[i+k]*x[i+k];}scores[k]=a/Math.sqrt(Math.max(1e-20,b*c));if(scores[k]>best){best=scores[k];lag=k;}}if(best<.8||lag<=96||lag>=124)return 0;double l=scores[lag-1],m=scores[lag],r=scores[lag+1],den=l-2*m+r;double delta=Math.abs(den)>1e-9?.5*(l-r)/den:0;return 48000/(lag+delta);}
 public JSONObject stop(){running=false;if(record!=null){try{record.stop();}catch(Exception ignored){}}if(worker!=null){try{worker.join(500);}catch(InterruptedException e){Thread.currentThread().interrupt();}if(worker.isAlive())return null;worker=null;}if(record!=null){record.release();record=null;}return result;}
}
