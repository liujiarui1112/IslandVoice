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
import static cn.xianjian.islandvoice.protocol.VoiceWire.CHANNEL;

public final class IslandVoicePlugin extends JavaPlugin implements Listener {
    private GameChannels channels;
    private VoiceRelay relay;
    @Override public void onEnable(){
        channels=new GameChannels(this);
        relay=new VoiceRelay(this,channels);
        getServer().getPluginManager().registerEvents(this,this);
        getServer().getScheduler().runTaskTimer(this,relay::tick,1,1);
        getLogger().info("全服公共语音已启动。队伍由比赛自动锁定。使用游戏连接，不录音。");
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
            else if(action.equals("status")){
                info(player,channels.room(player).title()+"  ·  "+(relay.connected(player)?"已连接":"未连接语音客户端"));
                info(player,"频道由比赛自动分配，局内无法切换。按 V 调整设备和音量。");
            }else info(player,"使用 /iv 打开设置，/iv status 查看频道。队伍语音随比赛自动进出。");
        }
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args){
        if(args.length!=1)return List.of();
        return List.of("status","check").stream().filter(s->s.startsWith(args[0].toLowerCase(Locale.ROOT)))
            .filter(s->!s.equals("check")||sender.hasPermission("islandvoice.check")).toList();
    }
}
