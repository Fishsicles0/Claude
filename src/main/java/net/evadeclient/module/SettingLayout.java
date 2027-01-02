package net.evadeclient.module;

import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.Setting;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How each mod's settings are laid out in the menu: sections by what the settings do ("Scrolling", "Alerts") instead
 * of by kind of control, and settings that only matter while a switch is on indented under it and dimmed while it is
 * off (see {@link Setting#group} and {@link Setting#dependsOn}).
 *
 * <p>Kept in one table so every mod reads the same way. Each mod lists its sections, one per line, as
 * {@code Section: Setting, Setting, Child<Parent}; {@code Child<Parent} puts Child in the section and makes it depend
 * on the on/off setting Parent, and {@code Child<Mode=Value|Other} makes it matter only while the mode setting Mode
 * is one of those values. Settings a mod has that the table doesn't name stay in an "Options" section. Key
 * settings are left out on purpose: they stay in the menu's own "Keys" section. Every HUD widget also gets the shared
 * Look, Text and Visibility sections for the settings all widgets have.
 *
 * <p>Applied once at startup ({@link #apply}). {@link #problems} lists every name that doesn't match a real setting,
 * so a renamed setting can't silently fall out of its section (the gametest checks it is empty).
 */
public final class SettingLayout {
    private SettingLayout() {}

    /** The sections every HUD widget shares, listed last in its menu. */
    public static final List<String> SHARED = List.of("Look", "Text", "Visibility");

    private static final String HUD_SHARED = """
            Look: Compact, Scale, Background, Background Opacity<Background, Adaptive Background<Background, Corner Radius<Background, Accent Bar<Background, Background Style<Background, Smooth Font
            Text: Text Color, Chroma, Text Shadow, Brackets, Text Align, Label/Value Colors, Value Color<Label/Value Colors
            Visibility: Only While, Hide In Menus, Only In Combat, Locked, Stack Order
            """;

    private static final Map<String, String> LAYOUT = new LinkedHashMap<>();

    private static void mod(String name, String sections) { LAYOUT.put(name, sections); }

    static {
        // ------------------------------------------------------------------ HUD
        mod("Armor HUD", """
                Layout: Layout, Order, Text Side, Slot Spacing, Hide Empty Slots, Hands, Held Total
                Durability: Durability Text, Durability Color, Static Color<Durability Color=Static
                Extras: Ammo Count, Elytra Time, Absorption Timer, Supplies, Supply Preset<Supplies, Custom Supplies<Supplies, Show Empty Supplies<Supplies
                Warnings: Warn Below %, Warn Style, Warn Toast, Warn Sound, Warn Held Items
                """);
        mod("Cooldowns", """
                Layout: Style, Width, Time Format, Sort, Bar Color
                What to show: Weapon Charge, Effect Timers, Show Amplifier, Expiring Warning, Hotbar Timer, Hotbar Timer Color<Hotbar Timer
                Alerts: Ready Flash, Ready Flash Time<Ready Flash, Ready Sound, Sound Volume, Alert For, Min Alert Length
                """);
        mod("Module List", """
                Colours: List Color, Color 1<List Color=Custom|Gradient, Color 2<List Color=Gradient, Wave Speed<List Color=Accent Wave|Gradient|Rainbow, Wave Spread<List Color=Accent Wave|Gradient|Rainbow, Suffix Color
                Layout: Sort, Line Spacing, Align, Sidebar, Text Case, Suffix Style, Text Shadow, Animation, Animation Speed
                Which mods: List Visuals, List Controls, List Misc, List Server-facing, Hidden Modules
                """);
        mod("Clock", """
                Time: Format, Show Seconds, Leading Zero, AM/PM Style<Format=12h, Custom Pattern<Format=Custom
                Date: Date, Date Position
                Time zones: Time Zone, Show Zone, Second Zone
                Game time: Game Time, Game Time Style, Show Day, Sleep Indicator
                Alarm: Alarm, Alarm Hour<Alarm, Alarm Minute<Alarm, Alarm Sound<Alarm, Hourly Chime, Next Alarm
                """);
        mod("Player Animations", """
                Movements: Eating & Drinking, Holding Maps, Rowing, Climbing
                """);
        mod("First-Person Body", """
                Place: Distance Behind
                """);
        mod("AFK Timer", """
                Counting: Start After (s), Show What Happened
                Alerts: Damage Alert, Welcome Back, Disconnect Time
                """);
        mod("Smooth Hotbar", """
                Selection: Glide, Glide Time (ms)<Glide, Jump At The Ends<Glide
                Item name: Item Details
                """);
        mod("Combo Counter", """
                Counting: Count, Count Projectiles, Players Only, Reset After, Reset When Hurt, Reset On Target Switch
                Display: Format, When Idle, Show Best, Highlight At, Highlight Color, Timer Bar
                Sound: Milestone Sound
                """);
        mod("Jump Timing", """
                Display: Show, Unit, Show Score, Hide When Idle, Hide After (s)<Hide When Idle
                Colours: Good Color, Off Color
                """);
        mod("Direction HUD", """
                Strip: Width, Field Of View, Minor Ticks, Edge Fade, Points, Degree Numbers
                Colours: North Color, Label Color, Pointer Color
                Readout: Readout, Readout Position, Heading Source
                Markers: Waypoint Markers, Team Mates, Death Marker, Spawn Marker, Marker Distance, Pin Off-Screen
                """);
        mod("Coordinates", """
                Layout: Layout, Decimals, Axis Labels, Label Color, Axis Colors, Extra Line Color
                Extra lines: Direction, Direction Format<Direction, Show Axis, Show Angles, Biome, Nether Coords, Chunk Info, Targeted Block
                Copying: Copy Format
                """);
        mod("CPS", """
                Display: Show Right, Label, Layout, Decimals, Peak
                Counting: Sample Window
                Idle: Hide When Idle, Idle Delay<Hide When Idle
                """);
        mod("FPS", """
                Display: Format, Show 1% Low, Show Frame Time, Update Interval, Show Cap
                Colours: Color By FPS, Good FPS<Color By FPS=Steps|Gradient, Low FPS<Color By FPS=Steps|Gradient, Good Color<Color By FPS=Steps|Gradient, Okay Color<Color By FPS=Steps|Gradient, Low Color<Color By FPS=Steps|Gradient
                When shown: Show Only Below, Linger
                """);
        mod("Frame Time Graph", """
                Graph: Frames Shown, Graph Height, Bar Width, Graph Range, Graph Style, Target FPS, Target Line
                Stats: Header, Stats Window, Show Average, Show 1% Low, Show 0.1% Low, Show Worst Frame, Show Frame Time
                Colours: Header Color, Good Color, Slow Color, Stutter Color
                Stutters: Mark Stutters, Stutter Factor<Mark Stutters
                """);
        mod("Inventory Viewer", """
                Layout: Slot Backgrounds, Slot Style, Slot Spacing, Armor Column, Show Hotbar, Highlight Selected
                When shown: Hide While Inventory Open, Hide When Empty
                Free space: Free Slots, Low Space At, Warn Color, Flash When Full
                Changes: Highlight Changes, Highlight Time, Highlight Color
                """);
        mod("Item Counter", """
                Items: Track, Track 2, Track 3, Pinned Item, Match, Count In, Held Item Memory
                Display: Display, Layout, Count Format, Hide When Zero, Hide Empty Rows, Show Change, Change Duration<Show Change
                Low warning: Low Warning At, Warning Color, Flash When Low, Low Alert
                """);
        mod("Keystrokes", """
                Keys: Mouse Buttons, Show CPS<Mouse Buttons, CPS Style<Mouse Buttons, Space Bar, Space Bar Style<Space Bar, Sneak Key, Sprint Key, Mouse Movement
                Look: Key Labels, Key Size, Gap, Text Shadow, Press Animation, Fade Time, Key Color, Pressed Color, Text Color, Pressed Text Color
                """);
        mod("Memory", """
                Display: Format, Unit, Label, Show Allocated, Refresh Rate, Show Allocation Rate, Show GC, Flash On GC
                Colours: Color By Usage, Warning At<Color By Usage, Critical At, Warning Color<Color By Usage, Critical Color<Color By Usage, High Usage Alert
                Bar: Usage Bar, Bar Height<Usage Bar, Show Allocated On Bar<Usage Bar
                """);
        mod("Minimap", """
                Map: Size, Zoom, Shape, Rotate Map, Height Shading, Water Depth, Chunk Grid, Show Explored
                On the map: Show Coordinates, Show Waypoints, Show Teammates, Show Cardinal Directions
                Border: Border, Border Color<Border=Custom, Arrow Color
                """);
        mod("Pack Display", """
                Packs: Show, Max Packs, Order, Server Packs, Hide When Default, Mark Incompatible
                Look: Keep Pack Colors, Label, Show Icon, Icon Size<Show Icon, Show Description, Max Width
                """);
        mod("Ping Graph", """
                Graph: Source, Samples Shown, Graph Height, Bar Width, Graph Range, Header
                Colours: Good Below, Bad Above, Good Color, Fair Color, Bad Color, Header Color
                """);
        mod("Ping", """
                Display: Label, Show ms, Hide In Singleplayer
                Colours: Color By Latency, Good Below<Color By Latency, Bad Above<Color By Latency
                """);
        mod("Potion Effects", """
                Layout: Layout, Sort, Compact, Max Shown, Hide Vanilla
                What to show: Show Icon, Show Name, Show Level, Level Style<Show Level, Show Duration, Name Color
                Expiring: Blink When Expiring, Blink Below<Blink When Expiring
                Filters: Hide Permanent, Hide Beacon Effects
                """);
        mod("Team HUD", """
                List: Sort By, Team Mates Shown
                Each row: Show Health, Health In<Show Health, Class, Show Distance, Show Ping
                """);
        mod("Energy Bar", """
                Bar: Bar Width, Ability Marks
                """);
        mod("Target HUD", """
                Card: Show Distance, Show Armor, Show Server Health, Keep For
                """);
        mod("Reach Display", """
                Display: Show, Count, Decimals, Suffix, Label, Players Only
                Fading: Dim After (s), Hide When Idle, Hide After (s)
                """);
        mod("Saturation", """
                Text: Show Text, Format, Decimals, Show Food Level
                Warnings: Dynamic Color, Warn Below, Warn Color, Empty Alert
                Hunger bar: Bar Overlay, Overlay Color<Bar Overlay=Outline|Underline, Food Preview
                More: Sync Mode, Hide In Creative
                """);
        mod("Server Address", """
                Address: Show, Trim, Singleplayer, Layout
                Extras: Server Icon, Icon Size<Server Icon, Player Count, Server Brand, Session Time, Show TPS, TPS Colors<Show TPS
                """);
        mod("Speed", """
                Display: Unit, Decimals, Show Unit, Hide When Still
                Measuring: Measure, Smoothing, Ignore Teleports
                Peak: Show Peak, Peak Window<Show Peak
                Graph: Graph, Graph Seconds<Graph, Graph Height<Graph, Graph Color<Graph
                Colours: Speed Colors, Fast Speed<Speed Colors, Fast Color<Speed Colors
                """);
        mod("Stopwatch", """
                Timer: Mode, Auto Start, Reset On World Change, Time Source, Pause With Game
                Countdown: Countdown Minutes<Mode=Countdown, Countdown Seconds<Mode=Countdown, Finish Alert<Mode=Countdown, Loop Countdown<Mode=Countdown
                Display: Format, Decimals, Shown Laps, Lap Time, Lap Delta
                """);
        mod("Totem Counter", """
                Display: Show Icon, Show Label, Hide When Zero
                Warnings: Low At, Low Color, Empty Color
                """);

        // ------------------------------------------------------------------ Misc
        mod("Auto GG", """
                Message: Message, Custom Text<Message=Custom, Randomize<Message=Custom, Channel
                When: Trigger Source, Server Preset, Custom Trigger<Server Preset=Custom, Delay (s), Cooldown (s)
                Good luck: Good Luck Message, GL Text<Good Luck Message
                """);
        mod("Auto Reconnect", """
                Retrying: Delay (s), Max Attempts, Back-off, Max Delay (s)<Back-off, Ignore Words
                Screen: Show Buttons, Countdown Color, Countdown Style, Title Button
                """);
        mod("Auto Tip", """
                Tipping: Every (min), Command, Tip On Join, Join Delay (s)<Tip On Join, Server Filter
                Messages: Hide Responses, Summary, Show Count
                """);
        mod("Better Chat", """
                Timestamps: Timestamps, Time Format<Timestamps, Time Brackets<Timestamps, Time Color<Timestamps
                Repeats: Stack Repeats, Stack Mode<Stack Repeats, Look-back Lines<Stack Repeats, Counter Color<Stack Repeats
                History: History Lines, Keep Chat On Server Switch, Keep On Disconnect, Copy Button
                Mentions: Highlight Mentions, Mention Keywords<Highlight Mentions, Highlight Color<Highlight Mentions, Mention Sound<Highlight Mentions, Mention Volume<Highlight Mentions
                Filter: Filter, Filter Words<Filter, Filter Action<Filter, Hypixel Clean-up, Coords Guard
                """);
        mod("Chat Tabs", """
                Tabs: Party Tab, Guild Tab, DMs Tab, Evade Friends Tab, Hypixel Tabs Only On Hypixel
                Behaviour: Unread Badges, Sound Volume, Back To All On Close
                Your own tabs: Tab 1 Name, Tab 1 Rule, Tab 1 Sound, Tab 2 Name, Tab 2 Rule, Tab 2 Sound, Tab 3 Name, Tab 3 Rule, Tab 3 Sound
                """);
        mod("Clips", """
                Recording: Recorder, Clip Length (s), Clip FPS, Quality, Recording Dot, Show Overlays In Clips
                Auto clips: Auto Clip Kills, Auto Clip Pops, Auto Clip Deaths, Auto Clip Wins, Auto Clip Advancements, Seconds After
                Evade Clips app: Start Evade Clips With Game, App Port
                """);
        mod("Cosmetics", """
                Account: Account
                Showing: Show My Cosmetics, Show Others' Cosmetics, Hide In Combat, Outfits Over Armour
                Capes: Cape Motion, Cape On Elytra
                Detail: Particle Amount, Render Distance
                Kill and win effects: Kill Effect On Mobs, Kill Effect Sound
                """);
        mod("Discord Status", """
                Status: Status, Show In Menus, Show Discord Button
                Server: Hide Server Address, Use Server List Name
                Time: Show Elapsed Time, Elapsed Since<Show Elapsed Time
                """);
        mod("Friends", """
                Alerts: Online Toasts, Request Toasts, Join Prompts, Message Toasts, Messages In Chat
                Account: Connection, Share Activity, Player Cards, Cloud Backup
                Colours: Friend Colours, Friend Colour<Friend Colours, Highlighted Players
                """);
        mod("Notifier", """
                Alerts: Totem Pops, Low Health, Health Threshold<Low Health, Low Hunger, Hunger Threshold<Low Hunger, Low Air, Inventory Full, Death Coords
                Output: Output, Sound, Accent Color
                """);
        mod("Party Ping", """
                Pings: Beams, Ping Sound, Ping Toasts, Show On Minimap, Show My Pings, Label Scale, Keep Pick Block In Creative
                """);
        mod("Protection", """
                Thresholds: Threshold Mode, Warn At %<Threshold Mode=Percent, Warn At Uses<Threshold Mode=Uses Left, Elytra Warn At %, Critical Warning, Critical At %<Critical Warning
                What to watch: Armor, Held Item, Offhand, Only Enchanted
                Alert: Alert, Sound, Volume
                """);
        mod("Motion Blur", """
                Blur: Strength, Only While Moving, Motion Sensitivity<Only While Moving
                """);
        mod("Break Guard", """
                Blocks: Protected Blocks, Protect Unripe Crops, In Creative Too
                Tools: Save Worn Tools, Uses Left<Save Worn Tools
                Behaviour: Sneak To Break, Say When Blocked
                """);
        mod("Replay", """
                Recording: Record Every Session, Record In<Record Every Session, Keep Up To (GB)<Record Every Session, Save When Leaving, Recording Indicator
                Voice: Record Voice Chat, Record My Voice<Record Voice Chat
                """);
        mod("Title Screen", """
                Buttons: Last Server Button, Side Panels, Server Status, Friends Online, Wardrobe Preview, Show Version, Evade Pause Menu
                Background: Background, Take My Panorama, Background Color, Background Image, Backgrounds Folder, Blur Panorama, Parallax, Drifting Embers, Menu Effects
                Accessibility: Reduce Motion
                """);
        mod("Sound Tweaks", """
                Weather and world: Rain, Thunder, Cave Ambience, Portals, Minecarts, Pistons, Doors & Chests, Bells & Note Blocks, Beacons & Conduits, Glass Breaking
                Combat: Hit Sounds, Hurt Sounds, Explosions, Totem Pops, Armour Equip
                Mobs: Villagers, Mob Idle Sounds, Boss Sounds
                Player: XP & Level Up, Eating & Drinking, Fireworks, Anvils
                Mute list: Muted Sounds
                """);

        // ------------------------------------------------------------------ Mods
        mod("Block Outline", """
                Outline: Color, Color Mode, Chroma Speed<Color Mode=Chroma, Pulse Speed<Color Mode=Pulse, Break Start Color<Color Mode=Break Progress, Break End Color<Color Mode=Break Progress, Thickness, Outline Shape
                Fill: Fill, Fill Color<Fill, Sync Fill With Outline<Fill, Fill Opacity<Fill, Fill Shape<Fill, Fill Animation<Fill
                Movement: Smooth Movement, Movement Speed<Smooth Movement, Fade With Distance, Hide In Third Person
                """);
        mod("Crosshair", """
                Shape: Style, Pattern, Size, Gap, Thickness, Dot Size, Circle Thickness, Rotation
                Colour: Color Mode, Color, Chroma Speed<Color Mode=Chroma, Opacity, Highlight Targets, Target Color<Highlight Targets
                Outline: Outline, Outline Color<Outline, Outline Thickness<Outline
                Movement: Dynamic Gap, Dynamic Strength, Dynamic Smoothing
                Indicators: Attack Indicator, Indicator Color, Indicator Width, Indicator Offset, Hit Marker, Hit Marker Color<Hit Marker, Crit Marker Color<Hit Marker, Hit Marker Time<Hit Marker
                More: Show In 3rd Person
                """);
        mod("Dynamic Lights", """
                What glows: Held Items, Other Players’ Items<Held Items, Dropped Items, Fire & Glowing Mobs, Water Puts Out Torches
                Look & speed: Brightness %, Updates
                """);
        mod("Hit Sound", """
                Sound: Sound, Volume, Pitch, Higher On Crits, Rising Pitch
                When: Players Only, Projectile Hits
                """);
        mod("Hit Direction", """
                Arc: Color, Radius, Thickness, Width, Opacity
                When: Duration
                """);
        mod("FOV Changer", """
                FOV: Mode, Use Game FOV, FOV, Transition Speed, Smooth Switch
                Effects: Speed & Sprint Effect %, Flying Effect, Keep Bow Zoom, Spyglass Zoom, Underwater FOV, Death Zoom
                Hand: Hand FOV, Hand FOV Ignores Zoom
                Alternative FOV: Alt FOV Mode, Alt FOV, Third Person FOV Offset
                """);
        mod("Performance", """
                FPS mode: FPS Mode, Benchmark Every FPS Mode, Benchmark Scene, Adaptive Quality, Target FPS<Adaptive Quality, Adapt Speed<Adaptive Quality, Adaptive Now, Unlock FPS
                Input delay: Instant Swing, Low Latency, Smooth Pacing
                Resolution: Render Distance Cap, Render Scale %, Upscale, Sharpen, Render Scale Now
                Culling: Entity Culling, Entity Distance<Entity Culling, Item Distance<Entity Culling, Decoration Distance<Entity Culling, Cull Projectiles & XP, Projectile & XP Distance<Cull Projectiles & XP, Always Show Players, Block Entity Culling, Block Entity Distance<Block Entity Culling, Culled Right Now, Render One Item Per Stack
                Particles: Particles Kept %, Particle Distance, Max Particles, Hide Ambient Particles, Hide Lava Drips, Less Block Break Dust, Hide Rain Splashes, Hide Fire On Mobs, Hide Rain & Snow
                In the background: Low FPS When Tabbed Out, Tabbed Out FPS<Low FPS When Tabbed Out, Minimised FPS<Low FPS When Tabbed Out, Volume When Tabbed Out %, Low FPS When AFK, AFK After (s)<Low FPS When AFK, AFK FPS<Low FPS When AFK, Battery FPS Cap, Power Now
                Graphics: Shaders, Shaders Now, PvP Essentials Pack, Lighter Video Settings, Low-End PC Mode, Sharper Distant Textures, Borderless Fullscreen, Graphics, HUD Refresh, HUD Cache Now
                Other FPS mods: FPS Mods Installed, Tune Sodium Too, Also Changed In Sodium
                """
                //#if MC26
                //$$ .replace("Low Latency, ", "") // 26.x paces frames itself
                //#endif
        );
        mod("Freelook", """
                Looking: Mode, Stay Active In Screens, Perspective, Camera Distance, Yaw Limit
                Mouse: Sensitivity, Invert Yaw, Invert Pitch
                Returning: Return, Return Time<Return=Smooth
                Servers: Blocked Servers
                """);
        mod("Time Changer", """
                Time: Time, Custom Ticks<Time=Custom, Flow, Offset (ticks)<Flow=Server + Offset, Day Speed<Flow=Custom Speed, Real Time Offset (h)<Flow=Real Time
                Transition: Smooth Transition, Transition Speed<Smooth Transition
                Sky: Moon Phase, Bright Stars
                """);
        mod("Toggle Sprint", """
                Sprint: Sprint Mode, Keep Sprint While Running<Sprint Mode=Toggle, Sprint On Join
                Sneak: Toggle Sneak, Sneak On Join<Toggle Sneak, Release Sneak When Mounting<Toggle Sneak, Release Sneak When Flying<Toggle Sneak, Release Sneak In Water<Toggle Sneak
                Status: Pause In Menus, Show Status, Sprint Toggled Text<Show Status, Sprint Held Text<Show Status, Sprint Vanilla Text<Show Status, Sneak Toggled Text<Show Status, Sneak Held Text<Show Status, Show When Idle<Show Status, Idle Text<Show When Idle
                """);
        mod("Weather Changer", """
                Weather: Weather, Precipitation, Rain Intensity %, Thunder Darkness %, Lightning Flashes, Rain Volume %
                Transition: Smooth Transition, Transition Seconds<Smooth Transition
                """);
        mod("Zoom", """
                Zoom: Mode, Zoom Level, Max Zoom, Animation, Animation Speed
                Scrolling: Scroll To Zoom, Scroll Step %<Scroll To Zoom, Remember Scroll Level<Scroll To Zoom, Smooth Scroll<Scroll To Zoom, Zoom Level Indicator<Scroll To Zoom
                Mouse: Sensitivity Mode, Sensitivity Strength %<Sensitivity Mode=Scaled, Fixed Sensitivity %<Sensitivity Mode=Fixed, Zoom Sensitivity %<Sensitivity Mode=Scaled
                While zoomed: Cinematic Camera, Hide Hand, Hide HUD, Overlay
                """);

        // ------------------------------------------------------------------ Visuals
        mod("Better Tooltips", """
                Containers: Shulker Display, Tint By Box Colour, Hide Vanilla Summary, Hold Shift To Expand, List Sort, Max List Lines, Ender Chest Preview
                Durability: Durability, Durability Format<Durability, Only When Damaged<Durability, Unbreaking Estimate<Durability, Low Warning %<Durability
                Food: Food Display, Show Saturation, Show Effects
                Previews: Map Preview, Map Preview Size<Map Preview, Book Preview, Banner Preview
                Enchantments: Enchantment Info, Anvil Cost
                More: Fuel Time, Scroll Long Tooltips, Details Need Shift
                """);
        mod("Camera Distance", """
                Distance: Distance, Front Distance, Follow Player Scale, Wall Mode
                Smoothing: Smooth Camera, Smoothing Speed<Smooth Camera
                Scrolling: Scroll To Adjust, Scroll Step<Scroll To Adjust
                Shoulder: Shoulder Offset, Height Offset
                """);
        mod("Damage Numbers", """
                Numbers: Show, Combat Rules<Show=Your Damage, Duration, Size, Distance Scaling, Text Shadow
                Colours: Color, Crit Color
                """);
        mod("Enchant Glint", """
                Colour: Style, Color<Style=Solid|Gradient, Second Color<Style=Gradient, Rainbow Saturation %<Style=Rainbow, Intensity %
                Armour: Armor Glint, Armor Color<Armor Glint=Custom
                Motion: Speed, Scale
                """);
        mod("Hit Colour", """
                Colour: Color, Opacity %, Chroma, Chroma Speed<Chroma, Separate Player Color, Player Color<Separate Player Color
                Behaviour: Animation, On Death, Tint Self
                """);
        mod("Hitboxes", """
                Lines: Box Color, Line Width, Eye Line, Eye Line Color<Eye Line, Look Vector
                Which entities: Players, Items, Projectiles, Other Entities
                Showing: Show With Mod
                """);
        mod("Inventory Blur", """
                Blur: Strength, Dim %, Tint, Fade In
                Which screens: Player Inventory, Storage, Workstations, Books & Signs
                """);
        mod("Item View", """
                Main hand: Main Hand X, Main Hand Y, Main Hand Z, Main Hand Tilt, Main Hand Turn, Main Hand Roll, Main Hand Size %
                Off hand: Off Hand X, Off Hand Y, Off Hand Z, Off Hand Tilt, Off Hand Turn, Off Hand Roll, Off Hand Size %
                Animation: Swing Speed %, Equip Animation, Shield
                """);
        mod("Light Overlay", """
                Overlay: Range, Style, Spawn Light, Headroom
                Colours: Spawnable Color, Night Only Color, Show Safe, Safe Color<Show Safe
                """);
        mod("Nick Hider", """
                You: Nickname, Own Skin, Custom Model, Skin File<Own Skin=Custom File, Hide Cape
                Other players: Hide Others, Others Style<Hide Others, Hide Others' Skins
                Matching: Ignore Case, Whole Word Only
                """);
        mod("No Fog", """
                Dimensions: Overworld, Nether, End
                Fog: Fog Strength %, Nether Fog Strength %, End Fog Strength %, Edge Fade %, Clear Sky Fog
                """);
        mod("No Render", """
                Overlays: Fire Overlay, Fire: Only When Immune<Fire Overlay, Pumpkin Blur, Nausea & Portal, Screen Wobble
                Totem: Totem Animation, Totem Size %
                World: Spawner Mobs
                Toasts: Advancement Toasts, Recipe Toasts, Tutorial Toasts
                """);
        mod("1.7 Animations", """
                Held items: Swing While Eating, 1.7 Item Position, Item Lowered By<1.7 Item Position, 1.7 Sword Block, 1.7 Rod, 1.7 Bow
                Player and camera: Red Armour, 1.7 Hurt Tilt, 1.7 Sneak Camera, 1.7 Health Flash
                """);
        mod("Pack Tweaks", """
                Fire: Low Fire, Fire Lowered By<Low Fire, Fire Opacity %
                Shield and totem: Low Shield, Shield Lowered By<Low Shield, Off-Hand Totem Size %
                Overlays: Pumpkin Overlay %, Freezing Overlay %, Spyglass Overlay %
                World: Clear Glass, No Map Bobbing, Hide Arrows Stuck In You, Fishing Line Color
                """);
        mod("Particles", """
                Hide: Hide Crits, Hide Sharpness, Hide Damage Hearts, Hide Sweeps, Hide Explosions, Hide Totem Pops, Hide Fireworks, Hide Mining Particles, Hide Block Break Particles, Potion Swirls
                Your hits: Crit Multiplier, Sharpness Multiplier, Only My Hits, Always Crits, Always Sharpness, Hit Particle Size %
                Colours: Custom Crit Color, Crit Color<Custom Crit Color, Custom Sharpness Color, Sharpness Color<Custom Sharpness Color
                """);
        mod("Scoreboard", """
                Numbers: Numbers, Recolor Numbers, Number Color<Recolor Numbers
                Lines: Hide Server IP Line, Show Title, Max Lines, Line Height
                Look: Vanilla Look, Text Shadow, Hide Scoreboard
                """);
        mod("Shiny Pots", """
                Which items: Drinkable, Splash, Lingering, Tipped Arrows, Stews & Ominous Bottles, Effect Type, Min Level
                Glint: Show On
                Slot tint: Slot Tint, Tint Style<Slot Tint, Tint Opacity<Slot Tint, Tint Hotbar<Slot Tint
                Badge: Badge
                """);
        mod("Tab Tweaks", """
                Ping: Numeric Ping, Ping Colours
                Order: Yourself First, Friends First, Hide NPC Entries
                Look: Player Count, Scale, Hide Header, Hide Footer
                """);
        mod("Tech Overlays", """
                Slime chunks: Seed, Slime Chunks, Slime Radius<Slime Chunks, Slime Color<Slime Chunks
                Random ticks: Random Tick Range, Random Tick Color<Random Tick Range
                Regions: Region Borders, Region Color<Region Borders
                Block grid: Block Grid, Grid Radius<Block Grid, Grid Color<Block Grid
                Beacons: Beacon Range, Beacon Color<Beacon Range
                Structures: Structure Boxes, Structure Radius<Structure Boxes, Structure Pieces<Structure Boxes
                """);
        mod("TNT Timer", """
                Which TNT: Range, Show Below, Max Timers, Minecarts
                Text: Format, Decimals, Scale, Distance Scaling, Height Offset, Text Shadow
                Colours: Color Mode, Safe Color, Danger Color, Danger At, Flash Below
                Background: Background, Background Opacity<Background
                """);
        mod("Waypoints", """
                Manage: Waypoint Manager, Default Color, Random Colors
                Deaths: Death Points, Keep Deaths<Death Points, Death Message<Death Points, Clear Death On Arrival<Death Points, Death Color<Death Points, Expire After
                Labels: Label, Show Coordinates, Y Difference, Label Scale, Details On Look, Look Angle<Details On Look
                In the world: Outline Box, Fill Opacity, Line Width, Beams, Beam Style<Beams, Beam Height<Beams, Other Dimension, Hide Within, Max Distance, Arrival Distance, Server Waypoints
                Off screen: Off-Screen Arrows, Arrow Radius, Direction HUD Markers
                """);
        mod("World Map", """
                Map: World Map, Height Shading, Water Depth, Show Waypoints, Show Teammates
                Storage: Save To Disk, Memory Limit
                """);
        mod("Damage Tint", """
                Tint: Hearts, Strength %, Color, Heartbeat Pulse, Count Absorption
                """);
    }

    /** Names in the table that match no setting (or a parent that isn't an on/off setting), from the last {@link #apply}. */
    private static final List<String> PROBLEMS = new ArrayList<>();

    public static List<String> problems() { return List.copyOf(PROBLEMS); }

    /** Settings of mods in the table that the table doesn't place (they show under "Options"); keys don't count. */
    public static List<String> unlisted(List<Module> modules) {
        List<String> out = new ArrayList<>();
        for (Module m : modules) {
            if (!LAYOUT.containsKey(m.getName())) continue;
            for (Setting<?> s : m.getSettings())
                if (s.getGroup() == null && !s.isHidden() && !(s instanceof KeySetting)) out.add(m.getName() + ": " + s.getName());
        }
        return out;
    }

    /** Sets the section and parent switch of every listed setting. Runs once, after all mods are registered. */
    public static void apply(List<Module> modules) {
        PROBLEMS.clear();
        for (Module m : modules) {
            if (m.getSettings().stream().anyMatch(s -> s.getGroup() != null && !SHARED.contains(s.getGroup()))) continue; // laid out by itself
            if (m instanceof HudElementModule) applyTable(m, HUD_SHARED, true);
            String table = LAYOUT.get(m.getName());
            if (table != null) applyTable(m, table, false);
        }
        for (String name : LAYOUT.keySet()) {
            if (modules.stream().noneMatch(m -> m.getName().equals(name))) PROBLEMS.add("no mod called " + name);
        }
    }

    /** Lays out one mod added later (an Evade addon's): the shared HUD sections and its table row, if any. */
    public static void applyOne(Module m) {
        if (m.getSettings().stream().anyMatch(s -> s.getGroup() != null && !SHARED.contains(s.getGroup()))) return;
        if (m instanceof HudElementModule) applyTable(m, HUD_SHARED, true);
        String table = LAYOUT.get(m.getName());
        if (table != null) applyTable(m, table, false);
    }

    @SuppressWarnings("unchecked")
    private static void applyTable(Module m, String table, boolean shared) {
        for (String line : table.strip().split("\n")) {
            int colon = line.indexOf(':');
            if (colon < 0) continue;
            String section = line.substring(0, colon).strip();
            for (String item : line.substring(colon + 1).split(",")) {
                String entry = item.strip();
                if (entry.isEmpty()) continue;
                String child = entry, parent = null;
                int lt = entry.lastIndexOf('<');
                if (lt > 0) {
                    child = entry.substring(0, lt).strip();
                    parent = entry.substring(lt + 1).strip();
                }
                Setting<?> st = find(m, child);
                if (st == null) {
                    // The shared HUD rows don't exist on every widget (plain HUD elements have no Text settings).
                    if (!shared) PROBLEMS.add(m.getName() + ": no setting " + child);
                    continue;
                }
                if (st instanceof KeySetting) continue; // keys stay in the Keys section
                st.group(section);
                if (parent != null) {
                    int eq = parent.indexOf('=');
                    if (eq > 0) {
                        // Child<Mode=Value|Other: only matters while the mode setting has one of those values.
                        Setting<?> p = find(m, parent.substring(0, eq).strip());
                        List<String> values = List.of(parent.substring(eq + 1).strip().split("\\|"));
                        if (p instanceof ModeSetting mode && mode.getModes().containsAll(values)) {
                            st.activeWhen(() -> values.contains(mode.get()));
                        } else {
                            PROBLEMS.add(m.getName() + ": " + parent + " isn't a mode setting with those values");
                        }
                        continue;
                    }
                    Setting<?> p = find(m, parent);
                    if (p instanceof BooleanSetting b) st.dependsOn(b);
                    else if (!shared || p != null) PROBLEMS.add(m.getName() + ": " + parent + " isn't an on/off setting");
                }
            }
        }
    }

    private static Setting<?> find(Module m, String name) {
        for (Setting<?> s : m.getSettings()) if (s.getName().equals(name)) return s;
        return null;
    }
}
