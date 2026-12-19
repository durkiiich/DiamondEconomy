package ru.multitool.deco;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Состояние приложения телефона: сервер присылает JSON, клиент рисует свой экран. */
public record PhoneStatePayload(String app, String json) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PhoneStatePayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(EconomyMod.MOD_ID, "phone_state"));

    public static final StreamCodec<ByteBuf, PhoneStatePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, PhoneStatePayload::app,
            ByteBufCodecs.STRING_UTF8, PhoneStatePayload::json,
            PhoneStatePayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
