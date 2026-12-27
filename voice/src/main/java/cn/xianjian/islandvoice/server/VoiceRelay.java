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
        long hello=-100;
        Peer(Player p){player=p;}
    }
    private final Map<UUID,Peer> peers=new LinkedHashMap<>();
    private final IslandVoicePlugin plugin;
    private final GameChannels channels;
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
    void remove(Player p){if(peers.remove(p.getUniqueId())!=null)changed=true;}
    void close(){
        for(Peer peer:peers.values())if(peer.player.isOnline())assign(peer,Room.BLOCKED);
        peers.clear();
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
            IslandVoicePlugin.info(p,"请安装 26.2 Fabric 版 IslandVoice 和 Fabric API。未安装也可正常游玩。");
            return;
        }
        ensure(peers.get(p.getUniqueId()));
        send(p,new byte[]{OPEN});
    }
    void checkRooms(){for(Peer peer:peers.values())ensure(peer);}
    String counts(){
        checkRooms();
        int global=0,team=0;
        for(Peer peer:peers.values()){
            if(peer.room.scope()==LOBBY)global++;
            else if(peer.room.scope()==TEAM)team++;
        }
        return "语音客户端 "+peers.size()+"  ·  公共 "+global+"  ·  队内 "+team+"  ·  暂停 "+(peers.size()-global-team);
    }
    private void send(Player p,byte[] data){p.sendPluginMessage(plugin,CHANNEL,data);}
    private void assign(Peer peer,Room next){
        if(next.fallen()&&(peer.room==null||!peer.room.fallen()))
            peer.player.sendMessage("§b[语音] §f同局所有阵亡者和本队队友都能听到你的发言。复活后自动切回本队。");
        else if(peer.room!=null&&peer.room.fallen()&&next.scope()==TEAM&&!next.fallen())
            peer.player.sendMessage("§b[语音] §f已切回本队，其他队的阵亡者不能听到你的发言。");
        peer.room=next;
        if(++sequence==0)sequence++;
        peer.session=sequence;peer.hasSerial=false;changed=true;
        send(peer.player,packet(STATE,o->{o.writeInt(peer.session);o.writeByte(next.scope());o.writeUTF(next.title());}));
    }
    private void ensure(Peer peer){
        var next=room(peer.player);if(!next.equals(peer.room))assign(peer,next);
    }
    void tick(){
        ticks++;
        if(peers.isEmpty())return;
        for(var it=peers.values().iterator();it.hasNext();){
            Peer peer=it.next();
            if(!peer.player.isOnline()||!peer.player.getListeningPluginChannels().contains(CHANNEL)){
                it.remove();changed=true;
            }else ensure(peer);
        }
        if(!changed||ticks%4!=0)return;
        changed=false;
        for(Peer peer:peers.values()){
            if(peer.room.scope()==OFF)continue;
            var names=peers.values().stream().filter(s->s!=peer&&peer.room.audible(s.room))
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
            Peer peer=peers.computeIfAbsent(key,k->new Peer(sender));
            if(peer.player!=sender)return;
            peer.listening=data[1]==1;
            if(ticks-peer.hello<5)return;
            peer.hello=ticks;assign(peer,room(sender));return;
        }
        Peer who=peers.get(key);
        if(data[0]!=UP||data.length!=FRAME+9||who==null||who.player!=sender||!who.limit.take(ticks))return;
        ensure(who);
        if(who.room.scope()==OFF)return;
        try(var in=new DataInputStream(new ByteArrayInputStream(data,1,data.length-1))){
            if(in.readInt()!=who.session)return;
            int serial=in.readInt();
            if(who.hasSerial&&serial-who.serial<=0)return;
            byte[] audio=in.readNBytes(FRAME);if(!valid(audio))return;
            who.hasSerial=true;who.serial=serial;
            for(Peer other:peers.values()){
                if(other==who||!other.listening||!who.room.audible(other.room))continue;
                // Account for a teleport, game start, defeat or disconnect within the current tick.
                ensure(other);
                if(!who.room.audible(other.room)||!other.player.getListeningPluginChannels().contains(CHANNEL))continue;
                send(other.player,packet(DOWN,o->{
                    o.writeInt(other.session);id(o,key);o.writeUTF(sender.getName());o.writeInt(serial);o.write(audio);
                }));
            }
        }catch(IOException ignored){ /* A short frame cannot be routed. */ }
    }
}
