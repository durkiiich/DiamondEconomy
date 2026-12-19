package ru.multitool.deco;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

/** Канал телефона: клиент шлёт действия, сервер отвечает состоянием приложения. */
final class PhoneNet {

    private PhoneNet() {
    }

    static void register() {
        PayloadTypeRegistry.playC2S().register(PhoneActionPayload.TYPE, PhoneActionPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(PhoneStatePayload.TYPE, PhoneStatePayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(PhoneActionPayload.TYPE, (payload, context) ->
                context.server().execute(() -> EconomyMod.getInstance().phoneService()
                        .handle(context.player(), payload.action(), payload.arg())));
    }
}
