package cn.xianjian.islandvoice;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.*;
import java.util.*;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.network.Connection;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

/** Common state, audio and UI. This class never refers to a mod loader. */
public final class IslandVoice {
    interface Transport {
        boolean available(Connection connection);
        void send(Connection connection, Payload packet);
    }
    private final Transport transport;
    private Connection active;
    IslandVoice(Path configDir, Transport transport) {
        this.transport = transport;
        pref = new Preferences(configDir.resolve("islandvoice.properties"));
        engine = new SpeechEngine(pref, new SoundDevices());
    }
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
    private boolean profileActive;
    boolean fallen,selectable;
    int scope,session,audience=TEAM_ONLY;
    private int pending;
    String room="未连接云岛语音";
    private int sequence,ticks;
    long checkUntil;
    private boolean openRequested;
    static Identifier categoryId(){return Identifier.parse("islandvoice:voice");}
    static Identifier overlayId(){return Identifier.parse("islandvoice:status");}

    void bindKeys(KeyMapping.Category category,Consumer<KeyMapping> registrar){
        panel=new KeyMapping("key.islandvoice.settings",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_V,category);
        key=new KeyMapping("key.islandvoice.talk",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_G,category);
        mute=new KeyMapping("key.islandvoice.mute",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_M,category);
        registrar.accept(panel);registrar.accept(key);registrar.accept(mute);
    }
    private Connection sync(Minecraft mc){
        var listener=mc.getConnection();
        Connection next=listener==null?null:listener.getConnection();
        if(next!=null&&!next.isConnected())next=null;
        if(active!=next){reset();active=next;}
        return next;
    }
    // All three adapters hand off to the client thread first. Never apply delayed
    // packets to another server, even if a reconnect finished in the same tick.
    void receive(Connection sender,Payload packet){
        var mc=Minecraft.getInstance();
        if(sender!=null&&sync(mc)==sender&&mc.player!=null)accept(mc,packet.bytes());
    }
    void disconnect(Connection sender){if(sender==active){active=null;reset();}}
    void close(){active=null;reset();engine.close();}
    private void bindProfile(Minecraft mc){
        if(profileActive)return;
        var server=mc.getCurrentServer();
        if(server==null||server.ip==null||server.ip.isBlank())return;
        muted=pref.enter(mc.getUser().getProfileId(),server.ip);
        profileActive=true;
    }
    void saveProfile(){if(profileActive)pref.save();}
    private void reset(){
        // Disconnect stops recording immediately. Never save this temporary safety mute.
        engine.update(0,false,false);
        if(profileActive){pref.leave();profileActive=false;}
        pending=0;selectable=fallen=false;audience=TEAM_ONLY;
        ticks=sequence=scope=session=0;connected=false;muted=true;openRequested=false;
        checkUntil=0;room="未连接云岛语音";users.clear();speaking.clear();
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
                Audience choice=readAudience(in,next);
                bindProfile(mc);
                audience=choice.mode();fallen=choice.fallen();selectable=choice.supported()&&next==TEAM;pending=0;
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
        Minecraft mc=Minecraft.getInstance();
        var connection=sync(mc);
        if(connection!=null&&transport.available(connection)){
            bindProfile(mc);
            transport.send(connection,new Payload(cn.xianjian.islandvoice.protocol.VoiceWire.hello(pref.listen)));
        }
    }
    boolean pending(){return pending>0;}
    void select(int mode){
        var connection=sync(Minecraft.getInstance());
        if(scope!=TEAM||!selectable||!connected||pending()||session==0||connection==null||!transport.available(connection)
                ||mode==audience||mode<TEAM_ONLY||mode>GHOST||mode==GHOST&&!fallen)return;
        // Pause capture until the server confirms the new scope and token.
        stopCheck();pending=40;
        transport.send(connection,new Payload(cn.xianjian.islandvoice.protocol.VoiceWire.audience(session,mode)));
    }
    void setMuted(boolean value){
        muted=value;
        if(muted)engine.update(session,false,false);
        if(profileActive)pref.rememberMic(muted);
    }
    void toggleMute(){setMuted(!muted);}
    String pushKey(){return key.getTranslatedKeyMessage().getString();}
    String muteKey(){return mute.getTranslatedKeyMessage().getString();}
    String panelKey(){return panel.getTranslatedKeyMessage().getString();}
    boolean checking(){return System.nanoTime()<checkUntil;}
    void stopCheck(){checkUntil=0;engine.update(session,false,false);}
    void toggleCheck(){
        if(checking()){stopCheck();return;}
        // Expiration must not turn a private test into public voice activation.
        engine.update(session,false,false);
        checkUntil=System.nanoTime()+10_000_000_000L;
    }
    void tick(Minecraft mc){
        var connection=sync(mc);
        if(connection==null||mc.player==null||panel==null){
            if(connected||checking())reset();
            return;
        }
        if(!connected&&ticks++%20==0)hello();
        if(pending>0&&--pending==0){pending=40;hello();}
        if(!profileActive&&connected)bindProfile(mc);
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
        boolean send=focused&&scope!=OFF&&connected&&!muted&&!checking()&&!pending()&&
            !(mc.gui.screen() instanceof VoiceScreen)&&
            (pref.activation||plain&&key.isDown());
        engine.update(session,send,preview);
        if(send&&transport.available(connection)){
            for(int i=0;i<3;i++){
                var frame=engine.poll();if(frame==null)break;
                transport.send(connection,new Payload(up(frame.session(),++sequence,frame.data())));
            }
        }
        long now=System.nanoTime();speaking.values().removeIf(v->v.until<=now);
    }
    void drawHud(GuiGraphicsExtractor g,DeltaTracker delta){
        Minecraft mc=Minecraft.getInstance();
        if(!pref.hud||scope==OFF||mc.gui.hud.isHidden()||mc.gui.screen() instanceof VoiceScreen)return;
        long now=System.nanoTime();
        boolean live=now<engine.speakingUntil&&!muted;
        String hint=pending()?"切换中":!engine.micError.isEmpty()&&!muted?"请检查麦克风":
            muted?muteKey()+" 开麦":live?"正在说话":pref.activation?"音量触发":"按住 "+pushKey();
        String text=room+"   "+hint+"   "+panelKey()+" 设置";
        int w=mc.font.width(text)+14;
        g.fill(6,6,6+w,22,0xa0101822);
        g.fill(6,6,8,22,live?0xff57ebad:muted?0xffe4ac67:audience==GHOST?0xffcdaaff:scope==TEAM&&audience==MATCH_ALL?0xffffb16b:0xff8fd4ed);
        g.text(mc.font,text,13,10,0xfff5f5f5,true);
        int y=24;
        if(pref.listen)for(Talking t:speaking.values()){
            if(t.until<=now)continue;
            g.text(mc.font,"› "+t.name,11,y,0xff83f9bc,true);
            y+=11;if(y>=80)break;
        }
    }
}
