package cn.xianjian.islandvoice;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** No audio or nicknames are saved. The microphone always starts muted after joining a server. */
final class Preferences {
    volatile int volume=85,gain=0,threshold=-38;
    volatile boolean activation=false,listen=true,hud=true;
    volatile String input="",output="";
    final Map<UUID,Integer> individual=new ConcurrentHashMap<>();
    private final Path file;
    volatile String saveError="";
    Preferences(Path file){
        this.file=file;
        if(!Files.isRegularFile(file))return;
        var cfg=new Properties();
        try(var r=Files.newBufferedReader(file,StandardCharsets.UTF_8)){
            cfg.load(r);volume=num(cfg,"volume",85,0,200);
            gain=num(cfg,"gain",0,-12,24);threshold=num(cfg,"threshold",-38,-60,-10);
            activation=Boolean.parseBoolean(cfg.getProperty("activation","false"));
            listen=Boolean.parseBoolean(cfg.getProperty("listen","true"));hud=Boolean.parseBoolean(cfg.getProperty("hud","true"));
            input=cfg.getProperty("input","");output=cfg.getProperty("output","");
            for(String key:cfg.stringPropertyNames())if(key.startsWith("person.")){
                try{individual.put(UUID.fromString(key.substring(7)),num(cfg,key,100,0,200));}
                catch(IllegalArgumentException ignored){}
            }
        }catch(IOException|IllegalArgumentException e){saveError="配置读取失败，已采用默认值";}
    }
    private static int num(Properties p,String key,int fallback,int lo,int hi){
        try{return Math.clamp(Integer.parseInt(p.getProperty(key)),lo,hi);}
        catch(NumberFormatException e){return fallback;}
    }
    void save(){
        try{
            var cfg=new Properties();
            cfg.setProperty("volume",String.valueOf(volume));cfg.setProperty("gain",String.valueOf(gain));
            cfg.setProperty("threshold",String.valueOf(threshold));cfg.setProperty("activation",String.valueOf(activation));
            cfg.setProperty("listen",String.valueOf(listen));cfg.setProperty("hud",String.valueOf(hud));
            cfg.setProperty("input",input);cfg.setProperty("output",output);
            individual.forEach((id,v)->{if(v!=100)cfg.setProperty("person."+id,String.valueOf(v));});
            Files.createDirectories(file.getParent());
            Path temp=file.resolveSibling(file.getFileName()+".tmp");
            try(var w=Files.newBufferedWriter(temp,StandardCharsets.UTF_8)){cfg.store(w,"IslandVoice");}
            try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
            saveError="";
        }catch(IOException e){saveError="无法保存设置，本次连接内仍生效";}
    }
}
