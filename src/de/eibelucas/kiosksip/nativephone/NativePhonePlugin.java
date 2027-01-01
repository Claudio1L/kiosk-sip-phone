// SPDX-License-Identifier: Apache-2.0
package de.eibelucas.kiosksip.nativephone;

import android.os.Handler;
import android.os.Looper;
import android.os.Environment;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.media.MediaRecorder;
import java.util.*;
import me.jxl.kiosk.plugins.*;

/** Native floating SIP phone connected to the configured PBX. */
public final class NativePhonePlugin implements KioskPlugin,FloatingDialer.Actions {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final DialerModel model=new DialerModel();
    private volatile PluginHost host;
    private volatile NativeSipClient client;
    private volatile FloatingDialer view;
    private volatile int generation;
    private Map<String,Object> settingsSnapshot=Collections.emptyMap();
    private long settingsRevision;
    private PhoneText text=new PhoneText("English");
    private WakeWordGuard wake;
    private boolean intercomBusy,voiceBusy,preparing;
    private boolean useIntercomAudio;
    private volatile boolean ownIntercom;
    private String intercomKey="";
    private boolean overlayExpanded;
    private String overlaySide=OverlaySpec.BOTTOM_RIGHT;
    private int overlayBottom=88;
    private String echoStatus="";
    private final String[] quickNames=new String[4],quickNumbers=new String[4];
    private ToneGenerator incomingTone;
    private int ringVolume=100;
    private final Runnable ringRepeat=new Runnable(){public void run(){
        if(host==null||!model.state.equals("incoming")||preparing||incomingTone==null)return;
        try{incomingTone.startTone(ToneGenerator.TONE_SUP_RINGTONE,2000);main.postDelayed(this,4000);}catch(RuntimeException e){stopRinging();}
    }};
    private final Runnable autoClose=()->{
        if(host!=null&&model.expanded&&!model.active()&&!preparing){model.expanded=false;refresh();}
    };
    private long intercomEvent,voiceEvent;
    private final Runnable tick=new Runnable(){public void run(){
        if(host==null)return;
        if(view!=null)view.refresh();
        if(model.active())try{host.executeCommand("postponeScreensaver",Collections.emptyMap(),(ok,data,error)->{});}catch(Exception ignored){}
        main.postDelayed(this,1000);
    }};
    public void start(PluginHost host,Map<String,Object> settings){
        this.host=host;
        main.post(()->{
            wake=new WakeWordGuard(new WakeWordGuard.Bridge(){
                public void command(String name,Map<String,Object> args,WakeWordGuard.Result result){
                    PluginHost h=NativePhonePlugin.this.host;
                    if(h==null){result.done(false,null);return;}
                    h.executeCommand(name,args,(ok,data,error)->main.post(()->{
                        if(h==NativePhonePlugin.this.host)result.done(ok,data);
                    }));
                }
                public void later(Runnable task,long delay){main.postDelayed(task,delay);}
            },message->{
                if(model.active())model.detail=text.get(message);
                else model.update("error","",text.get(message));
                refresh();
            });
        });
        configure(settings);
        for(String event:new String[]{"intercom.state","voice.state"})try{host.subscribe(event);}catch(Exception ignored){}
        main.post(()->{read("getIntercomState","intercom");read("getVoiceState","voice");});
        main.post(tick);
    }
    private void read(String command,String kind){
        PluginHost h=host;if(h==null)return;
        long event=kind.equals("intercom")?intercomEvent:voiceEvent;
        try{h.executeCommand(command,Collections.emptyMap(),(ok,data,error)->{
            if(h==host&&ok&&data instanceof Map)main.post(()->{
                long current=kind.equals("intercom")?intercomEvent:voiceEvent;
                if(h==host&&event==current)observe(kind,(Map<?,?>)data);
            });
        });}catch(Exception ignored){}
    }
    public synchronized void configure(Map<String,Object> settings){
        Map<String,Object> incoming=settings==null?new HashMap<>():new HashMap<>(settings);
        Map<String,Object> previous=settingsSnapshot;
        settingsSnapshot=incoming;settingsRevision++;
        if(client!=null && samePhoneSettings(previous,incoming))return;
        final int rev=++generation;NativeSipClient old=client;client=null;if(old!=null)old.stop();
        final String server=value(settings,"server",""),password=value(settings,"password",""),extension=value(settings,"extension","100");
        final PhoneText language=new PhoneText(value(settings,"language","English"));
        final int port=integer(settings,"port",5070),localPort=integer(settings,"localPort",5090),bottom=Math.max(12,Math.min(300,integer(settings,"bottomOffset",88)));
        final int microphoneGain=MicrophoneGain.limit(integer(settings,"microphoneGain",100));
        final boolean viaIntercom="Interfono sperimentale".equals(value(settings,"audioPath","Android"));
        final String key=value(settings,"intercomKey","");
        final int ksPort=Math.max(1,Math.min(65535,integer(settings,"intercomPort",2324)));
        final String source=value(settings,"microphoneSource","Comunicazione");
        final int microphoneSource=source.equals("Riconoscimento voce")?MediaRecorder.AudioSource.VOICE_RECOGNITION:source.equals("Microfono standard")?MediaRecorder.AudioSource.MIC:MediaRecorder.AudioSource.VOICE_COMMUNICATION;
        final String side="left".equals(value(settings,"side","right"))?OverlaySpec.BOTTOM_LEFT:OverlaySpec.BOTTOM_RIGHT;
        main.post(()->{
            if(rev!=generation||host==null)return;
            stopRinging();if(wake!=null)wake.release();preparing=false;text=language;
            echoStatus="";
            useIntercomAudio=viaIntercom;intercomKey=key;ownIntercom=false;
            ringVolume=Math.max(0,Math.min(100,integer(settings,"ringVolume",100)));
            for(int i=0;i<4;i++){
                quickNames[i]=value(settings,"quickName"+(i+1),"").trim();
                quickNumbers[i]=value(settings,"quickNumber"+(i+1),"").replaceAll("[\\s()\\-]","");
            }
            model.registered=false;model.mutedLabel=text.get("Microphone muted");
            model.update("idle","",text.get("Set up SIP: PBX address, extension and device password."));
            overlaySide=side;overlayBottom=bottom;
            showPhoneOverlay();
        });
        try{
            NativeSipClient fresh=new NativeSipClient(new NativeSipClient.Config(server,port,extension,password,localPort),new NativeSipClient.Events(){
                public void registration(boolean ready){main.post(()->{
                    if(rev!=generation||host==null)return;
                    model.registered=ready;
                    if(!model.active())model.detail=ready?text.get("Ready · Extension ")+extension:text.get("SIP not registered");
                    refresh();
                });}
                public void call(String state,String peer,String detail){main.post(()->{
                    if(rev!=generation||host==null)return;
                    boolean wasActive=model.active();
                    if(state.equals("idle")||state.equals("error")||state.equals("incoming")){
                        // An incoming dialog can arrive while an outgoing call is still acquiring audio.
                        preparing=false;if(wake!=null)wake.release();
                    }
                    model.update(state,peer,text.get(detail));
                    if(model.active())main.removeCallbacks(autoClose);
                    else if(wasActive)activity();
                    if(state.equals("incoming")){
                        try{host.executeCommand("screenOn",Collections.emptyMap(),(ok,data,error)->{});}catch(Exception ignored){}
                        if(intercomBusy||voiceBusy)hangup();
                        else startRinging();
                    }else stopRinging();
                    refresh();
                });}
            },(address,pbx)->{
                java.util.function.Consumer<String> report=status->main.post(()->{if(rev==generation&&host!=null){echoStatus=status;refresh();}});
                if(viaIntercom)return new IntercomSipMedia(address,pbx,key,ksPort,microphoneGain,()->{NativeSipClient c=client;if(c!=null)c.hangup();},report,owned->ownIntercom=owned);
                return new AndroidG711(address,pbx,view==null?null:view.audioContext(),microphoneGain,microphoneSource,report);
            });
            client=fresh;fresh.start();
        }catch(IllegalArgumentException problem){main.post(()->{
            if(rev==generation&&host!=null){model.detail=text.get(problem.getMessage());refresh();}
        });}
    }
    private void observe(String kind,Map<?,?> payload){
        if(ownIntercom&&kind.equals("intercom"))return;
        String state=String.valueOf(payload.get("state"));
        if(kind.equals("intercom"))intercomBusy=!Arrays.asList("idle","ended","missed","null").contains(state);
        if(kind.equals("voice"))voiceBusy=!Boolean.FALSE.equals(payload.get("enabled"))&&!Arrays.asList("idle","null").contains(state);
        if(model.active()&&(intercomBusy||voiceBusy))hangup();
    }
    public void onEvent(String event,Map<String,Object> payload){
        if(payload==null)return;Map<String,Object> copy=new HashMap<>(payload);
        main.post(()->{
            if(host==null)return;
            if(event.equals("settings.button")){
                String id=String.valueOf(copy.get("id")),run=String.valueOf(copy.get("run"));
                if(id.equals("exportBackup")||id.equals("restoreBackup"))backupAction(id,run);
            }
            if(event.equals("ks.intercom.state")){intercomEvent++;observe("intercom",copy);}
            if(event.equals("ks.voice.state")){voiceEvent++;observe("voice",copy);}
        });
    }
    private static boolean samePhoneSettings(Map<String,Object> a,Map<String,Object> b){
        for(String key:BackupSettings.KEYS)if(!Objects.equals(a.get(key),b.get(key)))return false;
        return true;
    }
    private void backupAction(String id,String run){
        final PluginHost h=host;
        if(h==null)return;
        if(model.active()||preparing){h.setupResult(run,"error","Termina la chiamata prima di continuare.");return;}
        if(android.os.Build.VERSION.SDK_INT<26){h.setupResult(run,"error","Il backup richiede Android 8 o successivo.");return;}
        final Map<String,Object> snapshot;final long revision;
        synchronized(this){snapshot=new HashMap<>(settingsSnapshot);revision=settingsRevision;}
        final char[] password=value(snapshot,"backupPassword","").toCharArray();
        if(password.length<12){Arrays.fill(password,'\0');h.setupResult(run,"error","Inserisci una password di almeno 12 caratteri.");return;}
        if(!h.setupResult(run,"running","Operazione in corso…")){Arrays.fill(password,'\0');return;}
        Thread worker=new Thread(()->{
            try{
                java.io.File directory=Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if(id.equals("exportBackup")){
                    String filename=BackupFiles.create(directory,snapshot,password,()->host==h&&h.setupResult(run,"running","Salvataggio del file cifrato…"));
                    synchronized(this){
                        if(host!=h||settingsRevision!=revision)throw new IllegalStateException("Le impostazioni sono cambiate: ripeti il backup.");
                        Map<String,Object> changes=new HashMap<>();changes.put("backupFile",filename);changes.put("backupPassword","");
                        h.updateSettings(changes);settingsSnapshot=new HashMap<>(settingsSnapshot);settingsSnapshot.putAll(changes);settingsRevision++;
                    }
                    h.setupResult(run,"success","Creato in Download: "+filename+". Scaricalo da Gestione file.");
                }else{
                    Map<String,Object> restored=BackupFiles.read(directory,value(snapshot,"backupFile",""),password);
                    synchronized(this){
                        if(host!=h||settingsRevision!=revision)throw new IllegalStateException("Le impostazioni sono cambiate: ripeti il ripristino.");
                        if(model.active()||preparing)throw new IllegalStateException("Chiamata in corso");
                        if(!h.setupResult(run,"running","Applicazione impostazioni…"))return;
                        restored.put("backupPassword","");h.updateSettings(restored);
                        Map<String,Object> merged=new HashMap<>(settingsSnapshot);merged.putAll(restored);configure(merged);
                    }
                    h.setupResult(run,"success","Configurazione ripristinata. Verifica la registrazione SIP.");
                }
            }catch(Exception e){
                try{if(host==h)h.setupResult(run,"error","Operazione non riuscita: controlla password, file e permessi della cartella Download.");}catch(Exception ignored){}
            }finally{
                Arrays.fill(password,'\0');
                synchronized(this){
                    if(host==h && settingsRevision==revision){
                        try{Map<String,Object> clear=Collections.<String,Object>singletonMap("backupPassword","");h.updateSettings(clear);settingsSnapshot=new HashMap<>(settingsSnapshot);settingsSnapshot.putAll(clear);settingsRevision++;}catch(Exception ignored){}
                    }
                }
            }
        },"sip-backup");worker.setDaemon(true);worker.start();
    }
    public void execute(String command,Map<String,Object> args){main.post(()->{
        if(host==null)return;
        if(command.equals("toggleDialer"))toggle();
        else if(command.equals("openPhone")){model.expanded=true;refresh();activity();}
        else if(command.equals("hangup"))hangup();
    });}
    public void toggle(){if(host==null)return;model.expanded=!model.expanded;refresh();activity();}
    public void activity(){main.removeCallbacks(autoClose);if(host!=null&&model.expanded&&!model.active()&&!preparing)main.postDelayed(autoClose,10000);}
    private boolean audioAllowed(){
        if(useIntercomAudio&&intercomKey.trim().isEmpty()){model.detail="Inserisci la chiave interfono nelle impostazioni del plugin.";echoStatus=model.detail;refresh();return false;}
        if(intercomBusy||voiceBusy){model.detail=text.get("Audio is busy with Voice Satellite or intercom.");refresh();return false;}
        return true;
    }
    public void dial(String number){
        if(preparing||model.active()||!model.registered||!audioAllowed())return;
        model.number=number;
        if(!model.canDial())return;
        prepare(false,number);
    }
    public void answer(){
        if(preparing||!model.state.equals("incoming")||!audioAllowed())return;
        prepare(true,model.peer);
    }
    private void prepare(boolean incoming,String peer){
        NativeSipClient c=client;if(c==null||wake==null||host==null)return;
        final int rev=generation;
        if(useIntercomAudio){
            main.removeCallbacks(autoClose);if(incoming)stopRinging();
            model.update("preparing",peer,text.get("Preparing call audio …"));refresh();
            try{if(incoming)c.answer();else c.dial(model.number);}
            catch(RuntimeException failure){model.update(incoming?"incoming":"error",peer,text.get(failure.getMessage()));if(incoming)startRinging();refresh();activity();}
            return;
        }
        if(wake.busy()){model.detail=text.get("Wake word is being restored. Try again shortly.");refresh();return;}
        if(incoming)stopRinging();
        main.removeCallbacks(autoClose);preparing=true;model.update("preparing",peer,text.get("Preparing call audio …"));refresh();
        wake.acquire(()->{
            if(!preparing||rev!=generation||host==null||client!=c){wake.release();return;}
            preparing=false;
            if(!audioAllowed()){wake.release();model.update(incoming?"incoming":"error",peer,text.get("Audio is busy with Voice Satellite or intercom."));if(incoming)startRinging();refresh();return;}
            try{
                if(incoming)c.answer();else c.dial(model.number);
                model.detail=text.get("Connecting …");refresh();
            }catch(RuntimeException failure){wake.release();model.update(incoming?"incoming":"error",peer,text.get(failure.getMessage()));if(incoming)startRinging();refresh();activity();}
        },message->{
            if(rev!=generation||host==null)return;
            preparing=false;model.update(incoming?"incoming":"error",peer,text.get(message));if(incoming)startRinging();refresh();activity();
        });
    }
    public void hangup(){
        stopRinging();
        if(preparing){
            preparing=false;if(wake!=null)wake.release();
            // A pending incoming answer already has a SIP dialog; cancel it too.
            NativeSipClient c=client;if(c!=null)c.hangup();
            model.update("idle","",text.get("Call cancelled."));refresh();activity();return;
        }
        NativeSipClient c=client;if(c!=null)c.hangup();
    }
    public void mute(){model.muted=!model.muted;NativeSipClient c=client;if(c!=null)c.mute(model.muted);refresh();}
    private void startRinging(){
        if(incomingTone!=null||ringVolume==0)return;
        try{incomingTone=new ToneGenerator(AudioManager.STREAM_RING,ringVolume);main.post(ringRepeat);}
        catch(RuntimeException e){incomingTone=null;if(host!=null)host.status("Unable to play incoming call ringtone",true);}
    }
    private void stopRinging(){
        main.removeCallbacks(ringRepeat);
        ToneGenerator tone=incomingTone;incomingTone=null;
        if(tone!=null)try{tone.stopTone();tone.release();}catch(RuntimeException ignored){}
    }
    private void showPhoneOverlay(){
        PluginHost h=host;if(h==null)return;
        overlayExpanded=model.expanded;
        FloatingDialer next=new FloatingDialer(model,this,text,quickNames.clone(),quickNumbers.clone());
        view=next;
        OverlaySpec spec=overlayExpanded?OverlaySpec.fullScreen().onTop(true).closeOnBack(false):OverlaySpec.at(overlaySide).inset(12,12,12,overlayBottom).onTop(true).closeOnBack(false);
        try{h.showOverlay("native_phone",spec,next);}
        catch(Exception e){h.status(text.get("Native overlays unavailable. Update Kiosk Satellite."),true);}
    }
    private void refresh(){
        if(view!=null&&overlayExpanded!=model.expanded)showPhoneOverlay();
        if(view!=null)view.refresh();PluginHost h=host;
        if(h!=null)try{h.status(model.label()+(echoStatus.isEmpty()?"":" · "+echoStatus),model.state.equals("error")||!model.registered&&!model.active());}catch(Exception ignored){}
    }
    public void stop(){
        stopRinging();host=null;generation++;main.removeCallbacksAndMessages(null);
        main.post(()->{if(wake!=null)wake.abandon();preparing=false;});
        NativeSipClient old=client;client=null;if(old!=null)old.stop();
    }
    private static String value(Map<String,Object> s,String k,String fallback){Object value=s==null?null:s.get(k);return value instanceof String?(String)value:fallback;}
    private static int integer(Map<String,Object> s,String k,int fallback){try{return Integer.parseInt(value(s,k,String.valueOf(fallback)));}catch(Exception e){return fallback;}}
}
