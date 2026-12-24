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
 short[] b=new short[1024];double sum=0,peak=0,diff=0,prev=0;long n=0;int clipped=0;boolean routed=false;double[] bands=new double[8];double[] freqs={125,250,500,1000,2000,4000,8000,12000};long blocks=0; double left=0,right=0,cross=0; long pairs=0;
 try{while(running){int count=record.read(b,0,b.length);if(count<=0)break;AudioDeviceInfo route=record.getRoutedDevice();if(route==null||route.getId()!=id)continue;routed=true; if(channelCount==2){for(int i=0;i+1<count;i+=2){double l=b[i]/32768.0,r=b[i+1]/32768.0;left+=l*l;right+=r*r;cross+=l*r;pairs++;b[i/2]=(short)((b[i]+b[i+1])/2);}count/=2;}
 for(int i=0;i<count;i++){double x=b[i]/32768.0;sum+=x*x;peak=Math.max(peak,Math.abs(x));diff+=(x-prev)*(x-prev);prev=x;n++;if(Math.abs(x)>.999)clipped++;}
 if(count>=512){for(int k=0;k<8;k++){double a=0,z=0,coef=2*Math.cos(2*Math.PI*freqs[k]/48000);for(int i=0;i<count;i++){double t=b[i]/32768.0*(.5-.5*Math.cos(2*Math.PI*i/(count-1.0)))+coef*a-z;z=a;a=t;}bands[k]+=Math.max(0,a*a+z*z-coef*a*z)/((double)count*count);}blocks++;}
 }}catch(Exception ignored){}
 try{JSONObject j=new JSONObject();j.put("usbVerified",routed);j.put("samples",n);j.put("channels",channelCount);if(pairs>0){j.put("leftRms",Math.sqrt(left/pairs));j.put("rightRms",Math.sqrt(right/pairs));if(left*right>0)j.put("stereoCorrelation",cross/Math.sqrt(left*right));}j.put("rms",n>0?Math.sqrt(sum/n):0);j.put("peak",peak);j.put("differenceEnergy",n>0?diff/n:0);j.put("clipped",clipped);JSONObject spectrum=new JSONObject();for(int k=0;k<8;k++)spectrum.put(""+(int)freqs[k],blocks>0?bands[k]/blocks:0);j.put("spectralProbes",spectrum);result=j;}catch(Exception ignored){}
 }
 public JSONObject stop(){running=false;if(record!=null){try{record.stop();}catch(Exception ignored){}}if(worker!=null){try{worker.join(500);}catch(InterruptedException e){Thread.currentThread().interrupt();}if(worker.isAlive())return null;worker=null;}if(record!=null){record.release();record=null;}return result;}
}
