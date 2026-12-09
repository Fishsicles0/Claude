package net.evadeclient.schematic;

import java.util.HashMap;
import java.util.Map;

/**
 * Old (pre-1.13) MCEdit / WorldEdit {@code .schematic} files: numeric block ids and 4-bit data values, mapped to
 * today's block names. Covers the 1.12 block list with the common variants (stone and wood types, colours, slabs,
 * stairs, logs and the usual facings); anything else becomes the block's default state.
 */
final class LegacyIds {
    private LegacyIds() {}

    private static final String[] COLORS = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};

    /** "id kind" lines: a plain name, "kind|v0,v1,..." (variant by data), "color:base", "stairs:name" or "facing:name". */
    private static final String[] TABLE = {
            "0 air",
            "1 stone|stone,granite,polished_granite,diorite,polished_diorite,andesite,polished_andesite",
            "2 grass_block",
            "3 dirt|dirt,coarse_dirt,podzol",
            "4 cobblestone",
            "5 planks|oak_planks,spruce_planks,birch_planks,jungle_planks,acacia_planks,dark_oak_planks",
            "6 sapling|oak_sapling,spruce_sapling,birch_sapling,jungle_sapling,acacia_sapling,dark_oak_sapling",
            "7 bedrock",
            "8 water",
            "9 water",
            "10 lava",
            "11 lava",
            "12 sand|sand,red_sand",
            "13 gravel",
            "14 gold_ore",
            "15 iron_ore",
            "16 coal_ore",
            "17 log4|oak_log,spruce_log,birch_log,jungle_log",
            "18 leaves4|oak_leaves,spruce_leaves,birch_leaves,jungle_leaves",
            "19 sponge|sponge,wet_sponge",
            "20 glass",
            "21 lapis_ore",
            "22 lapis_block",
            "23 dispenser",
            "24 sandstone|sandstone,chiseled_sandstone,cut_sandstone",
            "25 note_block",
            "26 red_bed",
            "27 powered_rail",
            "28 detector_rail",
            "29 sticky_piston",
            "30 cobweb",
            "31 tallgrass|dead_bush,short_grass,fern",
            "32 dead_bush",
            "33 piston",
            "34 piston_head",
            "35 color:wool",
            "37 dandelion",
            "38 flower|poppy,blue_orchid,allium,azure_bluet,red_tulip,orange_tulip,white_tulip,pink_tulip,oxeye_daisy",
            "39 brown_mushroom",
            "40 red_mushroom",
            "41 gold_block",
            "42 iron_block",
            "43 dslab|smooth_stone_slab,sandstone_slab,oak_slab,cobblestone_slab,brick_slab,stone_brick_slab,nether_brick_slab,quartz_slab",
            "44 slab|smooth_stone_slab,sandstone_slab,oak_slab,cobblestone_slab,brick_slab,stone_brick_slab,nether_brick_slab,quartz_slab",
            "45 bricks",
            "46 tnt",
            "47 bookshelf",
            "48 mossy_cobblestone",
            "49 obsidian",
            "50 torch",
            "51 fire",
            "52 spawner",
            "53 stairs:oak_stairs",
            "54 facing:chest",
            "55 redstone_wire",
            "56 diamond_ore",
            "57 diamond_block",
            "58 crafting_table",
            "59 wheat",
            "60 farmland",
            "61 facing:furnace",
            "62 facing:furnace",
            "63 oak_sign",
            "64 oak_door",
            "65 facing:ladder",
            "66 rail",
            "67 stairs:cobblestone_stairs",
            "68 facing:oak_wall_sign",
            "69 lever",
            "70 stone_pressure_plate",
            "71 iron_door",
            "72 oak_pressure_plate",
            "73 redstone_ore",
            "74 redstone_ore",
            "75 redstone_torch",
            "76 redstone_torch",
            "77 stone_button",
            "78 snow",
            "79 ice",
            "80 snow_block",
            "81 cactus",
            "82 clay",
            "83 sugar_cane",
            "84 jukebox",
            "85 oak_fence",
            "86 carved_pumpkin",
            "87 netherrack",
            "88 soul_sand",
            "89 glowstone",
            "90 nether_portal",
            "91 jack_o_lantern",
            "92 cake",
            "93 repeater",
            "94 repeater",
            "95 color:stained_glass",
            "96 oak_trapdoor",
            "97 egg|infested_stone,infested_cobblestone,infested_stone_bricks,infested_mossy_stone_bricks,infested_cracked_stone_bricks,infested_chiseled_stone_bricks",
            "98 sbrick|stone_bricks,mossy_stone_bricks,cracked_stone_bricks,chiseled_stone_bricks",
            "99 brown_mushroom_block",
            "100 red_mushroom_block",
            "101 iron_bars",
            "102 glass_pane",
            "103 melon",
            "104 pumpkin_stem",
            "105 melon_stem",
            "106 vine",
            "107 oak_fence_gate",
            "108 stairs:brick_stairs",
            "109 stairs:stone_brick_stairs",
            "110 mycelium",
            "111 lily_pad",
            "112 nether_bricks",
            "113 nether_brick_fence",
            "114 stairs:nether_brick_stairs",
            "115 nether_wart",
            "116 enchanting_table",
            "117 brewing_stand",
            "118 cauldron",
            "119 end_portal",
            "120 end_portal_frame",
            "121 end_stone",
            "122 dragon_egg",
            "123 redstone_lamp",
            "124 redstone_lamp",
            "125 wslab2|oak_slab,spruce_slab,birch_slab,jungle_slab,acacia_slab,dark_oak_slab",
            "126 wslab|oak_slab,spruce_slab,birch_slab,jungle_slab,acacia_slab,dark_oak_slab",
            "127 cocoa",
            "128 stairs:sandstone_stairs",
            "129 emerald_ore",
            "130 facing:ender_chest",
            "131 tripwire_hook",
            "132 tripwire",
            "133 emerald_block",
            "134 stairs:spruce_stairs",
            "135 stairs:birch_stairs",
            "136 stairs:jungle_stairs",
            "137 command_block",
            "138 beacon",
            "139 wall|cobblestone_wall,mossy_cobblestone_wall",
            "140 flower_pot",
            "141 carrots",
            "142 potatoes",
            "143 oak_button",
            "144 skeleton_skull",
            "145 anvil",
            "146 facing:trapped_chest",
            "147 light_weighted_pressure_plate",
            "148 heavy_weighted_pressure_plate",
            "149 comparator",
            "150 comparator",
            "151 daylight_detector",
            "152 redstone_block",
            "153 nether_quartz_ore",
            "154 hopper",
            "155 quartz|quartz_block,chiseled_quartz_block,quartz_pillar,quartz_pillar,quartz_pillar",
            "156 stairs:quartz_stairs",
            "157 activator_rail",
            "158 dropper",
            "159 color:terracotta",
            "160 color:stained_glass_pane",
            "161 leaves2|acacia_leaves,dark_oak_leaves",
            "162 log2|acacia_log,dark_oak_log",
            "163 stairs:acacia_stairs",
            "164 stairs:dark_oak_stairs",
            "165 slime_block",
            "166 barrier",
            "167 iron_trapdoor",
            "168 prismarine|prismarine,prismarine_bricks,dark_prismarine",
            "169 sea_lantern",
            "170 hay_block",
            "171 color:carpet",
            "172 terracotta",
            "173 coal_block",
            "174 packed_ice",
            "175 dplant|sunflower,lilac,tall_grass,large_fern,rose_bush,peony",
            "176 white_banner",
            "177 white_wall_banner",
            "178 daylight_detector",
            "179 rsand|red_sandstone,chiseled_red_sandstone,cut_red_sandstone",
            "180 stairs:red_sandstone_stairs",
            "181 red_sandstone_slab",
            "182 slab|red_sandstone_slab",
            "183 spruce_fence_gate",
            "184 birch_fence_gate",
            "185 jungle_fence_gate",
            "186 dark_oak_fence_gate",
            "187 acacia_fence_gate",
            "188 spruce_fence",
            "189 birch_fence",
            "190 jungle_fence",
            "191 dark_oak_fence",
            "192 acacia_fence",
            "193 spruce_door",
            "194 birch_door",
            "195 jungle_door",
            "196 acacia_door",
            "197 dark_oak_door",
            "198 end_rod",
            "199 chorus_plant",
            "200 chorus_flower",
            "201 purpur_block",
            "202 purpur_pillar",
            "203 stairs:purpur_stairs",
            "204 purpur_slab",
            "205 slab|purpur_slab",
            "206 end_stone_bricks",
            "207 beetroots",
            "208 dirt_path",
            "209 end_gateway",
            "210 repeating_command_block",
            "211 chain_command_block",
            "212 frosted_ice",
            "213 magma_block",
            "214 nether_wart_block",
            "215 red_nether_bricks",
            "216 bone_block",
            "217 structure_void",
            "218 observer",
            "219 white_shulker_box",
            "220 orange_shulker_box",
            "221 magenta_shulker_box",
            "222 light_blue_shulker_box",
            "223 yellow_shulker_box",
            "224 lime_shulker_box",
            "225 pink_shulker_box",
            "226 gray_shulker_box",
            "227 light_gray_shulker_box",
            "228 cyan_shulker_box",
            "229 purple_shulker_box",
            "230 blue_shulker_box",
            "231 brown_shulker_box",
            "232 green_shulker_box",
            "233 red_shulker_box",
            "234 black_shulker_box",
            "235 white_glazed_terracotta",
            "236 orange_glazed_terracotta",
            "237 magenta_glazed_terracotta",
            "238 light_blue_glazed_terracotta",
            "239 yellow_glazed_terracotta",
            "240 lime_glazed_terracotta",
            "241 pink_glazed_terracotta",
            "242 gray_glazed_terracotta",
            "243 light_gray_glazed_terracotta",
            "244 cyan_glazed_terracotta",
            "245 purple_glazed_terracotta",
            "246 blue_glazed_terracotta",
            "247 brown_glazed_terracotta",
            "248 green_glazed_terracotta",
            "249 red_glazed_terracotta",
            "250 black_glazed_terracotta",
            "251 color:concrete",
            "252 color:concrete_powder",
            "255 structure_block"
    };

    private static final Map<Integer, String> RULES = new HashMap<>();
    static {
        for (String row : TABLE) {
            int sp = row.indexOf(' ');
            RULES.put(Integer.parseInt(row.substring(0, sp)), row.substring(sp + 1));
        }
    }

    /** {name, properties} for an id and data value, or null for an unknown id. Properties as "k=v,k=v" (may be empty). */
    static String[] map(int id, int data) {
        String rule = RULES.get(id);
        if (rule == null) return null;
        data &= 15;
        int bar = rule.indexOf('|');
        if (bar > 0) {
            String kind = rule.substring(0, bar);
            String[] v = rule.substring(bar + 1).split(",");
            return switch (kind) {
                case "log4", "log2" -> {
                    String axis = switch ((data >> 2) & 3) { case 1 -> "x"; case 2 -> "z"; default -> "y"; };
                    yield new String[]{v[Math.min(data & 3, v.length - 1)], "axis=" + axis};
                }
                case "leaves4", "leaves2" -> new String[]{v[Math.min(data & 3, v.length - 1)], "persistent=true"};
                case "slab", "wslab" -> new String[]{v[Math.min(data & 7, v.length - 1)], (data & 8) != 0 ? "type=top" : "type=bottom"};
                case "dslab", "wslab2" -> new String[]{v[Math.min(data & 7, v.length - 1)], "type=double"};
                case "quartz" -> new String[]{v[Math.min(data, v.length - 1)], data == 3 ? "axis=x" : data == 4 ? "axis=z" : data == 2 ? "axis=y" : ""};
                case "dplant" -> new String[]{v[Math.min(data & 7, v.length - 1)], (data & 8) != 0 ? "half=upper" : "half=lower"};
                default -> new String[]{v[Math.min(data, v.length - 1)], ""};
            };
        }
        if (rule.startsWith("color:")) return new String[]{COLORS[data] + "_" + rule.substring(6), ""};
        if (rule.startsWith("stairs:")) {
            String facing = switch (data & 3) { case 0 -> "east"; case 1 -> "west"; case 2 -> "south"; default -> "north"; };
            return new String[]{rule.substring(7), "facing=" + facing + ",half=" + ((data & 4) != 0 ? "top" : "bottom")};
        }
        if (rule.startsWith("facing:")) {
            String facing = switch (data) { case 3 -> "south"; case 4 -> "west"; case 5 -> "east"; default -> "north"; };
            return new String[]{rule.substring(7), "facing=" + facing};
        }
        if (rule.equals("torch") || rule.equals("redstone_torch")) {
            if (data >= 1 && data <= 4) {
                String facing = switch (data) { case 1 -> "east"; case 2 -> "west"; case 3 -> "south"; default -> "north"; };
                return new String[]{rule.equals("torch") ? "wall_torch" : "redstone_wall_torch", "facing=" + facing};
            }
        }
        if ((id == 8 || id == 9 || id == 10 || id == 11) && data != 0) return new String[]{rule, "level=" + data};
        return new String[]{rule, ""};
    }
}
