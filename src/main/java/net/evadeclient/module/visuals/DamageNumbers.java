package net.evadeclient.module.visuals;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.module.hud.ReachHud;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.HitConfirm;
import net.evadeclient.util.Projection;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import java.util.Locale;

/**
 * Numbers that float up from things YOU hit, once the server confirms the hit (it names you as the cause in its
 * damage event). The number is your own swing's damage as your client knows it: your attack damage, the cooldown, a
 * mace's fall, your weapon's enchantments and a critical hit, before anything that protects the target. Projectile
 * hits, and swings it can't price, get a hit marker instead. It never shows or reads anyone's health, and it stays
 * where the hit happened instead of following the target.
 */
public class DamageNumbers extends Module {
    public final ModeSetting show = add(new ModeSetting("Show", "Your Damage", "Your Damage", "Hit Marker")
            .describe("Your Damage: your swing’s damage with your weapon’s enchantments, before the target’s armour. Hit Marker: just a mark where each confirmed hit landed."));
    private final ModeSetting rules = add(new ModeSetting("Combat Rules", "Auto", "Auto", "1.9 And Newer", "1.8")
            .describe("Which game’s damage the numbers follow. Auto picks 1.8 on servers with 1.8 combat: older ones, and newer ones that bring it back."));
    public final NumberSetting duration = add(new NumberSetting("Duration", 1.0, 0.4, 3.0, 0.1)
            .describe("Seconds each number stays up while it floats away."));
    public final NumberSetting size = add(new NumberSetting("Size", 1.0, 0.5, 2.5, 0.1)
            .describe("How big the numbers are drawn."));
    public final ColorSetting color = add(new ColorSetting("Color", 0xFFFFFFFF)
            .describe("Colour of normal damage numbers."));
    public final ColorSetting critColor = add(new ColorSetting("Crit Color", 0xFFFFB020)
            .describe("Colour of damage numbers from critical hits."));
    public final BooleanSetting shadow = add(new BooleanSetting("Text Shadow", true)
            .describe("Draws a dark drop shadow under the numbers."));
    public final BooleanSetting distanceScaling = add(new BooleanSetting("Distance Scaling", true)
            .describe("Numbers further away are drawn smaller."));

    public DamageNumbers() {
        super("Damage Numbers", "Floating numbers or hit markers on things you hit, once the server confirms the hit.", Category.VISUALS);
    }

    /** The damage your swing at {@code target} deals before its defences, as your client works it out (vanilla's rules). */
    public static float swingDamage(net.minecraft.world.entity.player.Player p, Entity target) {
        float base = attackDamage(p);
        float c = p.getAttackStrengthScale(0.5f);
        base *= 0.2f + c * c * 0.8f;
        ItemStack weapon = p.getWeaponItem();
        // A mace falling on something: 4 a block at first, then less. Zero for every other item.
        base += weapon.getItem().getAttackDamageBonus(target, base, p.damageSources().playerAttack(p));
        float extra = 0;
        boolean smash = weapon.getItem() instanceof MaceItem && MaceItem.canSmashAttack(p);
        for (var e : weapon.getEnchantments().entrySet()) {
            var ench = e.getKey();
            int level = e.getIntValue();
            if (ench.is(Enchantments.SHARPNESS)) extra += 0.5f * level + 0.5f;
            else if (ench.is(Enchantments.SMITE) && target.getType().builtInRegistryHolder().is(EntityTypeTags.SENSITIVE_TO_SMITE)) extra += 2.5f * level;
            else if (ench.is(Enchantments.BANE_OF_ARTHROPODS) && target.getType().builtInRegistryHolder().is(EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS)) extra += 2.5f * level;
            else if (ench.is(Enchantments.IMPALING) && target.getType().builtInRegistryHolder().is(EntityTypeTags.SENSITIVE_TO_IMPALING)) extra += 2.5f * level;
            else if (ench.is(Enchantments.DENSITY) && smash) base += 0.5f * level * (float) p.fallDistance;
        }
        if (critical(p, target, c)) base *= 1.5f;
        return base + extra * c; // enchantments count after the critical hit, scaled by the cooldown alone
    }

    /**
     * Your attack damage with what you hold and wear, Strength and Weakness. The game never sends this attribute to
     * clients (the client's own copy stays at a bare fist's 1), so it is added up here the way the server does.
     */
    private static float attackDamage(net.minecraft.world.entity.player.Player p) {
        var damage = new AttributeInstance(Attributes.ATTACK_DAMAGE, a -> {});
        damage.setBaseValue(p.getAttributeBaseValue(Attributes.ATTACK_DAMAGE));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            p.getItemBySlot(slot).forEachModifier(slot, (attribute, modifier) -> {
                if (attribute.is(Attributes.ATTACK_DAMAGE)) damage.addOrUpdateTransientModifier(modifier);
            });
        }
        for (var effect : p.getActiveEffects()) {
            effect.getEffect().value().createModifiers(effect.getAmplifier(), (attribute, modifier) -> {
                if (attribute.is(Attributes.ATTACK_DAMAGE)) damage.addOrUpdateTransientModifier(modifier);
            });
        }
        return (float) damage.getValue();
    }

    /** Your swing's damage under 1.8's rules: other weapon values, no cooldown, stronger Sharpness and Strength. */
    public static float oldSwingDamage(net.minecraft.world.entity.player.Player p, Entity target, boolean crit) {
        ItemStack weapon = p.getWeaponItem();
        String id = BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath();
        int tier = id.startsWith("netherite_") ? 4 : id.startsWith("diamond_") ? 3 : id.startsWith("iron_") ? 2
                : id.startsWith("stone_") || id.startsWith("copper_") ? 1 : 0;
        float base = id.endsWith("_sword") ? 5 + tier : id.endsWith("_pickaxe") ? 3 + tier : id.endsWith("_axe") ? 4 + tier
                : id.endsWith("_shovel") ? 2 + tier : 1;
        var weakness = p.getEffect(MobEffects.WEAKNESS);
        if (weakness != null) base -= 0.5f * (weakness.getAmplifier() + 1);
        var strength = p.getEffect(MobEffects.STRENGTH);
        if (strength != null) base *= 1 + 1.3f * (strength.getAmplifier() + 1);
        base = Math.max(0, base);
        if (crit) base *= 1.5f;
        for (var e : weapon.getEnchantments().entrySet()) {
            var ench = e.getKey();
            var type = target.getType().builtInRegistryHolder();
            if (ench.is(Enchantments.SHARPNESS)) base += 1.25f * e.getIntValue();
            else if (ench.is(Enchantments.SMITE) && type.is(EntityTypeTags.SENSITIVE_TO_SMITE)
                    || ench.is(Enchantments.BANE_OF_ARTHROPODS) && type.is(EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS)) base += 2.5f * e.getIntValue();
        }
        return base;
    }

    /** Attack speed from which a swing is always at full strength: servers with 1.8 combat set it (the game's own is 4). */
    private static final double NO_COOLDOWN = 10;
    /** What the usual plugin that brings 1.8 combat back to a newer server sets the attack speed to. */
    private static final double OLD_COMBAT_SPEED = 40;

    /** Whether the target takes 1.8's damage from this swing, as far as can be told before the server answers. */
    private static HitConfirm.Rules rules(net.minecraft.world.entity.player.Player p) {
        var m = EvadeClient.modules == null ? null : EvadeClient.modules.get(DamageNumbers.class);
        if (m != null && !m.rules.is("Auto")) return m.rules.is("1.8") ? HitConfirm.Rules.OLD : HitConfirm.Rules.NEW;
        if (p.getAttributeValue(Attributes.ATTACK_SPEED) < NO_COOLDOWN) return HitConfirm.Rules.NEW;
        return p.getAttributeBaseValue(Attributes.ATTACK_SPEED) == OLD_COMBAT_SPEED ? HitConfirm.Rules.OLD : HitConfirm.Rules.OLD_IF_NAMELESS;
    }

    /** Vanilla's critical hit rule, from your own state only. */
    public static boolean critical(net.minecraft.world.entity.player.Player p, Entity target, float cooldown) {
        return cooldown > 0.9f && !p.isSprinting() && oldCritical(p, target);
    }

    /** 1.8's critical hit rule: the same, but sprinting doesn't matter and there is no cooldown. */
    public static boolean oldCritical(net.minecraft.world.entity.player.Player p, Entity target) {
        return p.fallDistance > 0 && !p.onGround() && !p.onClimbable() && !p.isInWater()
                && !p.hasEffect(MobEffects.BLINDNESS) && !p.isPassenger() && target instanceof LivingEntity;
    }

    /** You're about to attack {@code target}: remember the swing until the server confirms it. */
    public static void swing(Entity target) {
        var p = mc.player;
        if (p == null || target == null) return;
        boolean oldCrit = oldCritical(p, target);
        HitConfirm.swing(target, swingDamage(p, target), critical(p, target, p.getAttackStrengthScale(0.5f)),
                oldSwingDamage(p, target, oldCrit), oldCrit, rules(p), ReachHud.distanceTo(target));
    }

    /** Every module hears this, enabled or not: confirmed hits also drive Crosshair's hit marker and Hit Sound. */
    @Override
    public void onServerPacket(Packet<?> packet) {
        if (packet instanceof ClientboundDamageEventPacket p) HitConfirm.of(p);
    }

    /** What is drawn for a hit: the number, or the marker. */
    public String label(HitConfirm.Hit h) {
        if (show.is("Hit Marker") || h.projectile() || h.damage() < 0) return "×";
        float d = h.damage();
        return Math.abs(d - Math.round(d)) < 0.05f ? String.valueOf(Math.round(d)) : String.format(Locale.ROOT, "%.1f", d);
    }

    @Override
    public void onHud(GuiGraphics ctx, float tickDelta) {
        long life = Math.round(duration.get() * 1000);
        var tr = mc.font;
        Vec3 cam = mc.gameRenderer.getMainCamera().position();
        for (HitConfirm.Hit h : HitConfirm.recent(life)) {
            float t = (System.currentTimeMillis() - h.at()) / (float) life;
            Vec3 pos = h.pos().add(0, 0.25 + t * 0.6, 0);
            double[] p = Projection.toScreen(pos);
            if (p == null) continue;
            float s = size.getFloat();
            if (distanceScaling.get()) s *= (float) Math.max(0.5, Math.min(1.5, 6 / Math.max(0.001, pos.distanceTo(cam))));
            String text = label(h);
            int base = h.crit() ? critColor.get() : color.get();
            float alpha = t < 0.7f ? 1f : Math.max(0, 1 - (t - 0.7f) / 0.3f);
            int a = Math.round((base >>> 24) * alpha);
            if (a < 8) continue;
            int argb = a << 24 | (base & 0xFFFFFF);
            ctx.pose().pushMatrix();
            ctx.pose().translate((float) p[0], (float) p[1]);
            ctx.pose().scale(s, s);
            ctx.drawString(tr, text, -tr.width(text) / 2, -4, argb, shadow.get());
            ctx.pose().popMatrix();
        }
    }
}
