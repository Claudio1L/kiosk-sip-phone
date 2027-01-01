// SPDX-License-Identifier: Apache-2.0
package de.eibelucas.kiosksip.nativephone;

import java.net.*;
import java.util.Random;
import java.util.function.Consumer;
import kioskvoip.intercom.Call;
import kioskvoip.intercom.CallbackServer;
import kioskvoip.intercom.IntercomClient;

/** Experimental SIP media bridge through this kiosk's intercom. */
final class IntercomSipMedia implements NativeSipClient.Media {
    private final InetAddress local,pbx;
    private final DatagramSocket rtp;
    private final int micGain,adminPort;
    private final String key;
    private final Runnable ended;
    private final Consumer<Boolean> ownership;
    private final Consumer<String> status;
    private final int ssrc=new Random().nextInt();
    private int sequence=new Random().nextInt(65536),timestamp=new Random().nextInt();
    private volatile AndroidG711.Offer remote;
    private volatile boolean closed,started,muted;
    private volatile CallbackServer callbacks;
    private volatile Call call;

    IntercomSipMedia(InetAddress local,InetAddress pbx,String key,int adminPort,int gain,Runnable ended,Consumer<String> status,Consumer<Boolean> ownership)throws Exception{
        if(key==null||key.trim().isEmpty())throw new IllegalArgumentException("Intercom key required");
        this.local=local;this.pbx=pbx;this.key=key;this.adminPort=adminPort;this.micGain=MicrophoneGain.limit(gain);this.ended=ended;this.status=status;this.ownership=ownership;
        rtp=new DatagramSocket(new InetSocketAddress(local,0));rtp.setSoTimeout(200);
    }
    private String sdp(String payloads){return "v=0\r\no=- "+Integer.toUnsignedString(ssrc)+" 1 IN IP4 "+local.getHostAddress()+"\r\ns=SIP Phone\r\nc=IN IP4 "+local.getHostAddress()+"\r\nt=0 0\r\nm=audio "+rtp.getLocalPort()+" RTP/AVP "+payloads+"\r\na=rtpmap:0 PCMU/8000\r\na=rtpmap:8 PCMA/8000\r\na=ptime:20\r\na=sendrecv\r\n";}
    public String offer(){return sdp("0 8");}
    public String answer(String remoteSdp)throws Exception{negotiate(remoteSdp);return sdp(String.valueOf(remote.payload));}
    private void negotiate(String sdp)throws Exception{remote=AndroidG711.pbxOffer(sdp,pbx);rtp.connect(remote.address,remote.port);}
    public void start(String remoteSdp)throws Exception{
        if(closed)throw new IllegalStateException("Media closed");
        if(started)return;
        negotiate(remoteSdp);started=true;ownership.accept(true);
        Thread receiver=new Thread(this::receiveLoop,"sip-intercom-rtp");receiver.setDaemon(true);receiver.start();
        Thread setup=new Thread(this::openIntercom,"sip-intercom-setup");setup.setDaemon(true);setup.start();
    }
    private void openIntercom(){
        CallbackServer server=null;
        try{
            server=new CallbackServer(key,InetAddress.getByName("127.0.0.1"),0,message->{});
            synchronized(this){if(closed){server.close();return;}callbacks=server;}
            IntercomClient.Peer self=new IntercomClient.Peer("3a33c8eb23acdf91","Telefono SIP","127.0.0.1",server.port(),"1");
            IntercomClient intercom=new IntercomClient("127.0.0.1",adminPort,key,self,message->{});
            intercom.setCallbackServer(server);
            IntercomClient.Outcome result=intercom.call("Telefono SIP",new Call.Listener(){
                public void onAnswered(){status.accept("Audio interfono collegato");}
                public void onDeclined(){terminate("Audio interfono rifiutato");}
                public void onEnded(String reason){terminate("Audio interfono terminato");}
                public void onMic(short[] pcm){sendMic(pcm);}
            });
            if(!result.started())throw new IllegalStateException("Interfono: "+result.status+" ("+result.detail+")");
            synchronized(this){if(closed){result.call.end();return;}call=result.call;}
            status.accept("Rispondi alla chiamata interfono per attivare l'audio");
        }catch(Exception e){terminate("Interfono non disponibile: "+e.getMessage());}
    }
    private void terminate(String message){if(!closed){status.accept(message);ended.run();}}
    private synchronized void sendMic(short[] pcm){
        if(closed||!started||remote==null)return;
        try{
            int count=pcm.length/2;
            for(int offset=0;offset<count;offset+=160){
                int n=Math.min(160,count-offset);byte[] packet=new byte[12+n];
                packet[0]=(byte)0x80;packet[1]=(byte)remote.payload;packet[2]=(byte)(sequence>>>8);packet[3]=(byte)sequence;sequence=(sequence+1)&65535;
                packet[4]=(byte)(timestamp>>>24);packet[5]=(byte)(timestamp>>>16);packet[6]=(byte)(timestamp>>>8);packet[7]=(byte)timestamp;timestamp+=n;
                packet[8]=(byte)(ssrc>>>24);packet[9]=(byte)(ssrc>>>16);packet[10]=(byte)(ssrc>>>8);packet[11]=(byte)ssrc;
                for(int i=0;i<n;i++){
                    int k=2*(offset+i);short sample=muted?0:MicrophoneGain.apply((short)(((int)pcm[k]+pcm[k+1])/2),micGain);
                    packet[12+i]=remote.payload==0?AndroidG711.linearToMu(sample):AndroidG711.linearToA(sample);
                }
                rtp.send(new DatagramPacket(packet,packet.length,remote.address,remote.port));
            }
        }catch(Exception e){terminate("Errore invio audio interfono");}
    }
    private void receiveLoop(){
        byte[] bytes=new byte[2048];
        try{while(!closed){
            DatagramPacket p=new DatagramPacket(bytes,bytes.length);try{rtp.receive(p);}catch(SocketTimeoutException e){continue;}
            AndroidG711.Offer target=remote;Call current=call;
            if(target==null||current==null||!p.getAddress().equals(target.address)||p.getPort()!=target.port||p.getLength()<13||(bytes[0]&0xc0)!=0x80||(bytes[1]&0x7f)!=target.payload)continue;
            int header=12+4*(bytes[0]&15),size=p.getLength();
            if((bytes[0]&0x10)!=0){if(size<header+4)continue;header+=4+4*((bytes[header+2]&255)*256+(bytes[header+3]&255));}
            if((bytes[0]&0x20)!=0){int padding=bytes[size-1]&255;if(padding<1||padding>size-header)continue;size-=padding;}
            if(size<=header||size-header>480)continue;
            short[] pcm=new short[(size-header)*2];
            for(int i=header;i<size;i++){short value=target.payload==0?AndroidG711.muToLinear(bytes[i]):AndroidG711.aToLinear(bytes[i]);int j=(i-header)*2;pcm[j]=value;pcm[j+1]=value;}
            current.write(pcm);
        }}catch(Exception e){if(!closed)terminate("Errore ricezione audio interfono");}
    }
    public void mute(boolean value){muted=value;}
    public boolean healthy(){return !closed;}
    public void close(){
        Call old;CallbackServer server;
        synchronized(this){if(closed)return;closed=true;old=call;call=null;server=callbacks;callbacks=null;}
        rtp.close();if(old!=null)old.end();if(server!=null)try{server.close();}catch(Exception ignored){}ownership.accept(false);
    }
}
