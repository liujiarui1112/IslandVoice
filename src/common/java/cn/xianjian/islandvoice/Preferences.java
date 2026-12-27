package cn.xianjian.islandvoice;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** A local profile per account and server. The legacy file seeds device preferences,
 * never a hot microphone. Audio, player names and server addresses are not written. */
final class Preferences {
    volatile int volume=85,gain=0,threshold=-38;
    volatile boolean activation=false,listen=true,hud=true;
    volatile String input="",output="";
    final Map<UUID,Integer> individual=new ConcurrentHashMap<>();
    private final Path legacy;
    private Path file;
    private boolean savedMute=true;
    volatile String saveError="";
    Preferences(Path legacy){this.legacy=legacy;}

    private static String profile(UUID player,String endpoint){
        String key=player+"\n"+endpoint.strip().toLowerCase(Locale.ROOT);
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(key.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    boolean enter(UUID player,String endpoint){
        file=null;
        saveError="";
        if(player!=null&&endpoint!=null&&!endpoint.isBlank())
            file=legacy.resolveSibling("islandvoice").resolve("profiles").resolve(profile(player,endpoint)+".properties");
        boolean own=file!=null&&Files.isRegularFile(file);
        Path source=own?file:legacy;
        var cfg=new Properties();
        if(Files.isRegularFile(source)){
            try(var r=Files.newBufferedReader(source,StandardCharsets.UTF_8)){
                cfg.load(r);
            }catch(IOException|IllegalArgumentException e){
                cfg.clear();saveError="配置读取失败，已采用默认值";
            }
        }
        // Only an explicit local choice for this exact account and address may unmute.
        savedMute=!own||!"false".equalsIgnoreCase(cfg.getProperty("muted","true"));
        volume=num(cfg,"volume",85,0,200);
        gain=num(cfg,"gain",0,-12,24);threshold=num(cfg,"threshold",-38,-60,-10);
        activation=Boolean.parseBoolean(cfg.getProperty("activation","false"));
        listen=Boolean.parseBoolean(cfg.getProperty("listen","true"));
        hud=Boolean.parseBoolean(cfg.getProperty("hud","true"));
        input=cfg.getProperty("input","");output=cfg.getProperty("output","");
        individual.clear();
        for(String key:cfg.stringPropertyNames())if(key.startsWith("person.")){
            try{individual.put(UUID.fromString(key.substring(7)),num(cfg,key,100,0,200));}
            catch(IllegalArgumentException ignored){}
        }
        return savedMute;
    }
    void leave(){file=null;savedMute=true;}
    private static int num(Properties p,String key,int fallback,int lo,int hi){
        try{return Math.clamp(Integer.parseInt(p.getProperty(key)),lo,hi);}
        catch(NumberFormatException e){return fallback;}
    }
    void rememberMic(boolean muted){savedMute=muted;save();}
    void save(){
        if(file==null){saveError="当前无法识别账号或服务器，本次设置仅临时生效";return;}
        Path temp=null;
        try{
            var cfg=new Properties();
            cfg.setProperty("muted",String.valueOf(savedMute));
            cfg.setProperty("volume",String.valueOf(volume));cfg.setProperty("gain",String.valueOf(gain));
            cfg.setProperty("threshold",String.valueOf(threshold));cfg.setProperty("activation",String.valueOf(activation));
            cfg.setProperty("listen",String.valueOf(listen));cfg.setProperty("hud",String.valueOf(hud));
            cfg.setProperty("input",input);cfg.setProperty("output",output);
            individual.forEach((id,v)->{if(v!=100)cfg.setProperty("person."+id,String.valueOf(v));});
            Files.createDirectories(file.getParent());
            temp=Files.createTempFile(file.getParent(),"islandvoice-",".tmp");
            try(var w=Files.newBufferedWriter(temp,StandardCharsets.UTF_8)){cfg.store(w,"IslandVoice");}
            try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
            saveError="";
        }catch(IOException e){saveError="无法保存设置，本次连接内仍生效";}
        finally{if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}}
    }
}

