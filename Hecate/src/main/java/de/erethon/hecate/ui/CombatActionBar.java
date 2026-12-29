package de.erethon.hecate.ui;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import io.papermc.paper.adventure.PaperAdventure;
import net.kyori.adventure.text.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

/** Keeps the action bar for the combat HUD: while connected, messages from anyone else never reach the client. */
@ChannelHandler.Sharable // Netty otherwise refuses it from the second time on
public final class CombatActionBar extends ChannelOutboundHandlerAdapter {

    private static final String NAME = "hecate_action_bar";
    /** The handler of a QuestsXL dialogue. It draws in the action bar and keeps everyone else out itself. */
    private static final String DIALOGUE = "qxl_dialogue";

    private final ServerPlayer handle;
    private volatile boolean shared;
    private volatile ClientboundSetActionBarTextPacket own;

    public CombatActionBar(Player player) {
        handle = ((CraftPlayer) player).getHandle();
    }

    public void connect() {
        Channel channel = handle.connection.connection.channel;
        channel.eventLoop().execute(() -> {
            ChannelPipeline pipeline = channel.pipeline();
            if (pipeline.get("packet_handler") == null) return;
            if (pipeline.get(NAME) != null) pipeline.remove(NAME);
            pipeline.addBefore("packet_handler", NAME, this);
        });
    }

    public void disconnect() {
        Channel channel = handle.connection.connection.channel;
        channel.eventLoop().execute(() -> {
            if (channel.pipeline().get(NAME) == this) channel.pipeline().remove(this);
        });
    }

    /** Lets others use the action bar, for as long as the HUD is hidden. */
    public void setShared(boolean shared) {
        this.shared = shared;
    }

    public void send(Component line) {
        ClientboundSetActionBarTextPacket packet = new ClientboundSetActionBarTextPacket(PaperAdventure.asVanilla(line));
        own = packet;
        handle.connection.send(packet);
    }

    @Override
    public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
        boolean foreign = message instanceof ClientboundSetActionBarTextPacket && message != own
                || message instanceof ClientboundSystemChatPacket system && system.overlay();
        // Spectators are watching a cutscene, which has its subtitles there
        if (foreign && !shared && !handle.isSpectator() && context.pipeline().get(DIALOGUE) == null) {
            promise.trySuccess();
            return;
        }
        super.write(context, message, promise);
    }
}
