package cn.xianjian.islandvoice;

import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

/** Independent, self-contained IMA ADPCM frames. A late frame can be discarded safely. */
final class SpeechCodec {
    private static final int[] STEPS={7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,
        50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,337,371,
        408,449,494,544,598,658,724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,
        2272,2499,2749,3024,3327,3660,4026,4428,4871,5358,5894,6484,7132,7845,8630,9493,
        10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767};
    private static final int[] CHANGE={-1,-1,-1,-1,2,4,6,8};
    private int last,index;
    private int advance(int bits){
        int step=STEPS[index],d=(step>>3)+((bits&4)!=0?step:0)+((bits&2)!=0?step>>1:0)+((bits&1)!=0?step>>2:0);
        last=Math.clamp(last+((bits&8)==0?d:-d),-32768,32767);
        index=Math.clamp(index+CHANGE[bits&7],0,88);
        return last;
    }
    byte[] encode(short[] pcm){
        if(pcm.length!=SAMPLES)throw new IllegalArgumentException("frame size");
        byte[] data=new byte[FRAME];data[0]=(byte)last;data[1]=(byte)(last>>8);data[2]=(byte)index;
        for(int i=0;i<SAMPLES;i++){
            int step=STEPS[index],delta=pcm[i]-last,c=delta<0?8:0;
            delta=Math.abs(delta);
            if(delta>=step){c|=4;delta-=step;}
            if(delta>=(step>>1)){c|=2;delta-=step>>1;}
            if(delta>=(step>>2))c|=1;
            advance(c);data[3+(i>>1)]|=(byte)(c<<((i&1)*4));
        }
        return data;
    }
    static short[] decode(byte[] frame){
        if(!valid(frame))throw new IllegalArgumentException("invalid frame");
        var d=new SpeechCodec();d.last=(short)((frame[1]<<8)|(frame[0]&255));d.index=frame[2]&255;
        short[] out=new short[SAMPLES];
        for(int i=0;i<SAMPLES;i++)out[i]=(short)d.advance((frame[3+(i>>1)]>>((i&1)*4))&15);
        return out;
    }
    static double applyGain(short[] pcm,double db){
        double mult=Math.pow(10,db/20);long energy=0;
        for(int i=0;i<pcm.length;i++){
            int n=Math.clamp(Math.round(pcm[i]*mult),-32768,32767);
            pcm[i]=(short)n;energy+=(long)n*n;
        }
        return 20*Math.log10(Math.max(.00001,Math.sqrt((double)energy/pcm.length)/32768));
    }
}
