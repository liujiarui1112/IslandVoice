package cn.xianjian.islandvoice.server;

import java.io.*;
import java.util.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

/** Paper's game connection is the only transport. A client cannot choose a group or sender. */
final class VoiceRelay implements PluginMessageListener {
    static final class Limit {
        private double available=6;
        private long time=-1;
        boolean take(long now){
            if(time>=0)available=Math.min(6,available+Math.max(0,now-time)*1.3);
            time=now;
            if(available<1)return false;
            available--;return true;
        }
    }
    private static final class Peer {
        final Player player;
        final Limit limit=new Limit();
        Room room;
        int session,serial;
        boolean listening,hasSerial;
        final SpeechChoice choice;
        long lastSelection=-100;
        long hello=-100;
        Peer(Player p,SpeechChoice choice){player=p;this.choice=choice;}
        int mode(){return choice.active(room);}
        boolean reaches(Peer other){return this!=other && room!=null && room.reaches(other.room,mode(),other.mode());}
    }
    private final Map<UUID,Peer> peers=new LinkedHashMap<>();
    private final IslandVoicePlugin plugin;
    private final GameChannels channels;
    // The games allow short reconnects. Retain only the choice and the actual
    // match identity, never a Player or audio. Entering any other room clears it.
    private record Resume(SpeechChoice choice,long expires){}
    private final Map<UUID,Resume> reconnects=new HashMap<>();
    private void remember(Peer peer) {
        UUID id=peer.player.getUniqueId();
        if(peer.room!=null&&peer.room.scope()==TEAM)reconnects.put(id,new Resume(peer.choice,ticks+1200));
        else reconnects.remove(id);
    }
    private Peer newPeer(Player p) {
        Resume old=reconnects.remove(p.getUniqueId());
        return new Peer(p,old!=null&&old.expires>ticks?old.choice:new SpeechChoice());
    }
    private long ticks;
    private int sequence=1;
    private boolean changed;
    VoiceRelay(IslandVoicePlugin plugin,GameChannels channels){
        this.plugin=plugin;
        this.channels=channels;
        var m=plugin.getServer().getMessenger();
        m.registerIncomingPluginChannel(plugin,CHANNEL,this);
        m.registerOutgoingPluginChannel(plugin,CHANNEL);
    }
    void remove(Player p){
        Peer peer=peers.get(p.getUniqueId());
        if(peer!=null&&peer.player==p){remember(peer);peers.remove(p.getUniqueId());changed=true;}
    }
    void close(){
        for(Peer peer:peers.values())if(peer.player.isOnline())assign(peer,Room.BLOCKED);
        peers.clear();reconnects.clear();
        var m=plugin.getServer().getMessenger();
        m.unregisterIncomingPluginChannel(plugin,CHANNEL,this);
        m.unregisterOutgoingPluginChannel(plugin,CHANNEL);
    }
    private Room room(Player p){return channels.room(p);}
    boolean connected(Player p){
        Peer peer=peers.get(p.getUniqueId());
        return peer!=null&&peer.player==p&&p.getListeningPluginChannels().contains(CHANNEL);
    }
    void open(Player p){
        if(!connected(p)){
            IslandVoicePlugin.info(p,"语音客户端尚未连接。26.2 玩家可用 IslandVoice 通用版，支持 Fabric、NeoForge 和 Forge。");
            IslandVoicePlugin.info(p,"Fabric 还需安装 26.2 版 Fabric API。已安装的玩家请稍后再试。未连接语音也可正常游玩。");
            return;
        }
        ensure(peers.get(p.getUniqueId()));
        send(p,new byte[]{OPEN});
    }
    void checkRooms(){for(Peer peer:peers.values())ensure(peer);}
    void status(Player p){
        Room room=room(p);
        Peer peer=connected(p)?peers.get(p.getUniqueId()):null;
        if(peer!=null)ensure(peer);
        int mode=peer==null?TEAM_ONLY:peer.mode();
        IslandVoicePlugin.info(p,room.title(mode)+"  ·  "+(peer!=null?"已连接":"未连接语音客户端"));
        if(room.scope()==OFF){IslandVoicePlugin.info(p,"正在确认比赛归属，暂不收发语音。");return;}
        if(room.scope()==LOBBY){
            IslandVoicePlugin.info(p,"大厅、排队和勇士角斗场使用公共语音。开局默认队内，开局后按 V 切换。");return;
        }
        else if(mode==GHOST)IslandVoicePlugin.info(p,"与本队互听。可听同局选择亡灵或全体的敌方亡灵，屏蔽敌方活人。");
        else IslandVoicePlugin.info(p,"能听本队和同局全体发言。");
        IslandVoicePlugin.info(p,"/iv team 队内   /iv all 全体"+(room.fallen()?"   /iv ghost 亡灵":"")+"   /iv 语音设置");
    }
    void choose(Player p,int mode){
        if(!connected(p)){IslandVoicePlugin.info(p,"语音客户端未连接。请先安装并连接云岛语音。");return;}
        Peer peer=peers.get(p.getUniqueId());
        ensure(peer);
        if(peer.room.scope()==OFF){IslandVoicePlugin.info(p,"暂时无法确认队伍，请稍后再试。");return;}
        if(peer.room.scope()!=TEAM){
            IslandVoicePlugin.info(p,"当前为公共语音。起床战争或羊毛争霸开局后才可切换发言范围。");return;
        }
        if(!peer.room.allows(mode)){
            IslandVoicePlugin.info(p,"只有本局已阵亡的玩家可以选择亡灵频道。");return;
        }
        if(peer.mode()!=mode){
            if(!peer.choice.select(peer.room,mode))return;
            // In-flight microphone frames from the old audience must never be widened.
            assign(peer,peer.room);
        }
        String feedback=switch(mode){
                case GHOST -> "已切到亡灵频道，可与本队和同局亡灵交流，听不到敌方活人。";
                case MATCH_ALL -> "全体发言已开启，范围为同一局。亡灵频道会屏蔽敌方活人。";
                default -> "队内发言已开启，只有队友能听到你。";
            };
        IslandVoicePlugin.info(p,feedback);
    }
    String counts(){
        checkRooms();
        int global=0,team=0,all=0,ghost=0;
        for(Peer peer:peers.values()){
            if(peer.room.scope()==LOBBY)global++;
            else if(peer.room.scope()==TEAM)switch(peer.mode()){
                case MATCH_ALL -> all++;
                case GHOST -> ghost++;
                default -> team++;
            }
        }
        return "语音客户端 "+peers.size()+"  ·  公共 "+global+"  ·  队内 "+team+"  ·  全体 "+all+"  ·  亡灵 "+ghost+"  ·  暂停 "+(peers.size()-global-team-all-ghost);
    }
    private void send(Player p,byte[] data){p.sendPluginMessage(plugin,CHANNEL,data);}
    private void announce(Peer peer) {
        send(peer.player,packet(STATE,o->{
            o.writeInt(peer.session);o.writeByte(peer.room.scope());o.writeUTF(peer.room.title(peer.mode()));
            o.writeByte(SET_AUDIENCE);o.writeByte(peer.mode());o.writeBoolean(peer.room.fallen());
        }));
    }
    private void assign(Peer peer,Room next){
        peer.choice.enter(next);
        peer.room=next;
        if(++sequence==0)sequence++;
        peer.session=sequence;peer.hasSerial=false;changed=true;
        announce(peer);
    }
    private void ensure(Peer peer){
        var next=room(peer.player);if(!next.equals(peer.room))assign(peer,next);
    }
    void tick(){
        ticks++;
        if(ticks%20==0&&!reconnects.isEmpty())reconnects.values().removeIf(item->item.expires<=ticks);
        if(peers.isEmpty())return;
        for(var it=peers.values().iterator();it.hasNext();){
            Peer peer=it.next();
            if(!peer.player.isOnline()||!peer.player.getListeningPluginChannels().contains(CHANNEL)){
                remember(peer);it.remove();changed=true;
            }else ensure(peer);
        }
        if(!changed||ticks%4!=0)return;
        changed=false;
        for(Peer peer:peers.values()){
            if(peer.room.scope()==OFF)continue;
            var names=peers.values().stream().filter(s->s.reaches(peer))
                .map(s->s.player).limit(MAX_PEERS).toList();
            send(peer.player,packet(LIST,o->{o.writeInt(peer.session);o.writeShort(names.size());
                for(Player p:names){id(o,p.getUniqueId());o.writeUTF(p.getName());}
            }));
        }
    }
    @Override public void onPluginMessageReceived(String channel,Player sender,byte[] data){
        if(!CHANNEL.equals(channel)||data.length==0||!sender.isOnline()||
           !sender.getListeningPluginChannels().contains(CHANNEL))return;
        UUID key=sender.getUniqueId();
        if(data[0]==HELLO&&data.length==2&&(data[1]==0||data[1]==1)){
            Peer peer=peers.computeIfAbsent(key,k->newPeer(sender));
            if(peer.player!=sender)return;
            peer.listening=data[1]==1;
            if(ticks-peer.hello<5)return;
            peer.hello=ticks;assign(peer,room(sender));return;
        }
        Peer who=peers.get(key);
        if(who==null||who.player!=sender)return;
        if(data[0]==SET_AUDIENCE){
            if(data.length!=6||ticks==who.lastSelection||(data[5]<TEAM_ONLY||data[5]>GHOST))return;
            who.lastSelection=ticks;
            ensure(who);
            int request=java.nio.ByteBuffer.wrap(data,1,4).getInt();
            if(request!=who.session||who.room.scope()!=TEAM||!who.room.allows(data[5])||who.mode()==data[5]){
                announce(who);changed=true;return;
            }
            choose(sender,data[5]);
            return;
        }
        if(data[0]!=UP||data.length!=FRAME+9||!who.limit.take(ticks))return;
        ensure(who);
        if(who.room.scope()==OFF)return;
        try(var in=new DataInputStream(new ByteArrayInputStream(data,1,data.length-1))){
            if(in.readInt()!=who.session)return;
            int serial=in.readInt();
            if(who.hasSerial&&serial-who.serial<=0)return;
            byte[] audio=in.readNBytes(FRAME);if(!valid(audio))return;
            who.hasSerial=true;who.serial=serial;
            for(Peer other:peers.values()){
                if(!other.listening||!who.reaches(other))continue;
                // Account for a teleport, game start, defeat or disconnect within the current tick.
                ensure(other);
                if(!who.reaches(other)||!other.player.getListeningPluginChannels().contains(CHANNEL))continue;
                send(other.player,packet(DOWN,o->{
                    o.writeInt(other.session);id(o,key);o.writeUTF(sender.getName());o.writeInt(serial);o.write(audio);
                }));
            }
        }catch(IOException ignored){ /* A short frame cannot be routed. */ }
    }
}
