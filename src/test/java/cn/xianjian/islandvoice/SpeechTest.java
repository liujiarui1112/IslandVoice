
package cn.xianjian.islandvoice;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

/** Offline acceptance tests. A generated calibration sweep never reaches a physical device or a file. */
public final class SpeechTest {
    private static void expect(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static void eventually(BooleanSupplier ok,String why)throws Exception{
        long until=System.nanoTime()+3_000_000_000L;
        while(!ok.getAsBoolean()){
            if(System.nanoTime()>until)throw new AssertionError(why);
            Thread.sleep(6);
        }
    }
    private static short[] stimulus(){
        var x=new short[SAMPLES];
        for(int i=0;i<x.length;i++){
            double t=i/(double)RATE;
            x[i]=(short)Math.round(10400*Math.sin(2*Math.PI*(115*t+12750*t*t)));
        }
        return x;
    }
    private static double snr(short[] reference,short[] actual){
        expect(reference.length==actual.length,"sample count");
        double signal=0,noise=0;
        for(int i=0;i<reference.length;i++){
            signal+=Math.pow(reference[i],2);
            noise+=Math.pow(reference[i]-actual[i],2);
        }
        return 10*Math.log10(signal/Math.max(1,noise));
    }
    private static void encoding(){
        short[] x=stimulus();
        var codec=new SpeechCodec();
        byte[] first=codec.encode(x);
        expect(valid(first)&&first.length==483&&SAMPLES==960,"40 ms ADPCM");
        double db=snr(x,SpeechCodec.decode(first));
        expect(db>25,"ADPCM precision "+db);
        codec.encode(new short[SAMPLES]);
        expect(snr(x,SpeechCodec.decode(codec.encode(x)))>25,"independent frame after a gap");
        first[2]=(byte)89;
        expect(!valid(first)&&!valid(new byte[FRAME-1])&&!valid(null),"invalid length or step index");
        try{SpeechCodec.decode(first);throw new AssertionError("invalid header accepted");}
        catch(IllegalArgumentException expected){}
        short[] limit={Short.MAX_VALUE,Short.MIN_VALUE};
        SpeechCodec.applyGain(limit,24);
        expect(limit[0]==32767&&limit[1]==-32768,"clamping");
        expect(SpeechCodec.applyGain(new short[SAMPLES],0)<-90,"silent level");
        double min=1000;
        for(int rate:new int[]{16000,24000,32000,44100,48000})for(int channels=1;channels<=2;channels++){
            byte[] raw=new byte[rate*MS/1000*channels*2];
            SoundDevices.toDevice(x,channels,raw);
            if(channels==2)for(int i=0;i<raw.length;i+=4)
                expect(raw[i]==raw[i+2]&&raw[i+1]==raw[i+3],"stereo duplication");
            var y=SoundDevices.fromDevice(raw,channels);
            double quality=snr(x,y);min=Math.min(min,quality);
            expect(quality>18,"device conversion "+rate+" Hz "+quality+" dB");
            Arrays.fill(x,(short)-19452);
            SoundDevices.toDevice(x,channels,raw);
            expect(Arrays.equals(x,SoundDevices.fromDevice(raw,channels)),"sample sign and length");
            x=stimulus();
        }
        System.out.printf(Locale.ROOT,"Codec %.2f dB, ten device formats min %.2f dB, malformed data rejected%n",db,min);
    }
    private static final class Lab extends SoundDevices {
        final AtomicInteger reads=new AtomicInteger(),openInputs=new AtomicInteger(),plays=new AtomicInteger();
        final BlockingQueue<short[]> sent=new LinkedBlockingQueue<>();
        volatile boolean quiet;
        @Override Input input(String device) {
            openInputs.incrementAndGet();
            return new Input(){
                public short[] read(){
                    try{Thread.sleep(12);}catch(InterruptedException ignored){}
                    reads.incrementAndGet();
                    return quiet?new short[SAMPLES]:stimulus();
                }
                public void close(){openInputs.decrementAndGet();}
            };
        }
        @Override Output output(String device) {
            return new Output(){
                public void play(short[] x){sent.offer(x);plays.incrementAndGet();}
                public void close(){}
            };
        }
    }
    private static void audio()throws Exception{
        var lab=new Lab();
        var cfg=new Preferences(Path.of("test-no-device-"+UUID.randomUUID()));
        var sender=UUID.randomUUID();
        var other=UUID.randomUUID();
        int room=91;
        cfg.volume=100;
        byte[] frame=new SpeechCodec().encode(stimulus());
        try(var engine=new SpeechEngine(cfg,lab)){
            engine.update(0,true,false);
            Thread.sleep(70);
            expect(engine.poll()==null&&lab.openInputs.get()==0&&lab.reads.get()==0,"no channel keeps input closed");
            engine.update(room,false,false);
            expect(engine.poll()==null&&!engine.receive(room+1,sender,frame),"wrong session");
            expect(!engine.receive(room,sender,new byte[1]),"truncated audio");
            cfg.individual.put(sender,0);
            expect(!engine.receive(room,sender,frame),"member mute");
            cfg.individual.put(sender,50);
            expect(engine.receive(room,sender,frame),"playback");
            short[] out=lab.sent.poll(2,TimeUnit.SECONDS),decoded=SpeechCodec.decode(frame);
            expect(out!=null&&out.length==SAMPLES,"speech reached sink");
            for(int i=0;i<out.length;i++)expect(out[i]==decoded[i]/2,"individual gain");
            expect(lab.reads.get()==0,"listening must not open input");
            cfg.listen=false;engine.update(room,false,false);
            expect(!engine.receive(room,other,frame),"global receive off");
            cfg.listen=true;engine.update(room,true,false);
            var ref=new AtomicReference<SpeechEngine.Frame>();
            eventually(()->{ref.set(engine.poll());return ref.get()!=null;},"push to talk");
            var sent=ref.get();
            expect(sent.session()==room&&valid(sent.data()),"session assigned to outgoing packet");
            engine.update(room,false,false);
            eventually(()->lab.openInputs.get()==0,"released key closes input");
            expect(engine.poll()==null,"release drops unsent packets");
            int n=lab.plays.get();
            engine.update(room,true,true);
            eventually(()->lab.plays.get()>n+1,"local test plays on device");
            expect(engine.poll()==null&&!engine.receive(room,other,frame),"test cannot transmit or play other members");
            engine.update(room,false,false);
            eventually(()->lab.openInputs.get()==0,"stopping test closes microphone");
            cfg.activation=true;lab.quiet=true;
            int before=lab.reads.get();
            engine.update(room,true,false);
            eventually(()->lab.reads.get()>before+4,"activation reads");
            expect(engine.poll()==null,"silence held by threshold");
            lab.quiet=false;
            eventually(()->engine.poll()!=null,"speech passes threshold");
            int after=lab.reads.get();lab.quiet=true;
            eventually(()->lab.reads.get()>=after+12,"wait out release tail");
            while(engine.poll()!=null){}
            Thread.sleep(66);
            expect(engine.poll()==null,"voice activation re-closes");
            lab.quiet=false;
            engine.update(room+1,true,false);
            expect(!engine.receive(room,sender,frame),"previous channel rejected");
            eventually(()->{var f=engine.poll();if(f==null)return false;expect(f.session()==room+1,"stale speech");return true;},"new channel");
            engine.update(0,false,false);
            expect(engine.poll()==null,"disconnect drops queued frames");
            eventually(()->lab.openInputs.get()==0,"disconnect closes input");
        }
        expect(lab.openInputs.get()==0,"cleanup");
        System.out.println("PASS. Microphone gate, PTT, threshold, local check, mute, gain, switch, disconnect. No physical audio.");
    }
    private static void profiles()throws Exception{
        Path sandbox=Files.createTempDirectory("iv-profiles-");
        try{
            Path legacy=sandbox.resolve("islandvoice.properties");
            UUID me=UUID.randomUUID(),other=UUID.randomUUID();
            String server="MyServer:25565";
            String seed="muted=false\nvolume=43\ngain=6\nthreshold=-32\ninput=DeviceA\nperson."+other+"=37\n";
            Files.writeString(legacy,seed);
            Preferences p=new Preferences(legacy);
            expect(p.enter(me,server),"legacy cannot unmute");
            expect(p.volume==43&&p.gain==6&&p.threshold==-32&&p.input.equals("DeviceA")
                &&p.individual.get(other)==37,"legacy controls");
            p.activation=true;p.hud=false;p.listen=false;p.volume=105;p.gain=1;p.threshold=-26;
            p.input="设备 A";p.output="耳机 B";p.individual.put(other,0);p.rememberMic(false);
            expect(p.saveError.isEmpty(),"save: "+p.saveError);
            p.leave();
            expect(p.enter(other,server)&&p.volume==43&&p.listen,"account isolation");
            p.volume=60;p.rememberMic(true);p.leave();
            expect(p.enter(me,"Other:25565")&&p.volume==43,"address isolation");
            p.leave();
            p=new Preferences(legacy);
            expect(!p.enter(me,"myserver:25565"),"reopen same account/server");
            expect(p.activation&&!p.hud&&!p.listen&&p.volume==105&&p.gain==1&&p.threshold==-26
                &&p.input.equals("设备 A")&&p.output.equals("耳机 B")&&p.individual.get(other)==0,"all controls restored");
            p.rememberMic(true);p.leave();
            expect(p.enter(me,server)&&p.volume==105,"persist mute");
            p.leave();
            expect(p.enter(other,server)&&p.volume==60,"other profile unchanged");
            expect(Files.readString(legacy).equals(seed),"legacy is read-only");
            p.leave();expect(p.enter(me,null),"unknown address stays muted");
            try(var files=Files.list(sandbox.resolve("islandvoice/profiles"))){
                var list=files.toList();expect(list.size()==2,"profile count / no temp remnants");
                for(var f:list)expect(!Files.readString(f).contains(server),"no server address saved");
            }
            System.out.println("PASS. Profiles, import, microphone resume, mute, per-account / per-server isolation.");
        }finally{
            try(var files=Files.walk(sandbox)){
                for(var path:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);
            }
        }
    }
    public static void main(String[] args)throws Exception{profiles();encoding();audio();}
}
