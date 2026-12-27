package cn.xianjian.islandvoice.protocol;

import java.io.*;
import java.util.*;

/** The server never decodes or stores microphone audio. The client and server share this framing. */
public final class VoiceWire {
    private VoiceWire(){}
    public static final String CHANNEL="islandvoice:voice_v1";
    public static final int HELLO=1, STATE=2, UP=3, DOWN=4, OPEN=5, LIST=6, SET_AUDIENCE=7;
    public static final int OFF=0, LOBBY=1, TEAM=2;
    public static final int TEAM_ONLY=0, MATCH_ALL=1, GHOST=2;
    public static final int RATE=24000, MS=40, SAMPLES=RATE*MS/1000, FRAME=3+SAMPLES/2;
    public static final int MAX_PEERS=128, MAX_PACKET=8192;
    public interface Writer {void fill(DataOutputStream data)throws IOException;}
    public static byte[] packet(int type,Writer body){
        try{
            var bytes=new ByteArrayOutputStream();
            var out=new DataOutputStream(bytes);out.writeByte(type);body.fill(out);
            if(bytes.size()>MAX_PACKET)throw new IllegalArgumentException("oversized voice payload");
            return bytes.toByteArray();
        }catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    public static byte[] hello(boolean listen){
        return new byte[]{HELLO,(byte)(listen?1:0)};
    }
    // v1 prefix stays intact. Old clients ignore the optional STATE suffix.
    public record Audience(int mode,boolean fallen,boolean supported) {}
    public static Audience readAudience(DataInputStream in,int scope)throws IOException{
        if(in.available()==0)return new Audience(TEAM_ONLY,false,false);
        if(in.available()!=3||in.readUnsignedByte()!=SET_AUDIENCE)throw new IOException("unknown state format");
        int mode=in.readUnsignedByte(),flags=in.readUnsignedByte();
        if(mode>GHOST||flags>1||(flags==1&&scope!=TEAM)||(mode==GHOST&&flags==0))
            throw new IOException("unexpected audience");
        return new Audience(mode,flags==1,true);
    }
    public static byte[] audience(int session,int mode) {
        if(session==0||mode<TEAM_ONLY||mode>GHOST)throw new IllegalArgumentException("bad selection");
        return packet(SET_AUDIENCE,out->{out.writeInt(session);out.writeByte(mode);});
    }
    public static byte[] up(int session,int serial,byte[] audio){
        if(!valid(audio))throw new IllegalArgumentException("invalid audio frame");
        return packet(UP,out->{out.writeInt(session);out.writeInt(serial);out.write(audio);});
    }
    public static boolean valid(byte[] audio){
        return audio!=null&&audio.length==FRAME&&(audio[2]&255)<=88;
    }
    public static void id(DataOutputStream out,UUID id)throws IOException{
        out.writeLong(id.getMostSignificantBits());out.writeLong(id.getLeastSignificantBits());
    }
    public static UUID readId(DataInputStream in)throws IOException{return new UUID(in.readLong(),in.readLong());}
}
