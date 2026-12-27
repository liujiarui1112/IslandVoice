package cn.xianjian.islandvoice.server;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerUnregisterChannelEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

public final class IslandVoicePlugin extends JavaPlugin implements Listener {
    private GameChannels channels;
    private VoiceRelay relay;
    @Override public void onEnable(){
        channels=new GameChannels(this);
        relay=new VoiceRelay(this,channels);
        getServer().getPluginManager().registerEvents(this,this);
        getServer().getScheduler().runTaskTimer(this,relay::tick,1,1);
        getLogger().info("大厅公共语音已启动。对局支持队内、全体及亡灵频道。使用游戏连接，不录音。");
    }
    @Override public void onDisable(){if(relay!=null)relay.close();}
    private void gameChanged(Plugin game){
        if(Set.of("IslandBeds","WoolClash").contains(game.getName())){
            channels.refresh();
            relay.checkRooms();
        }
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void enabled(PluginEnableEvent e){gameChanged(e.getPlugin());}
    @EventHandler(priority=EventPriority.MONITOR)
    public void disabled(PluginDisableEvent e){
        if(Set.of("IslandBeds","WoolClash").contains(e.getPlugin().getName())){
            // Paper may dispatch the event before the game completes its disable.
            getServer().getScheduler().runTask(this,()->gameChanged(e.getPlugin()));
        }
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void leave(PlayerQuitEvent e){relay.remove(e.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR)
    public void unregistered(PlayerUnregisterChannelEvent e){
        if(CHANNEL.equals(e.getChannel()))relay.remove(e.getPlayer());
    }
    static void info(CommandSender user,String text){
        user.sendMessage(Component.text("云岛语音  ",NamedTextColor.AQUA).append(Component.text(text,NamedTextColor.WHITE)));
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        String action=args.length==0?"":args[0].toLowerCase(Locale.ROOT);
        if(action.equals("check")||!(sender instanceof Player)){
            if(!sender.hasPermission("islandvoice.check")){info(sender,"此项仅管理员可用。");return true;}
            info(sender,channels.report());
            info(sender,relay.counts());
        }else if(sender instanceof Player player){
            if(args.length==0)relay.open(player);
            else if(action.equals("status"))relay.status(player);
            else if(args.length==1&&Set.of("team","all","ghost").contains(action)){
                relay.choose(player,switch(action){case "all"->MATCH_ALL;case "ghost"->GHOST;default->TEAM_ONLY;});
            }else relay.status(player);
        }
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args){
        if(args.length!=1)return List.of();
        Room room=sender instanceof Player player?channels.room(player):Room.BLOCKED;
        return List.of("team","all","ghost","status","check").stream().filter(s->s.startsWith(args[0].toLowerCase(Locale.ROOT)))
            .filter(s->!(s.equals("team")||s.equals("all"))||room.scope()==TEAM)
            .filter(s->!s.equals("ghost")||room.fallen())
            .filter(s->!s.equals("check")||sender.hasPermission("islandvoice.check")).toList();
    }
}
