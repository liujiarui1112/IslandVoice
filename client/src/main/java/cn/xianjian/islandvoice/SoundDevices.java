package cn.xianjian.islandvoice;

import java.util.*;
import javax.sound.sampled.*;
import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

/** Short, low-latency lines. Opening an input is only done by the recording worker on explicit use. */
class SoundDevices {
    interface Input extends AutoCloseable {short[] read();void close();}
    interface Output extends AutoCloseable {void play(short[] pcm);void close();}
    private String describe(Mixer.Info info){return info.getName()+" / "+info.getVendor();}
    List<String> choices(boolean capture){
        List<String> list=new ArrayList<>();list.add("");
        try{
            for(var info:AudioSystem.getMixerInfo()){
                var m=AudioSystem.getMixer(info);
                if((capture?m.getTargetLineInfo():m.getSourceLineInfo()).length>0&&!list.contains(describe(info)))list.add(describe(info));
            }
        }catch(RuntimeException|LinkageError ignored){}
        return list;
    }
    private DataLine line(String name,boolean capture)throws LineUnavailableException{
        Mixer mixer=null;
        if(!name.isEmpty()) {
            for(var info:AudioSystem.getMixerInfo())if(describe(info).equals(name)){mixer=AudioSystem.getMixer(info);break;}
            if(mixer==null)throw new LineUnavailableException("selected device missing");
        }
        for(int sampleRate:new int[]{48000,24000,44100,32000,16000})for(int channels:new int[]{1,2}){
            var fmt=new AudioFormat(sampleRate,16,channels,true,false);
            var info=new DataLine.Info(capture?TargetDataLine.class:SourceDataLine.class,fmt);
            DataLine line=null;
            try{
                line=(DataLine)(mixer==null?AudioSystem.getLine(info):mixer.getLine(info));
                int length=sampleRate*MS/1000*channels*2*3;
                if(line instanceof TargetDataLine in)in.open(fmt,length);
                else ((SourceDataLine)line).open(fmt,length);
                line.start();return line;
            }catch(LineUnavailableException|RuntimeException e){if(line!=null)line.close();}
        }
        throw new LineUnavailableException("no supported format");
    }
    /** Mono conversion for one 40 ms packet. Support rates such as 44.1 kHz without rounding
     * the rate ratio to an integer or accumulating an error between adjacent packets. */
    static short[] resize(short[] pcm,int size){
        int n=pcm.length;
        if(n==size)return pcm;
        if(n<1||size<1)throw new IllegalArgumentException("empty audio frame");
        var result=new short[size];
        if(n>size){
            // Average all source intervals overlapping the destination sample (anti-alias box).
            for(int i=0;i<size;i++){
                int a=i*n,b=a+n;long sum=0;
                while(a<b){
                    int index=a/size,end=Math.min(b,(index+1)*size);
                    sum+=(long)pcm[index]*(end-a);
                    a=end;
                }
                result[i]=(short)(sum/n);
            }
        }else{
            for(int i=0;i<size;i++){
                int pos=i*n,left=pos/size,right=Math.min(left+1,n-1),weight=pos%size;
                result[i]=(short)(((long)pcm[left]*(size-weight)+(long)pcm[right]*weight)/size);
            }
        }
        return result;
    }
    static short[] fromDevice(byte[] raw,int channels){
        var pcm=new short[raw.length/(2*channels)];
        for(int i=0,p=0;i<pcm.length;i++){
            int sum=0;
            for(int k=0;k<channels;k++,p+=2)sum+=(raw[p+1]<<8)|(raw[p]&255);
            pcm[i]=(short)(sum/channels);
        }
        return resize(pcm,SAMPLES);
    }
    static void toDevice(short[] pcm,int channels,byte[] raw){
        var output=resize(pcm,raw.length/(2*channels));
        int p=0;
        for(short sample:output)for(int k=0;k<channels;k++,p+=2){
            raw[p]=(byte)sample;raw[p+1]=(byte)(sample>>8);
        }
    }
    private static byte[] buffer(DataLine line){
        return new byte[Math.round(line.getFormat().getSampleRate()*MS/1000)*line.getFormat().getFrameSize()];
    }
    Input input(String device)throws Exception{
        var mic=(TargetDataLine)line(device,true);
        int channels=mic.getFormat().getChannels();
        byte[] raw=buffer(mic);
        return new Input(){
            public short[] read(){
                int n=mic.read(raw,0,raw.length);
                if(n!=raw.length)throw new IllegalStateException("input stopped");
                return fromDevice(raw,channels);
            }
            public void close(){mic.stop();mic.flush();mic.close();}
        };
    }
    Output output(String device)throws Exception{
        var out=(SourceDataLine)line(device,false);
        int channels=out.getFormat().getChannels();
        byte[] raw=buffer(out);
        return new Output(){
            public void play(short[] pcm){
                toDevice(pcm,channels,raw);
                if(out.write(raw,0,raw.length)!=raw.length)throw new IllegalStateException("output stopped");
            }
            public void close(){out.stop();out.flush();out.close();}
        };
    }
}
