package cn.xianjian.islandvoice;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

/** Bounded live audio queues. No file output. The main client thread never touches an audio line. */
final class SpeechEngine implements AutoCloseable {
    record Frame(int session,byte[] data,long time){}
    record Mode(int session,boolean capture,boolean check,String input,String output,boolean listen){}
    private static final UUID MONITOR=new UUID(0,0);
    private static final long NS=1_000_000L;
    final Preferences settings;
    final SoundDevices devices;
    private final ArrayBlockingQueue<Frame> up=new ArrayBlockingQueue<>(3);
    private final Map<UUID,ArrayBlockingQueue<short[]>> down=new ConcurrentHashMap<>();
    private final AtomicLong epoch=new AtomicLong();
    private volatile Mode mode;
    private volatile boolean running=true;
    private final Thread recording,playback;
    volatile double level=-100;
    volatile String micError="",speakerError="";
    volatile long speakingUntil;
    SpeechEngine(Preferences settings,SoundDevices devices){
        this.settings=settings;this.devices=devices;
        mode=new Mode(0,false,false,"","",false);
        recording=Thread.ofPlatform().name("IslandVoice-input").daemon(true).start(this::record);
        playback=Thread.ofPlatform().name("IslandVoice-output").daemon(true).start(this::play);
    }
    void update(int session,boolean send,boolean check){
        Mode old=mode;
        Mode current=new Mode(session,send&&session!=0&&!check,check,settings.input,settings.output,settings.listen);
        if(current.equals(old))return;
        boolean reset=old.session!=session||old.check!=check||!old.input.equals(current.input)||
            !old.output.equals(current.output)||old.listen!=current.listen;
        mode=current;
        up.clear();level=-100;speakingUntil=0;
        if(reset){epoch.incrementAndGet();down.clear();}
        if(!current.input.equals(old.input)||!current.capture&&!current.check)micError="";
        if(!current.output.equals(old.output)||!current.listen)speakerError="";
    }
    Frame poll(){
        for(Frame x;(x=up.poll())!=null;){
            Mode m=mode;
            if(m.capture&&!m.check&&x.session==m.session&&System.nanoTime()-x.time<200*NS)return x;
        }
        return null;
    }
    boolean receive(int session,UUID id,byte[] frame){
        Mode m=mode;
        if(!running||session==0||m.session!=session||!m.listen||m.check||id.equals(MONITOR)||!valid(frame))return false;
        if(settings.individual.getOrDefault(id,100)==0)return false;
        queue(id,SpeechCodec.decode(frame),m);return true;
    }
    private void queue(UUID id,short[] pcm,Mode expected){
        if(down.size()>=MAX_PEERS&&!down.containsKey(id))return;
        down.compute(id,(key,q)->{
            if(!running||mode!=expected)return q;
            if(q==null)q=new ArrayBlockingQueue<>(4);
            if(!q.offer(pcm)){q.poll();q.offer(pcm);}
            return q;
        });
    }
    private static void rest(int ms){try{Thread.sleep(ms);}catch(InterruptedException ignored){}}
    private void record(){
        while(running){
            Mode m=mode;
            if(!m.check&&!m.capture){rest(10);continue;}
            try(var line=devices.input(m.input)){
                micError="";
                int tail=0;
                SpeechCodec encoder=new SpeechCodec();
                while(running&&m==mode){
                    short[] pcm=line.read();
                    if(!running||m!=mode)break;
                    level=SpeechCodec.applyGain(pcm,settings.gain);
                    if(m.check){queue(MONITOR,pcm,m);continue;}
                    if(settings.activation){
                        if(level>=settings.threshold)tail=7;
                        if(tail==0)continue;
                        tail--;
                    }
                    long at=System.nanoTime();
                    var frame=new Frame(m.session,encoder.encode(pcm),at);
                    if(m!=mode)break;
                    speakingUntil=at+150*NS;
                    if(!up.offer(frame)){up.poll();up.offer(frame);}
                }
            }catch(Exception|LinkageError e){
                if(m==mode){micError="麦克风不可用，请检查权限或更换设备";level=-100;rest(750);}
            }
        }
    }
    private void play(){
        while(running){
            long startEpoch=epoch.get();
            if(down.isEmpty()){rest(8);continue;}
            try(var output=devices.output(mode.output)){
                speakerError="";
                long last=System.nanoTime();
                while(running&&epoch.get()==startEpoch){
                    int[] raw=new int[SAMPLES];int n=0;
                    for(var e:down.entrySet()){
                        var q=e.getValue();
                        short[] pcm=q.poll();
                        if(pcm==null){
                            down.computeIfPresent(e.getKey(),(id,current)->current==q&&current.isEmpty()?null:current);
                            continue;
                        }
                        double gain=(e.getKey().equals(MONITOR)?.55:settings.individual.getOrDefault(e.getKey(),100)/100d)*settings.volume/100d;
                        for(int i=0;i<SAMPLES;i++)raw[i]+=(int)(pcm[i]*gain);
                        n++;
                    }
                    if(n==0){
                        if(System.nanoTime()-last>1200*NS)break;
                        rest(6);continue;
                    }
                    last=System.nanoTime();
                    var pcm=new short[SAMPLES];double div=Math.sqrt(n);
                    for(int i=0;i<SAMPLES;i++)pcm[i]=(short)Math.clamp(Math.round(raw[i]/div),-32768,32767);
                    if(startEpoch==epoch.get()&&running)output.play(pcm);
                }
            }catch(Exception|LinkageError e){speakerError="播放设备不可用，请更换扬声器";down.clear();rest(750);}
        }
    }
    @Override public void close(){
        running=false;up.clear();down.clear();epoch.incrementAndGet();recording.interrupt();playback.interrupt();
    }
}
