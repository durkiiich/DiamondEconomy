package ru.multitool.deco;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.multitool.deco.phone.PhoneItem;
import ru.multitool.deco.phone.PhoneLock;
import ru.multitool.deco.phone.TextureStore;

/** Точка входа Fabric-мода DiamondEconomy: экономика и телефон вместо команд. */
public final class EconomyMod implements ModInitializer {

    public static final String MOD_ID = "diamondeconomy";
    public static final String SELFTEST_PROPERTY = "diamondeconomy.selftest";
    public static final Logger LOG = LoggerFactory.getLogger("DiamondEconomy");
    public static final com.google.gson.Gson GSON = new com.google.gson.GsonBuilder().create();

    public static Item PHONE;

    private static EconomyMod instance;

    private Settings settings;
    private Store store;
    private PriceBook prices;
    private TextureStore textures;
    private PhoneLock phoneLock;
    private Contracts contracts;
    private Court court;
    private Taxes taxes;
    private Ranks ranks;
    private PhoneGuard guard;
    private PhoneService phoneService;
    private MinecraftServer server;
    private int tick;

    public static EconomyMod getInstance() {
        return instance;
    }

    @Override
    public void onInitialize() {
        instance = this;

        PhoneNet.register();


        Identifier phoneId = Identifier.fromNamespaceAndPath(MOD_ID, "phone");
        ResourceKey<Item> phoneKey = ResourceKey.create(Registries.ITEM, phoneId);
        PHONE = Registry.register(BuiltInRegistries.ITEM, phoneId,
                new PhoneItem(new Item.Properties().setId(phoneKey)));

        settings = Settings.load();
        store = new Store();
        prices = new PriceBook();
        textures = new TextureStore();
        phoneLock = new PhoneLock(textures);
        contracts = new Contracts();
        court = new Court();
        taxes = new Taxes();
        ranks = new Ranks();
        guard = new PhoneGuard(this);
        phoneService = new PhoneService(this);

        guard.register();


        ServerLifecycleEvents.SERVER_STARTING.register(started -> server = started);
        ServerLifecycleEvents.SERVER_STARTED.register(started -> {
            if (Boolean.getBoolean(SELFTEST_PROPERTY)) {
                SelfTest.run(started);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
            store.save();
            textures.save();
            contracts.save();
            court.save();
            taxes.save();
            ranks.save();
            server = null;
        });
        ServerTickEvents.END_SERVER_TICK.register(this::tick);

        LOG.info("DiamondEconomy (Fabric) готов: {} цен", prices.catalog().size());
    }

    private void tick(MinecraftServer running) {
        if (++tick % 1200 != 0) return;
        store.flushIfDirty();
        contracts.tick();
        court.tick();
        taxes.tick();
    }

    /** Админ = оператор сервера (уровень 2 и выше). */
    public static boolean isAdmin(net.minecraft.server.level.ServerPlayer player) {
        var srv = EconomyMod.getInstance().server();
        return srv != null && srv.getPlayerList().isOp(new net.minecraft.server.players.NameAndId(player.getGameProfile()));
    }

    public Settings settings() {
        return settings;
    }

    public Store store() {
        return store;
    }

    public PriceBook prices() {
        return prices;
    }

    public TextureStore textures() {
        return textures;
    }

    public PhoneLock phoneLock() {
        return phoneLock;
    }

    public Contracts contracts() {
        return contracts;
    }

    public Court court() {
        return court;
    }

    public Taxes taxes() {
        return taxes;
    }

    public Ranks ranks() {
        return ranks;
    }

    public PhoneService phoneService() {
        return phoneService;
    }

    public PhoneGuard guard() {
        return guard;
    }

    public MinecraftServer server() {
        return server;
    }
}
