package cn.xianjian.islandvoice;

import cn.xianjian.islandvoice.IslandVoice.Payload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.Connection;

/** Fabric only. Do not resolve either FML distribution on this path. */
public final class FabricClient implements ClientModInitializer, IslandVoice.Transport {
    private static IslandVoice voice;
    @Override public void onInitializeClient(){
        voice=new IslandVoice(FabricLoader.getInstance().getConfigDir(),this);
        voice.bindKeys(KeyMapping.Category.register(IslandVoice.categoryId()),KeyMappingHelper::registerKeyMapping);
        PayloadTypeRegistry.clientboundPlay().register(Payload.TYPE,Payload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payload.TYPE,Payload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Payload.TYPE,(msg,ctx)->{
            if(ctx.client().player==ctx.player())voice.receive(ctx.player().connection.getConnection(),msg);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener,mc)->voice.disconnect(listener.getConnection()));
        ClientTickEvents.END_CLIENT_TICK.register(voice::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc->voice.close());
        HudElementRegistry.addLast(IslandVoice.overlayId(),voice::drawHud);
    }
    @Override public boolean available(Connection c){return ClientPlayNetworking.canSend(Payload.TYPE);}
    @Override public void send(Connection c,Payload msg){ClientPlayNetworking.send(msg);}
}
