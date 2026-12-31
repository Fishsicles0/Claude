package net.evadeclient.module.misc;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.EvadeClient;
import net.evadeclient.command.CommandManager;
import net.evadeclient.cosmetics.CosmeticFx;
import net.evadeclient.cosmetics.CosmeticsEngine;
import net.evadeclient.cosmetics.EmoteWheelScreen;
import net.evadeclient.cosmetics.Emotes;
import net.evadeclient.cosmetics.PlayerCosmetics;
import net.evadeclient.cosmetics.Wardrobe;
import net.evadeclient.cosmetics.WardrobeScreen;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.StatusSetting;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.entity.Entity;

import java.util.List;

/**
 * Evade cosmetics: capes, wings, hats, masks, back items, auras, trails, pets, emotes, kill and win effects and item
 * skins, picked in the Wardrobe. Only other Evade players see yours (vanilla players see nothing), nothing changes
 * your hitbox or size, and servers can switch them off with the "Cosmetics" server rule.
 */
public class Cosmetics extends Module {
    public final BooleanSetting showMine = add(new BooleanSetting("Show My Cosmetics", true)
            .describe("Show your own cosmetics in third person, in your inventory and in the Wardrobe."));
    public final BooleanSetting showOthers = add(new BooleanSetting("Show Others' Cosmetics", true)
            .describe("Show the cosmetics other Evade players near you are wearing."));
    public final BooleanSetting hideInCombat = add(new BooleanSetting("Hide In Combat", true)
            .describe("Hide every cosmetic for a few seconds after you hit something or take damage."));
    public final BooleanSetting outfitsOverArmour = add(new BooleanSetting("Outfits Over Armour", true)
            .describe("Show full-body outfits while wearing armour (the armour is drawn under the outfit, so it isn't seen)."));
    public final NumberSetting particles = add(new NumberSetting("Particle Amount", 100, 0, 100, 10)
            .describe("How many particles auras, trails and effects make, in %. 0 turns cosmetic particles off."));
    public final BooleanSetting killEffectMobs = add(new BooleanSetting("Kill Effect On Mobs", false)
            .describe("Your Wardrobe kill effect also plays when you kill a mob or animal, not only a player."));
    public final BooleanSetting killEffectSound = add(new BooleanSetting("Kill Effect Sound", true)
            .describe("A sound that matches your kill or win effect. Only you hear it."));
    public final NumberSetting distance = add(new NumberSetting("Render Distance", 32, 8, 64, 4)
            .describe("How far away, in blocks, other players' cosmetics are still drawn."));
    public final ModeSetting capeMotion = add(new ModeSetting("Cape Motion", "Rigid", "Rigid", "Cloth")
            .describe("Rigid swings a cape in one piece, like Minecraft's own. Cloth lets it bend and ripple with your speed and falls. Only how capes look to you."));
    public final BooleanSetting capeOnElytra = add(new BooleanSetting("Cape On Elytra", true)
            .describe("An elytra carries the art of the Evade cape worn with it, on you and on other Evade players."));
    public final KeySetting emoteKey = add(new KeySetting("Emote Wheel Key", InputConstants.KEY_Y)
            .describe("Opens the emote wheel. Moving, attacking or taking damage ends an emote."));
    public final BooleanSetting otherCapes = add(new BooleanSetting("Other Capes", false)
            .describe("Shows capes players got elsewhere (OptiFine and MinecraftCapes) on players without a Minecraft cape. Off by default: it asks those public cape services about the players you meet."));
    public final StatusSetting skins = add((StatusSetting) new StatusSetting("Skin Library", () -> "Open", "click: open")
            .onClick(net.evadeclient.skins.SkinLibraryScreen::openFromCurrent)
            .describe("Change your Minecraft skin and cape in game, no restart: saved skins, skins by player name, and the capes Mojang gave you (also .skins)."));
    public final StatusSetting account = add(new StatusSetting("Account", Wardrobe::status, "auto")
            .describe("Whether you are signed in to Evade cosmetics, which other Evade players need to see what you wear."));

    private boolean emoteKeyWasDown;
    private int ticks;

    public Cosmetics() {
        super("Cosmetics", "Evade capes, wings, hats, pets, emotes and effects, seen only by other Evade players.", Category.VISUALS);
        setEnabled(true);
        CosmeticsEngine.init(this);
    }

    @Override
    public void onTick() {
        ticks++;
        boolean oc = otherCapes.get();
        if (net.evadeclient.cosmetics.OtherCapes.enabled != oc) {
            net.evadeclient.cosmetics.OtherCapes.enabled = oc;
            if (!oc) net.evadeclient.cosmetics.OtherCapes.clear();
        }
        if (ticks % 20 == 0) {
            if (showOthers.get()) {
                net.evadeclient.cosmetics.CosmeticSync.tick(mc, distance.get());
                PlayerCosmetics.tick(mc, distance.get());
            }
            Wardrobe.tick(); // finishes a /me that waited for the sign-in; there is no timed poll
        }
        Emotes.tick(mc);
        CosmeticFx.tick(mc, this);
        boolean down = emoteKey.isDown();
        if (down && !emoteKeyWasDown && mc.screen == null) EmoteWheelScreen.open();
        emoteKeyWasDown = down;
    }

    @Override
    public void onAttack(Entity target) {
        Emotes.onAttack();
        CosmeticFx.onAttack(target);
    }

    @Override
    public void onServerPacket(Packet<?> packet) {
        if (isEnabled()) CosmeticFx.onServerPacket(packet);
    }

    /** Turned on in a world (or the world loaded with it on): ask for the catalog and your items now. */
    @Override
    protected void onEnable() {
        CosmeticsEngine.refreshAll();
    }

    @Override
    protected void onDisable() {
        net.evadeclient.cosmetics.OtherCapes.enabled = false;
        net.evadeclient.cosmetics.OtherCapes.clear();
        Emotes.stop();
        CosmeticFx.clear();
    }

    @Override public List<String> commandAliases() { return List.of("wardrobe", "emote", "redeem", "skins", "skin"); }

    @Override
    public List<String> commandHelp() {
        return List.of("§d.wardrobe§7 - pick your cosmetics", "§d.emote <name>§7 - play an emote you own",
                "§d.redeem <code>§7 - redeem a cosmetics code", "§d.skins§7 - change your skin or cape, no restart");
    }

    @Override
    public void command(String[] args) {
        switch (args[0].toLowerCase(java.util.Locale.ROOT)) {
            case "wardrobe" -> mc.schedule(WardrobeScreen::openFromCurrent);
            case "skins", "skin" -> mc.schedule(() -> net.evadeclient.skins.SkinLibraryScreen.open(null));
            case "emote" -> {
                if (args.length < 2) { mc.schedule(EmoteWheelScreen::open); return; }
                String q = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                var item = CosmeticsEngine.findEmote(q);
                if (item == null) throw new CommandManager.CommandError("No emote called \"" + q + "\" in your wardrobe");
                Emotes.play(item);
            }
            case "redeem" -> {
                if (args.length < 2) throw new CommandManager.CommandError("Usage: .redeem <code>");
                CosmeticsEngine.redeem(args[1]);
            }
            default -> { }
        }
    }

    /** The module, or null before startup finished. */
    public static Cosmetics get() {
        return EvadeClient.modules == null ? null : EvadeClient.modules.get(Cosmetics.class);
    }

}
