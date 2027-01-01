package kioskvoip.intercom;

import de.eibelucas.kiosksip.nativephone.NativeSipClient;
import java.lang.reflect.Constructor;
import java.net.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Local fake-kiosk smoke test for the experimental intercom/SIP bridge. */
public final class BridgeSmoke {
    private static void waitFor(java.util.function.BooleanSupplier condition,String message)throws Exception{
        long end=System.currentTimeMillis()+5000;
        while(!condition.getAsBoolean()&&System.currentTimeMillis()<end)Thread.sleep(20);
        if(!condition.getAsBoolean())throw new AssertionError(message);
    }
    public static void main(String[] args)throws Exception{
        InetAddress loop=InetAddress.getByName("127.0.0.1");
        AtomicBoolean owned=new AtomicBoolean(),ended=new AtomicBoolean();
        try(FakeKiosk kiosk=new FakeKiosk("test-intercom-key");DatagramSocket provider=new DatagramSocket(0,loop)){
            kiosk.callStatus="ringing";kiosk.micFrames=1;provider.setSoTimeout(5000);
            Class<?> type=Class.forName("de.eibelucas.kiosksip.nativephone.IntercomSipMedia");
            Constructor<?> constructor=type.getDeclaredConstructor(InetAddress.class,InetAddress.class,String.class,int.class,int.class,Runnable.class,Consumer.class,Consumer.class);
            constructor.setAccessible(true);
            NativeSipClient.Media media=(NativeSipClient.Media)constructor.newInstance(loop,loop,"test-intercom-key",kiosk.adminPort(),100,(Runnable)()->ended.set(true),(Consumer<String>)s->{},(Consumer<Boolean>)owned::set);
            try{
                String offer=media.offer();int port=0;
                for(String line:offer.split("\\r?\\n"))if(line.startsWith("m=audio "))port=Integer.parseInt(line.split(" ")[1]);
                if(port==0)throw new AssertionError("missing RTP port");
                String sdp="v=0\r\nc=IN IP4 127.0.0.1\r\nm=audio "+provider.getLocalPort()+" RTP/AVP 0\r\n";
                media.start(sdp);
                waitFor(()->kiosk.callId!=null,"intercom call not placed");
                kiosk.answer();
                byte[] fromMic=new byte[2048];DatagramPacket packet=new DatagramPacket(fromMic,fromMic.length);provider.receive(packet);
                if(packet.getLength()!=172||!owned.get())throw new AssertionError("microphone RTP not sent");
                byte[] incoming=new byte[172];incoming[0]=(byte)0x80;incoming[1]=0;
                java.util.Arrays.fill(incoming,12,incoming.length,(byte)0x80);
                for(int i=0;i<8;i++){incoming[3]=(byte)i;provider.send(new DatagramPacket(incoming,incoming.length,loop,port));Thread.sleep(30);}
                waitFor(()->!kiosk.frames.isEmpty(),"remote audio did not reach intercom");
                if(ended.get())throw new AssertionError("unexpected termination");
            }finally{media.close();}
            waitFor(()->!owned.get(),"intercom ownership not released");
            System.out.println("Intercom bridge: microphone, speaker and cleanup passed");
        }
    }
}
