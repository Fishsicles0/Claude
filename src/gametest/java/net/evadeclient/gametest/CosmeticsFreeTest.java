package net.evadeclient.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.cosmetics.CosmeticItem;
import net.evadeclient.cosmetics.CosmeticsApi;
import net.evadeclient.cosmetics.CosmeticsCatalog;
import net.evadeclient.cosmetics.CosmeticsEngine;
import net.evadeclient.cosmetics.Loadout;
import net.evadeclient.cosmetics.PlayerCosmetics;
import net.evadeclient.cosmetics.Rarity;
import net.evadeclient.cosmetics.Slot;
import net.evadeclient.cosmetics.Wardrobe;
import net.evadeclient.module.misc.Cosmetics;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Free cosmetics and the cosmetics privacy rules: every item (regular and special) is free for every Evade player (price 0,
 * owned with no account or purchase check, wearable without test mode), an item priced above 0 still needs owning, the
 * client asks evadeclient.com nothing while the Cosmetics mod is off, asks once when it is turned on and again after an
 * equip, has no timed /me poll, and keeps "wears nothing" answers for five minutes. Against a mock evadeclient.com.
 */
public final class CosmeticsFreeTest {
    private CosmeticsFreeTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    /** Every call the mock evadeclient.com gets, as "METHOD path". */
    private static final List<String> CALLS = new CopyOnWriteArrayList<>();

    private static CompletableFuture<JsonObject> mock(String method, String path, JsonObject body, String token) {
        CALLS.add(method + " " + path);
        String answer = switch (path) {
            case "me" -> "{\"owned\":[],\"equipped\":{}}";
            case "equip" -> "{\"ok\":true,\"equipped\":{}}";
            case "catalog" -> "{\"version\":\"free-test\",\"items\":[]}";
            default -> "{}";
        };
        return CompletableFuture.completedFuture(JsonParser.parseString(answer).getAsJsonObject());
    }

    private static long count(String call) { return CALLS.stream().filter(call::equals).count(); }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.runOnClient(c -> {
            CosmeticsCatalog.ignoreRemoteForTest = true;
            CosmeticsCatalog.loadBundled();
            CosmeticsApi.transport = CosmeticsFreeTest::mock;
            Wardrobe.setTestMode(false);
            Wardrobe.resetForTest();
            Wardrobe.applyMe(JsonParser.parseString("{\"owned\":[]}").getAsJsonObject());
            if (!Cosmetics.get().isEnabled()) Cosmetics.get().setEnabled(true);
        });

        // ---- prices: every cosmetic is free for everyone (Evade 3.2), capes, special and animated items included
        String prices = ctx.computeOnClient(c -> {
            StringBuilder b = new StringBuilder();
            int all = 0, special = 0;
            for (CosmeticItem i : CosmeticsCatalog.all()) {
                if (!i.bundled) continue;
                all++;
                if (i.rarity == Rarity.SPECIAL) special++;
                if (i.priceCents != 0 || !i.free()) b.append(i.id).append("=notfree ");
            }
            return all + "/" + special + " " + b;
        });
        String[] pc = prices.split(" ", 2)[0].split("/");
        check(prices.endsWith(" ") && prices.split(" ", 2)[1].isEmpty() && Integer.parseInt(pc[0]) >= 100 && Integer.parseInt(pc[1]) >= 10,
                "Free cosmetics: every item (regular and special) is priced 0 and free (" + prices + ")");

        // ---- ownership: no test mode, nothing owned, no account: every item is still yours
        String owns = ctx.computeOnClient(c -> {
            StringBuilder b = new StringBuilder();
            for (CosmeticItem i : CosmeticsCatalog.all()) {
                if (!i.bundled) continue;
                if (!Wardrobe.owns(i.id)) b.append(i.id).append(' ');
            }
            return Wardrobe.testMode() + "|" + Wardrobe.owned().size() + "|" + b;
        });
        check(owns.equals("false|0|"), "Free cosmetics: every item is owned by everyone without an account or purchase (" + owns + ")");
        // an item priced above 0 (should one ever come back) still needs owning
        String paid = ctx.computeOnClient(c -> {
            CosmeticsCatalog.ignoreRemoteForTest = false;
            CosmeticsCatalog.mergeRemote(JsonParser.parseString("{\"version\":\"paid-test\",\"items\":[{\"id\":\"aurora_wings\",\"name\":\"Aurora Wings\",\"slot\":\"WINGS\",\"rarity\":\"regular\",\"priceCents\":250,\"currency\":\"USD\",\"partner\":null,\"assets\":{\"base\":\"https://evadeclient.com/cosmetics/aurora_wings/\",\"files\":{}}}]}").getAsJsonObject());
            CosmeticsCatalog.ignoreRemoteForTest = true;
            CosmeticItem w = CosmeticsCatalog.get("aurora_wings");
            String r = (w == null ? "null" : w.priceCents + "|" + w.free() + "|" + Wardrobe.owns("aurora_wings"));
            CosmeticsCatalog.loadBundled();
            return r;
        });
        check(paid.equals("250|false|false"), "Free cosmetics: an item priced above 0 is not free and not owned (" + paid + ")");
        String worn = ctx.computeOnClient(c -> {
            boolean cape = Wardrobe.equip(Slot.CAPE, "hearthfire_cape", -1);
            boolean wings = Wardrobe.equip(Slot.WINGS, "aurora_wings", -1);
            return cape + "|" + wings + "|" + Wardrobe.renderLoadout().get(Slot.CAPE) + "|" + Wardrobe.renderLoadout().get(Slot.WINGS);
        });
        check(worn.startsWith("true|true|") && worn.contains("hearthfire_cape") && worn.contains("aurora_wings"),
                "Free cosmetics: a special cape and wings are worn and drawn without test mode or an account (" + worn + ")");

        // ---- equipping tells evadeclient.com, then asks /me once the change has landed
        ctx.waitTicks(5);
        check(count("POST equip") >= 1 && count("GET me") >= 1, "Cosmetics: an equip is saved, then /me is asked again " + CALLS);

        // ---- Cosmetics mod off: nothing at all is asked, not even on a forced refresh, a join-style refresh or a tick
        ctx.runOnClient(c -> { Cosmetics.get().setEnabled(false); CALLS.clear(); });
        ctx.runOnClient(c -> {
            Wardrobe.refresh(true);
            CosmeticsEngine.refreshAll();
            CosmeticsEngine.refreshCatalog();
            Wardrobe.equip(Slot.CAPE, "galaxy_flow_cape", -1);
        });
        ctx.waitTicks(120); // also past the 5 s that merges a join and an enable into one refresh
        check(CALLS.isEmpty(), "Cosmetics: with the mod off nothing is sent to evadeclient.com " + CALLS);

        // ---- turned on in a world: asks once; then no timed poll while it stays on
        ctx.runOnClient(c -> Cosmetics.get().setEnabled(true));
        ctx.waitTicks(5);
        long me = count("GET me");
        // the cape picked while the mod was off is sent now, and the answer to that is asked for once
        // (plus the catalog, when the last one is over a minute old: a slow machine gets here that late)
        check(count("GET catalog") <= 1 && CALLS.stream().filter(x -> !x.equals("GET catalog")).toList().equals(List.of("GET me", "POST equip", "GET me")),
                "Cosmetics: turning the mod on asks for your cosmetics once and saves what you picked meanwhile " + CALLS);
        ctx.waitTicks(60);
        check(count("GET me") == me, "Cosmetics: no timed /me poll while the mod is on " + CALLS);

        // ---- other players: "wears something" is asked about again after a minute, "wears nothing" after five
        String ttl = ctx.computeOnClient(c -> {
            Loadout some = Loadout.EMPTY.with(Slot.CAPE, new Loadout.Worn("ember_mantle", -1));
            return PlayerCosmetics.staleForTest(some, 61_000) + "," + PlayerCosmetics.staleForTest(Loadout.EMPTY, 61_000) + ","
                    + PlayerCosmetics.staleForTest(Loadout.EMPTY, 4 * 60_000) + "," + PlayerCosmetics.staleForTest(Loadout.EMPTY, 5 * 60_000 + 1);
        });
        check(ttl.equals("true,false,false,true"), "Cosmetics: empty answers are kept 5 minutes, others 1 (" + ttl + ")");

        // ---- clean up
        ctx.runOnClient(c -> {
            Wardrobe.resetForTest();
            Wardrobe.applyMe(JsonParser.parseString("{\"owned\":[]}").getAsJsonObject());
            CosmeticsApi.transport = CosmeticsApi.NETWORK;
            PlayerCosmetics.clear();
        });
        CALLS.clear();
    }
}
