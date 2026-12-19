package ru.multitool.deco;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import ru.multitool.deco.phone.PhoneLock;

/** Выдача и защита телефона: 9-й слот хотбара, нельзя выбросить, передать или потерять. */
public final class PhoneGuard {

    private final EconomyMod mod;
    private int tick;

    PhoneGuard(EconomyMod mod) {
        this.mod = mod;
    }

    void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> mod.phoneLock().ensure(handler.getPlayer())));

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                mod.phoneLock().cleanup(newPlayer));

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer player) mod.phoneLock().strip(player);
            return true;
        });

        ServerTickEvents.END_SERVER_TICK.register(this::onTick);
    }

    private void onTick(MinecraftServer server) {
        if (++tick % 10 != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator()) continue;
            mod.phoneLock().ensure(player);
        }
    }

    void cleanOnline(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            mod.phoneLock().cleanup(player);
            mod.phoneLock().ensure(player);
        }
    }

    static String name(GameProfile profile) {
        return profile.name() == null || profile.name().isBlank() ? "игрок" : profile.name();
    }
}
