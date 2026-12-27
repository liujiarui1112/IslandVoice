package cn.xianjian.islandvoice.server;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;

/**
 * Read-only, main-thread game adapters with no game jar dependency.
 * Do not route a player to public voice when a present game's data cannot be read.
 */
final class GameChannels {
    interface Lookup { Room get(Player player)throws ReflectiveOperationException; }
    private final Logger log;
    private final PluginManager plugins;
    private final Hook beds=new Hook("IslandBeds");
    private final Hook wool=new Hook("WoolClash");
    GameChannels(IslandVoicePlugin plugin){
        log=plugin.getLogger();
        plugins=plugin.getServer().getPluginManager();
        refresh();
    }
    final class Hook {
        final String name;
        String status;
        Lookup lookup;
        boolean warned;
        Hook(String name){this.name=name;}
        void bind(){
            Plugin game=plugins.getPlugin(name);
            warned=false;
            if(game==null||!game.isEnabled()){
                status=name+" 未启用";lookup=p->Room.PUBLIC;return;
            }
            String version=game.getPluginMeta().getVersion();
            try{
                lookup=name.equals("IslandBeds")?connectBeds(game):connectWool(game);
                status=name+" "+version+" 已接入"+(name.equals("WoolClash")?"（羊毛争霸分队，勇士角斗场公共语音）":"");
            }catch(ReflectiveOperationException|RuntimeException|LinkageError failure){
                lookup=p->Room.BLOCKED;
                status=name+" "+version+" 接入失败";
                warn(failure);
            }
        }
        void warn(Throwable ex){
            if(warned)return;
            warned=true;
            log.severe(name+" 分队读取异常，已暂停无法确认归属的语音。请检查版本后重新启动。"
                +ex.getClass().getSimpleName()+" "+ex.getMessage());
        }
        Room room(Player player){
            try{return lookup.get(player);}
            catch(ReflectiveOperationException|RuntimeException|LinkageError ex){
                warn(ex);return Room.BLOCKED;
            }
        }
        String report(){return status+(warned?" · 异常，请检查日志":"");}
    }
    void refresh(){
        beds.bind();wool.bind();
        log.info(report());
    }
    String report(){return beds.report()+"  |  "+wool.report();}
    Room room(Player player){
        if(!player.isOnline())return Room.BLOCKED;
        return Room.combine(beds.room(player),wool.room(player));
    }
    private static Lookup connectBeds(Plugin game)throws ReflectiveOperationException{
        Method lookup;
        try{lookup=game.getClass().getMethod("voicePresence",UUID.class);}
        catch(NoSuchMethodException legacy){lookup=game.getClass().getMethod("voiceTeam",UUID.class);}
        Method member=lookup;
        if(member.getReturnType()!=String.class)throw new NoSuchMethodException(member.getName()+"(UUID)");
        return p->Room.beds((String)member.invoke(game,p.getUniqueId()));
    }
    private static Method read(Class<?> type,String name,Class<?>... args)throws ReflectiveOperationException{
        Method method=type.getDeclaredMethod(name,args);
        if(!method.trySetAccessible())throw new IllegalAccessException(name);
        return method;
    }
    private static String label(Object value){return value instanceof Enum<?> e?e.name():null;}

    // WoolClash 1.7.2 and 1.7.3 expose package-local queries. Resolve once, use
    // the actual roster, arena and per-round spectator flag for WOOL.
    private static Lookup connectWool(Plugin game)throws ReflectiveOperationException{
        var manager=game.getClass().getDeclaredField("matches");
        if(!manager.trySetAccessible())throw new IllegalAccessException("WoolClash.matches");
        Method playing=read(manager.getType(),"playing",Player.class);
        Class<?> match=playing.getReturnType();
        Method mode=read(match,"mode"),arena=read(match,"arena"),team=read(match,"team",Player.class);
        Method watching=read(match,"isWatching",Player.class);
        // At the first teleport the roster exists but the fighters still wait five seconds.
        // In WoolClash 1.7.x this series flag flips on going LIVE and stays set between
        // rounds (including a draw). Never infer this from the player's actual sidebar.
        var phase=match.getDeclaredField("phase");
        var started=match.getDeclaredField("scoresVisible");
        if(!phase.trySetAccessible()||!started.trySetAccessible()||!phase.getType().isEnum()||started.getType()!=boolean.class)
            throw new IllegalAccessException("WoolClash.Match.phase/scoresVisible");
        if(watching.getReturnType()!=boolean.class||!mode.getReturnType().isEnum()||!team.getReturnType().isEnum())
            throw new NoSuchMethodException("WoolClash.Match.mode/team");
        return player->{
            Object activity=manager.get(game);
            if(activity==null)return Room.BLOCKED;
            Object membership=playing.invoke(activity,player);
            if(membership==null)return Room.PUBLIC;
            String type=label(mode.invoke(membership));
            if(!"WOOL".equals(type))return Room.wool(type,null,null,false);
            return Room.wool(type,arena.invoke(membership),label(team.invoke(membership,player)),
                (boolean)watching.invoke(membership,player),label(phase.get(membership)),started.getBoolean(membership));
        };
    }
}
