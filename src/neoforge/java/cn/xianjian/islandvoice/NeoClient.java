package cn.xianjian.islandvoice;

import cn.xianjian.islandvoice.IslandVoice.Payload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.GameShuttingDownEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@Mod(value="islandvoice",dist=Dist.CLIENT)
public final class NeoClient implements IslandVoice.Transport {
    private static IslandVoice voice;
    public NeoClient(IEventBus bus){
        voice=new IslandVoice(FMLPaths.CONFIGDIR.get(),this);
        bus.addListener(this::keys);
        bus.addListener(this::payloads);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e)->voice.tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Post e)->voice.drawHud(e.getGuiGraphics(),e.getPartialTick()));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e)->voice.disconnect(e.getConnection()));
        NeoForge.EVENT_BUS.addListener((GameShuttingDownEvent e)->voice.close());
    }
    private void keys(RegisterKeyMappingsEvent e){
        var category=new KeyMapping.Category(IslandVoice.categoryId());
        e.registerCategory(category);
        voice.bindKeys(category,e::register);
    }
    private void payloads(RegisterPayloadHandlersEvent e){
        // Optional is essential for connections to a non-NeoForge Paper server.
        e.registrar("1").optional().playBidirectional(Payload.TYPE,Payload.CODEC,
            (packet,ctx)->{},(packet,ctx)->voice.receive(ctx.connection(),packet));
    }
    @Override public boolean available(Connection c){
        return NetworkRegistry.hasChannel(c,ConnectionProtocol.PLAY,Payload.TYPE.id());
    }
    @Override public void send(Connection c,Payload msg){ClientPacketDistributor.sendToServer(msg);}
}
