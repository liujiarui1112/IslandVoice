package cn.xianjian.islandvoice;

import cn.xianjian.islandvoice.IslandVoice.Payload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.Channel;
import net.minecraftforge.network.ChannelBuilder;

@Mod("islandvoice")
public final class ForgeClient {
    public ForgeClient(){
        if(FMLEnvironment.dist.isClient())new Client();
    }
    static final class Client implements IslandVoice.Transport {
        private static IslandVoice voice;
        private final Channel<CustomPacketPayload> channel;
        Client(){
            voice=new IslandVoice(FMLPaths.CONFIGDIR.get(),this);
            channel=ChannelBuilder.named(Identifier.parse("islandvoice:transport")).optional()
                .payloadChannel().play().bidirectional()
                .add(Payload.TYPE,Payload.CODEC,(packet,ctx)->{
                    ctx.setPacketHandled(true);
                    if(ctx.isClientSide())ctx.enqueueWork(()->voice.receive(ctx.getConnection(),packet));
                }).build();
            RegisterKeyMappingsEvent.BUS.addListener(e->
                voice.bindKeys(KeyMapping.Category.register(IslandVoice.categoryId()),e::register));
            TickEvent.ClientTickEvent.Post.BUS.addListener(e->voice.tick(Minecraft.getInstance()));
            AddGuiOverlayLayersEvent.BUS.addListener(e->e.getLayeredDraw().add(IslandVoice.overlayId(),voice::drawHud));
            ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(e->voice.disconnect(e.getConnection()));
            GameShuttingDownEvent.BUS.addListener(e->voice.close());
        }
        @Override public boolean available(Connection c){return channel.isRemotePresent(c);}
        @Override public void send(Connection c,Payload msg){channel.send(msg,c);}
    }
}
