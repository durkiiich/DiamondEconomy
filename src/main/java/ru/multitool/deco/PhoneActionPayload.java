package ru.multitool.deco;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Действие внутри приложения: какое приложение, что нажали и с каким аргументом. */
public record PhoneActionPayload(String app, String action, String arg) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PhoneActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(EconomyMod.MOD_ID, "phone_action"));

    public static final StreamCodec<ByteBuf, PhoneActionPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, PhoneActionPayload::app,
            ByteBufCodecs.STRING_UTF8, PhoneActionPayload::action,
            ByteBufCodecs.STRING_UTF8, PhoneActionPayload::arg,
            PhoneActionPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
