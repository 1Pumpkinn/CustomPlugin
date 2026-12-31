package net.rose.customplugin.feature.settings;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Rewrites what one client is told about anonymous players. The server keeps their real profile. */
final class AnonPacketHandler extends ChannelOutboundHandlerAdapter {

    private final AnonMode anonMode;

    private final UUID viewer;

    AnonPacketHandler(AnonMode anonMode, UUID viewer) {
        this.anonMode = anonMode;
        this.viewer = viewer;
    }

    @Override
    public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
        super.write(context, rewrite(message), promise);
    }

    @SuppressWarnings("unchecked")
    private Object rewrite(Object message) {
        if (message instanceof ClientboundPlayerInfoUpdatePacket info) return rewrite(info);
        if (message instanceof ClientboundBundlePacket bundle) {
            List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
            for (Packet<? super ClientGamePacketListener> packet : bundle.subPackets()) {
                packets.add((Packet<? super ClientGamePacketListener>) rewrite(packet));
            }
            return new ClientboundBundlePacket(packets);
        }
        return message;
    }

    private ClientboundPlayerInfoUpdatePacket rewrite(ClientboundPlayerInfoUpdatePacket packet) {
        if (packet.entries().stream().noneMatch(entry -> anonMode.isAnon(entry.profileId()))) return packet;
        List<ClientboundPlayerInfoUpdatePacket.Entry> entries = new ArrayList<>();
        for (ClientboundPlayerInfoUpdatePacket.Entry entry : packet.entries()) {
            if (!anonMode.isAnon(entry.profileId())) {
                entries.add(entry);
                continue;
            }
            boolean revealed = anonMode.revealsTo(viewer, entry.profileId());
            // Staff keep the real profile (name and skin); only their tab list name gets the icon.
            GameProfile profile = revealed || entry.profile() == null ? entry.profile() : fakeProfile(entry.profile());
            Component listName = revealed ? anonMode.revealedListName(entry.profileId()) : anonMode.listName();
            entries.add(new ClientboundPlayerInfoUpdatePacket.Entry(entry.profileId(), profile, entry.listed(),
                    entry.latency(), entry.gameMode(), listName, entry.showHat(), entry.listOrder(), entry.chatSession()));
        }
        return new ClientboundPlayerInfoUpdatePacket(packet.actions(), entries);
    }

    private GameProfile fakeProfile(GameProfile real) {
        String value = anonMode.skinValue();
        String signature = anonMode.skinSignature();
        ImmutableMultimap<String, Property> properties = value.isBlank() || signature.isBlank()
                ? ImmutableMultimap.of()
                : ImmutableMultimap.of("textures", new Property("textures", value, signature));
        return new GameProfile(real.id(), AnonMode.NAME, new PropertyMap(properties));
    }
}
