package cn.xianjian.islandvoice;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

public final class IslandVoice implements ClientModInitializer {
    record Payload(byte[] bytes) implements CustomPacketPayload {
        static final Type<Payload> TYPE=new Type<>(Identifier.parse(CHANNEL));
        static final StreamCodec<RegistryFriendlyByteBuf,Payload> CODEC=StreamCodec.of(
            (buf,p)->buf.writeBytes(p.bytes),buf->{
                int size=buf.readableBytes();
                if(size>MAX_PACKET){buf.skipBytes(size);return new Payload(new byte[0]);}
                byte[] data=new byte[size];buf.readBytes(data);return new Payload(data);
            });
        public Type<Payload> type(){return TYPE;}
    }
    private record Talking(String name,long until){}
    private final Map<UUID,Talking> speaking=new LinkedHashMap<>();
    final Map<UUID,String> users=new LinkedHashMap<>();
    private KeyMapping panel,key,mute;
    Preferences pref;
    SpeechEngine engine;
    boolean muted=true,connected;
    int scope,session;
    String room="未连接云岛语音";
    private int sequence,ticks;
    long checkUntil;
    private boolean openRequested;
    private KeyMapping bind(String name,int code,KeyMapping.Category cat){
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.islandvoice."+name,InputConstants.Type.KEYSYM,code,cat));
    }
    @Override public void onInitializeClient(){
        pref=new Preferences(FabricLoader.getInstance().getConfigDir().resolve("islandvoice.properties"));
        engine=new SpeechEngine(pref,new SoundDevices());
        var cat=KeyMapping.Category.register(Identifier.parse("islandvoice:voice"));
        panel=bind("settings",GLFW.GLFW_KEY_V,cat);key=bind("talk",GLFW.GLFW_KEY_G,cat);
        mute=bind("mute",GLFW.GLFW_KEY_M,cat);
        PayloadTypeRegistry.clientboundPlay().register(Payload.TYPE,Payload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payload.TYPE,Payload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Payload.TYPE,(packet,context)->{
            var client=context.client();
            if(client.player==context.player())accept(client,packet.bytes);
        });
        ClientPlayConnectionEvents.JOIN.register((listener,sender,mc)->reset());
        ClientPlayConnectionEvents.DISCONNECT.register((listener,mc)->reset());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc->engine.close());
        HudElementRegistry.addLast(Identifier.parse("islandvoice:status"),this::drawHud);
    }
    private void reset(){
        ticks=sequence=scope=session=0;connected=false;muted=true;openRequested=false;
        checkUntil=0;room="未连接云岛语音";users.clear();speaking.clear();
        engine.update(0,false,false);
    }
    private void accept(Minecraft mc,byte[] data){
        if(data.length==0||data.length>MAX_PACKET)return;
        try(var in=new DataInputStream(new ByteArrayInputStream(data))){
            int kind=in.readUnsignedByte();
            if(kind==OPEN&&connected){openRequested=true;return;}
            int token=in.readInt();
            if(kind==STATE){
                int next=in.readUnsignedByte();String title=in.readUTF();
                if(next>TEAM||title.length()>48||token==0)return;
                if(next==OFF||scope==TEAM&&next==LOBBY)muted=true;
                connected=true;room=title;scope=next;session=next==OFF?0:token;
                users.clear();speaking.clear();checkUntil=0;
                engine.update(session,false,false);
                return;
            }
            if(token!=session||session==0)return;
            if(kind==LIST){
                int n=in.readUnsignedShort();if(n>MAX_PEERS)return;
                Map<UUID,String> fresh=new LinkedHashMap<>();
                for(int i=0;i<n;i++){
                    var id=readId(in);String name=in.readUTF();
                    if(name.length()>32)return;
                    fresh.put(id,name);
                }
                users.clear();users.putAll(fresh);
            }else if(kind==DOWN){
                UUID id=readId(in);String name=in.readUTF();in.readInt();
                if(in.available()!=FRAME||name.length()>32||mc.isBlocked(id)||mc.player==null||id.equals(mc.player.getUUID()))return;
                if(engine.receive(session,id,in.readNBytes(FRAME)))speaking.put(id,new Talking(name,System.nanoTime()+320_000_000L));
            }
        }catch(IOException ignored){}
    }
    void hello(){
        if(Minecraft.getInstance().getConnection()!=null&&ClientPlayNetworking.canSend(Payload.TYPE))
            ClientPlayNetworking.send(new Payload(cn.xianjian.islandvoice.protocol.VoiceWire.hello(pref.listen)));
    }
    void toggleMute(){
        muted=!muted;
        if(muted)engine.update(session,false,false);
    }
    String pushKey(){return key.getTranslatedKeyMessage().getString();}
    String muteKey(){return mute.getTranslatedKeyMessage().getString();}
    String panelKey(){return panel.getTranslatedKeyMessage().getString();}
    boolean checking(){return System.nanoTime()<checkUntil;}
    void stopCheck(){checkUntil=0;engine.update(session,false,false);}
    void toggleCheck(){
        if(checking()){stopCheck();return;}
        // Expiration must not turn a private test into public voice activation.
        muted=true;engine.update(session,false,false);
        checkUntil=System.nanoTime()+10_000_000_000L;
    }
    private void tick(Minecraft mc){
        if(mc.getConnection()==null||mc.player==null){if(connected)reset();return;}
        if(!connected&&ticks++%20==0)hello();
        boolean plain=mc.gui.screen()==null;
        while(panel.consumeClick())if(plain)openRequested=true;
        while(mute.consumeClick())if(plain&&scope!=OFF)toggleMute();
        if(openRequested){
            openRequested=false;Screen previous=mc.gui.screen();
            if(!(previous instanceof VoiceScreen))mc.gui.setScreen(new VoiceScreen(this,previous));
            plain=false;
        }
        boolean focused=mc.isWindowActive();
        boolean preview=checking()&&mc.gui.screen() instanceof VoiceScreen&&focused;
        boolean send=focused&&scope!=OFF&&connected&&!muted&&!checking()&&
            (pref.activation||plain&&key.isDown());
        engine.update(session,send,preview);
        if(send&&ClientPlayNetworking.canSend(Payload.TYPE)){
            for(int i=0;i<3;i++){
                var frame=engine.poll();if(frame==null)break;
                ClientPlayNetworking.send(new Payload(up(frame.session(),++sequence,frame.data())));
            }
        }
        long now=System.nanoTime();speaking.values().removeIf(v->v.until<=now);
    }
    private void drawHud(GuiGraphicsExtractor g,DeltaTracker delta){
        Minecraft mc=Minecraft.getInstance();
        if(!pref.hud||scope==OFF||mc.gui.hud.isHidden()||mc.gui.screen() instanceof VoiceScreen)return;
        long now=System.nanoTime();
        boolean live=now<engine.speakingUntil&&!muted;
        String hint=!engine.micError.isEmpty()&&!muted?"请检查麦克风":
            muted?muteKey()+" 开麦":live?"正在说话":pref.activation?"音量触发":"按住 "+pushKey();
        String text=room+"   "+hint+"   "+panelKey()+" 设置";
        int w=mc.font.width(text)+14;
        g.fill(6,6,6+w,22,0xa0101822);
        g.fill(6,6,8,22,live?0xff57ebad:muted?0xffe4ac67:0xff8fd4ed);
        g.text(mc.font,text,13,10,0xfff5f5f5,true);
        int y=24;
        if(pref.listen)for(Talking t:speaking.values()){
            if(t.until<=now)continue;
            g.text(mc.font,"› "+t.name,11,y,0xff83f9bc,true);
            y+=11;if(y>=80)break;
        }
    }
}
