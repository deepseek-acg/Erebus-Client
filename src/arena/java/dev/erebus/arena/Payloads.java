package dev.erebus.arena;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What the arena's server and clients tell each other. Both sides call {@link #register()} first. */
public final class Payloads {
    private Payloads() {
    }

    /**
     * To a client: fight now.
     *
     * @param fighter the fighter this client plays
     * @param foe     the other player's name
     */
    public record MatchStart(int match, String fighter, String foe) implements CustomPacketPayload {
        public static final Type<MatchStart> TYPE = named("start");
        static final StreamCodec<RegistryFriendlyByteBuf, MatchStart> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, MatchStart::match, ByteBufCodecs.STRING_UTF8, MatchStart::fighter,
                ByteBufCodecs.STRING_UTF8, MatchStart::foe, MatchStart::new);

        @Override
        public Type<MatchStart> type() {
            return TYPE;
        }
    }

    /** To a client: the match is over, let go of everything. */
    public record MatchStop(int match) implements CustomPacketPayload {
        public static final Type<MatchStop> TYPE = named("stop");
        static final StreamCodec<RegistryFriendlyByteBuf, MatchStop> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, MatchStop::match, MatchStop::new);

        @Override
        public Type<MatchStop> type() {
            return TYPE;
        }
    }

    /** To the server: how the client ran in that match, in frames per second. */
    public record Report(int match, int fps, int minFps) implements CustomPacketPayload {
        public static final Type<Report> TYPE = named("report");
        static final StreamCodec<RegistryFriendlyByteBuf, Report> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Report::match, ByteBufCodecs.VAR_INT, Report::fps,
                ByteBufCodecs.VAR_INT, Report::minFps, Report::new);

        @Override
        public Type<Report> type() {
            return TYPE;
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> named(String name) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("erebus-arena", name));
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(MatchStart.TYPE, MatchStart.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MatchStop.TYPE, MatchStop.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Report.TYPE, Report.CODEC);
    }
}
