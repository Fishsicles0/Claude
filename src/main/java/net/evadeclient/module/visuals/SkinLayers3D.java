package net.evadeclient.module.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.NumberSetting;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStream;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 3D Skin Layers: the outer layer of a skin (hat, jacket, sleeves, trousers) is drawn as little blocks that stand out
 * from the body, one per pixel, instead of a flat shell. Only looks change: hit boxes and what the server sees stay
 * exactly the same.
 *
 * <p>How: for each player within range, {@link #extract} (end of {@code AvatarRenderer.extractRenderState}, after
 * Cosmetics) turns the flat layers off on the render state and remembers which ones it took. The {@link Layer} then
 * draws a voxel mesh for each taken layer on the posed body part. Meshes are built once per skin texture from its
 * pixels: every outer-layer pixel with colour becomes a 1-pixel block just outside the body box, laid out by vanilla's
 * own cube unwrapping so the pixels land exactly where the flat layer had them. Faces between two blocks and faces
 * against the body are left out, so a full hat is about 300 quads.
 *
 * <p>Layers a worn outfit hid (Cosmetics turns them off first) stay off; beyond the range the flat layers draw as in
 * vanilla. First-person hands keep the flat sleeve.
 */
public class SkinLayers3D extends Module {
    public final BooleanSetting head = add(new BooleanSetting("Hat", true).describe("The hat layer of the head."));
    public final BooleanSetting body = add(new BooleanSetting("Jacket", true).describe("The jacket layer of the body."));
    public final BooleanSetting arms = add(new BooleanSetting("Sleeves", true).describe("The sleeve layers of both arms."));
    public final BooleanSetting legs = add(new BooleanSetting("Trousers", true).describe("The trouser layers of both legs."));
    public final BooleanSetting self = add(new BooleanSetting("Your Own Skin", true)
            .describe("Also for you in third person and in the inventory preview."));
    public final NumberSetting range = add(new NumberSetting("Range", 24, 4, 64, 1)
            .describe("Players further away than this many blocks keep the flat layer, which costs less to draw."));

    public SkinLayers3D() {
        super("3D Skin Layers", "The outer layer of every skin stands out in 3D, pixel by pixel. Looks only.", Category.VISUALS);
        register();
    }

    /** Bit per part: which flat layers this frame's 3D draw replaced. */
    static final int HAT = 1, JACKET = 2, LEFT_SLEEVE = 4, RIGHT_SLEEVE = 8, LEFT_PANTS = 16, RIGHT_PANTS = 32;
    private static final RenderStateDataKey<Taken> KEY = RenderStateDataKey.create(() -> "evade:skin_layers_3d");

    /** What {@link #extract} took off this player's render state, for the layer to draw. */
    record Taken(int parts, Meshes meshes, Identifier texture) {}

    private boolean reloading;

    /** After a resource reload the meshes are built again: a pack can change the built-in skins. */
    @Override
    public void onTick() {
        boolean now = Minecraft.getInstance().getOverlay() instanceof net.minecraft.client.gui.screens.LoadingOverlay;
        if (reloading && !now) clearCache();
        reloading = now;
    }

    private static boolean registered;

    private static void register() {
        if (registered) return;
        registered = true;
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, ctx) -> {
            if (renderer instanceof AvatarRenderer<?> pr) {
                @SuppressWarnings({"unchecked", "rawtypes"})
                RenderLayerParent<AvatarRenderState, PlayerModel> c = (RenderLayerParent) pr;
                helper.register(new Layer(c));
            }
        });
    }

    public static SkinLayers3D active() {
        if (EvadeClient.modules == null) return null;
        SkinLayers3D m = EvadeClient.modules.get(SkinLayers3D.class);
        return m != null && m.isEnabled() ? m : null;
    }

    /** End of extractRenderState (after Cosmetics): swaps the flat outer layers for 3D ones where wanted. */
    public static void extract(Entity entity, AvatarRenderState s) {
        FabricRenderState fs = (FabricRenderState) s;
        fs.setData(KEY, null);
        SkinLayers3D m = active();
        if (m == null || !(entity instanceof AbstractClientPlayer p) || s.isInvisible || s.skin == null) return;
        Minecraft mc = Minecraft.getInstance();
        boolean mine = mc.player != null && p.getUUID().equals(mc.player.getUUID());
        if (mine && !m.self.get()) return;
        Entity cam = mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
        double r = m.range.get();
        if (cam != null && cam != p && cam.distanceToSqr(p) > r * r) return;
        int parts = 0;
        if (m.head.get() && s.showHat) parts |= HAT;
        if (m.body.get() && s.showJacket) parts |= JACKET;
        if (m.arms.get() && s.showLeftSleeve) parts |= LEFT_SLEEVE;
        if (m.arms.get() && s.showRightSleeve) parts |= RIGHT_SLEEVE;
        if (m.legs.get() && s.showLeftPants) parts |= LEFT_PANTS;
        if (m.legs.get() && s.showRightPants) parts |= RIGHT_PANTS;
        if (parts == 0) return;
        Identifier tex = s.skin.body().texturePath();
        Meshes meshes = meshesFor(tex, s.skin.model() == PlayerModelType.SLIM);
        if (meshes == null) return;                       // pixels not readable: keep vanilla's flat layers
        if ((parts & HAT) != 0) s.showHat = false;
        if ((parts & JACKET) != 0) s.showJacket = false;
        if ((parts & LEFT_SLEEVE) != 0) s.showLeftSleeve = false;
        if ((parts & RIGHT_SLEEVE) != 0) s.showRightSleeve = false;
        if ((parts & LEFT_PANTS) != 0) s.showLeftPants = false;
        if ((parts & RIGHT_PANTS) != 0) s.showRightPants = false;
        fs.setData(KEY, new Taken(parts, meshes, tex));
    }

    /** The hat mesh's quad count and its first quad's lowest z (model pixels) for a skin texture (tests), or null. */
    public static float[] hatInfoForTest(Identifier tex) {
        Meshes m = meshesFor(tex, false);
        if (m == null) return null;
        float minZ = Float.MAX_VALUE;
        for (int i = 0; i < m.hat().length; i += FLOATS_PER_QUAD) for (int k = 0; k < 4; k++) minZ = Math.min(minZ, m.hat()[i + k * 5 + 2] * 16);
        return new float[]{m.hat().length / FLOATS_PER_QUAD, minZ, m.quads()};
    }

    /** Which flat layers 3D replaced on this state (tests), 0 for none. */
    public static int takenParts(AvatarRenderState s) {
        Taken t = ((FabricRenderState) s).getData(KEY);
        return t == null ? 0 : t.parts();
    }

    // ------------------------------------------------------------------ meshes

    /** One voxel mesh per outer layer of one skin. Each is packed quads: 4 vertices of x y z u v, then nx ny nz. */
    record Meshes(float[] hat, float[] jacket, float[] leftSleeve, float[] rightSleeve, float[] leftPants, float[] rightPants) {
        int quads() {
            int n = 0;
            for (float[] a : new float[][]{hat, jacket, leftSleeve, rightSleeve, leftPants, rightPants}) n += a.length / FLOATS_PER_QUAD;
            return n;
        }
    }

    static final int FLOATS_PER_QUAD = 4 * 5 + 3;
    private static final int CACHE = 128;
    private static final Map<String, Meshes> MESHES = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Meshes> e) { return size() > CACHE; }
    };
    /** Textures whose pixels could not be read, so they are not tried every frame. Cleared with the cache. */
    private static final java.util.Set<String> UNREADABLE = new java.util.HashSet<>();

    /** Drops every built mesh (a resource reload can change a built-in skin's pixels). */
    public static void clearCache() {
        MESHES.clear();
        UNREADABLE.clear();
    }

    /** The meshes for a skin texture (built on first use), or null when its pixels can't be read yet. */
    static Meshes meshesFor(Identifier tex, boolean slim) {
        String key = tex + (slim ? "#slim" : "#wide");
        Meshes m = MESHES.get(key);
        if (m != null || UNREADABLE.contains(key)) return m;
        Skin skin = Skin.read(tex);
        if (skin == null) return null;                    // still downloading or not loaded: ask again next frame
        try {
            if (skin.width != 64 || skin.height != 64) {
                UNREADABLE.add(key);
                return null;
            }
            int arm = slim ? 3 : 4;
            m = new Meshes(
                    build(skin, 32, 0, -4, -8, -4, 8, 8, 8),
                    build(skin, 16, 32, -4, 0, -2, 8, 12, 4),
                    build(skin, 48, 48, -1, -2, -2, arm, 12, 4),
                    build(skin, 40, 32, slim ? -2 : -3, -2, -2, arm, 12, 4),
                    build(skin, 0, 48, -2, 0, -2, 4, 12, 4),
                    build(skin, 0, 32, -2, 0, -2, 4, 12, 4));
            MESHES.put(key, m);
            return m;
        } finally {
            skin.close();
        }
    }

    /** A skin's pixels, borrowed from the texture (downloaded skins) or read from resources (built-in skins). */
    static final class Skin implements AutoCloseable {
        final NativeImage img;
        final boolean owned;
        final int width, height;

        private Skin(NativeImage img, boolean owned) {
            this.img = img;
            this.owned = owned;
            this.width = img.getWidth();
            this.height = img.getHeight();
        }

        static Skin read(Identifier tex) {
            Minecraft mc = Minecraft.getInstance();
            try {
                AbstractTexture t = mc.getTextureManager().getTexture(tex);
                if (t instanceof DynamicTexture dt && dt.getPixels() != null) return new Skin(dt.getPixels(), false);
                Optional<net.minecraft.server.packs.resources.Resource> r = mc.getResourceManager().getResource(tex);
                if (r.isEmpty()) return null;
                try (InputStream in = r.get().open()) {
                    return new Skin(NativeImage.read(in), true);
                }
            } catch (Exception e) {
                return null;
            }
        }

        /** Alpha 0-255 and the pixel, or 0 when outside the image. */
        int argb(int x, int y) {
            if (x < 0 || y < 0 || x >= width || y >= height) return 0;
            return img.getPixel(x, y);
        }

        @Override public void close() { if (owned) img.close(); }
    }

    /** Pixels fainter than this are left out (vanilla's cut-out threshold is about 10%). */
    private static final int MIN_ALPHA = 26;
    private static final Direction[] DIRS = Direction.values();

    /**
     * The voxel mesh for one outer layer: box {@code (x,y,z,w,h,d)} in model pixels, its texture at {@code (u0,v0)}.
     * A cube built by vanilla (no inflation) tells where each texel of each face sits on the box; that texel's block
     * goes in the shell of cells just outside the box. Shell cells are indexed -1..size on every axis.
     */
    static float[] build(Skin skin, int u0, int v0, float x, float y, float z, int w, int h, int d) {
        int gw = w + 2, gh = h + 2, gd = d + 2;
        int[] cellUv = new int[gw * gh * gd];             // texel (u << 8 | v) + 1, 0 = empty
        ModelPart.Cube cube = new ModelPart.Cube(u0, v0, x, y, z, w, h, d, 0, 0, 0, false, 64, 64, EnumSet.allOf(Direction.class));
        for (ModelPart.Polygon poly : cube.polygons) {
            ModelPart.Vertex[] vs = poly.vertices();
            float uMin = Float.MAX_VALUE, uMax = -Float.MAX_VALUE, vMin = Float.MAX_VALUE, vMax = -Float.MAX_VALUE;
            for (ModelPart.Vertex v : vs) {
                uMin = Math.min(uMin, v.u()); uMax = Math.max(uMax, v.u());
                vMin = Math.min(vMin, v.v()); vMax = Math.max(vMax, v.v());
            }
            ModelPart.Vertex a = corner(vs, uMin, vMin), b = corner(vs, uMax, vMin), c = corner(vs, uMin, vMax);
            if (a == null || b == null || c == null) continue;
            int tu0 = Math.round(uMin * 64), tu1 = Math.round(uMax * 64), tv0 = Math.round(vMin * 64), tv1 = Math.round(vMax * 64);
            Vector3f n = new Vector3f(poly.normal());
            for (int tu = tu0; tu < tu1; tu++) {
                for (int tv = tv0; tv < tv1; tv++) {
                    int px = skin.argb(tu, tv);
                    if ((px >>> 24) < MIN_ALPHA) continue;
                    float s = (tu + 0.5f - uMin * 64) / ((uMax - uMin) * 64);
                    float t = (tv + 0.5f - vMin * 64) / ((vMax - vMin) * 64);
                    float px3 = a.x() + s * (b.x() - a.x()) + t * (c.x() - a.x());
                    float py3 = a.y() + s * (b.y() - a.y()) + t * (c.y() - a.y());
                    float pz3 = a.z() + s * (b.z() - a.z()) + t * (c.z() - a.z());
                    // one step out along the face normal, then to the cell
                    int cx = cell(px3 + n.x() * 0.5f - x, w), cy = cell(py3 + n.y() * 0.5f - y, h), cz = cell(pz3 + n.z() * 0.5f - z, d);
                    cellUv[((cx + 1) * gh + (cy + 1)) * gd + (cz + 1)] = ((tu << 8) | tv) + 1;
                }
            }
        }
        // mesh: a face where the neighbour cell is empty and is not the body itself
        float[] out = new float[0];
        int n = 0;
        for (int cx = -1; cx <= w; cx++) for (int cy = -1; cy <= h; cy++) for (int cz = -1; cz <= d; cz++) {
            int uv = cellUv[((cx + 1) * gh + (cy + 1)) * gd + (cz + 1)];
            if (uv == 0) continue;
            int tu = (uv - 1) >> 8, tv = (uv - 1) & 0xFF;
            for (Direction dir : DIRS) {
                int nx = cx + dir.getStepX(), ny = cy + dir.getStepY(), nz = cz + dir.getStepZ();
                boolean inBody = nx >= 0 && nx < w && ny >= 0 && ny < h && nz >= 0 && nz < d;
                if (inBody) continue;
                boolean inGrid = nx >= -1 && nx <= w && ny >= -1 && ny <= h && nz >= -1 && nz <= d;
                if (inGrid && cellUv[((nx + 1) * gh + (ny + 1)) * gd + (nz + 1)] != 0) continue;
                if (n + FLOATS_PER_QUAD > out.length) out = java.util.Arrays.copyOf(out, Math.max(64 * FLOATS_PER_QUAD, out.length * 2));
                n = face(out, n, x + cx, y + cy, z + cz, dir, (tu + 0.5f) / 64f, (tv + 0.5f) / 64f);
            }
        }
        return java.util.Arrays.copyOf(out, n);
    }

    private static int cell(float local, int size) {
        int c = (int) Math.floor(local);
        return Math.max(-1, Math.min(size, c));
    }

    private static ModelPart.Vertex corner(ModelPart.Vertex[] vs, float u, float v) {
        for (ModelPart.Vertex x : vs) if (Math.abs(x.u() - u) < 1e-5f && Math.abs(x.v() - v) < 1e-5f) return x;
        return null;
    }

    /** One face of the unit block at (bx,by,bz) (model pixels), counter-clockwise seen from outside. */
    private static int face(float[] o, int i, float bx, float by, float bz, Direction dir, float u, float v) {
        float[][] q = switch (dir) {
            case DOWN -> new float[][]{{0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}};
            case UP -> new float[][]{{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}};
            case NORTH -> new float[][]{{0, 0, 0}, {0, 1, 0}, {1, 1, 0}, {1, 0, 0}};
            case SOUTH -> new float[][]{{0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}};
            case WEST -> new float[][]{{0, 0, 0}, {0, 0, 1}, {0, 1, 1}, {0, 1, 0}};
            case EAST -> new float[][]{{1, 0, 0}, {1, 1, 0}, {1, 1, 1}, {1, 0, 1}};
        };
        for (float[] c : q) {
            o[i++] = (bx + c[0]) / 16f;
            o[i++] = (by + c[1]) / 16f;
            o[i++] = (bz + c[2]) / 16f;
            o[i++] = u;
            o[i++] = v;
        }
        o[i++] = dir.getStepX();
        o[i++] = dir.getStepY();
        o[i++] = dir.getStepZ();
        return i;
    }

    // ------------------------------------------------------------------ drawing

    /** Draws the taken layers on the posed body parts. */
    static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
        Layer(RenderLayerParent<AvatarRenderState, PlayerModel> ctx) { super(ctx); }

        @Override
        public void submit(PoseStack m, SubmitNodeCollector q, int light, AvatarRenderState s, float yaw, float pitch) {
            Taken t = ((FabricRenderState) s).getData(KEY);
            if (t == null) return;
            PlayerModel model = getParentModel();
            int overlay = LivingEntityRenderer.getOverlayCoords(s, 0);
            var type = RenderTypes.entityTranslucent(t.texture());
            Meshes me = t.meshes();
            part(m, q, type, model.head, me.hat(), (t.parts() & HAT) != 0, light, overlay);
            part(m, q, type, model.body, me.jacket(), (t.parts() & JACKET) != 0, light, overlay);
            part(m, q, type, model.leftArm, me.leftSleeve(), (t.parts() & LEFT_SLEEVE) != 0, light, overlay);
            part(m, q, type, model.rightArm, me.rightSleeve(), (t.parts() & RIGHT_SLEEVE) != 0, light, overlay);
            part(m, q, type, model.leftLeg, me.leftPants(), (t.parts() & LEFT_PANTS) != 0, light, overlay);
            part(m, q, type, model.rightLeg, me.rightPants(), (t.parts() & RIGHT_PANTS) != 0, light, overlay);
        }

        private static void part(PoseStack m, SubmitNodeCollector q, net.minecraft.client.renderer.rendertype.RenderType type,
                                 ModelPart bone, float[] mesh, boolean on, int light, int overlay) {
            if (!on || !bone.visible || mesh.length == 0) return;
            m.pushPose();
            bone.translateAndRotate(m);
            q.submitCustomGeometry(m, type, (pose, vc) -> emit(pose, vc, mesh, light, overlay));
            m.popPose();
        }
    }

    /** Quads drawn so far (tests: the 3D layers really reach the screen). */
    public static volatile long quadsDrawn;

    static void emit(PoseStack.Pose pose, VertexConsumer vc, float[] mesh, int light, int overlay) {
        quadsDrawn += mesh.length / FLOATS_PER_QUAD;
        Matrix4f mat = pose.pose();
        Vector3f p = new Vector3f(), nrm = new Vector3f();
        for (int i = 0; i < mesh.length; i += FLOATS_PER_QUAD) {
            pose.transformNormal(mesh[i + 20], mesh[i + 21], mesh[i + 22], nrm);
            for (int k = 0; k < 4; k++) {
                int o = i + k * 5;
                mat.transformPosition(mesh[o], mesh[o + 1], mesh[o + 2], p);
                vc.addVertex(p.x(), p.y(), p.z(), 0xFFFFFFFF, mesh[o + 3], mesh[o + 4], overlay, light, nrm.x(), nrm.y(), nrm.z());
            }
        }
    }
}
