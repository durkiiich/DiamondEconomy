package ru.multitool.deco.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** Клиентская часть телефона: принимает состояние приложения и открывает экран. */
public final class PhoneClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(
                ru.multitool.deco.PhoneStatePayload.TYPE,
                (payload, context) -> context.client().execute(() ->
                        PhoneScreen.accept(payload.app(), payload.json())));
    }
}
