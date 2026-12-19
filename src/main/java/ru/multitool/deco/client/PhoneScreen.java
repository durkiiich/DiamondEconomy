package ru.multitool.deco.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import ru.multitool.deco.PhoneActionPayload;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Телефон: жидкостное стекло, отдельные приложения и живые переходы. */
public final class PhoneScreen extends Screen {

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static PhoneScreen open;

    private static final int WALL_W = 560;
    private static final int WALL_H = 1210;
    private static final java.util.Map<String, Boolean> PRESENT = new java.util.HashMap<>();

    private static Identifier textureId(String path) {
        return Identifier.fromNamespaceAndPath("diamondeconomy", "textures/" + path);
    }

    private static boolean present(String path) {
        Boolean cached = PRESENT.get(path);
        if (cached != null) return cached;
        boolean ok;
        try {
            ok = !Minecraft.getInstance().getResourceManager().getResourceStack(textureId(path)).isEmpty();
        } catch (RuntimeException e) {
            ok = false;
        }
        PRESENT.put(path, ok);
        return ok;
    }

    private static void texture(GuiGraphics g, String path, int texW, int texH, int x, int y, int w, int h,
                                float u0, float v0, float u1, float v1) {
        int sx = Math.round(u0 * texW);
        int sy = Math.round(v0 * texH);
        int sw = Math.round((u1 - u0) * texW);
        int sh = Math.round((v1 - v0) * texH);
        if (sw <= 0 || sh <= 0 || w <= 0 || h <= 0) return;
        g.blit(RenderPipelines.GUI_TEXTURED, textureId(path), x, y, sx, sy, w, h, sw, sh, texW, texH, -1);
    }

    private static void cover(GuiGraphics g, String path, int texW, int texH, int x, int y, int w, int h) {
        float srcAspect = (float) texW / texH;
        float dstAspect = (float) w / h;
        float u0 = 0F;
        float v0 = 0F;
        float u1 = 1F;
        float v1 = 1F;
        if (dstAspect > srcAspect) {
            float keep = srcAspect / dstAspect;
            v0 = (1F - keep) / 2F;
            v1 = 1F - v0;
        } else {
            float keep = dstAspect / srcAspect;
            u0 = (1F - keep) / 2F;
            u1 = 1F - u0;
        }
        texture(g, path, texW, texH, x, y, w, h, u0, v0, u1, v1);
    }

    private static void icon(GuiGraphics g, String app, int x, int y, int size) {
        texture(g, "gui/apps/" + app + ".png", 128, 128, x, y, size, size, 0F, 0F, 1F, 1F);
    }

    private final List<Hot> hots = new ArrayList<>();
    private final List<Hot> keys = new ArrayList<>();
    private final java.util.Map<String, Float> hover = new java.util.HashMap<>();

    private String app = "home";
    private JsonObject data = new JsonObject();
    private JsonObject previous;
    private long navAt;
    private int navDir = 1;
    private final long born = System.currentTimeMillis();
    private double scroll;
    private double scrollTarget;
    private String amount = "";
    private boolean keypad;
    private boolean contractSheet;
    private String pendingAction = "";
    private EditBox search;
    private String toast = "";
    private long toastAt;

    private static boolean vpnOn;
    private static boolean vpnConnecting;
    private static long vpnAt;

    private static boolean flappyPlaying;
    private static boolean flappyDead;
    private static float flappyY = -1F;
    private static float flappyVel;
    private static long flappyTick;
    private static int flappyScore;
    private static int flappyBest;
    private static float flappySpawn;
    private static final List<float[]> FLAPPY_PIPES = new ArrayList<>();

    private static long faceAt;
    private static boolean faceDone;

    private boolean watching;
    private int videoIndex;
    private long watchAt;

    private static long vpnUntil;
    private EditBox msgBox;

    private boolean calling;
    private long callAt;
    private String callName = "";
    private boolean muted;
    private String chatPeer = "";
    private boolean tgSheet;
    private long spinAt;

    private record Hot(String action, String arg, int x1, int y1, int x2, int y2) {
    }

    private PhoneScreen() {
        super(Component.literal("\u260E"));
    }

    public static void accept(String app, String json) {
        JsonObject parsed;
        try {
            parsed = JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException wrong) {
            return;
        }
        if (parsed.has("vpnUntil")) vpnUntil = parsed.get("vpnUntil").getAsLong();
        var minecraft = net.minecraft.client.Minecraft.getInstance();
        if (open == null || minecraft.screen != open) {
            PhoneScreen screen = new PhoneScreen();
            screen.app = app;
            screen.data = parsed;
            minecraft.setScreen(screen);
            open = screen;
            return;
        }
        open.update(app, parsed);
    }

    private void update(String next, JsonObject json) {
        if (!next.equals(app)) {
            previous = data;
            navDir = "home".equals(next) ? -1 : 1;
            navAt = System.currentTimeMillis();
            scroll = 0;
            scrollTarget = 0;
            keypad = false;
            amount = "";
            pendingAction = "";
        }
        app = next;
        data = json;
        if (json.has("vpnUntil")) vpnUntil = json.get("vpnUntil").getAsLong();
        if (json.has("until")) vpnUntil = json.get("until").getAsLong();
        String text = str("toast", "");
        if (!text.isEmpty()) {
            toast = text;
            toastAt = System.currentTimeMillis();
        }
    }

    // ---------------------------------------------------------------- геометрия

    private int ph() {
        return Math.min(420, this.height - 16);
    }

    private int pw() {
        return Math.round(ph() * 0.50F);
    }

    private int px() {
        return (this.width - pw()) / 2;
    }

    private int py() {
        return (this.height - ph()) / 2;
    }

    private String str(String key, String fallback) {
        return data.has(key) && !data.get(key).isJsonNull() ? data.get(key).getAsString() : fallback;
    }

    private double num(String key, double fallback) {
        return data.has(key) ? data.get(key).getAsDouble() : fallback;
    }

    private JsonArray arr(String key) {
        return data.has(key) && data.get(key).isJsonArray() ? data.getAsJsonArray(key) : new JsonArray();
    }

    private String appName() {
        return str("title", "Телефон");
    }

    private static int legacyColor(String code) {
        if (code == null || code.length() < 2) return 0xFFFFFFFF;
        return switch (code.charAt(1)) {
            case '0' -> 0xFF000000;
            case '1' -> 0xFF0000AA;
            case '2' -> 0xFF00AA00;
            case '3' -> 0xFF00AAAA;
            case '4' -> 0xFFAA0000;
            case '5' -> 0xFFAA00AA;
            case '6' -> 0xFFFFAA00;
            case '7' -> 0xFFAAAAAA;
            case '8' -> 0xFF555555;
            case '9' -> 0xFF5555FF;
            case 'a' -> 0xFF55FF55;
            case 'b' -> 0xFF55FFFF;
            case 'c' -> 0xFFFF5555;
            case 'd' -> 0xFFFF55FF;
            case 'e' -> 0xFFFFFF55;
            default -> 0xFFFFFFFF;
        };
    }

    private static int color(String hex, int fallback) {
        try {
            return 0xFF000000 | Integer.parseInt(hex.replace("#", ""), 16);
        } catch (RuntimeException wrong) {
            return fallback;
        }
    }

    private static int mix(int from, int to, float t) {
        t = Math.max(0F, Math.min(1F, t));
        int a = (int) (((from >>> 24) & 0xFF) + (((to >>> 24) & 0xFF) - ((from >>> 24) & 0xFF)) * t);
        int r = (int) (((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int g = (int) (((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int b = (int) ((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static void round(GuiGraphics g, int x, int y, int w, int h, int r, int fill) {
        if (w <= 0 || h <= 0) return;
        r = Math.max(0, Math.min(r, Math.min(w, h) / 2));
        g.fill(x + r, y, x + w - r, y + h, fill);
        g.fill(x, y + r, x + r, y + h - r, fill);
        g.fill(x + w - r, y + r, x + w, y + h - r, fill);
        for (int i = 0; i < r; i++) {
            int inset = r - (int) Math.sqrt(Math.max(0, r * r - (r - i - 0.5) * (r - i - 0.5)));
            g.fill(x + inset, y + i, x + w - inset, y + i + 1, fill);
            g.fill(x + inset, y + h - i - 1, x + w - inset, y + h - i, fill);
        }
    }

    private static void stroke(GuiGraphics g, int x, int y, int w, int h, int r, int color) {
        g.fill(x + r, y, x + w - r, y + 1, color);
        g.fill(x + r, y + h - 1, x + w - r, y + h, color);
        g.fill(x, y + r, x + 1, y + h - r, color);
        g.fill(x + w - 1, y + r, x + w, y + h - r, color);
        for (int i = 0; i < r; i++) {
            int inset = r - (int) Math.sqrt(Math.max(0, r * r - (r - i - 0.5) * (r - i - 0.5)));
            g.fill(x + inset, y + i, x + inset + 1, y + i + 1, color);
            g.fill(x + w - inset - 1, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - i - 1, x + inset + 1, y + h - i, color);
            g.fill(x + w - inset - 1, y + h - i - 1, x + w - inset, y + h - i, color);
        }
    }

    private void panel(GuiGraphics g, int x, int y, int w, int h, int r, float hoverLift) {
        int lift = (int) (hoverLift * 12F);
        round(g, x, y, w, h, r, ((22 + lift) << 24) | 0xFFFFFF);
        round(g, x + 1, y + 1, w - 2, Math.max(2, h / 3), r, 0x10FFFFFF);
        stroke(g, x, y, w, h, r, 0x22FFFFFF | ((int) (hoverLift * 40F) << 24));
    }

    private float hoverOf(String id, boolean over) {
        float current = hover.getOrDefault(id, 0F);
        current += ((over ? 1F : 0F) - current) * 0.25F;
        hover.put(id, current);
        return current;
    }

    private static float ease(float t) {
        t = Math.max(0F, Math.min(1F, t));
        return 1F - (float) Math.pow(1F - t, 3);
    }

    private static String fit(net.minecraft.client.gui.Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) return text;
        String cut = text;
        while (cut.length() > 1 && font.width(cut + "\u2026") > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "\u2026";
    }

    private static boolean inside(int mx, int my, int x1, int y1, int x2, int y2) {
        return mx >= x1 && mx < x2 && my >= y1 && my < y2;
    }

    private void act(String action, String arg) {
        ClientPlayNetworking.send(new PhoneActionPayload(app, action, arg == null ? "" : arg));
    }

    @Override
    protected void init() {
        super.init();
        search = new EditBox(this.font, 0, 0, 100, 12, Component.literal("Поиск"));
        search.setBordered(false);
        search.setMaxLength(28);
        search.setValue(str("query", ""));
        msgBox = new EditBox(this.font, 0, 0, 100, 10, Component.literal("Сообщение"));
        msgBox.setBordered(false);
        msgBox.setMaxLength(120);
    }

    // ---------------------------------------------------------------- каркас

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = System.currentTimeMillis();
        g.fill(0, 0, this.width, this.height, 0x90000000);

        int px = px();
        int py = py();
        int pw = pw();
        int ph = ph();
        float openP = ease((now - born) / 260F);

        g.pose().pushMatrix();
        g.pose().translate(px + pw / 2F, py + ph / 2F);
        g.pose().scale(0.94F + 0.06F * openP, 0.94F + 0.06F * openP);
        g.pose().translate(-(px + pw / 2F), -(py + ph / 2F));

        round(g, px - 2, py - 2, pw + 4, ph + 4, 22, 0x88000000);
        round(g, px, py, pw, ph, 20, 0xFF101218);
        round(g, px + 1, py + 1, pw - 2, 16, 18, 0x22FFFFFF);

        int sx = px + 5;
        int sy = py + 5;
        int sw = pw - 10;
        int sh = ph - 10;
        round(g, sx, sy, sw, sh, 15, 0xFF05060A);

        int wx = sx + 1;
        int wy = sy + 1;
        int ww = sw - 2;
        int wh = sh - 2;
        wallpaper(g, wx, wy, ww, wh);
        island(g, wx, wy, ww);

        hots.clear();
        keys.clear();
        nav(g, wx, wy, ww, wh, mouseX, mouseY, now);

        status(g, sx, sy, sw);
        toast(g, wx, wy, ww, now);

        int padW = Math.min(48, ww / 3);
        round(g, wx + (ww - padW) / 2, wy + wh - 6, padW, 3, 2, 0x77FFFFFF);

        g.pose().popMatrix();
    }

    private void wallpaper(GuiGraphics g, int wx, int wy, int ww, int wh) {
        if (present("gui/wallpaper.png")) {
            cover(g, "gui/wallpaper.png", WALL_W, WALL_H, wx, wy, ww, wh);
            for (int i = 0; i < wh; i++) {
                float t = (float) i / Math.max(1, wh - 1);
                int alpha = (int) (0x38 + 0x30 * t);
                g.fill(wx, wy + i, wx + ww, wy + i + 1, alpha << 24);
            }
            return;
        }
        String accent = str("accent", "#5B8CFF");
        int tint = color(accent, 0xFF5B8CFF);
        int top = mix(0xFF0D1526, tint, 0.10F);
        int mid = mix(0xFF111A31, tint, 0.16F);
        int bottom = 0xFF070B14;
        for (int i = 0; i < wh; i++) {
            float t = (float) i / Math.max(1, wh - 1);
            int line = t < 0.55F ? mix(top, mid, t / 0.55F) : mix(mid, bottom, (t - 0.55F) / 0.45F);
            g.fill(wx, wy + i, wx + ww, wy + i + 1, line);
        }
        g.fill(wx, wy, wx + ww, wy + 1, 0x12FFFFFF);
    }

    private static void roundGradient(GuiGraphics g, int x, int y, int w, int h, int r, int top, int bottom) {
        for (int i = 0; i < h; i++) {
            int inset = 0;
            if (i < r) {
                double dy = r - i - 0.5;
                inset = r - (int) Math.sqrt(Math.max(0, (double) r * r - dy * dy));
            } else if (i >= h - r) {
                double dy = i - (h - r) + 0.5;
                inset = r - (int) Math.sqrt(Math.max(0, (double) r * r - dy * dy));
            }
            float t = (float) i / Math.max(1, h - 1);
            g.fill(x + inset, y + i, x + w - inset, y + i + 1, mix(top, bottom, t));
        }
    }

    private static int lighten(int color, float amount) {
        return mix(color, 0xFFFFFFFF, amount);
    }

    private static int darken(int color, float amount) {
        return mix(color, 0xFF000000, amount);
    }

    private static void island(GuiGraphics g, int wx, int wy, int ww) {
        int w = Math.max(34, ww / 5);
        round(g, wx + (ww - w) / 2, wy + 6, w, 8, 4, 0xFF0A0B10);
        g.fill(wx + (ww - w) / 2 + 4, wy + 8, wx + (ww - w) / 2 + 6, wy + 10, 0x33FFFFFF);
    }

    private void status(GuiGraphics g, int sx, int sy, int sw) {
        g.drawString(this.font, LocalTime.now().format(CLOCK), sx + 10, sy + 6, 0xFFF4F7FC, false);
        int bx = sx + sw - 18;
        int by = sy + 6;
        round(g, bx, by, 12, 7, 2, 0x55FFFFFF);
        g.fill(bx + 2, by + 2, bx + 9, by + 5, 0xFF7DE38D);
        g.fill(bx + 12, by + 2, bx + 13, by + 5, 0x66FFFFFF);
    }

    private void toast(GuiGraphics g, int wx, int wy, int ww, long now) {
        if (toast.isEmpty() || now - toastAt > 3200) return;
        int w = Math.min(ww - 24, this.font.width(toast) + 20);
        int x = wx + (ww - w) / 2;
        round(g, x, wy + 22, w, 18, 9, 0xCC1E2430);
        stroke(g, x, wy + 22, w, 18, 9, 0x33FFFFFF);
        g.drawString(this.font, fit(this.font, toast, w - 12), x + 6, wy + 27, 0xFFEDF2FA, false);
    }

    private void nav(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY, long now) {
        float p = ease((now - navAt) / 240F);
        int offset = 0;
        if (p < 1F) offset = (int) ((1F - p) * navDir * ww * 0.22F);

        g.pose().pushMatrix();
        g.pose().translate(offset, 0F);
        switch (app) {
            case "wallet" -> wallet(g, wx, wy, ww, wh, mouseX, mouseY);
            case "bank" -> bank(g, wx, wy, ww, wh, mouseX, mouseY);
            case "transfer", "transfer.send" -> transfer(g, wx, wy, ww, wh, mouseX, mouseY);
            case "market" -> market(g, wx, wy, ww, wh, mouseX, mouseY);
            case "buyer" -> buyer(g, wx, wy, ww, wh, mouseX, mouseY);
            case "casino" -> casino(g, wx, wy, ww, wh, mouseX, mouseY);
            case "contracts" -> contracts(g, wx, wy, ww, wh, mouseX, mouseY);
            case "court" -> court(g, wx, wy, ww, wh, mouseX, mouseY);
            case "taxes" -> taxes(g, wx, wy, ww, wh, mouseX, mouseY);
            case "ranks" -> ranks(g, wx, wy, ww, wh, mouseX, mouseY);
            case "look" -> look(g, wx, wy, ww, wh, mouseX, mouseY);
            case "flappy" -> flappy(g, wx, wy, ww, wh, mouseX, mouseY);
            case "vpn" -> vpn(g, wx, wy, ww, wh, mouseX, mouseY);
            case "faceid" -> faceid(g, wx, wy, ww, wh, mouseX, mouseY);
            case "youtube" -> youtube(g, wx, wy, ww, wh, mouseX, mouseY);
            case "telegram" -> telegram(g, wx, wy, ww, wh, mouseX, mouseY);
            case "facetime" -> facetime(g, wx, wy, ww, wh, mouseX, mouseY);
            case "admin" -> admin(g, wx, wy, ww, wh, mouseX, mouseY);
            case "gos" -> gosuslugi(g, wx, wy, ww, wh, mouseX, mouseY);
            default -> home(g, wx, wy, ww, wh, mouseX, mouseY);
        }
        g.pose().popMatrix();
    }

    private void header(GuiGraphics g, int wx, int wy, int ww) {
        boolean home = "home".equals(app);
        if (!home) {
            boolean over = hoverOf("back", false) > 0;
            g.drawString(this.font, "\u2039", wx + 12, wy + 24, 0xFFE7EDF7, false);
            hots.add(new Hot("back", "", wx + 6, wy + 14, wx + 22, wy + 38));
            String iconId = app.startsWith("transfer") ? "transfer" : app;
            if (present("gui/apps/" + iconId + ".png")) icon(g, iconId, wx + 26, wy + 18, 14);
        }
        String title = fit(this.font, home ? str("name", "Телефон") : appName(), ww - 80);
        int x = home ? wx + 16 : wx + (ww - this.font.width(title)) / 2;
        g.drawString(this.font, title, x, home ? wy + 26 : wy + 26, 0xFFF4F7FC, false);
    }

    // -------------------------------------------------------------------- дом

    private void home(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        String name = fit(this.font, str("name", "Телефон"), ww - 90);
        g.drawString(this.font, name, wx + 16, wy + 28, 0xFFF2F6FC, false);
        g.drawString(this.font, "\u25C6 " + str("balance", "0.00"), wx + 16, wy + 42, 0xFF9FB6CE, false);

        JsonArray apps = arr("apps");
        int cols = 4;
        int pad = 14;
        int gap = 6;
        int cellW = (ww - pad * 2 - gap * (cols - 1)) / cols;
        int cellH = 56;
        int startY = wy + 64;
        int icon = Math.min(36, cellW - 6);

        for (int i = 0; i < apps.size(); i++) {
            JsonObject app = apps.get(i).getAsJsonObject();
            int col = i % cols;
            int row = i / cols;
            int cx = wx + pad + col * (cellW + gap);
            int cy = startY + row * cellH;
            if (cy + cellH > wy + wh - 10) break;
            String id = app.get("id").getAsString();
            int accent = color(app.has("accent") ? app.get("accent").getAsString() : "#5B8CFF", 0xFF5B8CFF);
            int ix = cx + (cellW - icon) / 2;
            boolean over = inside(mouseX, mouseY, ix, cy, ix + icon, cy + icon + 10);
            float lift = hoverOf(id, over);

            round(g, ix, cy + 2, icon, icon, 10, 0x50000000);
            String glyphId = app.has("icon") ? app.get("icon").getAsString() : id;
            if (present("gui/apps/" + glyphId + ".png")) {
                int grow = (int) (lift * 2F);
                icon(g, glyphId, ix - grow, cy - grow, icon + grow * 2);
            } else {
                roundGradient(g, ix, cy, icon, icon, 10,
                        lighten(accent, 0.18F + lift * 0.10F), darken(accent, 0.30F));
                round(g, ix + 3, cy + 3, icon - 6, Math.max(1, icon / 3), 8, 0x1AFFFFFF);
                stroke(g, ix, cy, icon, icon, 10, 0x30FFFFFF);
                glyph(g, glyphId, ix + icon / 2, cy + icon / 2, 0xFFFFFFFF);
            }
            if ("youtube".equals(glyphId) && !vpnActive()) {
                int lx = ix + icon - 14;
                int ly = cy + icon - 7;
                round(g, lx - 2, ly - 1, 14, 13, 4, 0xDD0B0F16);
                lock(g, lx - 1, ly, 0xFFE7EDF7);
            }

            String label = fit(this.font, app.has("name") ? app.get("name").getAsString() : id, cellW);
            g.drawString(this.font, label, cx + (cellW - this.font.width(label)) / 2, cy + icon + 6,
                    over ? 0xFFFFFFFF : 0xFFD6E1EF, false);
            hots.add(new Hot("open", id, ix, cy, ix + icon, cy + icon + 10));
        }

    }
    private static void glyph(GuiGraphics g, String icon, int cx, int cy, int color) {
        switch (icon) {
            case "wallet" -> {
                stroke(g, cx - 9, cy - 6, 18, 12, 4, color);
                g.fill(cx + 2, cy - 2, cx + 6, cy + 1, color);
            }
            case "market" -> {
                stroke(g, cx - 8, cy - 4, 16, 12, 3, color);
                stroke(g, cx - 4, cy - 9, 8, 5, 2, color);
            }
            case "buyer" -> {
                stroke(g, cx - 8, cy - 7, 12, 12, 3, color);
                g.fill(cx + 3, cy - 3, cx + 8, cy - 1, color);
                g.fill(cx + 6, cy - 1, cx + 8, cy + 1, color);
            }
            case "transfer" -> {
                g.fill(cx - 8, cy - 4, cx + 6, cy - 2, color);
                g.fill(cx + 4, cy - 7, cx + 7, cy + 1, color);
                g.fill(cx - 6, cy + 2, cx + 8, cy + 4, color);
                g.fill(cx - 7, cy - 2, cx - 4, cy + 6, color);
            }
            case "contracts" -> {
                stroke(g, cx - 6, cy - 8, 12, 16, 3, color);
                g.fill(cx - 3, cy - 4, cx + 3, cy - 3, color);
                g.fill(cx - 3, cy, cx + 3, cy + 1, color);
                g.fill(cx - 3, cy + 4, cx + 1, cy + 5, color);
            }
            case "court" -> {
                g.fill(cx - 7, cy - 6, cx + 7, cy - 5, color);
                g.fill(cx - 1, cy - 6, cx + 1, cy + 5, color);
                g.fill(cx - 5, cy + 5, cx + 5, cy + 6, color);
                stroke(g, cx - 8, cy - 2, 4, 4, 2, color);
                stroke(g, cx + 3, cy - 2, 4, 4, 2, color);
            }
            case "taxes" -> {
                stroke(g, cx - 7, cy - 7, 5, 5, 2, color);
                stroke(g, cx + 1, cy + 1, 5, 5, 2, color);
                g.fill(cx - 3, cy - 2, cx + 1, cy, color);
                g.fill(cx - 1, cy - 1, cx + 1, cy + 1, color);
            }
            case "ranks" -> {
                g.fill(cx - 6, cy - 1, cx + 6, cy + 1, color);
                g.fill(cx - 1, cy - 7, cx + 1, cy + 5, color);
                g.fill(cx - 5, cy - 5, cx - 3, cy - 3, color);
                g.fill(cx + 3, cy - 5, cx + 5, cy - 3, color);
                g.fill(cx - 5, cy + 3, cx - 3, cy + 5, color);
                g.fill(cx + 3, cy + 3, cx + 5, cy + 5, color);
            }
            case "casino" -> {
                stroke(g, cx - 6, cy - 6, 12, 12, 3, color);
                g.fill(cx - 3, cy - 3, cx - 1, cy - 1, color);
                g.fill(cx + 1, cy + 1, cx + 3, cy + 3, color);
            }
            case "flappy" -> {
                g.fill(cx - 6, cy - 4, cx + 3, cy + 4, color);
                g.fill(cx + 2, cy - 2, cx + 7, cy + 2, color);
                g.fill(cx - 3, cy + 4, cx + 1, cy + 6, color);
            }
            case "vpn" -> {
                g.fill(cx - 6, cy - 7, cx + 6, cy - 6, color);
                g.fill(cx - 7, cy - 6, cx - 6, cy + 2, color);
                g.fill(cx + 6, cy - 6, cx + 7, cy + 2, color);
                g.fill(cx - 5, cy + 2, cx - 3, cy + 4, color);
                g.fill(cx + 3, cy + 2, cx + 5, cy + 4, color);
                g.fill(cx - 3, cy + 4, cx - 1, cy + 6, color);
                g.fill(cx + 1, cy + 4, cx + 3, cy + 6, color);
                g.fill(cx - 1, cy + 6, cx + 1, cy + 8, color);
            }
            case "faceid" -> {
                stroke(g, cx - 8, cy - 8, 16, 16, 4, color);
                g.fill(cx - 4, cy - 3, cx - 2, cy - 1, color);
                g.fill(cx + 2, cy - 3, cx + 4, cy - 1, color);
                g.fill(cx - 3, cy + 3, cx + 3, cy + 4, color);
            }
            case "youtube" -> {
                stroke(g, cx - 8, cy - 6, 16, 12, 4, color);
                g.fill(cx - 2, cy - 3, cx, cy + 3, color);
                g.fill(cx, cy - 2, cx + 2, cy + 2, color);
            }
            case "telegram" -> {
                g.fill(cx - 8, cy - 1, cx + 6, cy + 2, color);
                g.fill(cx + 2, cy - 4, cx + 8, cy - 1, color);
                g.fill(cx + 2, cy + 1, cx + 8, cy + 4, color);
                g.fill(cx - 8, cy + 1, cx - 4, cy + 4, color);
            }
            case "facetime" -> {
                stroke(g, cx - 8, cy - 5, 11, 10, 3, color);
                g.fill(cx + 4, cy - 2, cx + 8, cy - 6, color);
                g.fill(cx + 4, cy + 6, cx + 8, cy + 2, color);
                g.fill(cx + 5, cy - 2, cx + 7, cy + 2, color);
            }
            case "gos" -> {
                stroke(g, cx - 6, cy - 8, 12, 16, 3, color);
                g.fill(cx - 3, cy - 4, cx + 3, cy - 3, color);
                g.fill(cx - 3, cy - 1, cx + 3, cy, color);
                g.fill(cx - 3, cy + 2, cx + 1, cy + 3, color);
                g.fill(cx - 2, cy + 5, cx + 2, cy + 6, color);
            }
            default -> {
                stroke(g, cx - 7, cy - 5, 14, 10, 5, color);
                g.fill(cx - 2, cy - 2, cx + 2, cy + 2, color);
            }
        }
    }
    // ----------------------------------------------------------------- кошелёк

    private void wallet(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;

        int cardY = wy + 46;
        roundGradient(g, wx + pad, cardY, cw, 82, 14, 0xFF3A6BD6, 0xFF1A2C5C);
        round(g, wx + pad + cw - 58, cardY - 12, 58, 58, 29, 0x10FFFFFF);
        g.drawString(this.font, "\u0410\u043b\u043c\u0430\u0437 \u0411\u0430\u043d\u043a", wx + pad + 10, cardY + 8,
                0xCCEAF1FA, false);
        big(g, str("balance", "0.00"), wx + pad + 9, cardY + 24, 0xFFFFFFFF);
        g.drawString(this.font, "\u2666", wx + pad + cw - 16, cardY + 46, 0x99FFFFFF, false);
        g.drawString(this.font, "\u2022\u2022\u2022\u2022 7712", wx + pad + 10, cardY + 64, 0x99DCE7F4, false);
        String brand = "MULTITOOL";
        g.drawString(this.font, brand, wx + pad + cw - 10 - this.font.width(brand), cardY + 64, 0x88FFFFFF, false);

        int qy = cardY + 92;
        String[] labels = {"\u041f\u043e\u043f\u043e\u043b\u043d\u0438\u0442\u044c", "\u0412\u044b\u0432\u0435\u0441\u0442\u0438", "\u041f\u0435\u0440\u0435\u0432\u043e\u0434"};
        String[] actions = {"bank", "bank", "open"};
        String[] args = {"deposit", "withdraw", "transfer"};
        String[] accents = {"#34D399", "#5B8CFF", "#A78BFA"};
        int cell = cw / 3;
        for (int i = 0; i < 3; i++) {
            int cx = wx + pad + cell * i + cell / 2;
            boolean over = inside(mouseX, mouseY, cx - 17, qy, cx + 17, qy + 34);
            float lift = hoverOf("wq" + i, over);
            int accent = color(accents[i], 0xFF5B8CFF);
            round(g, cx - 17, qy, 34, 34, 17, ((int) (30 + lift * 30) << 24) | (accent & 0xFFFFFF));
            int ink = 0xFFFFFFFF;
            if (i == 0) {
                g.fill(cx - 6, qy + 16, cx + 6, qy + 18, ink);
                g.fill(cx - 1, qy + 11, cx + 1, qy + 23, ink);
            } else if (i == 1) {
                g.fill(cx - 6, qy + 16, cx + 6, qy + 18, ink);
            } else {
                glyph(g, "transfer", cx, qy + 17, ink);
            }
            String label = labels[i];
            g.drawString(this.font, label, cx - this.font.width(label) / 2, qy + 38, 0xFFCFDCEA, false);
            hots.add(new Hot(actions[i], args[i], cx - cell / 2, qy - 4, cx + cell / 2, qy + 50));
        }

        int infoY = qy + 58;
        panel(g, wx + pad, infoY, cw, 34, 10, 0F);
        g.drawString(this.font, "\u0410\u043b\u043c\u0430\u0437\u043e\u0432 \u0432 \u0438\u043d\u0432\u0435\u043d\u0442\u0430\u0440\u0435", wx + pad + 10, infoY + 8, 0xFFA9BCCE, false);
        String have = String.valueOf((int) num("have", 0));
        g.drawString(this.font, have, wx + pad + cw - 10 - this.font.width(have), infoY + 11, 0xFFF1F6FC, false);

        panel(g, wx + pad, infoY + 40, cw, 34, 10, 0F);
        g.drawString(this.font, "\u041a\u0443\u0440\u0441", wx + pad + 10, infoY + 48, 0xFFA9BCCE, false);
        String rate = "1 \u2666 = 1.00";
        g.drawString(this.font, rate, wx + pad + cw - 10 - this.font.width(rate), infoY + 51, 0xFFB7E8C9, false);

        String note = "\u0412\u0441\u0435 \u043e\u043f\u0435\u0440\u0430\u0446\u0438\u0438 \u0432\u0438\u0434\u043d\u044b \u0432 \u00ab\u041a\u0430\u0441\u0441\u0435\u00bb";
        g.drawString(this.font, fit(this.font, note, cw), wx + pad, infoY + 82, 0xFF7E93A8, false);
    }

    private void big(GuiGraphics g, String text, int x, int y, int color) {
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().scale(2.1F, 2.1F);
        g.drawString(this.font, text, 0, 0, color, false);
        g.pose().popMatrix();
    }

    private void card(GuiGraphics g, int x, int y, int w, int h, String title, String subtitle,
                      String action, String arg, int mouseX, int mouseY, String accentHex) {
        boolean over = inside(mouseX, mouseY, x, y, x + w, y + h);
        float lift = hoverOf(action + arg, over);
        panel(g, x, y, w, h, 12, lift);
        int accent = color(accentHex, 0xFF5B8CFF);
        round(g, x + 8, y + 10, 26, 26, 8, (0x40 << 24) | (accent & 0xFFFFFF));
        g.drawString(this.font, title, x + 44, y + 12, 0xFFF1F6FC, false);
        g.drawString(this.font, fit(this.font, subtitle, w - 58), x + 44, y + 25, 0xFFB6C6D8, false);
        hots.add(new Hot(action, arg, x, y, x + w, y + h));
    }

    // ----------------------------------------------------------------- касса

    private void bank(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        boolean deposit = "deposit".equals(str("mode", "deposit"));
        segmented(g, wx + pad, wy + 44, cw, deposit, mouseX, mouseY,
                "\u041f\u043e\u043f\u043e\u043b\u043d\u0438\u0442\u044c", "\u0412\u044b\u0432\u0435\u0441\u0442\u0438");

        round(g, wx + pad, wy + 80, cw, 66, 14, 0x16FFFFFF);
        stroke(g, wx + pad, wy + 80, cw, 66, 14, 0x22FFFFFF);
        String caption = deposit ? "\u0410\u043b\u043c\u0430\u0437\u043e\u0432 \u0432 \u0438\u043d\u0432\u0435\u043d\u0442\u0430\u0440\u0435"
                : "\u0414\u043e\u0441\u0442\u0443\u043f\u043d\u043e \u043d\u0430 \u0441\u0447\u0451\u0442\u0435";
        g.drawString(this.font, caption, wx + pad + 12, wy + 90, 0xFFA9BCCE, false);
        big(g, deposit ? String.valueOf((int) num("have", 0)) : str("balance", "0.00"), wx + pad + 11, wy + 102,
                0xFFF7FAFF);
        g.drawString(this.font, "\u2666", wx + pad + cw - 18, wy + 112, 0x66FFFFFF, false);

        g.drawString(this.font, "\u0411\u044b\u0441\u0442\u0440\u0430\u044f \u0441\u0443\u043c\u043c\u0430", wx + pad, wy + 158,
                0xFFA9BCCE, false);
        int[] presets = {1, 5, 10, 32, 64};
        int chipW = (cw - 4 * 6) / 5;
        for (int i = 0; i < presets.length; i++) {
            int x = wx + pad + i * (chipW + 6);
            String id = "chip" + presets[i];
            boolean over = inside(mouseX, mouseY, x, wy + 172, x + chipW, wy + 194);
            float lift = hoverOf(id, over);
            round(g, x, wy + 172, chipW, 22, 8, ((int) (24 + lift * 30) << 24) | 0xFFFFFF);
            String label = presets[i] + " \u2666";
            g.drawString(this.font, label, x + (chipW - this.font.width(label)) / 2, wy + 179, 0xFFEAF1FA, false);
            hots.add(new Hot("bank.do", String.valueOf(presets[i]), x, wy + 172, x + chipW, wy + 194));
        }

        String course = deposit ? "1 \u2666 = 1.00 \u043d\u0430 \u0441\u0447\u0451\u0442\u0435" : "1.00 = 1 \u2666 \u0432 \u0438\u043d\u0432\u0435\u043d\u0442\u0430\u0440\u044c";
        g.drawString(this.font, fit(this.font, course, cw), wx + pad, wy + 206, 0xFF7E93A8, false);

        keypadButton(g, wx, wy, ww, wh, deposit ? "\u041f\u043e\u043f\u043e\u043b\u043d\u0438\u0442\u044c" : "\u0412\u044b\u0432\u0435\u0441\u0442\u0438",
                mouseX, mouseY);
        if (keypad) {
            keypad(g, wx, wy, ww, wh, mouseX, mouseY, value -> act("bank.do", value));
        }
    }

    private void segmented(GuiGraphics g, int x, int y, int w, boolean firstActive, int mouseX, int mouseY,
                           String first, String second) {
        round(g, x, y, w, 26, 9, 0x1CFFFFFF);
        int half = w / 2;
        int activeX = firstActive ? x : x + half;
        round(g, activeX + 2, y + 2, half - 4, 22, 7, 0x40FFFFFF);
        int c1 = firstActive ? 0xFFFFFFFF : 0xFFA9BCCE;
        int c2 = firstActive ? 0xFFA9BCCE : 0xFFFFFFFF;
        g.drawString(this.font, first, x + (half - this.font.width(first)) / 2, y + 9, c1, false);
        g.drawString(this.font, second, x + half + (half - this.font.width(second)) / 2, y + 9, c2, false);
        hots.add(new Hot("bank", "deposit", x, y, x + half, y + 26));
        hots.add(new Hot("bank", "withdraw", x + half, y, x + w, y + 26));
    }

    private void keypadButton(GuiGraphics g, int wx, int wy, int ww, int wh, String label,
                              int mouseX, int mouseY) {
        int pad = 14;
        int y = wy + wh - 52;
        boolean over = inside(mouseX, mouseY, wx + pad, y, wx + ww - pad, y + 26);
        float lift = hoverOf("kpbtn", over);
        round(g, wx + pad, y, ww - pad * 2, 26, 10,
                ((int) (40 + lift * 40) << 24) | 0xEAF2FF);
        g.drawString(this.font, label, wx + (ww - this.font.width(label)) / 2, y + 9, 0xFF0C1420, false);
        hots.add(new Hot("keypad", "", wx + pad, y, wx + ww - pad, y + 26));
    }

    // ------------------------------------------------------------- клавиатура

    private void keypad(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY,
                        java.util.function.Consumer<String> done) {
        int pad = 12;
        int sheetH = 194;
        int sheetY = wy + wh - sheetH - 8;
        round(g, wx + 6, sheetY, ww - 12, sheetH, 16, 0xE61A2029);
        stroke(g, wx + 6, sheetY, ww - 12, sheetH, 16, 0x30FFFFFF);

        String shown = amount.isEmpty() ? "0" : amount;
        big(g, fit(this.font, shown, ww - 40), wx + 16, sheetY + 12, 0xFFF7FAFF);
        String hint = switch (app) {
            case "telegram" -> "\u0421\u043a\u043e\u043b\u044c\u043a\u043e \u0437\u0432\u0451\u0437\u0434";
            case "casino" -> "\u0421\u0442\u0430\u0432\u043a\u0430 \u0432 \u0430\u043b\u043c\u0430\u0437\u0430\u0445";
            default -> "\u0421\u0443\u043c\u043c\u0430 \u0432 \u0430\u043b\u043c\u0430\u0437\u0430\u0445";
        };
        g.drawString(this.font, hint, wx + 16, sheetY + 36, 0xFFA9BCCE, false);

        String[] labels = {"1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "\u232B"};
        int cols = 3;
        int gap = 5;
        int bw = (ww - 24 - 16 - gap * (cols - 1)) / cols;
        int bh = 22;
        int startX = wx + 14;
        int startY = sheetY + 50;

        for (int i = 0; i < labels.length; i++) {
            String label = labels[i];
            int col = i % cols;
            int row = i / cols;
            int x = startX + col * (bw + gap);
            int y = startY + row * (bh + gap);
            boolean over = inside(mouseX, mouseY, x, y, x + bw, y + bh);
            float lift = hoverOf("k" + label, over);
            round(g, x, y, bw, bh, 7, ((int) (18 + lift * 30) << 24) | 0xFFFFFF);
            g.drawString(this.font, label, x + (bw - this.font.width(label)) / 2, y + 7, 0xFFF3F6FB, false);
            keys.add(new Hot(label, "", x, y, x + bw, y + bh));
        }

        int doneY = startY + 4 * (bh + gap) + 2;
        int doneW = ww - 12 - 16;
        boolean over = inside(mouseX, mouseY, startX, doneY, startX + doneW, doneY + 22);
        float lift = hoverOf("done", over);
        round(g, startX, doneY, doneW, 22, 8, ((int) (90 + lift * 60) << 24) | 0x8CE3A8);
        String label = "Готово";
        g.drawString(this.font, label, startX + (doneW - this.font.width(label)) / 2, doneY + 7, 0xFF0B2016, false);
        keys.add(new Hot("done", "", startX, doneY, startX + doneW, doneY + 22));
    }

    private void pressKey(String action) {
        if ("done".equals(action)) {
            if (!amount.isEmpty() && !pendingAction.isEmpty()) {
                act(pendingAction, amount);
                if ("contract.send".equals(pendingAction)) contractSheet = false;
                pendingAction = "";
                keypad = false;
                amount = "";
            }
            return;
        }
        if ("\u232B".equals(action)) {
            amount = amount.isEmpty() ? "" : amount.substring(0, amount.length() - 1);
            return;
        }
        if (".".equals(action)) {
            if (amount.contains(".")) return;
            amount = amount.isEmpty() ? "0." : amount + ".";
            return;
        }
        if (amount.length() >= 10) return;
        amount = "0".equals(amount) ? action : amount + action;
    }

    // ------------------------------------------------------------------ перевод

    private void transfer(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        boolean send = "send".equals(str("step", "pick"));
        if (!send) {
            g.drawString(this.font, "\u041a\u043e\u043c\u0443 \u043f\u0435\u0440\u0435\u0432\u0435\u0441\u0442\u0438", wx + pad, wy + 44, 0xFFA9BCCE, false);
            JsonArray players = arr("players");
            int y = wy + 58;
            int bottom = wy + wh - 12;
            for (int i = 0; i < players.size(); i++) {
                if (y + 44 > bottom) break;
                JsonObject row = players.get(i).getAsJsonObject();
                String name = row.get("name").getAsString();
                String id = row.get("id").getAsString();
                boolean over = inside(mouseX, mouseY, wx + pad, y, wx + cw, y + 42);
                float lift = hoverOf("p" + id, over);
                round(g, wx + pad, y, cw, 42, 11, ((int) (lift * 24) << 24) | 0xFFFFFF);
                avatar(g, wx + pad + 6, y + 7, 28, name, 0xFFA78BFA);
                g.drawString(this.font, fit(this.font, name, cw - 76), wx + pad + 42, y + 9, 0xFFF1F6FC, false);
                g.drawString(this.font, "\u0432 \u0441\u0435\u0442\u0438 \u00b7 \u043f\u0435\u0440\u0435\u0432\u043e\u0434", wx + pad + 42, y + 23,
                        0xFF8FA6BC, false);
                String chevron = "\u203a";
                g.drawString(this.font, chevron, wx + pad + cw - 14, y + 13, 0xFFB6C6D8, false);
                hots.add(new Hot("transfer.pick", id, wx + pad, y, wx + cw, y + 42));
                y += 46;
            }
            if (players.size() == 0) {
                String empty = "\u041d\u0435\u043a\u043e\u043c\u0443 \u043f\u0435\u0440\u0435\u0432\u0435\u0441\u0442\u0438";
                g.drawString(this.font, empty, wx + (ww - this.font.width(empty)) / 2, wy + wh / 2, 0xFF7E93A8, false);
            }
            return;
        }

        int cardY = wy + 48;
        round(g, wx + pad, cardY, cw, 96, 14, 0x16FFFFFF);
        stroke(g, wx + pad, cardY, cw, 96, 14, 0x22FFFFFF);
        String target = str("target", "\u2014");
        avatar(g, wx + (ww - 32) / 2, cardY + 12, 32, target, 0xFFA78BFA);
        String name = fit(this.font, target, cw - 20);
        g.drawString(this.font, name, wx + (ww - this.font.width(name)) / 2, cardY + 50, 0xFFF7FAFF, false);
        String sub = "\u041f\u0435\u0440\u0435\u0432\u043e\u0434 \u0430\u043b\u043c\u0430\u0437\u043e\u0432";
        g.drawString(this.font, sub, wx + (ww - this.font.width(sub)) / 2, cardY + 64, 0xFF8FA6BC, false);
        String balance = "\u041d\u0430 \u0441\u0447\u0451\u0442\u0435: " + str("balance", "0.00") + " \u2666";
        g.drawString(this.font, fit(this.font, balance, cw), wx + pad, cardY + 82, 0xFFB7E8C9, false);

        String hint = "\u041d\u0430\u0436\u043c\u0438 \u00ab\u041f\u0435\u0440\u0435\u0432\u0435\u0441\u0442\u0438\u00bb \u0438 \u0432\u0432\u0435\u0434\u0438 \u0441\u0443\u043c\u043c\u0443";
        g.drawString(this.font, fit(this.font, hint, cw), wx + pad, cardY + 104, 0xFF7E93A8, false);

        keypadButton(g, wx, wy, ww, wh, "\u041f\u0435\u0440\u0435\u0432\u0435\u0441\u0442\u0438", mouseX, mouseY);
        if (keypad) {
            keypad(g, wx, wy, ww, wh, mouseX, mouseY, value -> act("transfer.send", value));
        }
    }

    // ------------------------------------------------------------------- рынок

    private void market(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        int searchY = wy + 42;

        boolean overSearch = inside(mouseX, mouseY, wx + pad, searchY, wx + cw, searchY + 24);
        round(g, wx + pad, searchY, cw, 24, 12, overSearch ? 0x2AFFFFFF : 0x18FFFFFF);
        stroke(g, wx + pad, searchY, cw, 24, 12, 0x22FFFFFF);
        g.drawString(this.font, "\u2315", wx + pad + 8, searchY + 8, 0x99FFFFFF, false);
        search.setX(wx + pad + 22);
        search.setY(searchY + 8);
        search.setWidth(cw - 30);
        search.setHeight(10);
        search.render(g, mouseX, mouseY, 0F);
        if (search.getValue().isEmpty() && !search.isFocused()) {
            g.drawString(this.font, "\u0418\u0441\u043a\u0430\u0442\u044c \u0442\u043e\u0432\u0430\u0440", wx + pad + 24, searchY + 8,
                    0x66FFFFFF, false);
        }
        hots.add(new Hot("search", "", wx + pad, searchY, wx + cw, searchY + 24));

        JsonArray cats = arr("cats");
        int chipY = searchY + 30;
        int x = wx + pad;
        for (int i = 0; i < cats.size(); i++) {
            JsonObject cat = cats.get(i).getAsJsonObject();
            String id = cat.get("id").getAsString();
            String name = cat.get("name").getAsString();
            int chipW = this.font.width(name) + 16;
            if (x + chipW > wx + cw + 2) break;
            boolean active = id.equals(str("cat", "all"));
            round(g, x, chipY, chipW, 20, 10, active ? 0xFF34D399 : 0x18FFFFFF);
            g.drawString(this.font, name, x + 8, chipY + 6, active ? 0xFF06231A : 0xFFDCE7F4, false);
            hots.add(new Hot("market.cat", id, x, chipY, x + chipW, chipY + 20));
            x += chipW + 5;
        }

        int sortY = chipY + 26;
        String sort = str("sort", "name");
        String sortName = switch (sort) {
            case "cheap" -> "\u0434\u0435\u0448\u0435\u0432\u043b\u0435";
            case "pricey" -> "\u0434\u043e\u0440\u043e\u0436\u0435";
            default -> "\u043f\u043e \u0438\u043c\u0435\u043d\u0438";
        };
        String cycleTo = switch (sort) {
            case "cheap" -> "pricey";
            case "pricey" -> "name";
            default -> "cheap";
        };
        String sortLabel = "\u21c5 " + sortName;
        int sortW = this.font.width(sortLabel) + 14;
        boolean overSort = inside(mouseX, mouseY, wx + pad, sortY, wx + pad + sortW, sortY + 18);
        round(g, wx + pad, sortY, sortW, 18, 9, overSort ? 0x2EFFFFFF : 0x18FFFFFF);
        g.drawString(this.font, sortLabel, wx + pad + 7, sortY + 5, 0xFFDCE7F4, false);
        hots.add(new Hot("market.sort", cycleTo, wx + pad, sortY, wx + pad + sortW, sortY + 18));

        boolean stackMode = data.has("stackMode") && data.get("stackMode").getAsBoolean();
        int stX = wx + pad + sortW + 5;
        String stLabel = "\u00d764";
        int stW = this.font.width(stLabel) + 14;
        if (stX + stW <= wx + cw) {
            boolean overSt = inside(mouseX, mouseY, stX, sortY, stX + stW, sortY + 18);
            round(g, stX, sortY, stW, 18, 9, stackMode ? 0xFF34D399 : (overSt ? 0x2EFFFFFF : 0x18FFFFFF));
            g.drawString(this.font, stLabel, stX + 7, sortY + 5, stackMode ? 0xFF06231A : 0xFFDCE7F4, false);
            hots.add(new Hot("market.stack", "", stX, sortY, stX + stW, sortY + 18));
        }

        int listTop = sortY + 24;
        int listBottom = wy + wh - 26;
        JsonArray items = arr("items");
        int cardW = (cw - 6) / 2;
        int cardH = 88;
        int rowsCount = (items.size() + 1) / 2;
        int listHeight = rowsCount * (cardH + 6);
        int maxScroll = Math.max(0, listHeight - (listBottom - listTop));
        scrollTarget = Math.max(0, Math.min(scrollTarget, maxScroll));
        scroll += (scrollTarget - scroll) * 0.35;
        int offset = (int) Math.round(scroll);

        for (int i = 0; i < items.size(); i++) {
            int col = i % 2;
            int rowIndex = i / 2;
            int cx = wx + pad + col * (cardW + 6);
            int cy = listTop - offset + rowIndex * (cardH + 6);
            if (cy + cardH < listTop || cy > listBottom) continue;
            JsonObject item = items.get(i).getAsJsonObject();
            String key = item.get("key").getAsString();
            boolean hover = inside(mouseX, mouseY, cx, cy, cx + cardW, cy + cardH);
            float lift = hoverOf("i" + key, hover);

            round(g, cx, cy, cardW, cardH, 12, ((int) (16 + lift * 24) << 24) | 0xFFFFFF);
            stroke(g, cx, cy, cardW, cardH, 12, ((int) (16 + lift * 22) << 24) | 0xFFFFFF);
            int tile = cardW - 16;
            round(g, cx + 8, cy + 8, tile, 38, 9, 0x1F000000);
            drawItem(g, key, cx + 8 + (tile - 16) / 2, cy + 8 + 11);

            String name = fit(this.font, item.get("name").getAsString(), cardW - 14);
            g.drawString(this.font, name, cx + 7, cy + 51, 0xFFF1F6FC, false);
            String price = item.get("buy").getAsString() + " \u2666";
            g.drawString(this.font, price, cx + 7, cy + 63, 0xFFF7FAFF, false);
            String sell;
            if (stackMode && item.has("stackBuy")) {
                sell = "\u00d7" + item.get("stack").getAsInt() + " \u00b7 " + item.get("stackBuy").getAsString() + " \u2666";
            } else {
                sell = "\u0441\u0434\u0430\u0442\u044c " + item.get("sell").getAsString();
            }
            g.drawString(this.font, fit(this.font, sell, cardW - 14), cx + 7, cy + 75, 0xFF7FD3A2, false);

            hots.add(new Hot("market.buy", key, cx, cy, cx + cardW, cy + cardH));
        }

        int page = (int) num("page", 0);
        int pages = (int) num("pages", 1);
        String counter = "\u0441\u0442\u0440. " + (page + 1) + " \u0438\u0437 " + pages + " \u00b7 " + (int) num("total", 0) + " \u0442\u043e\u0432\u0430\u0440\u043e\u0432";
        g.drawString(this.font, counter, wx + pad, wy + wh - 18, 0xFF8FA6BC, false);
        if (page > 0) {
            round(g, wx + cw - 40, wy + wh - 22, 16, 16, 6, 0x1EFFFFFF);
            g.drawString(this.font, "\u2039", wx + cw - 33, wy + wh - 18, 0xFFE7EDF7, false);
            hots.add(new Hot("market.page", String.valueOf(page - 1), wx + cw - 40, wy + wh - 22, wx + cw - 24, wy + wh - 6));
        }
        if (page < pages - 1) {
            round(g, wx + cw - 20, wy + wh - 22, 16, 16, 6, 0x1EFFFFFF);
            g.drawString(this.font, "\u203a", wx + cw - 13, wy + wh - 18, 0xFFE7EDF7, false);
            hots.add(new Hot("market.page", String.valueOf(page + 1), wx + cw - 20, wy + wh - 22, wx + cw - 4, wy + wh - 6));
        }
    }

    private void drawItem(GuiGraphics g, String key, int x, int y) {
        Identifier id = Identifier.tryParse(key.contains(":") ? key : "minecraft:" + key);
        if (id == null) return;
        Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (item == null) return;
        g.renderItem(new ItemStack(item), x, y);
    }

    // ----------------------------------------------------------------- скупщик

    private void buyer(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        g.drawString(this.font, "\u0421\u043a\u0443\u043f\u0449\u0438\u043a", wx + pad, wy + 44, 0xFFF1F6FC, false);
        g.drawString(this.font, "\u041f\u043b\u0430\u0442\u0438\u0442 \u0441\u0440\u0430\u0437\u0443, \u0431\u0435\u0437 \u0442\u043e\u0440\u0433\u0430", wx + pad, wy + 56,
                0xFF8FA6BC, false);

        JsonArray items = arr("items");
        int y = wy + 74;
        int bottom = wy + wh - 14;
        if (items.size() == 0) {
            String empty = "\u041d\u0435\u0447\u0435\u0433\u043e \u043f\u0440\u043e\u0434\u0430\u0442\u044c";
            g.drawString(this.font, empty, wx + (ww - this.font.width(empty)) / 2, wy + wh / 2, 0xFF7E93A8, false);
            String sub = "\u0421\u043b\u043e\u0436\u0438 \u043f\u0440\u0435\u0434\u043c\u0435\u0442\u044b \u0432 \u0438\u043d\u0432\u0435\u043d\u0442\u0430\u0440\u044c";
            g.drawString(this.font, sub, wx + (ww - this.font.width(sub)) / 2, wy + wh / 2 + 14, 0xFF5F7488, false);
            return;
        }

        for (int i = 0; i < items.size(); i++) {
            if (y + 48 > bottom) break;
            JsonObject item = items.get(i).getAsJsonObject();
            String key = item.get("key").getAsString();
            boolean over = inside(mouseX, mouseY, wx + pad, y, wx + cw, y + 44);
            float lift = hoverOf("b" + item.get("slot").getAsInt(), over);
            round(g, wx + pad, y, cw, 44, 11, ((int) (16 + lift * 24) << 24) | 0xFFFFFF);
            round(g, wx + pad + 6, y + 6, 32, 32, 9, 0x1F000000);
            drawItem(g, key, wx + pad + 14, y + 14);
            String name = fit(this.font, item.get("name").getAsString(), cw - 110);
            g.drawString(this.font, name, wx + pad + 44, y + 9, 0xFFF1F6FC, false);
            String count = "\u00d7" + item.get("count").getAsInt();
            g.drawString(this.font, count, wx + pad + 44, y + 24, 0xFF8FA6BC, false);
            String price = item.get("sell").getAsString() + " \u2666";
            g.drawString(this.font, price, wx + ww - pad - 10 - this.font.width(price), y + 9, 0xFFB7E8C9, false);
            String pill = "\u041f\u0440\u043e\u0434\u0430\u0442\u044c";
            int pillW = this.font.width(pill) + 10;
            round(g, wx + ww - pad - pillW - 6, y + 24, pillW, 14, 7, 0x3322C55E);
            g.drawString(this.font, pill, wx + ww - pad - pillW - 1, y + 28, 0xFF9BE3B4, false);
            hots.add(new Hot("buyer.sell", item.get("slot").getAsString(), wx + pad, y, wx + cw, y + 44));
            y += 50;
        }
    }

    // ------------------------------------------------------------------ казино

    private void casino(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        long now = System.currentTimeMillis();
        boolean spinning = spinAt > 0L && now - spinAt < 900L;

        boolean overBet = inside(mouseX, mouseY, wx + pad, wy + 42, wx + cw, wy + 66);
        round(g, wx + pad, wy + 42, cw, 24, 10, overBet ? 0x22FFFFFF : 0x14FFFFFF);
        g.drawString(this.font, "\u0421\u0442\u0430\u0432\u043a\u0430", wx + pad + 10, wy + 50, 0xFFA9BCCE, false);
        String bet = str("bet", "1.00") + " \u2666";
        g.drawString(this.font, bet, wx + ww - pad - 10 - this.font.width(bet), wy + 50, 0xFFF7FAFF, false);
        hots.add(new Hot("keypad", "", wx + pad, wy + 42, wx + cw, wy + 66));

        int rey = wy + 76;
        round(g, wx + pad, rey, cw, 74, 14, 0x30170F2B);
        stroke(g, wx + pad, rey, cw, 74, 14, 0x22FFFFFF);
        int rw = 48;
        int gap = 7;
        int total = rw * 3 + gap * 2;
        int rx = wx + (ww - total) / 2;
        String[] symbols = {"7", "\u2666", "\u2605", "\u2660", "\u25CF"};
        boolean win = data.has("last") && data.getAsJsonObject("last").get("win").getAsBoolean();
        for (int i = 0; i < 3; i++) {
            int x = rx + i * (rw + gap);
            round(g, x, rey + 9, rw, 56, 10, 0xFF241738);
            stroke(g, x, rey + 9, rw, 56, 10, 0x33FFFFFF);
            String sym = spinning ? symbols[(int) ((now / 70 + i * 2) % symbols.length)]
                    : win ? "\u2605" : symbols[(i * 2) % symbols.length];
            int ink = "\u2605".equals(sym) ? 0xFFFBBF24 : "\u2666".equals(sym) ? 0xFFFF7A90 : 0xFFEAF1FA;
            big(g, sym, x + rw / 2 - 6, rey + 26, ink);
        }

        String odds = "\u0428\u0430\u043d\u0441 " + (int) num("chance", 48) + "%  \u00b7  \u0412\u044b\u043f\u043b\u0430\u0442\u0430 \u00d7" + num("payout", 1.9);
        g.drawString(this.font, odds, wx + pad, rey + 84, 0xFFA9BCCE, false);

        int btnY = wy + wh - 50;
        if (data.has("last")) {
            JsonObject last = data.getAsJsonObject("last");
            boolean lastWin = last.get("win").getAsBoolean();
            String text = lastWin ? "\u0412\u044b\u0438\u0433\u0440\u044b\u0448 " + last.get("payout").getAsString() + " \u2666"
                    : "\u041f\u0440\u043e\u0438\u0433\u0440\u044b\u0448 " + last.get("bet").getAsString() + " \u2666";
            round(g, wx + pad, btnY - 34, cw, 24, 10, lastWin ? 0x3322C55E : 0x33EF4444);
            g.drawString(this.font, text, wx + (ww - this.font.width(text)) / 2, btnY - 26,
                    lastWin ? 0xFFB7E8C9 : 0xFFFFC9C9, false);
        }

        boolean over = inside(mouseX, mouseY, wx + pad, btnY, wx + cw, btnY + 30);
        float lift = hoverOf("spin", over);
        roundGradient(g, wx + pad, btnY, cw, 30, 12, 0xFFF25C6E, 0xFFC0304A);
        round(g, wx + pad, btnY, cw, 30, 12, (int) (lift * 40) << 24 | 0xFFFFFF);
        String label = spinning ? "\u041a\u0440\u0443\u0442\u0438\u0442\u0441\u044f\u2026" : "\u041a\u0440\u0443\u0442\u0438\u0442\u044c";
        g.drawString(this.font, label, wx + (ww - this.font.width(label)) / 2, btnY + 11, 0xFFFFFFFF, false);
        hots.add(new Hot("casino.spin", "", wx + pad, btnY, wx + cw, btnY + 30));

        if (keypad) {
            keypad(g, wx, wy, ww, wh, mouseX, mouseY, value -> act("casino.bet", value));
        }
    }

    // ---------------------------------------------------------------- договоры

    private void contracts(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        JsonArray items = arr("items");
        g.drawString(this.font, "\u0414\u043e\u0433\u043e\u0432\u043e\u0440\u044b: " + items.size(), wx + pad, wy + 42, 0xFFA9BCCE, false);

        int y = wy + 56;
        int bottom = wy + wh - 42;
        if (items.size() == 0) {
            String empty = "\u0414\u043e\u0433\u043e\u0432\u043e\u0440\u043e\u0432 \u043f\u043e\u043a\u0430 \u043d\u0435\u0442";
            g.drawString(this.font, empty, wx + (ww - this.font.width(empty)) / 2, wy + wh / 2 - 10, 0xFF7E93A8, false);
        }
        for (int i = 0; i < items.size(); i++) {
            if (y + 58 > bottom) break;
            JsonObject c = items.get(i).getAsJsonObject();
            String status = c.get("status").getAsString();
            String partner = c.get("partner").getAsString();
            int id = c.get("id").getAsInt();

            round(g, wx + pad, y, cw, 54, 11, 0x16FFFFFF);
            stroke(g, wx + pad, y, cw, 54, 11, 0x18FFFFFF);
            avatar(g, wx + pad + 7, y + 9, 24, partner, 0xFFF472B6);
            String head = "\u2116" + id + " \u00b7 " + partner;
            g.drawString(this.font, fit(this.font, head, cw - 110), wx + pad + 38, y + 8, 0xFFF1F6FC, false);
            String amount = c.get("amount").getAsString() + " \u2666";
            g.drawString(this.font, amount, wx + pad + 38, y + 21, 0xFFF7FAFF, false);

            String statusText = c.get("statusText").getAsString();
            int pillW = Math.min(cw - 60, this.font.width(statusText) + 12);
            int pillColor = "closed".equals(status) ? 0x1EFFFFFF
                    : "active".equals(status) ? 0x3322C55E : 0x33FBBF24;
            int pillInk = "closed".equals(status) ? 0xFF9FB0C4
                    : "active".equals(status) ? 0xFFB7E8C9 : 0xFFF3D08B;
            round(g, wx + pad + 38, y + 34, pillW, 14, 7, pillColor);
            g.drawString(this.font, fit(this.font, statusText, pillW - 8), wx + pad + 42, y + 38, pillInk, false);

            String role = c.get("role").getAsString();
            int bx = wx + ww - pad - 60;
            if ("offered".equals(status) && "partner".equals(role)) {
                button(g, bx, y + 18, 28, 16, "\u0414\u0430", "contract.accept", String.valueOf(id),
                        mouseX, mouseY, "#22C55E");
                button(g, bx + 32, y + 18, 28, 16, "\u041d\u0435\u0442", "contract.deny", String.valueOf(id),
                        mouseX, mouseY, "#EF4444");
            } else if ("active".equals(status)) {
                button(g, bx, y + 18, 60, 16, "\u0418\u0441\u043f\u043e\u043b\u043d\u0435\u043d\u043e", "contract.confirm",
                        String.valueOf(id), mouseX, mouseY, "#22C55E");
            }
            y += 60;
        }

        int newY = wy + wh - 34;
        boolean over = inside(mouseX, mouseY, wx + pad, newY, wx + cw, newY + 26);
        float lift = hoverOf("newc", over);
        roundGradient(g, wx + pad, newY, cw, 26, 10, 0xFFF9A8D0, 0xFFE86AA8);
        round(g, wx + pad, newY, cw, 26, 10, (int) (lift * 30) << 24 | 0xFFFFFF);
        String label = "+ \u041d\u043e\u0432\u044b\u0439 \u0434\u043e\u0433\u043e\u0432\u043e\u0440";
        g.drawString(this.font, label, wx + (ww - this.font.width(label)) / 2, newY + 9, 0xFF2A1020, false);
        hots.add(new Hot("sheet", "contracts", wx + pad, newY, wx + cw, newY + 26));

        if (contractSheet) sheet(g, wx, wy, ww, wh, mouseX, mouseY);
    }

    private void button(GuiGraphics g, int x, int y, int w, int h, String label, String action, String arg,
                        int mouseX, int mouseY, String accentHex) {
        boolean over = inside(mouseX, mouseY, x, y, x + w, y + h);
        float lift = hoverOf(action + arg + label, over);
        int accent = color(accentHex, 0xFF5B8CFF);
        round(g, x, y, w, h, 6, ((int) (60 + lift * 60) << 24) | (accent & 0xFFFFFF));
        g.drawString(this.font, label, x + (w - this.font.width(label)) / 2, y + 4, 0xFFFFFFFF, false);
        hots.add(new Hot(action, arg, x, y, x + w, y + h));
    }

    private void sheet(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        int h = 150;
        int y = wy + wh - h - 8;
        round(g, wx + 6, y, ww - 12, h, 16, 0xF21A2029);
        stroke(g, wx + 6, y, ww - 12, h, 16, 0x33FFFFFF);
        g.drawString(this.font, "С кем договор", wx + 16, y + 10, 0xFFF1F6FC, false);
        JsonArray players = arr("players");
        int px = wx + 16;
        int py = y + 24;
        for (int i = 0; i < players.size(); i++) {
            JsonObject p = players.get(i).getAsJsonObject();
            String name = p.get("name").getAsString();
            int w = this.font.width(name) + 14;
            if (px + w > wx + ww - 16) {
                px = wx + 16;
                py += 22;
            }
            boolean selected = p.get("id").getAsString().equals(str("draft", ""));
            round(g, px, py, w, 18, 9, selected ? 0x55A78BFA : 0x1FFFFFFF);
            g.drawString(this.font, name, px + 7, py + 5, selected ? 0xFF10131A : 0xFFDCE7F4, false);
            hots.add(new Hot("contract.partner", p.get("id").getAsString(), px, py, px + w, py + 18));
            px += w + 5;
        }
        int confirmY = y + h - 30;
        button(g, wx + 16, confirmY, ww - 32, 22, "Сумма и отправить", "keypad.contract", "", mouseX, mouseY, "#F472B6");
    }

    // -------------------------------------------------------------------- суд

    private void court(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        boolean judge = data.has("judge") && data.get("judge").getAsBoolean();

        int hero = wy + 44;
        roundGradient(g, wx + pad, hero, cw, 58, 13, 0xFF3B2333, 0xFF241722);
        stroke(g, wx + pad, hero, cw, 58, 13, 0x22FFFFFF);
        glyph(g, "court", wx + pad + 18, hero + 28, 0xFFE9A2B0);
        g.drawString(this.font, "\u041a\u0430\u0437\u043d\u0430 \u0441\u0443\u0434\u0430", wx + pad + 34, hero + 11, 0xFFC2A6B4, false);
        big(g, str("treasury", "0.00"), wx + pad + 33, hero + 22, 0xFFF7EAEF);
        String role = judge ? "\u0441\u0443\u0434\u044c\u044f" : "\u0443\u0447\u0430\u0441\u0442\u043d\u0438\u043a";
        g.drawString(this.font, role, wx + pad + cw - 10 - this.font.width(role), hero + 11, 0xFF9C8290, false);

        JsonArray cases = arr("cases");
        g.drawString(this.font, "\u0414\u0435\u043b\u0430: " + cases.size(), wx + pad, hero + 70, 0xFFA9BCCE, false);
        if (cases.size() == 0) {
            String empty = "\u0414\u0435\u043b \u043d\u0435\u0442";
            g.drawString(this.font, empty, wx + (ww - this.font.width(empty)) / 2, hero + 96, 0xFF7E93A8, false);
            return;
        }

        int y = hero + 82;
        for (int i = 0; i < cases.size(); i++) {
            if (y + 56 > wy + wh - 12) break;
            JsonObject c = cases.get(i).getAsJsonObject();
            int id = c.get("id").getAsInt();
            round(g, wx + pad, y, cw, 52, 11, 0x14FFFFFF);
            g.drawString(this.font, "\u0414\u0435\u043b\u043e \u2116" + id, wx + pad + 8, y + 7, 0xFFF1F6FC, false);
            String pair = c.get("plaintiff").getAsString() + " \u2192 " + c.get("defendant").getAsString();
            g.drawString(this.font, fit(this.font, pair, cw - 16), wx + pad + 8, y + 19, 0xFFA9BCCE, false);
            String fine = "\u0428\u0442\u0440\u0430\u0444 " + c.get("fine").getAsString() + " \u2666";
            g.drawString(this.font, fine, wx + pad + 8, y + 33, 0xFFF3C98B, false);
            if (judge) {
                button(g, wx + ww - pad - 62, y + 10, 28, 16, "\u0412\u0438\u043d\u043e\u0432\u0435\u043d", "court.verdict",
                        id + ":guilty", mouseX, mouseY, "#22C55E");
                button(g, wx + ww - pad - 30, y + 10, 28, 16, "\u041d\u0435\u0442", "court.verdict",
                        id + ":innocent", mouseX, mouseY, "#EF4444");
            }
            y += 56;
        }
    }

    // ----------------------------------------------------------------- налоги

    private void taxes(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        int gap = 8;
        int tileW = (cw - gap) / 2;
        int tileH = 62;

        taxTile(g, wx + pad, wy + 44, tileW, tileH, "\u0421\u0442\u0430\u0432\u043a\u0430", num("rate", 0) + "%", 0xFFFBBF24);
        taxTile(g, wx + pad + tileW + gap, wy + 44, tileW, tileH, "\u041f\u043e\u0440\u043e\u0433",
                str("threshold", "0"), 0xFF60A5FA);
        taxTile(g, wx + pad, wy + 44 + tileH + gap, tileW, tileH, "\u041a\u0430\u0437\u043d\u0430",
                str("treasury", "0") + " \u2666", 0xFF34D399);
        taxTile(g, wx + pad + tileW + gap, wy + 44 + tileH + gap, tileW, tileH, "\u0421\u0431\u043e\u0440",
                str("next", "\u2014"), 0xFFA78BFA);

        String note = "\u041d\u0430\u043b\u043e\u0433 \u0441\u043f\u0438\u0441\u044b\u0432\u0430\u0435\u0442\u0441\u044f \u0441 \u0431\u0430\u043b\u0430\u043d\u0441\u0430 \u0430\u0432\u0442\u043e\u043c\u0430\u0442\u0438\u0447\u0435\u0441\u043a\u0438";
        int ny = wy + 44 + tileH * 2 + gap + 14;
        for (String line : wrap(note, cw)) {
            g.drawString(this.font, line, wx + pad, ny, 0xFF8FA6BC, false);
            ny += 12;
        }

        if (data.has("admin") && data.get("admin").getAsBoolean()) {
            int by = wy + wh - 44;
            button(g, wx + pad, by, cw, 28, "\u0421\u043e\u0431\u0440\u0430\u0442\u044c \u0441\u0435\u0439\u0447\u0430\u0441", "taxes.run", "",
                    mouseX, mouseY, "#FBBF24");
        }
    }

    private void taxTile(GuiGraphics g, int x, int y, int w, int h, String title, String value, int accent) {
        round(g, x, y, w, h, 12, 0x14FFFFFF);
        stroke(g, x, y, w, h, 12, 0x18FFFFFF);
        round(g, x + 8, y + 8, 18, 18, 9, (0x33 << 24) | (accent & 0xFFFFFF));
        g.fill(x + 12, y + 16, x + 22, y + 17, accent);
        g.drawString(this.font, title, x + 8, y + 32, 0xFFA9BCCE, false);
        String shown = fit(this.font, value, w - 16);
        g.drawString(this.font, shown, x + 8, y + 45, 0xFFF7FAFF, false);
    }

    private void stat(GuiGraphics g, int x, int y, int w, String title, String value) {
        panel(g, x, y, w, 34, 10, 0F);
        g.drawString(this.font, title, x + 10, y + 8, 0xFFA9BCCE, false);
        g.drawString(this.font, value, x + w - 10 - this.font.width(value), y + 11, 0xFFF1F6FC, false);
    }

    // ------------------------------------------------------------------ ранги

    private void ranks(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        JsonArray items = arr("items");
        g.drawString(this.font, "\u0420\u0430\u043d\u0433\u0438 \u0441\u0435\u0440\u0432\u0435\u0440\u0430", wx + pad, wy + 42, 0xFFA9BCCE, false);

        int y = wy + 56;
        int bottom = wy + wh - 12;
        if (items.size() == 0) {
            String empty = "\u0420\u0430\u043d\u0433\u043e\u0432 \u043d\u0435\u0442";
            g.drawString(this.font, empty, wx + (ww - this.font.width(empty)) / 2, wy + wh / 2, 0xFF7E93A8, false);
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            if (y + 40 > bottom) break;
            JsonObject rank = items.get(i).getAsJsonObject();
            boolean mine = rank.has("mine") && rank.get("mine").getAsBoolean();
            int tint = legacyColor(rank.has("color") ? rank.get("color").getAsString() : "&f");
            round(g, wx + pad, y, cw, 36, 11, 0x14FFFFFF);
            round(g, wx + pad + 7, y + 7, 22, 22, 11, (0x33 << 24) | (tint & 0xFFFFFF));
            g.fill(wx + pad + 13, y + 17, wx + pad + 23, y + 19, tint);
            g.fill(wx + pad + 17, y + 13, wx + pad + 19, y + 23, tint);
            String name = fit(this.font, rank.get("name").getAsString(), cw - 100);
            g.drawString(this.font, name, wx + pad + 36, y + 8, 0xFFF1F6FC, false);
            String holders = rank.get("holders").getAsInt() + " \u0447\u0435\u043b.";
            g.drawString(this.font, holders, wx + pad + 36, y + 21, 0xFF8FA6BC, false);
            if (mine) {
                String pill = "\u043c\u043e\u0439";
                int pw = this.font.width(pill) + 10;
                round(g, wx + ww - pad - pw - 6, y + 11, pw, 14, 7, 0x3322C55E);
                g.drawString(this.font, pill, wx + ww - pad - pw - 1, y + 15, 0xFF9BE3B4, false);
            }
            y += 40;
        }
    }

    // -------------------------------------------------------------------- вид

    private void look(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        JsonObject parts = data.has("parts") ? data.getAsJsonObject("parts") : new JsonObject();

        int pw = 68;
        int ph = 116;
        int ppx = wx + (ww - pw) / 2;
        int ppy = wy + 44;
        round(g, ppx - 4, ppy - 4, pw + 8, ph + 8, 18, 0x1EFFFFFF);
        stroke(g, ppx - 4, ppy - 4, pw + 8, ph + 8, 18, 0x22FFFFFF);
        round(g, ppx, ppy, pw, ph, 14, 0xFF06070B);
        int sx = ppx + 3;
        int sy = ppy + 3;
        int sw = pw - 6;
        int sh = ph - 6;
        if (present("gui/wallpaper.png")) {
            cover(g, "gui/wallpaper.png", WALL_W, WALL_H, sx, sy, sw, sh);
        } else {
            roundGradient(g, sx, sy, sw, sh, 11, 0xFF1B2A4A, 0xFF0A0F1C);
        }
        round(g, ppx + pw / 2 - 9, ppy + 5, 18, 4, 2, 0xFF05060A);
        for (int i = 0; i < 4; i++) {
            int ix = sx + 8 + (i % 2) * 26;
            int iy = sy + 18 + (i / 2) * 26;
            round(g, ix, iy, 18, 18, 6, 0x40FFFFFF);
        }
        round(g, sx + 6, sy + sh - 12, sw - 12, 5, 3, 0x33FFFFFF);

        String caption = "\u0422\u0430\u043a \u0432\u044b\u0433\u043b\u044f\u0434\u0438\u0442 \u0442\u0432\u043e\u0439 \u0442\u0435\u043b\u0435\u0444\u043e\u043d";
        g.drawString(this.font, caption, wx + (ww - this.font.width(caption)) / 2, ppy + ph + 10, 0xFF8FA6BC, false);

        int y = ppy + ph + 24;
        stepper(g, wx + pad, y, cw, "\u0421\u0442\u0435\u043a\u043b\u043e",
                parts.has("hundreds") ? parts.get("hundreds").getAsString() : "\u2014", "hundreds", mouseX, mouseY);
        stepper(g, wx + pad, y + 44, cw, "\u0427\u0435\u0445\u043e\u043b",
                parts.has("tens") ? parts.get("tens").getAsString() : "\u2014", "tens", mouseX, mouseY);
        stepper(g, wx + pad, y + 88, cw, "\u0417\u043d\u0430\u0447\u043e\u043a",
                parts.has("units") ? parts.get("units").getAsString() : "\u2014", "units", mouseX, mouseY);
    }

    private void stepper(GuiGraphics g, int x, int y, int w, String title, String value, String field,
                         int mouseX, int mouseY) {
        panel(g, x, y, w, 38, 10, 0F);
        g.drawString(this.font, title, x + 10, y + 7, 0xFFA9BCCE, false);
        String shown = fit(this.font, value, w - 90);
        g.drawString(this.font, shown, x + 10, y + 20, 0xFFF1F6FC, false);
        button(g, x + w - 62, y + 9, 22, 18, "\u2039", "look.bump", field + ":-1", mouseX, mouseY, "#64748B");
        button(g, x + w - 34, y + 9, 22, 18, "\u203A", "look.bump", field + ":1", mouseX, mouseY, "#64748B");
    }

    // ------------------------------------------------------------------- ввод

    // ------------------------------------------------------------------ флаппи

    private void flappy(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int ax = wx + 10;
        int ay = wy + 40;
        int aw = ww - 20;
        int ah = wh - 56;
        if (aw < 60 || ah < 90) return;
        float groundY = ay + ah - 10F;
        float birdX = ax + aw * 0.32F;

        long nano = System.nanoTime();
        if (flappyTick == 0L) flappyTick = nano;
        float dt = Math.min(0.05F, (nano - flappyTick) / 1_000_000_000F);
        flappyTick = nano;
        if (flappyY < 0F) flappyY = (ay + groundY) / 2F;
        if (flappyPlaying && !flappyDead) stepFlappy(dt, ax, ay, aw, groundY, birdX);

        for (int i = 0; i < ah; i++) {
            float t = (float) i / Math.max(1, ah - 1);
            g.fill(ax, ay + i, ax + aw, ay + i + 1, mix(0xFF173A52, 0xFF0B1A26, t));
        }
        for (float[] pipe : FLAPPY_PIPES) {
            int px = (int) pipe[0];
            int gap = (int) pipe[1];
            g.fill(px, ay, px + 16, gap - 26, 0xFF2F8F57);
            g.fill(px - 2, gap - 30, px + 18, gap - 26, 0xFF256E43);
            g.fill(px, gap + 26, px + 16, (int) groundY, 0xFF2F8F57);
            g.fill(px - 2, gap + 26, px + 18, gap + 30, 0xFF256E43);
        }
        g.fill(ax, (int) groundY, ax + aw, ay + ah, 0xFFD8C183);
        g.fill(ax, (int) groundY, ax + aw, (int) groundY + 2, 0xFFB9A268);

        int bx = (int) birdX;
        int by = (int) (flappyPlaying ? flappyY : (ay + groundY) / 2F);
        round(g, bx - 5, by - 5, 10, 10, 5, 0xFFF2C94C);
        g.fill(bx + 1, by - 3, bx + 4, by - 1, 0xFFFFFFFF);
        g.fill(bx + 2, by - 3, bx + 3, by - 2, 0xFF1B1B1B);
        g.fill(bx + 4, by, bx + 8, by + 2, 0xFFF2994A);

        String score = String.valueOf(flappyScore);
        g.drawString(this.font, score, ax + (aw - this.font.width(score)) / 2, ay + 6, 0xFFFFFFFF, true);

        if (!flappyPlaying || flappyDead) {
            g.fill(ax, ay, ax + aw, ay + ah, 0x99040A10);
            String title = flappyDead ? "Игра окончена" : "Флаппи";
            String middle = flappyDead ? "Счёт " + flappyScore + " · рекорд " + flappyBest : "Нажми, чтобы начать";
            String bottom = flappyDead ? "Нажми, чтобы заново" : "Клик — взмах";
            int cx = ax + aw / 2;
            g.drawString(this.font, title, cx - this.font.width(title) / 2, ay + ah / 2 - 24, 0xFFFFFFFF, false);
            g.drawString(this.font, middle, cx - this.font.width(middle) / 2, ay + ah / 2 - 8, 0xFFB6C6D8, false);
            g.drawString(this.font, bottom, cx - this.font.width(bottom) / 2, ay + ah / 2 + 6, 0xFF8FA6BC, false);
        }
        hots.add(new Hot("flappy.tap", "", ax, ay, ax + aw, ay + ah));
    }

    private void stepFlappy(float dt, int ax, int ay, int aw, float groundY, float birdX) {
        flappyVel += 640F * dt;
        flappyY += flappyVel * dt;
        flappySpawn += 96F * dt;
        if (flappySpawn >= 132F) {
            flappySpawn = 0F;
            spawnPipe(ax + aw + 14, ay, groundY);
        }
        java.util.Iterator<float[]> it = FLAPPY_PIPES.iterator();
        while (it.hasNext()) {
            float[] pipe = it.next();
            pipe[0] -= 96F * dt;
            if (pipe[0] + 18 < ax - 24) {
                it.remove();
                continue;
            }
            if (pipe[2] == 0F && pipe[0] + 16 < birdX - 5) {
                pipe[2] = 1F;
                flappyScore++;
                if (flappyScore > flappyBest) flappyBest = flappyScore;
            }
            boolean overX = birdX + 5 > pipe[0] && birdX - 5 < pipe[0] + 16;
            if (overX && (flappyY - 5 < pipe[1] - 26 || flappyY + 5 > pipe[1] + 26)) {
                flappyDead = true;
                return;
            }
        }
        if (flappyY - 5 < ay + 2 || flappyY + 5 > groundY) flappyDead = true;
    }

    private static void spawnPipe(float x, int ay, float groundY) {
        float min = ay + 34F;
        float max = groundY - 34F;
        if (max < min) max = min;
        FLAPPY_PIPES.add(new float[]{x, min + (float) Math.random() * (max - min), 0F});
    }

    private void flappyTap() {
        if (!flappyPlaying || flappyDead) {
            flappyPlaying = true;
            flappyDead = false;
            flappyScore = 0;
            flappySpawn = 0F;
            flappyVel = -120F;
            flappyY = -1F;
            FLAPPY_PIPES.clear();
            return;
        }
        flappyVel = -170F;
    }

    // --------------------------------------------------------------------- vpn

    private void vpn(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        long now = System.currentTimeMillis();
        boolean paid = vpnUntil > now;
        if (vpnConnecting) {
            if (!paid) {
                vpnConnecting = false;
                vpnOn = false;
            } else if (now - vpnAt > 2400L) {
                vpnConnecting = false;
                vpnOn = true;
            }
        }
        if (!paid) vpnOn = false;

        int size = 104;
        int cx = wx + ww / 2;
        int cy = wy + 48 + size / 2;
        boolean over = inside(mouseX, mouseY, cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
        float lift = hoverOf(vpnOn ? "vpnOn" : "vpnOff", over);

        round(g, cx - size / 2, cy - size / 2, size, size, size / 2, 0x10FFFFFF);
        round(g, cx - size / 2 + 2, cy - size / 2 + 2, size - 4, size - 4, (size - 4) / 2, 0x0EFFFFFF);
        int inner = size - 26;
        int innerFill = vpnOn ? ((int) (40 + lift * 30) << 24) | 0x22C55E
                : vpnConnecting ? 0x33FBBF24 : ((int) (16 + lift * 26) << 24) | 0xFFFFFF;
        round(g, cx - inner / 2, cy - inner / 2, inner, inner, inner / 2, innerFill);
        int ink = vpnOn ? 0xFFB7E8C9 : vpnConnecting ? 0xFFFBBF24 : 0xFFE7EDF7;
        glyph(g, "vpn", cx, cy - 2, ink);

        if (vpnConnecting) {
            float p = Math.min(0.95F, (now - vpnAt) / 2400F);
            int ring = size - 8;
            int steps = Math.max(3, (int) (ring * 3.14F * p));
            for (int i = 0; i < steps; i++) {
                double a = -Math.PI / 2 + (2 * Math.PI) * i / steps;
                int px = (int) (cx + Math.cos(a) * ring / 2F);
                int py = (int) (cy + Math.sin(a) * ring / 2F);
                g.fill(px, py, px + 2, py + 2, 0xCCFBBF24);
            }
        }

        String state = vpnConnecting ? "\u041f\u043e\u0434\u043a\u043b\u044e\u0447\u0435\u043d\u0438\u0435\u2026"
                : vpnOn ? "\u0417\u0430\u0449\u0438\u0449\u0435\u043d\u043e" : paid ? "\u041e\u0442\u043a\u043b\u044e\u0447\u0435\u043d\u043e" : "\u041d\u0435\u0442 \u043f\u043e\u0434\u043f\u0438\u0441\u043a\u0438";
        int stateInk = vpnOn ? 0xFF7DE38D : vpnConnecting ? 0xFFFBBF24 : paid ? 0xFFB6C6D8 : 0xFFEF8A8A;
        g.drawString(this.font, state, wx + (ww - this.font.width(state)) / 2, cy + size / 2 + 8, stateInk, false);
        String node = vpnOn ? "\u0423\u0437\u0435\u043b 7 \u00b7 42 \u043c\u0441 \u00b7 1.2 \u0413\u0411" : "\u0421\u043e\u0435\u0434\u0438\u043d\u0435\u043d\u0438\u0435 \u043d\u0435 \u0443\u0441\u0442\u0430\u043d\u043e\u0432\u043b\u0435\u043d\u043e";
        g.drawString(this.font, node, wx + (ww - this.font.width(node)) / 2, cy + size / 2 + 20, 0xFF7E93A8, false);

        hots.add(new Hot(paid ? "vpn.toggle" : "vpn.pay", "", cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2));

        int cardY = cy + size / 2 + 34;
        round(g, wx + pad, cardY, cw, 44, 12, 0x14FFFFFF);
        String title = paid ? "\u041f\u043e\u0434\u043f\u0438\u0441\u043a\u0430 \u0430\u043a\u0442\u0438\u0432\u043d\u0430" : "\u041f\u043e\u0434\u043f\u0438\u0441\u043a\u0430";
        g.drawString(this.font, title, wx + pad + 10, cardY + 8, 0xFFA9BCCE, false);
        String until = paid && !str("untilText", "").isEmpty() ? "\u0434\u043e " + str("untilText", "") : "\u043d\u0435 \u043e\u043f\u043b\u0430\u0447\u0435\u043d\u0430";
        g.drawString(this.font, until, wx + pad + 10, cardY + 22, paid ? 0xFF7DE38D : 0xFFEF8A8A, false);
        String price = "1 \u2666 / \u0441\u0443\u0442\u043a\u0438";
        g.drawString(this.font, price, wx + pad + cw - 10 - this.font.width(price), cardY + 15, 0xFF8FA6BC, false);

        int by = cardY + 52;
        if (!paid) {
            boolean overBtn = inside(mouseX, mouseY, wx + pad, by, wx + cw, by + 26);
            float l = hoverOf("vpnpay", overBtn);
            roundGradient(g, wx + pad, by, cw, 26, 10, 0xFF3DDC84, 0xFF1FA65F);
            round(g, wx + pad, by, cw, 26, 10, (int) (l * 30) << 24 | 0xFFFFFF);
            String label = "\u041e\u043f\u043b\u0430\u0442\u0438\u0442\u044c " + str("price", "1.00") + " \u2666";
            g.drawString(this.font, label, wx + (ww - this.font.width(label)) / 2, by + 9, 0xFF06231A, false);
            hots.add(new Hot("vpn.pay", "", wx + pad, by, wx + cw, by + 26));
        } else {
            boolean overBtn = inside(mouseX, mouseY, wx + pad, by, wx + cw, by + 26);
            float l = hoverOf("vpntog", overBtn);
            round(g, wx + pad, by, cw, 26, 10, vpnOn ? 0x3322C55E : ((int) (20 + l * 26) << 24) | 0xFFFFFF);
            stroke(g, wx + pad, by, cw, 26, 10, 0x30FFFFFF);
            String label = vpnConnecting ? "\u041e\u0442\u043c\u0435\u043d\u0438\u0442\u044c" : vpnOn ? "\u041e\u0442\u043a\u043b\u044e\u0447\u0438\u0442\u044c" : "\u041f\u043e\u0434\u043a\u043b\u044e\u0447\u0438\u0442\u044c";
            g.drawString(this.font, label, wx + (ww - this.font.width(label)) / 2, by + 9, 0xFFF1F6FC, false);
            hots.add(new Hot("vpn.toggle", "", wx + pad, by, wx + cw, by + 26));
        }

        String access = "\u0414\u043e\u0441\u0442\u0443\u043f \u043a \u00ab\u0412\u0438\u0434\u0435\u043e\u00bb: " + (vpnActive() ? "\u043e\u0442\u043a\u0440\u044b\u0442" : "\u0437\u0430\u043a\u0440\u044b\u0442");
        g.drawString(this.font, fit(this.font, access, cw), wx + pad, by + 36, vpnActive() ? 0xFF7FD3A2 : 0xFFB57C7C, false);
        String joke = "\u042d\u0442\u043e \u0448\u0443\u0442\u043a\u0430: \u0442\u0440\u0430\u0444\u0438\u043a \u043d\u0438\u043a\u0443\u0434\u0430 \u043d\u0435 \u0438\u0434\u0451\u0442";
        g.drawString(this.font, fit(this.font, joke, cw), wx + pad, by + 50, 0xFF5F7488, false);
        String balance = "\u0411\u0430\u043b\u0430\u043d\u0441: " + str("balance", "0.00") + " \u2666";
        g.drawString(this.font, balance, wx + pad, by + 64, 0xFFA9BCCE, false);
    }

    private static boolean vpnActive() {
        return vpnOn && vpnUntil > System.currentTimeMillis();
    }

    private void vpnToggle() {
        if (vpnConnecting) {
            vpnConnecting = false;
            vpnOn = false;
            return;
        }
        if (vpnOn) {
            vpnOn = false;
            return;
        }
        vpnConnecting = true;
        vpnAt = System.currentTimeMillis();
    }

    // ------------------------------------------------------------------ face id

    private void faceid(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        long now = System.currentTimeMillis();
        long elapsed = faceAt == 0L ? 0L : now - faceAt;
        boolean scanning = faceAt > 0L && elapsed < 1600L;
        if (faceAt > 0L && elapsed >= 1600L && !faceDone) faceDone = true;

        int cx = wx + ww / 2;
        int size = 112;
        int fy = wy + 52;
        int ink = faceDone ? 0xFF7DE38D : scanning ? 0xFF66E0FF : 0xFFDCE7F4;

        round(g, cx - size / 2, fy, size, size, size / 2, 0x12FFFFFF);
        stroke(g, cx - size / 2, fy, size, size, size / 2, 0x22FFFFFF);
        int inner = size - 22;
        round(g, cx - inner / 2, fy + 11, inner, inner, inner / 2, 0x0EFFFFFF);

        if (scanning) {
            float p = elapsed / 1600F;
            int ly = fy + 22 + (int) ((inner - 22) * p);
            g.fill(cx - inner / 2 + 8, ly, cx + inner / 2 - 8, ly + 1, 0xCC66E0FF);
            g.fill(cx - inner / 2 + 8, ly + 1, cx + inner / 2 - 8, ly + 4, 0x1A66E0FF);
        }

        int fx = cx - 5;
        int fyy = fy + size / 2 - 2;
        g.fill(fx - 13, fyy - 16, fx - 7, fyy - 14, ink);
        g.fill(fx - 13, fyy - 14, fx - 11, fyy - 8, ink);
        g.fill(fx + 7, fyy - 16, fx + 13, fyy - 14, ink);
        g.fill(fx + 11, fyy - 14, fx + 13, fyy - 8, ink);
        g.fill(fx - 13, fyy + 8, fx + 13, fyy + 11, ink);
        g.fill(fx - 8, fyy - 8, fx - 5, fyy - 6, ink);
        g.fill(fx + 5, fyy - 8, fx + 8, fyy - 6, ink);
        g.fill(fx - 1, fyy - 6, fx + 1, fyy, 0x99DCE7F4);
        g.fill(fx - 6, fyy + 2, fx + 6, fyy + 4, ink);

        String label = faceDone ? "\u041b\u0438\u0446\u043e \u0440\u0430\u0441\u043f\u043e\u0437\u043d\u0430\u043d\u043e"
                : scanning ? "\u0421\u043a\u0430\u043d\u0438\u0440\u043e\u0432\u0430\u043d\u0438\u0435\u2026"
                : "\u041d\u0430\u0441\u0442\u0440\u043e\u0438\u0442\u044c Face ID";
        int lc = faceDone ? 0xFF7DE38D : scanning ? 0xFFFBBF24 : 0xFFF1F6FC;
        g.drawString(this.font, label, wx + (ww - this.font.width(label)) / 2, fy + size + 16, lc, false);
        String sub = faceDone ? "\u0412\u0445\u043e\u0434 \u0440\u0430\u0437\u0440\u0435\u0448\u0451\u043d \u0434\u043b\u044f " + str("name", "\u0438\u0433\u0440\u043e\u043a\u0430")
                : "\u0418\u0441\u043f\u043e\u043b\u044c\u0437\u0443\u0435\u0442\u0441\u044f \u0434\u043b\u044f \u0440\u0430\u0437\u0431\u043b\u043e\u043a\u0438\u0440\u043e\u0432\u043a\u0438";
        g.drawString(this.font, fit(this.font, sub, ww - 24), wx + (ww - this.font.width(fit(this.font, sub, ww - 24))) / 2,
                fy + size + 30, 0xFF8FA6BC, false);

        int by = fy + size + 48;
        boolean over = inside(mouseX, mouseY, wx + 12, by, wx + ww - 12, by + 28);
        float lift = hoverOf("facebtn", over);
        if (faceDone) {
            round(g, wx + 12, by, ww - 24, 28, 11, ((int) (18 + lift * 26) << 24) | 0xFFFFFF);
            stroke(g, wx + 12, by, ww - 24, 28, 11, 0x30FFFFFF);
        } else {
            roundGradient(g, wx + 12, by, ww - 24, 28, 11, 0xFF4FB8FF, 0xFF2A7BD6);
            round(g, wx + 12, by, ww - 24, 28, 11, (int) (lift * 30) << 24 | 0xFFFFFF);
        }
        String btn = faceDone ? "\u041f\u0440\u043e\u0432\u0435\u0440\u0438\u0442\u044c \u0435\u0449\u0451 \u0440\u0430\u0437"
                : scanning ? "\u0418\u0434\u0451\u0442 \u0441\u043a\u0430\u043d" : "\u041d\u0430\u0441\u0442\u0440\u043e\u0438\u0442\u044c Face ID";
        g.drawString(this.font, btn, wx + (ww - this.font.width(btn)) / 2, by + 10,
                faceDone ? 0xFFF1F6FC : 0xFF06121F, false);
        hots.add(new Hot("faceid.scan", "", wx + 12, by, wx + ww - 12, by + 28));
    }

    // ------------------------------------------------------------------- видео

    private static final String[][] VIDEOS = {
            {"Первый алмаз за пять минут", "Шахты · 14 тыс. просмотров"},
            {"Дюп через телефон? Проверяем", "Эксперименты · 9 тыс. просмотров"},
            {"Рынок: как продавать дороже", "Гайды · 6 тыс. просмотров"},
            {"Суд: как не проиграть дело", "Разбор · 3 тыс. просмотров"},
            {"Стрим: казино на всё", "Стримы · 21 тыс. просмотров"}
    };

    private void youtube(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 10;
        int cw = ww - pad * 2;
        if (!vpnActive()) {
            int cx = wx + ww / 2;
            int ly = wy + 74;
            round(g, cx - 20, ly - 10, 40, 40, 13, 0x22FFFFFF);
            lockBig(g, cx - 8, ly - 2, 0xFFE7EDF7);
            String title = "\u0421\u0435\u0440\u0432\u0438\u0441 \u043d\u0435\u0434\u043e\u0441\u0442\u0443\u043f\u0435\u043d";
            g.drawString(this.font, title, cx - this.font.width(title) / 2, wy + 120, 0xFFF1F6FC, false);
            String sub = fit(this.font, "\u0412\u043a\u043b\u044e\u0447\u0438 VPN \u0432 \u043f\u0440\u0438\u043b\u043e\u0436\u0435\u043d\u0438\u0438 VPN", ww - 24);
            g.drawString(this.font, sub, cx - this.font.width(sub) / 2, wy + 134, 0xFFB6C6D8, false);
            int by = wy + 158;
            boolean over = inside(mouseX, mouseY, wx + 12, by, wx + ww - 12, by + 28);
            float lift = hoverOf("vpnopen", over);
            roundGradient(g, wx + 12, by, ww - 24, 28, 11, 0xFF3DDC84, 0xFF1FA65F);
            round(g, wx + 12, by, ww - 24, 28, 11, (int) (lift * 30) << 24 | 0xFFFFFF);
            String btn = "\u041e\u0442\u043a\u0440\u044b\u0442\u044c VPN";
            g.drawString(this.font, btn, cx - this.font.width(btn) / 2, by + 10, 0xFF06231A, false);
            hots.add(new Hot("open", "vpn", wx + 12, by, wx + ww - 12, by + 28));
            return;
        }

        if (watching) {
            int aw = cw;
            int ah = aw * 9 / 16;
            int ax = wx + pad;
            int ay = wy + 40;
            for (int i = 0; i < ah; i++) {
                float t = (float) i / Math.max(1, ah - 1);
                g.fill(ax, ay + i, ax + aw, ay + i + 1, mix(thumbTop(videoIndex), thumbBottom(videoIndex), t));
            }
            round(g, ax + aw / 2 - 10, ay + ah / 2 - 10, 20, 20, 10, 0x55000000);
            g.fill(ax + aw / 2 - 2, ay + ah / 2 - 6, ax + aw / 2, ay + ah / 2 + 6, 0xFFFFFFFF);
            float p = ((System.currentTimeMillis() - watchAt) % 90000L) / 90000F;
            g.fill(ax, ay + ah - 3, ax + aw, ay + ah, 0x66FFFFFF);
            g.fill(ax, ay + ah - 3, ax + (int) (aw * p), ay + ah, 0xFFFF0033);
            String time = duration((long) (p * 90000L)) + " / 01:30";
            g.drawString(this.font, time, ax + aw - this.font.width(time), ay + ah - 16, 0xFFEAF1FA, false);

            String title = fit(this.font, VIDEOS[videoIndex][0], cw);
            g.drawString(this.font, title, ax, ay + ah + 8, 0xFFF1F6FC, false);
            g.drawString(this.font, VIDEOS[videoIndex][1], ax, ay + ah + 21, 0xFF8FA6BC, false);

            int rowY = ay + ah + 36;
            round(g, ax, rowY, 34, 20, 8, 0x1EFFFFFF);
            String like = "\u2665";
            g.drawString(this.font, like, ax + 17 - this.font.width(like) / 2, rowY + 7, 0xFFEF8A8A, false);
            round(g, ax + 40, rowY, 34, 20, 8, 0x1EFFFFFF);
            g.drawString(this.font, "\u21AA", ax + 57 - this.font.width("\u21AA") / 2, rowY + 6, 0xFFB6C6D8, false);

            int by = rowY + 30;
            round(g, ax, by, aw, 26, 9, 0x1EFFFFFF);
            String back = "\u041a \u0441\u043f\u0438\u0441\u043a\u0443 \u0432\u0438\u0434\u0435\u043e";
            g.drawString(this.font, back, ax + (aw - this.font.width(back)) / 2, by + 9, 0xFFF1F6FC, false);
            hots.add(new Hot("video.close", "", ax, by, ax + aw, by + 26));
            return;
        }

        int y = wy + 40;
        int bottom = wy + wh - 8;
        for (int i = 0; i < VIDEOS.length; i++) {
            int cardH = 74;
            if (y + cardH > bottom) break;
            boolean over = inside(mouseX, mouseY, wx + pad, y, wx + cw, y + cardH - 4);
            float lift = hoverOf("v" + i, over);
            round(g, wx + pad, y, cw, cardH - 4, 10, ((int) (12 + lift * 18) << 24) | 0xFFFFFF);
            int th = 40;
            int tw = cw - 12;
            int tx = wx + pad + 6;
            int ty = y + 5;
            for (int k = 0; k < th; k++) {
                float t = (float) k / Math.max(1, th - 1);
                g.fill(tx, ty + k, tx + tw, ty + k + 1, mix(thumbTop(i), thumbBottom(i), t));
            }
            round(g, tx + tw / 2 - 9, ty + th / 2 - 9, 18, 18, 9, 0x55000000);
            g.fill(tx + tw / 2 - 2, ty + th / 2 - 5, tx + tw / 2, ty + th / 2 + 5, 0xFFFFFFFF);
            String dur = (12 + i * 3) + ":0" + (i * 7 % 9);
            int dw = this.font.width(dur) + 6;
            round(g, tx + tw - dw - 3, ty + th - 12, dw, 10, 3, 0xCC000000);
            g.drawString(this.font, dur, tx + tw - dw, ty + th - 11, 0xFFFFFFFF, false);

            String title = fit(this.font, VIDEOS[i][0], cw - 14);
            g.drawString(this.font, title, wx + pad + 7, y + 50, 0xFFF1F6FC, false);
            g.drawString(this.font, VIDEOS[i][1], wx + pad + 7, y + 62, 0xFF8FA6BC, false);
            hots.add(new Hot("video.open", String.valueOf(i), wx + pad, y, wx + cw, y + cardH - 4));
            y += cardH;
        }
    }

    private static int thumbTop(int index) {
        return switch (index) {
            case 0 -> 0xFF1F3A52;
            case 1 -> 0xFF3B2352;
            case 2 -> 0xFF1F4A3A;
            case 3 -> 0xFF4A3A1F;
            default -> 0xFF4A1F2A;
        };
    }

    private static int thumbBottom(int index) {
        return switch (index) {
            case 0 -> 0xFF0E1F2E;
            case 1 -> 0xFF1E1129;
            case 2 -> 0xFF0F261D;
            case 3 -> 0xFF271D0F;
            default -> 0xFF260F16;
        };
    }

    private static void lock(GuiGraphics g, int x, int y, int color) {
        g.fill(x + 1, y + 5, x + 11, y + 11, color);
        g.fill(x + 3, y + 2, x + 4, y + 5, color);
        g.fill(x + 8, y + 2, x + 9, y + 5, color);
        g.fill(x + 4, y + 2, x + 8, y + 3, color);
    }

    private static void lockBig(GuiGraphics g, int x, int y, int color) {
        g.fill(x + 2, y + 8, x + 18, y + 18, color);
        g.fill(x + 5, y + 3, x + 7, y + 8, color);
        g.fill(x + 13, y + 3, x + 15, y + 8, color);
        g.fill(x + 6, y + 3, x + 14, y + 5, color);
    }

    private boolean local(String action, String arg) {
        switch (action) {
            case "flappy.tap" -> {
                flappyTap();
                return true;
            }
            case "vpn.toggle" -> {
                vpnToggle();
                return true;
            }
            case "faceid.scan" -> {
                if (faceAt == 0L || faceDone) {
                    faceAt = System.currentTimeMillis();
                    faceDone = false;
                }
                return true;
            }
            case "video.open" -> {
                try {
                    videoIndex = Integer.parseInt(arg);
                } catch (NumberFormatException wrong) {
                    videoIndex = 0;
                }
                if (videoIndex < 0 || videoIndex >= VIDEOS.length) videoIndex = 0;
                watching = true;
                watchAt = System.currentTimeMillis();
                return true;
            }
            case "video.close" -> {
                watching = false;
                return true;
            }
            case "tg.send" -> {
                String text = msgBox == null ? "" : msgBox.getValue().trim();
                if (text.isEmpty()) return true;
                act("tg.send", text);
                msgBox.setValue("");
                return true;
            }
            case "tg.input" -> {
                if (msgBox != null) msgBox.setFocused(true);
                return true;
            }
            case "admin.custom" -> {
                keypad = true;
                amount = "";
                pendingAction = "admin.give";
                return true;
            }
            case "casino.spin" -> {
                spinAt = System.currentTimeMillis();
                act("casino.spin", "");
                return true;
            }
            case "tg.sheet" -> {
                tgSheet = !tgSheet;
                return true;
            }
            case "tg.custom" -> {
                tgSheet = false;
                keypad = true;
                amount = "";
                pendingAction = "tg.stars.send";
                return true;
            }
            case "tg.tab" -> {
                tgSheet = false;
                act("tg.tab", arg);
                return true;
            }
            case "tg.stars.send", "tg.gift" -> {
                tgSheet = false;
                act(action, arg);
                return true;
            }
            case "ft.call" -> {
                calling = true;
                callAt = System.currentTimeMillis();
                callName = arg;
                muted = false;
                return true;
            }
            case "ft.end" -> {
                calling = false;
                return true;
            }
            case "ft.mute" -> {
                muted = !muted;
                return true;
            }
            case "back" -> {
                if ("telegram".equals(app) && tgSheet) {
                    tgSheet = false;
                    return true;
                }
                if ("telegram".equals(app) && !str("peer", "").isEmpty()) {
                    act("tg.back", "");
                    return true;
                }
                if ("telegram".equals(app) && !"chats".equals(str("tab", "chats"))) {
                    act("tg.tab", "chats");
                    return true;
                }
                if ("facetime".equals(app) && calling) {
                    calling = false;
                    return true;
                }
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    private void gosuslugi(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        int y = wy + 44;

        roundGradient(g, wx + pad, y, cw, 74, 13, 0xFF1A2C46, 0xFF0F1A28);
        stroke(g, wx + pad, y, cw, 74, 13, 0x33FFFFFF);
        String citizen = str("citizen", "\u2014");
        avatar(g, wx + pad + 9, y + 9, 32, citizen, 0xFF2B6BE4);
        g.drawString(this.font, fit(this.font, citizen, cw - 70), wx + pad + 49, y + 9, 0xFFF1F6FC, false);
        g.drawString(this.font, str("number", ""), wx + pad + 49, y + 22, 0xFF8FA6BC, false);

        boolean bad = data.has("statusBad") && data.get("statusBad").getAsBoolean();
        String status = str("status", "активен");
        int pillW = this.font.width(status) + 12;
        round(g, wx + pad + 49, y + 34, pillW, 13, 7, bad ? 0x33EF4444 : 0x3322C55E);
        g.drawString(this.font, status, wx + pad + 53, y + 37, bad ? 0xFFFFB4B4 : 0xFFB7E8C9, false);

        String bal = "\u2666 " + str("balance", "0.00");
        g.drawString(this.font, bal, wx + ww - pad - 10 - this.font.width(bal), y + 56, 0xFFF7FAFF, false);
        String fines = "\u0448\u0442\u0440\u0430\u0444\u044b " + str("fines", "0.00");
        g.drawString(this.font, fit(this.font, fines, cw - 70), wx + pad + 9, y + 56, 0xFF9BB0C6, false);

        y += 84;
        g.drawString(this.font, "\u0423\u0441\u043b\u0443\u0433\u0438", wx + pad, y, 0xFFA9BCCE, false);
        y += 14;
        JsonArray services = arr("services");
        for (int i = 0; i < services.size(); i++) {
            JsonObject row = services.get(i).getAsJsonObject();
            String id = row.get("id").getAsString();
            String name = row.get("name").getAsString();
            String note = row.has("note") ? row.get("note").getAsString() : "";
            String fee = row.has("fee") ? row.get("fee").getAsString() : "";
            boolean free = row.has("free") && row.get("free").getAsBoolean();
            boolean over = inside(mouseX, mouseY, wx + pad, y, wx + pad + cw, y + 38);
            float lift = hoverOf("gz" + id, over);
            round(g, wx + pad, y, cw, 38, 10, ((int) (12 + lift * 24) << 24) | 0xFFFFFF);
            stroke(g, wx + pad, y, cw, 38, 10, 0x14FFFFFF);
            round(g, wx + pad + 6, y + 6, 26, 26, 8, free ? 0x3322C55E : 0x332B6BE4);
            String mark = free ? "\u2713" : "\u25A4";
            g.drawString(this.font, mark, wx + pad + 6 + (26 - this.font.width(mark)) / 2, y + 14,
                    free ? 0xFFB7E8C9 : 0xFFB9CDF2, false);
            g.drawString(this.font, fit(this.font, name, cw - 100), wx + pad + 38, y + 7, 0xFFF1F6FC, false);
            g.drawString(this.font, fit(this.font, note, cw - 100), wx + pad + 38, y + 20, 0xFF8FA6BC, false);
            g.drawString(this.font, fee, wx + pad + cw - 8 - this.font.width(fee), y + 14,
                    free ? 0xFF7FD3A2 : 0xFFFBBF24, false);
            hots.add(new Hot("gos.doc", id, wx + pad, y, wx + pad + cw, y + 38));
            y += 42;
        }

        String result = str("result", "");
        if (!result.isEmpty() && y + 30 < wy + wh - 10) {
            List<String> lines = wrap(result, cw - 18);
            int h = lines.size() * 11 + 14;
            round(g, wx + pad, y, cw, h, 9, 0x1F34D399);
            int ty = y + 6;
            for (String line : lines) {
                g.drawString(this.font, line, wx + pad + 8, ty, 0xFFB7E8C9, false);
                ty += 11;
            }
            y += h + 8;
        }

        JsonArray docs = arr("docs");
        if (docs.size() > 0 && y + 26 < wy + wh - 8) {
            g.drawString(this.font, "\u0414\u043e\u043a\u0443\u043c\u0435\u043d\u0442\u044b", wx + pad, y, 0xFFA9BCCE, false);
            y += 13;
            for (int i = 0; i < docs.size(); i++) {
                if (y + 14 > wy + wh - 6) break;
                JsonObject doc = docs.get(i).getAsJsonObject();
                String title = doc.get("title").getAsString();
                String time = doc.has("time") ? doc.get("time").getAsString() : "";
                String line = fit(this.font, title, cw - this.font.width(time) - 12);
                g.drawString(this.font, line, wx + pad + 2, y, 0xFFDCE7F4, false);
                g.drawString(this.font, time, wx + pad + cw - this.font.width(time), y, 0xFF7E93A8, false);
                y += 13;
            }
        }
    }

    private void admin(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        int pad = 12;
        int cw = ww - pad * 2;
        if (data.has("denied") && data.get("denied").getAsBoolean()) {
            String text = "\u0422\u043e\u043b\u044c\u043a\u043e \u0434\u043b\u044f \u0430\u0434\u043c\u0438\u043d\u043e\u0432";
            g.drawString(this.font, text, wx + (ww - this.font.width(text)) / 2, wy + wh / 2, 0xFFEF8A8A, false);
            return;
        }

        String target = str("targetId", "");
        if (target.isEmpty()) {
            g.drawString(this.font, "\u041a\u043e\u043c\u0443 \u0432\u044b\u0434\u0430\u0442\u044c", wx + pad, wy + 42, 0xFFA9BCCE, false);
            JsonArray players = arr("players");
            int y = wy + 56;
            int bottom = wy + wh - 10;
            for (int i = 0; i < players.size(); i++) {
                if (y + 40 > bottom) break;
                JsonObject row = players.get(i).getAsJsonObject();
                String id = row.get("id").getAsString();
                String name = row.get("name").getAsString();
                boolean banned = row.has("banned") && row.get("banned").getAsBoolean();
                boolean over = inside(mouseX, mouseY, wx + pad, y, wx + cw, y + 38);
                float lift = hoverOf("ad" + id, over);
                round(g, wx + pad, y, cw, 38, 11, ((int) (12 + lift * 22) << 24) | 0xFFFFFF);
                avatar(g, wx + pad + 5, y + 5, 26, name, 0xFFEF4444);
                g.drawString(this.font, fit(this.font, name, cw - 110), wx + pad + 38, y + 6, 0xFFF1F6FC, false);
                String info = row.get("balance").getAsString() + " \u2666 \u00b7 \u2605" + row.get("stars").getAsLong();
                g.drawString(this.font, info, wx + pad + 38, y + 20, 0xFF8FA6BC, false);
                if (banned) {
                    String pill = "\u0431\u0430\u043d";
                    int pw = this.font.width(pill) + 8;
                    round(g, wx + ww - pad - pw - 6, y + 12, pw, 13, 6, 0x33EF4444);
                    g.drawString(this.font, pill, wx + ww - pad - pw - 2, y + 15, 0xFFFFB4B4, false);
                }
                hots.add(new Hot("admin.focus", id, wx + pad, y, wx + cw, y + 38));
                y += 42;
            }
            return;
        }

        int cardY = wy + 44;
        roundGradient(g, wx + pad, cardY, cw, 64, 13, 0xFF3A1F26, 0xFF241318);
        stroke(g, wx + pad, cardY, cw, 64, 13, 0x22FFFFFF);
        String name = str("target", "\u2014");
        avatar(g, wx + pad + 8, cardY + 9, 24, name, 0xFFEF4444);
        g.drawString(this.font, fit(this.font, name, cw - 60), wx + pad + 40, cardY + 8, 0xFFF1F6FC, false);
        String bal = str("targetBalance", "0.00") + " \u2666";
        g.drawString(this.font, bal, wx + pad + 10, cardY + 34, 0xFFF7FAFF, false);
        String starLine = "\u2605 " + (long) num("targetStars", 0);
        g.drawString(this.font, starLine, wx + ww - pad - 10 - this.font.width(starLine), cardY + 34, 0xFFFBBF24, false);
        String change = "\u0441\u043c\u0435\u043d\u0438\u0442\u044c";
        g.drawString(this.font, change, wx + ww - pad - 12 - this.font.width(change), cardY + 9, 0xFFB6C6D8, false);
        hots.add(new Hot("admin.focus", "", wx + ww - pad - 70, cardY + 4, wx + ww - pad - 4, cardY + 20));

        int y = cardY + 74;
        g.drawString(this.font, "\u041d\u0430\u0447\u0438\u0441\u043b\u0438\u0442\u044c \u0430\u043b\u043c\u0430\u0437\u044b", wx + pad, y, 0xFFA9BCCE, false);
        y += 14;
        int[] presets = {1, 10, 100, 1000};
        int cwid = (cw - 3 * 5) / 4;
        for (int i = 0; i < presets.length; i++) {
            int x = wx + pad + i * (cwid + 5);
            boolean over = inside(mouseX, mouseY, x, y, x + cwid, y + 24);
            float lift = hoverOf("ag" + presets[i], over);
            round(g, x, y, cwid, 24, 8, ((int) (26 + lift * 30) << 24) | 0x22C55E);
            String label = "+" + presets[i];
            g.drawString(this.font, label, x + (cwid - this.font.width(label)) / 2, y + 8, 0xFFB7E8C9, false);
            hots.add(new Hot("admin.give", String.valueOf(presets[i]), x, y, x + cwid, y + 24));
        }

        y += 30;
        boolean overTake = inside(mouseX, mouseY, wx + pad, y, wx + pad + cwid, y + 24);
        float liftTake = hoverOf("at10", overTake);
        round(g, wx + pad, y, cwid, 24, 8, ((int) (26 + liftTake * 30) << 24) | 0xEF4444);
        String take = "\u221210";
        g.drawString(this.font, take, wx + pad + (cwid - this.font.width(take)) / 2, y + 8, 0xFFFFC9C9, false);
        hots.add(new Hot("admin.take", "10", wx + pad, y, wx + pad + cwid, y + 24));

        int sx = wx + pad + cwid + 5;
        boolean overStars = inside(mouseX, mouseY, sx, y, sx + cwid, y + 24);
        float liftStars = hoverOf("as100", overStars);
        round(g, sx, y, cwid, 24, 8, ((int) (26 + liftStars * 30) << 24) | 0xFBBF24);
        String stars = "+100 \u2605";
        g.drawString(this.font, stars, sx + (cwid - this.font.width(stars)) / 2, y + 8, 0xFFFDE7B0, false);
        hots.add(new Hot("admin.stars", "100", sx, y, sx + cwid, y + 24));

        int ox = wx + pad + (cwid + 5) * 2;
        boolean overCustom = inside(mouseX, mouseY, ox, y, ox + cw - (cwid + 5) * 2 - pad, y + 24);
        round(g, ox, y, cw - (cwid + 5) * 2 - pad, 24, 8, overCustom ? 0x33FFFFFF : 0x18FFFFFF);
        String custom = "\u0421\u0432\u043e\u044f";
        g.drawString(this.font, custom, ox + (cw - (cwid + 5) * 2 - pad - this.font.width(custom)) / 2, y + 8,
                0xFFE7EDF7, false);
        hots.add(new Hot("admin.custom", "", ox, y, ox + cw - (cwid + 5) * 2 - pad, y + 24));

        y += 34;
        boolean banned = data.has("targetBanned") && data.get("targetBanned").getAsBoolean();
        boolean overBan = inside(mouseX, mouseY, wx + pad, y, wx + cw, y + 26);
        float liftBan = hoverOf("aban", overBan);
        round(g, wx + pad, y, cw, 26, 9, banned ? 0x3322C55E : 0x33EF4444);
        String banLabel = banned ? "\u0420\u0430\u0437\u0431\u0430\u043d\u0438\u0442\u044c \u0432 \u0422\u0413" : "\u0417\u0430\u0431\u0430\u043d\u0438\u0442\u044c \u0432 \u0422\u0413";
        g.drawString(this.font, banLabel, wx + (ww - this.font.width(banLabel)) / 2, y + 9,
                banned ? 0xFFB7E8C9 : 0xFFFFB4B4, false);
        hots.add(new Hot(banned ? "admin.unban" : "admin.ban", "", wx + pad, y, wx + cw, y + 26));

        String note = "\u0414\u0435\u0431\u0430\u0433-\u043f\u0430\u043d\u0435\u043b\u044c: \u0438\u0437\u043c\u0435\u043d\u0435\u043d\u0438\u044f \u043f\u0438\u0448\u0443\u0442\u0441\u044f \u0441\u0440\u0430\u0437\u0443";
        g.drawString(this.font, fit(this.font, note, cw), wx + pad, y + 36, 0xFF5F7488, false);

        if (keypad) {
            keypad(g, wx, wy, ww, wh, mouseX, mouseY, value -> act("admin.give", value));
        }
    }
    private boolean vpnGate(GuiGraphics g, int wx, int wy, int ww, int wh, String what, int mouseX, int mouseY) {
        if (vpnActive()) return false;
        int cx = wx + ww / 2;
        int ly = wy + 82;
        round(g, cx - 24, ly - 14, 48, 48, 16, 0x22FFFFFF);
        lockBig(g, cx - 9, ly - 4, 0xFFE7EDF7);
        String title = "\u041d\u0443\u0436\u0435\u043d VPN";
        g.drawString(this.font, title, cx - this.font.width(title) / 2, ly + 44, 0xFFF1F6FC, false);
        String sub = fit(this.font, what, ww - 26);
        g.drawString(this.font, sub, cx - this.font.width(sub) / 2, ly + 58, 0xFFB6C6D8, false);

        int by = wy + wh - 72;
        boolean over = inside(mouseX, mouseY, wx + 14, by, wx + ww - 14, by + 28);
        float lift = hoverOf("vpnopen", over);
        roundGradient(g, wx + 14, by, ww - 28, 28, 11, 0xFF3DDC84, 0xFF1FA65F);
        round(g, wx + 14, by, ww - 28, 28, 11, (int) (lift * 30) << 24 | 0xFFFFFF);
        String btn = "\u041e\u0442\u043a\u0440\u044b\u0442\u044c VPN";
        g.drawString(this.font, btn, cx - this.font.width(btn) / 2, by + 10, 0xFF06231A, false);
        hots.add(new Hot("open", "vpn", wx + 14, by, wx + ww - 14, by + 28));
        String note = "\u042d\u0442\u043e \u0448\u0443\u0442\u043a\u0430: \u0442\u0440\u0430\u0444\u0438\u043a \u043d\u0438\u043a\u0443\u0434\u0430 \u043d\u0435 \u0438\u0434\u0451\u0442";
        g.drawString(this.font, fit(this.font, note, ww - 26), cx - this.font.width(fit(this.font, note, ww - 26)) / 2,
                by + 36, 0xFF5F7488, false);
        return true;
    }

    private void telegram(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        if (vpnGate(g, wx, wy, ww, wh, "\u0422\u0413 \u0440\u0430\u0431\u043e\u0442\u0430\u0435\u0442 \u0442\u043e\u043b\u044c\u043a\u043e \u0441 VPN", mouseX, mouseY)) {
            return;
        }
        int pad = 12;
        String tab = str("tab", "chats");
        int navH = 32;
        int top = wy + 42;
        int bottom = wy + wh - navH - 4;

        if ("stars".equals(tab)) {
            tgStars(g, wx, ww, top, bottom, pad, mouseX, mouseY);
        } else if ("gifts".equals(tab)) {
            tgGifts(g, wx, ww, top, bottom, pad, mouseX, mouseY);
        } else {
            tgChats(g, wx, ww, top, bottom, pad, mouseX, mouseY);
        }

        tgNav(g, wx, wy, ww, wh, navH, tab, mouseX, mouseY);
        if (tgSheet) tgGiftSheet(g, wx, wy, ww, wh, mouseX, mouseY);
        if (keypad) {
            keypad(g, wx, wy, ww, wh, mouseX, mouseY, value -> act("tg.stars.send", value));
        }
    }

    private void tgChats(GuiGraphics g, int wx, int ww, int top, int bottom, int pad, int mouseX, int mouseY) {
        String peer = str("peer", "");
        boolean bannedTg = data.has("tgBanned") && data.get("tgBanned").getAsBoolean();
        if (peer.isEmpty()) {
            chatPeer = "";
            tgSheet = false;
            JsonArray contacts = arr("contacts");
            if (contacts.size() == 0) {
                String empty = "Никого нет в сети";
                g.drawString(this.font, empty, wx + (ww - this.font.width(empty)) / 2, top + 34, 0xFF8FA6BC, false);
                return;
            }
            int y = top + 2;
            for (int i = 0; i < contacts.size(); i++) {
                if (y + 44 > bottom) break;
                JsonObject row = contacts.get(i).getAsJsonObject();
                String id = row.get("id").getAsString();
                String name = row.get("name").getAsString();
                String last = row.has("last") ? row.get("last").getAsString() : "";
                int count = row.has("gifts") ? row.get("gifts").getAsInt() : 0;
                boolean over = inside(mouseX, mouseY, wx, y, wx + ww, y + 42);
                float lift = hoverOf("tg" + id, over);
                if (lift > 0F) round(g, wx, y, ww, 42, 9, ((int) (lift * 24) << 24) | 0xFFFFFF);
                avatar(g, wx + pad, y + 7, 28, name, 0xFF29A9EB);
                int textW = ww - pad - 36 - 34;
                g.drawString(this.font, fit(this.font, name, textW), wx + pad + 36, y + 8, 0xFFF1F6FC, false);
                g.drawString(this.font, fit(this.font, last, textW), wx + pad + 36, y + 22, 0xFF8FA6BC, false);
                if (count > 0) {
                    String badge = "\u2605" + count;
                    int bw = this.font.width(badge) + 8;
                    round(g, wx + ww - pad - bw, y + 14, bw, 13, 7, 0x3329A9EB);
                    g.drawString(this.font, badge, wx + ww - pad - bw + 4, y + 17, 0xFF9FD3F5, false);
                }
                hots.add(new Hot("tg.open", id, wx, y, wx + ww, y + 42));
                y += 45;
            }
            return;
        }

        if (!peer.equals(chatPeer)) {
            chatPeer = peer;
            if (msgBox != null) msgBox.setValue("");
        }

        int inputH = 28;
        int inputY = bottom - inputH - 2;
        JsonArray rows = arr("messages");
        int y = inputY - 4;
        int leftPad = 10;
        for (int i = rows.size() - 1; i >= 0 && y > top + 2; i--) {
            JsonObject row = rows.get(i).getAsJsonObject();
            boolean mine = row.get("mine").getAsBoolean();
            String kind = row.has("kind") ? row.get("kind").getAsString() : "text";

            if (kind.startsWith("gift:")) {
                int gw = Math.min(ww - leftPad * 2, 108);
                y -= 54;
                if (y < top + 2) break;
                int bx = mine ? wx + ww - leftPad - gw : wx + leftPad;
                tgGiftCard(g, bx, y, gw, 50, kind.substring(5),
                        row.has("color") ? row.get("color").getAsString() : "#FBBF24", mine);
                continue;
            }

            boolean stars = "stars".equals(kind);
            String text = stars ? "\u2605 " + row.get("text").getAsString() : row.get("text").getAsString();
            List<String> lines = wrap(text, ww - leftPad * 2 - 46);
            int h = lines.size() * 13 + 7;
            y -= h + 3;
            if (y < top + 2) break;
            int w = 0;
            for (String line : lines) w = Math.max(w, this.font.width(line));
            w = Math.min(w + 14, ww - leftPad * 2 - 14);
            int bx = mine ? wx + ww - leftPad - w : wx + leftPad;
            int fill = stars ? (mine ? 0x55F2B33D : 0x33F2B33D) : (mine ? 0x5529A9EB : 0x24FFFFFF);
            int radius = mine ? 9 : 9;
            round(g, bx, y, w, h, radius, fill);
            if (mine) round(g, bx + w - 3, y + h - 4, 5, 4, 2, fill);
            else round(g, bx - 2, y + h - 4, 5, 4, 2, fill);
            int ty = y + 4;
            int ink = stars ? 0xFFFDE7B0 : 0xFFEAF1FA;
            for (String line : lines) {
                g.drawString(this.font, line, bx + 7, ty, ink, false);
                ty += 13;
            }
        }

        if (rows.size() == 0) {
            String empty = "Начни переписку";
            g.drawString(this.font, empty, wx + (ww - this.font.width(empty)) / 2, inputY - 22, 0xFF7E93A8, false);
        }

        if (bannedTg) {
            round(g, wx + leftPad, inputY, ww - leftPad * 2, inputH, 14, 0x2EEF4444);
            String ban = "Вы забанены в ТГ";
            g.drawString(this.font, ban, wx + (ww - this.font.width(ban)) / 2, inputY + 9, 0xFFFFB4B4, false);
            return;
        }

        round(g, wx + leftPad, inputY, ww - leftPad * 2, inputH, 14, 0x1EFFFFFF);
        int plusX = wx + leftPad + 2;
        boolean overPlus = inside(mouseX, mouseY, plusX, inputY + 2, plusX + 20, inputY + inputH - 2);
        round(g, plusX, inputY + 2, 20, inputH - 4, 10, overPlus ? 0x33FFFFFF : 0x14FFFFFF);
        String plus = "+";
        g.drawString(this.font, plus, plusX + 10 - this.font.width(plus) / 2, inputY + 9, 0xFFEAF1FA, false);
        hots.add(new Hot("tg.sheet", "", plusX, inputY + 2, plusX + 20, inputY + inputH - 2));

        int sx = wx + ww - leftPad - 22;
        if (msgBox != null) {
            msgBox.setX(wx + leftPad + 26);
            msgBox.setY(inputY + 9);
            msgBox.setWidth(sx - wx - leftPad - 32);
            msgBox.setHeight(10);
            msgBox.render(g, mouseX, mouseY, 0F);
            if (msgBox.getValue().isEmpty() && !msgBox.isFocused()) {
                g.drawString(this.font, "Сообщение", wx + leftPad + 28, inputY + 9, 0x66FFFFFF, false);
            }
        }
        boolean overSend = inside(mouseX, mouseY, sx, inputY + 2, sx + 20, inputY + inputH - 2);
        round(g, sx, inputY + 2, 20, inputH - 4, 10, overSend ? 0xFF29A9EB : 0x7729A9EB);
        String arrow = "\u27A4";
        g.drawString(this.font, arrow, sx + 10 - this.font.width(arrow) / 2, inputY + 10, 0xFFFFFFFF, false);
        hots.add(new Hot("tg.send", "", sx, inputY + 2, sx + 20, inputY + inputH - 2));
        hots.add(new Hot("tg.input", "", wx + leftPad + 24, inputY, sx - 4, inputY + inputH));
    }

    private void tgNav(GuiGraphics g, int wx, int wy, int ww, int wh, int navH, String tab, int mouseX, int mouseY) {
        int y = wy + wh - navH;
        round(g, wx, y, ww, navH, 0, 0xE610141A);
        g.fill(wx, y, wx + ww, y + 1, 0x18FFFFFF);
        String[] ids = {"chats", "stars", "gifts"};
        String[] labels = {"\u0427\u0430\u0442\u044B", "\u0417\u0432\u0451\u0437\u0434\u044B", "\u041f\u043e\u0434\u0430\u0440\u043a\u0438"};
        int cw = ww / 3;
        for (int i = 0; i < 3; i++) {
            int x = wx + i * cw;
            boolean active = ids[i].equals(tab);
            int ink = active ? 0xFF29A9EB : 0xFF8095A8;
            if (active) round(g, x + cw / 2 - 11, y + 3, 22, 2, 1, 0xFF29A9EB);
            String label = labels[i];
            g.drawString(this.font, label, x + (cw - this.font.width(label)) / 2, y + 13, ink, false);
            hots.add(new Hot("tg.tab", ids[i], x, y, x + cw, y + navH));
        }
    }

    private void tgStars(GuiGraphics g, int wx, int ww, int top, int bottom, int pad, int mouseX, int mouseY) {
        round(g, wx + pad, top, ww - pad * 2, 52, 14, 0x33F2B33D);
        stroke(g, wx + pad, top, ww - pad * 2, 52, 14, 0x55F2B33D);
        starGlyph(g, wx + pad + 18, top + 26, 9, 0xFFFBBF24);
        big(g, String.valueOf((long) num("stars", 0)), wx + pad + 32, top + 12, 0xFFFDF3DA);
        g.drawString(this.font, "\u0437\u0432\u0451\u0437\u0434 \u043d\u0430 \u0441\u0447\u0435\u0442\u0443", wx + pad + 32, top + 38,
                0xFFC0A46B, false);

        int y = top + 60;
        g.drawString(this.font, "\u041a\u0443\u043f\u0438\u0442\u044c \u0437\u0432\u0451\u0437\u0434\u044b", wx + pad, y, 0xFFA9BCCE, false);
        y += 14;
        JsonArray packs = arr("packs");
        int rowH = 38;
        for (int i = 0; i < packs.size(); i++) {
            if (y + rowH > bottom) break;
            JsonObject pack = packs.get(i).getAsJsonObject();
            String index = String.valueOf(pack.get("i").getAsInt());
            long count = pack.get("stars").getAsLong();
            String cost = pack.get("cost").getAsString() + " \u2666";
            boolean can = pack.has("can") && pack.get("can").getAsBoolean();
            boolean over = inside(mouseX, mouseY, wx + pad, y, wx + ww - pad, y + 32);
            float lift = hoverOf("sp" + index, over);
            round(g, wx + pad, y, ww - pad * 2, 32, 10, ((int) (18 + lift * 22) << 24) | 0xFFFFFF);
            starGlyph(g, wx + pad + 16, y + 16, 7, 0xFFFBBF24);
            String amount = count + " \u2605";
            g.drawString(this.font, amount, wx + pad + 30, y + 11, 0xFFFDF3DA, false);
            g.drawString(this.font, cost, wx + ww - pad - 10 - this.font.width(cost), y + 11,
                    can ? 0xFFB7E8C9 : 0xFF8A6A6A, false);
            hots.add(new Hot("tg.stars.buy", index, wx + pad, y, wx + ww - pad, y + 32));
            y += rowH;
        }
        String hint = "1 \u2666 = 50 \u2605 \u00b7 \u0437\u0432\u0451\u0437\u0434\u044b \u043d\u0443\u0436\u043d\u044b \u0434\u043b\u044f \u043f\u043e\u0434\u0430\u0440\u043a\u043e\u0432";
        g.drawString(this.font, fit(this.font, hint, ww - pad * 2), wx + pad, bottom - 12, 0xFF7E93A8, false);
    }

    private void tgGifts(GuiGraphics g, int wx, int ww, int top, int bottom, int pad, int mouseX, int mouseY) {
        JsonArray box = arr("gifts");
        g.drawString(this.font, "\u041c\u043e\u0438 \u043f\u043e\u0434\u0430\u0440\u043a\u0438: " + box.size(), wx + pad, top + 2, 0xFFA9BCCE, false);
        if (box.size() == 0) {
            String empty = "\u041f\u043e\u043a\u0430 \u043d\u0438\u0447\u0435\u0433\u043e \u043d\u0435\u0442";
            g.drawString(this.font, empty, wx + (ww - this.font.width(empty)) / 2, top + 40, 0xFF7E93A8, false);
            String sub = "\u041e\u0442\u043a\u0440\u043e\u0439 \u0447\u0430\u0442 \u0438 \u043d\u0430\u0436\u043c\u0438 +";
            g.drawString(this.font, sub, wx + (ww - this.font.width(sub)) / 2, top + 54, 0xFF5F7488, false);
            return;
        }
        int y = top + 16;
        for (int i = box.size() - 1; i >= 0; i--) {
            if (y + 40 > bottom) break;
            JsonObject row = box.get(i).getAsJsonObject();
            boolean mine = row.get("mine").getAsBoolean();
            int tint = color(row.has("color") ? row.get("color").getAsString() : "#FBBF24", 0xFFFBBF24);
            round(g, wx + pad, y, ww - pad * 2, 36, 11, 0x1AFFFFFF);
            round(g, wx + pad + 5, y + 5, 26, 26, 13, (0x33 << 24) | (tint & 0xFFFFFF));
            giftGlyph(g, row.get("gift").getAsString(), wx + pad + 18, y + 18, tint);
            g.drawString(this.font, fit(this.font, row.get("name").getAsString(), ww - pad * 2 - 70),
                    wx + pad + 38, y + 7, 0xFFF1F6FC, false);
            String who = (mine ? "\u0432\u044b \u2192 " : "\u0432\u0430\u043c \u043e\u0442 ") + row.get("peer").getAsString();
            g.drawString(this.font, fit(this.font, who, ww - pad * 2 - 70), wx + pad + 38, y + 20, 0xFF8FA6BC, false);
            String time = row.get("time").getAsString();
            g.drawString(this.font, time, wx + ww - pad - 6 - this.font.width(time), y + 7, 0xFF7E93A8, false);
            y += 40;
        }
    }

    private void tgGiftCard(GuiGraphics g, int x, int y, int w, int h, String id, String colorHex, boolean mine) {
        int tint = color(colorHex, 0xFFFBBF24);
        int bg = mine ? 0x5529A9EB : 0x22FFFFFF;
        round(g, x, y, w, h, 11, bg);
        round(g, x + 6, y + 6, h - 12, h - 12, (h - 12) / 2, (0x44 << 24) | (tint & 0xFFFFFF));
        giftGlyph(g, id, x + 6 + (h - 12) / 2, y + h / 2, tint);
        g.drawString(this.font, giftName(id), x + h - 2, y + 12, 0xFFFDE7B0, false);
        g.drawString(this.font, "\u041f\u043e\u0434\u0430\u0440\u043e\u043a", x + h - 2, y + 26, 0xFFB9C7D6, false);
    }

    private void tgGiftSheet(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        int h = 196;
        int pad = 12;
        int y = wy + wh - h - 6;
        round(g, wx + 4, y, ww - 8, h, 16, 0xF21A2029);
        stroke(g, wx + 4, y, ww - 8, h, 16, 0x33FFFFFF);
        g.drawString(this.font, "\u041f\u043e\u0434\u0430\u0440\u0438\u0442\u044c", wx + pad, y + 8, 0xFFF1F6FC, false);
        long have = (long) num("stars", 0);
        String balance = "\u2605 " + have;
        g.drawString(this.font, balance, wx + ww - pad - this.font.width(balance), y + 8, 0xFFFBBF24, false);

        long[] amounts = {10L, 25L, 50L, 100L};
        int cw = (ww - pad * 2 - 3 * 6) / 4;
        for (int i = 0; i < amounts.length; i++) {
            int x = wx + pad + i * (cw + 6);
            boolean over = inside(mouseX, mouseY, x, y + 22, x + cw, y + 42);
            float lift = hoverOf("sg" + i, over);
            round(g, x, y + 22, cw, 20, 8, ((int) (20 + lift * 26) << 24) | 0xF2B33D);
            String label = "\u2605" + amounts[i];
            g.drawString(this.font, label, x + (cw - this.font.width(label)) / 2, y + 28, 0xFFFDF3DA, false);
            hots.add(new Hot("tg.stars.send", String.valueOf(amounts[i]), x, y + 22, x + cw, y + 42));
        }

        JsonArray catalog = arr("catalog");
        int gw = (ww - pad * 2 - 3 * 5) / 4;
        int gh = 52;
        int gy = y + 48;
        for (int i = 0; i < catalog.size() && i < 8; i++) {
            JsonObject gift = catalog.get(i).getAsJsonObject();
            int col = i % 4;
            int rowIndex = i / 4;
            int x = wx + pad + col * (gw + 5);
            int cy = gy + rowIndex * (gh + 5);
            String id = gift.get("id").getAsString();
            int tint = color(gift.get("color").getAsString(), 0xFFFBBF24);
            boolean can = gift.has("can") && gift.get("can").getAsBoolean();
            boolean over = inside(mouseX, mouseY, x, cy, x + gw, cy + gh);
            float lift = hoverOf("g" + id, over);
            round(g, x, cy, gw, gh, 10, ((int) (16 + lift * 22) << 24) | 0xFFFFFF);
            round(g, x + gw / 2 - 11, cy + 5, 22, 22, 11, (0x33 << 24) | (tint & 0xFFFFFF));
            giftGlyph(g, id, x + gw / 2, cy + 16, tint);
            String name = fit(this.font, gift.get("name").getAsString(), gw - 4);
            g.drawString(this.font, name, x + (gw - this.font.width(name)) / 2, cy + 29, 0xFFE7EDF7, false);
            String price = "\u2605" + gift.get("price").getAsLong();
            g.drawString(this.font, price, x + (gw - this.font.width(price)) / 2, cy + 40,
                    can ? 0xFFFBBF24 : 0xFF7E6A5A, false);
            hots.add(new Hot("tg.gift", id, x, cy, x + gw, cy + gh));
        }
        String close = "\u2715";
        hots.add(new Hot("tg.sheet", "", wx + ww - pad - 16, y + 2, wx + ww - pad + 4, y + 18));
        g.drawString(this.font, close, wx + ww - pad - 12, y + 8, 0xFF8FA6BC, false);

        int customY = y + h - 26;
        boolean overCustom = inside(mouseX, mouseY, wx + pad, customY, wx + ww - pad, customY + 20);
        round(g, wx + pad, customY, ww - pad * 2, 20, 8, overCustom ? 0x33FFFFFF : 0x14FFFFFF);
        String custom = "\u0421\u0432\u043e\u044f \u0441\u0443\u043c\u043c\u0430 \u2605";
        g.drawString(this.font, custom, wx + (ww - this.font.width(custom)) / 2, customY + 6, 0xFFFDE7B0, false);
        hots.add(new Hot("tg.custom", "", wx + pad, customY, wx + ww - pad, customY + 20));
    }

    private String giftName(String id) {
        return switch (id) {
            case "teddy" -> "\u041c\u0438\u0448\u043a\u0430";
            case "cake" -> "\u0422\u043e\u0440\u0442";
            case "flower" -> "\u0411\u0443\u043a\u0435\u0442";
            case "rocket" -> "\u0420\u0430\u043a\u0435\u0442\u0430";
            case "cup" -> "\u041a\u0443\u0431\u043e\u043a";
            case "star" -> "\u0417\u0432\u0435\u0437\u0434\u0430";
            case "ring" -> "\u041a\u043e\u043b\u044c\u0446\u043e";
            case "crown" -> "\u041a\u043e\u0440\u043e\u043d\u0430";
            default -> "\u041f\u043e\u0434\u0430\u0440\u043e\u043a";
        };
    }

    private static void avatar(GuiGraphics g, int x, int y, int size, String name, int tint) {
        round(g, x, y, size, size, size / 2, (0x40 << 24) | (tint & 0xFFFFFF));
        if (name.isEmpty()) return;
        String letter = name.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
        Minecraft minecraft = Minecraft.getInstance();
        int w = minecraft.font.width(letter);
        g.drawString(minecraft.font, letter, x + (size - w) / 2, y + size / 2 - 4, 0xFFF1F6FC, false);
    }

    private static void starGlyph(GuiGraphics g, int cx, int cy, int r, int color) {
        g.fill(cx - 1, cy - r, cx + 1, cy + r, color);
        g.fill(cx - r, cy - 1, cx + r, cy + 1, color);
        for (int i = 0; i < r; i++) {
            int d = r - i;
            g.fill(cx - d, cy - i, cx - d + 1, cy - i + 1, color);
            g.fill(cx + d, cy - i, cx + d + 1, cy - i + 1, color);
            g.fill(cx - d, cy + i, cx - d + 1, cy + i + 1, color);
            g.fill(cx + d, cy + i, cx + d + 1, cy + i + 1, color);
        }
    }

    private static void giftGlyph(GuiGraphics g, String id, int cx, int cy, int color) {
        switch (id) {
            case "teddy" -> {
                round(g, cx - 5, cy - 6, 4, 4, 2, color);
                round(g, cx + 1, cy - 6, 4, 4, 2, color);
                round(g, cx - 6, cy - 4, 12, 11, 5, color);
            }
            case "cake" -> {
                g.fill(cx - 6, cy - 2, cx + 6, cy + 6, color);
                g.fill(cx - 1, cy - 7, cx + 1, cy - 2, color);
                g.fill(cx - 1, cy - 9, cx + 1, cy - 8, 0xFFFFE08A);
            }
            case "flower" -> {
                round(g, cx - 6, cy - 6, 5, 5, 3, color);
                round(g, cx + 1, cy - 6, 5, 5, 3, color);
                round(g, cx - 3, cy - 2, 6, 6, 3, color);
                g.fill(cx - 1, cy + 2, cx + 1, cy + 8, color);
            }
            case "rocket" -> {
                g.fill(cx - 2, cy - 8, cx + 2, cy + 4, color);
                g.fill(cx - 4, cy + 2, cx - 2, cy + 6, color);
                g.fill(cx + 2, cy + 2, cx + 4, cy + 6, color);
                g.fill(cx - 1, cy + 5, cx + 1, cy + 8, 0xFFFFB45A);
            }
            case "cup" -> {
                g.fill(cx - 5, cy - 6, cx + 5, cy + 4, color);
                g.fill(cx - 3, cy + 4, cx + 3, cy + 6, color);
                g.fill(cx - 4, cy + 6, cx + 4, cy + 8, color);
                g.fill(cx + 5, cy - 4, cx + 7, cy - 1, color);
            }
            case "star" -> starGlyph(g, cx, cy, 7, color);
            case "ring" -> {
                stroke(g, cx - 6, cy - 2, 12, 10, 5, color);
                g.fill(cx - 2, cy - 7, cx + 2, cy - 4, color);
            }
            case "crown" -> {
                g.fill(cx - 7, cy - 1, cx + 7, cy + 5, color);
                g.fill(cx - 7, cy - 6, cx - 5, cy - 1, color);
                g.fill(cx - 1, cy - 7, cx + 1, cy - 1, color);
                g.fill(cx + 5, cy - 6, cx + 7, cy - 1, color);
            }
            default -> round(g, cx - 5, cy - 5, 10, 10, 3, color);
        }
    }

    private void facetime(GuiGraphics g, int wx, int wy, int ww, int wh, int mouseX, int mouseY) {
        header(g, wx, wy, ww);
        if (!vpnActive()) calling = false;
        if (vpnGate(g, wx, wy, ww, wh, "FaceTime \u0440\u0430\u0431\u043e\u0442\u0430\u0435\u0442 \u0442\u043e\u043b\u044c\u043a\u043e \u0441 VPN",
                mouseX, mouseY)) {
            return;
        }
        long now = System.currentTimeMillis();
        int cx = wx + ww / 2;
        if (calling) {
            roundGradient(g, wx + 4, wy + 34, ww - 8, wh - 38, 16, 0xFF12301F, 0xFF07130C);
            int r = 34;
            round(g, cx - r, wy + 58, r * 2, r * 2, r, 0x333BD07A);
            String initials = callName.isEmpty() ? "?" : callName.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
            big(g, initials, cx - 6, wy + 84, 0xFFF1F6FC);
            String name = fit(this.font, callName, ww - 30);
            g.drawString(this.font, name, cx - this.font.width(name) / 2, wy + 136, 0xFFF1F6FC, false);
            long elapsed = now - callAt;
            String status = elapsed < 2000L ? "\u0412\u044b\u0437\u043e\u0432\u2026" : duration(elapsed - 2000L);
            g.drawString(this.font, status, cx - this.font.width(status) / 2, wy + 150,
                    elapsed < 2000L ? 0xFFFBBF24 : 0xFF7DE38D, false);

            int by = wy + wh - 70;
            int bw = 54;
            boolean overEnd = inside(mouseX, mouseY, cx - bw / 2, by, cx + bw / 2, by + 36);
            round(g, cx - bw / 2, by, bw, 36, 14, overEnd ? 0xFFF05252 : 0xFFD93B41);
            g.fill(cx - 6, by + 22, cx + 6, by + 25, 0xFFFFFFFF);
            g.fill(cx - 3, by + 19, cx + 3, by + 28, 0xFFFFFFFF);
            g.fill(cx + 4, by + 21, cx + 7, by + 26, 0xFFFFFFFF);
            hots.add(new Hot("ft.end", "", cx - bw / 2, by, cx + bw / 2, by + 36));

            int mx = cx - bw / 2 - 46;
            boolean overMute = inside(mouseX, mouseY, mx, by + 2, mx + 32, by + 34);
            round(g, mx, by + 2, 32, 32, 14, muted ? 0x55EF4444 : (overMute ? 0x33FFFFFF : 0x1EFFFFFF));
            String mark = muted ? "\u2715" : "\u266A";
            g.drawString(this.font, mark, mx + 16 - this.font.width(mark) / 2, by + 13, 0xFFF1F6FC, false);
            hots.add(new Hot("ft.mute", "", mx, by + 2, mx + 32, by + 34));

            int vx = cx + bw / 2 + 14;
            round(g, vx, by + 2, 32, 32, 14, 0x1EFFFFFF);
            g.fill(vx + 10, by + 12, vx + 20, by + 24, 0xFFB6C6D8);
            g.fill(vx + 20, by + 15, vx + 25, by + 21, 0xFFB6C6D8);
            return;
        }

        g.drawString(this.font, "\u041a\u043e\u043c\u0443 \u043f\u043e\u0437\u0432\u043e\u043d\u0438\u0442\u044c", wx + 12, wy + 42, 0xFFA9BCCE, false);
        JsonArray contacts = arr("contacts");
        if (contacts.size() == 0) {
            String empty = "\u041d\u0438\u043a\u043e\u0433\u043e \u043d\u0435\u0442 \u0432 \u0441\u0435\u0442\u0438";
            g.drawString(this.font, empty, cx - this.font.width(empty) / 2, wy + wh / 2, 0xFF7E93A8, false);
            return;
        }
        int y = wy + 58;
        int bottom = wy + wh - 10;
        for (int i = 0; i < contacts.size(); i++) {
            if (y + 46 > bottom) break;
            JsonObject row = contacts.get(i).getAsJsonObject();
            String name = row.get("name").getAsString();
            boolean over = inside(mouseX, mouseY, wx + 12, y, wx + ww - 12, y + 42);
            float lift = hoverOf("ft" + name, over);
            round(g, wx + 12, y, ww - 24, 42, 12, ((int) (12 + lift * 20) << 24) | 0xFFFFFF);
            avatar(g, wx + 18, y + 7, 28, name, 0xFF3BD07A);
            g.drawString(this.font, fit(this.font, name, ww - 110), wx + 54, y + 10, 0xFFF1F6FC, false);
            g.drawString(this.font, "\u0432 \u0441\u0435\u0442\u0438", wx + 54, y + 23, 0xFF8FA6BC, false);
            int vx = wx + ww - 40;
            round(g, vx, y + 10, 24, 22, 9, 0x333BD07A);
            g.fill(vx + 6, y + 14, vx + 15, y + 28, 0xFF7DE38D);
            g.fill(vx + 15, y + 17, vx + 19, y + 25, 0xFF7DE38D);
            hots.add(new Hot("ft.call", name, wx + 12, y, wx + ww - 12, y + 42));
            y += 48;
        }
    }

    private List<String> wrap(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String probe = line.length() == 0 ? word : line + " " + word;
            if (this.font.width(probe) > maxWidth && line.length() > 0) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(probe);
            }
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines;
    }

    private static String duration(long millis) {
        long total = Math.max(0L, millis) / 1000L;
        long minutes = total / 60L;
        long seconds = total % 60L;
        return (minutes < 10 ? "0" : "") + minutes + ":" + (seconds < 10 ? "0" : "") + seconds;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int mx = (int) event.x();
        int my = (int) event.y();
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);

        if ("contracts".equals(app) && "contracts".equals(str("sheet", ""))
                && inside(mx, my, panelX(0) + 0, 0, 0, 0)) {
            // лист закрывается кнопкой «Новый договор»
        }

        for (Hot key : keys) {
            if (!inside(mx, my, key.x1(), key.y1(), key.x2(), key.y2())) continue;
            pressKey(key.action());
            return true;
        }

        for (Hot hot : hots) {
            if (!inside(mx, my, hot.x1(), hot.y1(), hot.x2(), hot.y2())) continue;
            switch (hot.action()) {
                case "keypad" -> {
                    keypad = true;
                    amount = "";
                    pendingAction = switch (app) {
                        case "transfer", "transfer.send" -> "transfer.send";
                        case "casino" -> "casino.bet";
                        case "contracts" -> "contract.send";
                        case "telegram" -> "tg.stars.send";
                        default -> "bank.do";
                    };
                }
                case "keypad.contract" -> {
                    keypad = true;
                    amount = "";
                    pendingAction = "contract.send";
                }
                case "search" -> {
                    if (search != null) search.setFocused(true);
                }
                case "sheet" -> contractSheet = true;
                default -> {
                    if (!local(hot.action(), hot.arg())) act(hot.action(), hot.arg());
                }
            }
            return true;
        }

        if ("contracts".equals(app)) {
            // клик по кнопке «Новый договор» расширяет лист
            int pad = 12;
            int newY = 0;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private int panelX(int unused) {
        return px();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scrollTarget -= scrollY * 24;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (msgBox != null && "telegram".equals(app) && msgBox.isFocused()) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                local("tg.send", "");
                return true;
            }
            if (msgBox.keyPressed(event)) return true;
        }
        if (search != null && "market".equals(app) && search.isFocused()) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                act("market.query", search.getValue());
                return true;
            }
            if (search.keyPressed(event)) return true;
        }
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            if (keypad) {
                keypad = false;
                return true;
            }
            if (!"home".equals(app)) {
                act("back", "");
                return true;
            }
            close();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (msgBox != null && "telegram".equals(app) && msgBox.isFocused() && msgBox.charTyped(event)) return true;
        if (search != null && "market".equals(app) && search.isFocused() && search.charTyped(event)) {
            return true;
        }
        return super.charTyped(event);
    }

    private void close() {
        open = null;
        if (this.minecraft != null) this.minecraft.setScreen(null);
    }

    @Override
    public void onClose() {
        open = null;
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
