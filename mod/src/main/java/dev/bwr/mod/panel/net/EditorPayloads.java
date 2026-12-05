package dev.bwr.mod.panel.net;

import dev.bwr.mod.BwrMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * The packets of the annunciator panel editor (the zoomed view). The bind and the settings edits of the editor are the ordinary
 * {@link PanelPayloads.Bind} and {@link PanelPayloads.Configure}, so the same server rules apply to them; only the click, the
 * request for the machine lists and the removal of a machine from a panel's list are new. Every client-to-server payload is
 * re-validated by {@link dev.bwr.mod.panel.PanelEditorOps}.
 */
public final class EditorPayloads {
    private EditorPayloads() {
    }

    /** Longest name and signal text of one entry (the same limits as the binding screen). */
    private static final int MAX_LABEL = PanelPayloads.MAX_LABEL;
    private static final int MAX_KEY = PanelPayloads.MAX_KEY;

    // ---- client to server

    /**
     * A plain click on cell {@code (cx, cy)} of an annunciator panel block with the Networking Wrench or the Panel Wrench. The server
     * decides what the click is: it opens the editor, or adds the machine selected on the wrench to the panel's list.
     */
    public record Click(BlockPos pos, int cx, int cy) implements CustomPacketPayload {
        public static final Type<Click> TYPE = new Type<>(BwrMod.id("editor_click"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Click> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Click::pos,
                ByteBufCodecs.VAR_INT, Click::cx,
                ByteBufCodecs.VAR_INT, Click::cy,
                Click::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The open editor asks for the output signals of every machine on the panel's list. */
    public record Request(BlockPos panel) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(BwrMod.id("editor_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Request::panel,
                Request::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The editor was closed. */
    public record Close() implements CustomPacketPayload {
        public static final Type<Close> TYPE = new Type<>(BwrMod.id("editor_close"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Close> STREAM_CODEC = StreamCodec.unit(new Close());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Take a machine off a panel's list (the Networking screen's Remove, or the editor's for a machine that is gone). */
    public record Remove(BlockPos panel, BlockPos machine) implements CustomPacketPayload {
        public static final Type<Remove> TYPE = new Type<>(BwrMod.id("editor_remove"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Remove> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Remove::panel,
                BlockPos.STREAM_CODEC, Remove::machine,
                Remove::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    // ---- server to client

    /** Open the editor on the panel block at {@code pos} (the server has checked the tool, reach and permission). */
    public record Open(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Open> TYPE = new Type<>(BwrMod.id("editor_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Open::pos,
                Open::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** The machine could be read. */
    public static final int STATUS_OK = 0;
    /** The machine is gone: its block is loaded and no longer reports signals. Shown pink. */
    public static final int STATUS_MISSING = 1;
    /** The machine's chunk is not loaded. */
    public static final int STATUS_UNLOADED = 2;
    /** The machine is farther from the panel than the networking range. */
    public static final int STATUS_OUT_OF_RANGE = 3;
    /** The player may not use the machine. */
    public static final int STATUS_NOT_PERMITTED = 4;

    /**
     * The output signals of one machine on a panel's list. One payload per machine, each with at most
     * {@link PanelPayloads#MAX_LISTED} signals (the binding screen's cap), so a long list of machines is never cut short and no
     * single packet grows with the number of machines.
     */
    public record Machine(BlockPos panel, BlockPos machine, int status, String name, List<PanelPayloads.SignalEntry> signals)
            implements CustomPacketPayload {
        public static final Type<Machine> TYPE = new Type<>(BwrMod.id("editor_machine"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Machine> STREAM_CODEC = StreamCodec.of(
                (buf, data) -> {
                    buf.writeBlockPos(data.panel);
                    buf.writeBlockPos(data.machine);
                    buf.writeVarInt(data.status);
                    buf.writeUtf(data.name, MAX_LABEL);
                    buf.writeVarInt(data.signals.size());
                    for (PanelPayloads.SignalEntry entry : data.signals) {
                        buf.writeUtf(entry.key(), MAX_KEY);
                        buf.writeUtf(entry.label(), MAX_LABEL);
                        buf.writeUtf(entry.unit(), MAX_KEY);
                        buf.writeVarInt(entry.quantity());
                    }
                },
                buf -> {
                    BlockPos panel = buf.readBlockPos();
                    BlockPos machine = buf.readBlockPos();
                    int status = buf.readVarInt();
                    String name = buf.readUtf(MAX_LABEL);
                    int count = buf.readVarInt();
                    if (count < 0 || count > PanelPayloads.MAX_LISTED) {
                        throw new io.netty.handler.codec.DecoderException("editor signal list too large: " + count);
                    }
                    List<PanelPayloads.SignalEntry> signals = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        signals.add(new PanelPayloads.SignalEntry(buf.readUtf(MAX_KEY), buf.readUtf(MAX_LABEL), buf.readUtf(MAX_KEY),
                                buf.readVarInt()));
                    }
                    return new Machine(panel, machine, status, name, signals);
                });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
