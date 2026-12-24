package fr.yamahadna;
import android.app.*;
import android.os.*;
import android.media.midi.*;
import android.widget.*;
import android.view.*;
import android.content.*;
import java.util.*;
import java.io.*;
import org.json.*;

public class MainActivity extends Activity {
 final Handler h=new Handler(Looper.getMainLooper());
 MidiManager manager; MidiDevice device; MidiInputPort tx; MidiOutputPort rx;
 LinearLayout root, panel; TextView status; Spinner devices;
 MidiDeviceInfo[] infos; int generation=0; boolean busy=false;
 final Map<String,Integer> values=new LinkedHashMap<>();
 final Map<String,byte[]> raw=new LinkedHashMap<>();
 final Set<String> writable=new HashSet<>();
 final JSONArray log=new JSONArray();
 final ByteArrayOutputStream frame=new ByteArrayOutputStream();
 boolean framing=false;
 static class P {
 String name,id; int min,max,len,index;
 P(String n,String i,int a,int b,int l,int x){name=n;id=i;min=a;max=b;len=l;index=x;}
 String key(){return id+":"+index;}
 }
 final P[] props={
 new P("Modèle","0f011801",0,0,0,0),new P("Firmware","0f010b01",0,0,0,0),
 new P("VRM","02020001",0,1,1,0),new P("Résonance étouffoirs","02020101",0,10,1,0),
 new P("Résonance cordes","02020201",0,10,1,0),new P("Environnement","02020301",0,127,1,0),
 new P("Key-off","02020601",0,80,1,0),new P("Couvercle","02020701",0,2,1,0),
 new P("Brillance","0c000b01",46,127,1,0),new P("Brillance (partie 16)","0c000b01",46,127,1,16),
 new P("Toucher","00000001",0,4,1,0),new P("Accordage brut","03000001",4,2047,2,0)
 };
 interface Reply {void done(Integer v);}
 P pending; Reply callback; int request=0;
 @Override public void onCreate(Bundle b){super.onCreate(b);manager=(MidiManager)getSystemService(MIDI_SERVICE);
 ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(1);root.setPadding(24,32,24,32);scroll.addView(root);setContentView(scroll);
 TextView title=new TextView(this);title.setText("Yamaha DNA •°");title.setTextSize(32);root.addView(title);
 status=new TextView(this);root.addView(status);devices=new Spinner(this);root.addView(devices);
 button(root,"Actualiser les appareils",()->refresh());button(root,"Connecter",()->connect());
 button(root,"Scanner en lecture seule",()->scan());button(root,"Démo MIDI originale",()->demo());
 button(root,"Arrêter / déconnecter",()->disconnect());button(root,"Exporter le rapport",()->report());
 panel=new LinearLayout(this);panel.setOrientation(1);root.addView(panel);refresh();}
 void button(LinearLayout parent,String text,Runnable r){Button b=new Button(this);b.setText(text);b.setOnClickListener(v->r.run());parent.addView(b);}
 void say(String s){status.setText(s);}
 void refresh(){infos=manager.getDevices();ArrayList<String> names=new ArrayList<>();for(MidiDeviceInfo i:infos)names.add(i.getProperties().getString(MidiDeviceInfo.PROPERTY_NAME,"MIDI")+" ["+i.getId()+"]");devices.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,names));say(names.isEmpty()?"Aucun appareil MIDI. Vérifier USB OTG.":"Sélectionner le piano.");}
 void disconnect(){if(busy){say("Attendre la fin de la transaction MIDI.");return;}generation++;request++;busy=false;pending=null;callback=null;try{if(tx!=null){for(int n=48;n<=84;n++)tx.send(new byte[]{(byte)0x80,(byte)n,0},0,3);tx.close();}if(rx!=null)rx.close();if(device!=null)device.close();}catch(Exception e){}tx=null;rx=null;device=null;writable.clear();values.clear();raw.clear();panel.removeAllViews();say("Déconnecté");}
 void connect(){if(busy)return;disconnect();int i=devices.getSelectedItemPosition();if(i<0||i>=infos.length)return;int g=generation;manager.openDevice(infos[i],d->{if(g!=generation){try{if(d!=null)d.close();}catch(Exception e){}return;}if(d==null){say("Ouverture refusée");return;}device=d;tx=d.openInputPort(0);rx=d.openOutputPort(0);if(tx==null||rx==null){disconnect();say("Ports MIDI indisponibles");return;}rx.connect(new MidiReceiver(){public void onSend(byte[] b,int o,int c,long t){byte[] copy=Arrays.copyOfRange(b,o,o+c);h.post(()->{if(g==generation)receive(copy);});}});say("Connecté. Prêt à scanner.");send(hex("f07e7f0601f7"));},h);}
 static byte[] hex(String s){s=s.replace(" ","");byte[] b=new byte[s.length()/2];for(int i=0;i<b.length;i++)b[i]=(byte)Integer.parseInt(s.substring(i*2,i*2+2),16);return b;}
 static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
 void event(String dir,byte[] b){try{if(log.length()<4000)log.put(new JSONObject().put("direction",dir).put("hex",hex(b)).put("time",System.currentTimeMillis()));}catch(Exception e){}}
 boolean send(byte[] b){if(tx==null)return false;try{tx.send(b,0,b.length);event("TX",b);return true;}catch(Exception e){say("Erreur MIDI : "+e);return false;}}
 void receive(byte[] b){for(byte x:b){int u=x&255;if(u>=248)continue;if(u==240){frame.reset();framing=true;}else if(u>=128&&u!=247){framing=false;frame.reset();continue;}if(framing){frame.write(u);if(frame.size()>8192){framing=false;frame.reset();}else if(u==247){framing=false;parse(frame.toByteArray());}}}}
 void parse(byte[] b){event("RX",b);String s=hex(b);if(!s.startsWith("f04373015225260000")||b.length<19)return;String id=s.substring(18,26);int idx=b[13]&127;if(b[14]!=1||b[15]!=0)return;int len=(b[16]&127)*128+(b[17]&127);if(b.length!=19+len)return;
 P p=pending;if(p==null||!p.id.equals(id)||p.index!=idx)return;
 byte[] data=Arrays.copyOfRange(b,18,18+len);raw.put(p.key(),data);Integer v=null;if(p.len==len&&len>0&&len<=4){v=0;for(byte x:data)v=v*128+(x&127);}
 Reply r=callback;pending=null;callback=null;request++;if(r!=null)r.done(v);}
 byte[] get(P p){return hex("f04373015225260100"+p.id+String.format(Locale.ROOT,"%02x",p.index)+"0100f7");}
 byte[] set(P p,int v){String data="";for(int i=p.len-1;i>=0;i--)data+=String.format(Locale.ROOT,"%02x",(v>>(7*i))&127);return hex("f04373015225260101"+p.id+String.format(Locale.ROOT,"%02x",p.index)+"010000"+String.format(Locale.ROOT,"%02x",p.len)+data+"f7");}
 void query(P p,Reply r){if(isDestroyed()||tx==null)return;pending=p;callback=r;int q=++request;if(!send(get(p))){pending=null;callback=null;r.done(null);return;}h.postDelayed(()->{if(q==request){pending=null;callback=null;request++;r.done(null);}},850);}
 void scan(){if(tx==null||busy)return;busy=true;values.clear();raw.clear();writable.clear();panel.removeAllViews();next(0,generation);}
 void next(int i,int g){if(g!=generation)return;if(i==props.length){busy=false;say("Scan terminé : "+raw.size()+" réponses. Contrôles à valider.");render();return;}P p=props[i];say("Scan "+(i+1)+"/"+props.length+" · "+p.name);query(p,v->{if(v!=null)values.put(p.key(),v);render();h.postDelayed(()->next(i+1,g),120);});}
 void render(){panel.removeAllViews();for(P p:props){if(!raw.containsKey(p.key()))continue;Integer v=values.get(p.key());TextView t=new TextView(this);t.setText(p.name+" · "+(v==null?hex(raw.get(p.key())):v)+" · "+(writable.contains(p.key())?"écriture vérifiée":"lecture"));panel.addView(t);
 if(v==null||v<p.min||v>p.max||p.max<=p.min)continue;
 if(!writable.contains(p.key())){button(panel,"Valider "+p.name,()->new AlertDialog.Builder(this).setMessage("Tester une valeur voisine puis restaurer ? Ne pas débrancher pendant le test.").setNegativeButton("Annuler",null).setPositiveButton("Tester",(d,w)->validate(p)).show());continue;}
 if(p.max-p.min==1){Switch sw=new Switch(this);sw.setChecked(v==1);panel.addView(sw);sw.setOnCheckedChangeListener((b,on)->change(p,on?1:0));}
 else{SeekBar bar=new SeekBar(this);bar.setMax(p.max-p.min);bar.setProgress(v-p.min);panel.addView(bar);bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int n,boolean user){}public void onStopTrackingTouch(SeekBar s){change(p,s.getProgress()+p.min);}});}}}
 void validate(P p){if(busy||tx==null)return;busy=true;int g=generation;query(p,old->{if(old==null||old<p.min||old>p.max){busy=false;return;}int test=old==p.max?old-1:old+1;send(set(p,test));h.postDelayed(()->query(p,observed->{send(set(p,old));h.postDelayed(()->query(p,restored->{busy=false;if(g!=generation)return;if(Objects.equals(restored,old)){values.put(p.key(),old);if(Objects.equals(observed,test))writable.add(p.key());say("Test terminé. Valeur initiale restaurée.");}else{writable.remove(p.key());say("Restauration non confirmée : vérifier le piano.");}render();}),250);}),250);});}
 void change(P p,int v){if(busy||tx==null||!writable.contains(p.key())){render();return;}busy=true;send(set(p,v));h.postDelayed(()->query(p,actual->{busy=false;if(actual!=null)values.put(p.key(),actual);if(!Objects.equals(actual,v)){writable.remove(p.key());say("Écriture non confirmée");}render();}),250);}
 void demo(){if(tx==null||busy)return;busy=true;int g=generation;int[] notes={48,60,64,67,55,62,65,69,45,57,60,64,53,60,65,69};for(int i=0;i<notes.length;i++){int n=notes[i],vel=48+(i%4)*8;h.postDelayed(()->{if(g==generation)send(new byte[]{(byte)0x90,(byte)n,(byte)vel});},i*250L);h.postDelayed(()->{if(g==generation)send(new byte[]{(byte)0x80,(byte)n,0});},i*250L+650);}h.postDelayed(()->{if(g==generation){busy=false;say("Démo terminée");}},4600);}
 void report(){try{JSONObject j=new JSONObject();j.put("version","0.1");j.put("values",new JSONObject(values));j.put("writeVerified",new JSONArray(writable));JSONObject r=new JSONObject();for(String k:raw.keySet())r.put(k,hex(raw.get(k)));j.put("raw",r);j.put("traffic",log);j.put("acousticValidation",false);Intent intent=new Intent(Intent.ACTION_SEND);intent.setType("text/plain");intent.putExtra(Intent.EXTRA_TEXT,j.toString(2));startActivity(Intent.createChooser(intent,"Partager le rapport JSON"));}catch(Exception e){say(e.toString());}}
 @Override protected void onDestroy(){busy=false;disconnect();super.onDestroy();}
}
