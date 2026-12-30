package net.evadeclient.older;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

public final class Items {
    private Items() {}

    private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    /** The size of each model before it is turned and scaled: reading its faces every frame would be slow. */
    private static final java.util.Map<BakedModel, float[]> SIZES = new java.util.WeakHashMap<>();

    /** The box around an item's model as it lies on the ground. */
    public static AABB box(ItemStack item) {
        if (item.isEmpty()) return new AABB(0, 0, 0, 0, 0, 0);
        BakedModel model = Minecraft.getInstance().getItemRenderer().getModel(item, Minecraft.getInstance().level, null, 0);
        float[] b = empty(), s = SIZES.computeIfAbsent(model, Items::size);
        PoseStack pose = new PoseStack();
        model.getTransforms().getTransform(ItemDisplayContext.GROUND).apply(false, pose);
        pose.translate(-0.5f, -0.5f, -0.5f);
        var m = pose.last().pose();
        Vector3f p = new Vector3f();
        for (int i = 0; i < 8; i++) grow(b, m.transformPosition(s[(i & 1) * 3], s[(i >> 1 & 1) * 3 + 1], s[(i >> 2) * 3 + 2], p));
        return new AABB(b[0], b[1], b[2], b[3], b[4], b[5]);
    }

    private static float[] empty() {
        return new float[]{Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
    }

    private static float[] size(BakedModel model) {
        float[] b = empty();
        RandomSource random = RandomSource.create(42L);
        Vector3f p = new Vector3f();
        for (Direction side : SIDES) for (BakedQuad q : model.getQuads(null, side, random)) {
            int[] v = q.getVertices();
            for (int i = 0; i + 2 < v.length; i += v.length / 4)
                grow(b, p.set(Float.intBitsToFloat(v[i]), Float.intBitsToFloat(v[i + 1]), Float.intBitsToFloat(v[i + 2])));
        }
        return b[0] > b[3] ? new float[]{0, 0, 0, 1, 1, 1} : b; // a chest, a shield, a head: no plain model to measure
    }

    private static void grow(float[] b, Vector3f v) {
        for (int i = 0; i < 3; i++) {
            b[i] = Math.min(b[i], v.get(i));
            b[i + 3] = Math.max(b[i + 3], v.get(i));
        }
    }

    /** "Speed II", the way potions name their effects. */
    public static MutableComponent effectName(MobEffectInstance e) {
        MutableComponent t = Component.translatable(e.getDescriptionId());
        return e.getAmplifier() > 0 ? Component.translatable("potion.withAmplifier", t, Component.translatable("potion.potency." + e.getAmplifier())) : t;
    }

    /** How long this item's potion lasts compared to a drunk one. */
    public static float durationScale(ItemStack stack) {
        return stack.is(net.minecraft.world.item.Items.LINGERING_POTION) ? 0.25f : stack.is(net.minecraft.world.item.Items.TIPPED_ARROW) ? 0.125f : 1f;
    }

    public static boolean weapon(ItemStack stack) {
        var i = stack.getItem();
        return i instanceof SwordItem || i instanceof DiggerItem || i instanceof TridentItem;
    }

    /** How far an effect has faded in, 0 to 1. */
    public static float blend(net.minecraft.world.entity.LivingEntity who, net.minecraft.world.effect.MobEffect effect, float tickProgress) {
        MobEffectInstance e = who.getEffect(effect);
        return e == null ? 0f : e.getFactorData().map(f -> f.getFactor(who, tickProgress)).orElse(1f);
    }

    public static boolean glider(ItemStack stack) { return stack.getItem() instanceof ElytraItem; }

    /** A worn piece of armour (not an elytra, a head or a pumpkin). */
    public static boolean armour(ItemStack stack) { return stack.getItem() instanceof ArmorItem; }

    public static ItemStack held(net.minecraft.world.entity.player.Player p, net.minecraft.world.entity.HumanoidArm arm) {
        return p.getMainArm() == arm ? p.getMainHandItem() : p.getOffhandItem();
    }

    /** Cooldowns belong to one item each on this version. */
    public static net.minecraft.resources.ResourceLocation cooldownGroup(ItemStack stack) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
    }

    public static int fuel(ItemStack stack) {
        return net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity.getFuel().getOrDefault(stack.getItem(), 0);
    }

    public static net.minecraft.core.particles.DustParticleOptions dust(int rgb, float size) {
        return new net.minecraft.core.particles.DustParticleOptions(new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f), size);
    }

    public static int enchantment(net.minecraft.world.item.enchantment.Enchantment which, ItemStack stack) {
        return net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(which, stack);
    }

    /** How far a player can place and break blocks (this version decides it by the game mode alone). */
    public static double blockReach(net.minecraft.world.entity.player.Player p) { return net.minecraft.world.entity.player.Player.getPickRange(p.isCreative()); }

    /** How far a player can hit. */
    public static double entityReach(net.minecraft.world.entity.player.Player p) { return p.isCreative() ? 6 : 3; }

    /** Turns a direction by a pose, kept at length one. */
    public static Vector3f turn(PoseStack.Pose pose, float x, float y, float z, Vector3f out) {
        return out.set(x, y, z).mul(pose.normal()).normalize();
    }
}
