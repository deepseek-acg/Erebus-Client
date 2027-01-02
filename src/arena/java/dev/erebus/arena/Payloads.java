package dev.erebus.arena;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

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

    /**
     * To both clients: a blast has just hit a player. It is sent before the blocks it breaks, so a client that gets it
     * still sees the world as it was.
     *
     * @param anchor an anchor's, else a crystal's
     * @param center where it went off
     * @param victim the player's name
     * @param own    the victim set it off
     * @param feet   the victim's feet on the server
     * @param raw    the damage before difficulty and armor
     * @param lost   the health and absorption it really took
     * @param fresh  it came outside the victim's hurt time, so all of it counted
     * @param deadly it popped or killed, so {@code lost} is only what was left to lose
     */
    public record Blast(int match, boolean anchor, Vec3 center, String victim, boolean own, Vec3 feet, float raw,
                        float lost, boolean fresh, boolean deadly) implements CustomPacketPayload {
        public static final Type<Blast> TYPE = named("blast");
        static final StreamCodec<RegistryFriendlyByteBuf, Blast> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Blast::match, ByteBufCodecs.BOOL, Blast::anchor,
                Vec3.STREAM_CODEC, Blast::center, ByteBufCodecs.STRING_UTF8, Blast::victim,
                ByteBufCodecs.BOOL, Blast::own, Vec3.STREAM_CODEC, Blast::feet,
                ByteBufCodecs.FLOAT, Blast::raw, ByteBufCodecs.FLOAT, Blast::lost, ByteBufCodecs.BOOL, Blast::fresh,
                ByteBufCodecs.BOOL, Blast::deadly, Blast::new);

        @Override
        public Type<Blast> type() {
            return TYPE;
        }
    }

    /**
     * To the server, on the tick a pearl is clicked: what for, and where it is to land. Only the server knows for sure
     * whether it left and where it came down.
     */
    public record Pearl(int match, String why, Vec3 spot) implements CustomPacketPayload {
        public static final Type<Pearl> TYPE = named("pearl");
        static final StreamCodec<RegistryFriendlyByteBuf, Pearl> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Pearl::match, ByteBufCodecs.STRING_UTF8, Pearl::why,
                Vec3.STREAM_CODEC, Pearl::spot, Pearl::new);

        @Override
        public Type<Pearl> type() {
            return TYPE;
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> named(String name) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("erebus-arena", name));
    }

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(MatchStart.TYPE, MatchStart.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MatchStop.TYPE, MatchStop.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Blast.TYPE, Blast.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Report.TYPE, Report.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Pearl.TYPE, Pearl.CODEC);
    }
}
