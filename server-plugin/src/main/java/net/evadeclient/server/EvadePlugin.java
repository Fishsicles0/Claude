/*
 * Evade Server API - Copyright (c) 2026 Evade Client contributors
 * SPDX-License-Identifier: MIT (see LICENSE)
 */
package net.evadeclient.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * The plugin: listens for {@code evade:hello}, remembers which players use Evade Client, sends them the configured
 * mod rules and a welcome notification, and carries the messages of {@link EvadeApi} on {@code evade:api}.
 */
public class EvadePlugin extends JavaPlugin implements Listener, PluginMessageListener {
    /** Server to client: one UTF-8 JSON object per message, {@code {"type": ...}}. */
    public static final String API_CHANNEL = "evade:api";
    /** Server to client, older clients: {@code {"disable": [...]}}. */
    public static final String RULES_CHANNEL = "evade:rules";
    /** Client to server: {@code {"client":"evade","version":"x","api":1,"features":[...]}}. */
    public static final String HELLO_CHANNEL = "evade:hello";
    /** Client to server: answers to prompts, {@code {"type":"prompt.input","id":"...","value":"..."}} and so on. */
    public static final String REPLY_CHANNEL = "evade:reply";
    /** Unanswered prompts are forgotten after this long. */
    static final long PROMPT_MS = 10 * 60_000L;

    /** A prompt waiting for its answer: the callback gets the value (input; null = cancelled) or "true"/"false" (transfer). */
    record Pending(String type, java.util.function.Consumer<String> callback, long at) {}

    private final Map<String, Pending> prompts = new ConcurrentHashMap<>();

    private static volatile EvadePlugin instance;

    /** Rules other plugins set for one player through the API (added to config.yml's rules). */
    static final class PlayerRules {
        final Set<String> disabled = new LinkedHashSet<>();
        final PluginConfig.Settings settings = new PluginConfig.Settings();
    }

    private final Map<UUID, EvadeClientInfo> clients = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerRules> playerRules = new ConcurrentHashMap<>();
    /** Players whose client only registered evade:rules (an Evade Client from before the hello message). */
    private final Set<UUID> legacy = ConcurrentHashMap.newKeySet();
    private volatile PluginConfig config;
    private ServerPaste paste;
    private final BuildProofs proofs = new BuildProofs();
    /** Said hello but aren't listening yet; the value is whether it was their first hello. */
    private final Map<UUID, Boolean> waiting = new ConcurrentHashMap<>();

    BuildProofs proofs() { return proofs; }

    PluginConfig config() { return config; }
    private OwnerMenu menu;

    static EvadePlugin instance() {
        EvadePlugin p = instance;
        if (p == null) throw new IllegalStateException("EvadeServerAPI is not enabled (add `depend: [EvadeServerAPI]` to your plugin.yml)");
        return p;
    }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        loadSettings();

        var messenger = getServer().getMessenger();
        messenger.registerOutgoingPluginChannel(this, API_CHANNEL);
        messenger.registerOutgoingPluginChannel(this, RULES_CHANNEL);
        messenger.registerIncomingPluginChannel(this, HELLO_CHANNEL, this);
        messenger.registerIncomingPluginChannel(this, REPLY_CHANNEL, this);
        paste = new ServerPaste(this);
        messenger.registerIncomingPluginChannel(this, ServerPaste.CHANNEL, this);
        getServer().getScheduler().runTaskTimer(this, () -> paste.tick(), 1L, 1L);
        getServer().getPluginManager().registerEvents(this, this);
        menu = new OwnerMenu(this);
        getServer().getPluginManager().registerEvents(menu, this);

        // The published builds, at start and twice a day (off the main thread).
        getServer().getScheduler().runTaskTimerAsynchronously(this, this::refreshBuilds, 20L, 12 * 3600 * 20L);

        PluginCommand command = getCommand("evade");
        if (command != null) {
            EvadeCommand executor = new EvadeCommand(this);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }
    }

    @Override
    public void onDisable() {
        if (menu != null) menu.closeAll();
        var messenger = getServer().getMessenger();
        messenger.unregisterIncomingPluginChannel(this);
        messenger.unregisterOutgoingPluginChannel(this);
        clients.clear();
        playerRules.clear();
        legacy.clear();
        instance = null;
    }

    private void refreshBuilds() {
        if (!config.buildCheck) return;
        try {
            proofs.refresh(getDataFolder().toPath().resolve("builds.txt"), config.cosmeticsApiUrl);
        } catch (Exception e) {
            getLogger().fine("Couldn't download the list of Evade builds: " + e);
        }
    }

    /** Re-reads config.yml. */
    void loadSettings() {
        reloadConfig();
        config = new PluginConfig(getConfig());
    }

    /** Re-reads config.yml and re-sends the rules to every Evade player. */
    void reload() {
        loadSettings();
        for (Player p : getServer().getOnlinePlayers()) {
            if (isEvade(p) || legacy.contains(p.getUniqueId())) sendRules(p);
            if (isEvade(p)) paste.announce(p, clients.get(p.getUniqueId()));
        }
    }

    OwnerMenu menu() {
        return menu;
    }

    PluginConfig settings() {
        return config;
    }

    // ---- players ----

    boolean isEvade(Player p) {
        return p != null && clients.containsKey(p.getUniqueId());
    }

    EvadeClientInfo info(Player p) {
        return p == null ? null : clients.get(p.getUniqueId());
    }

    boolean isLegacy(Player p) {
        return p != null && legacy.contains(p.getUniqueId());
    }

    List<Player> evadePlayers() {
        List<Player> out = new ArrayList<>();
        for (Player p : getServer().getOnlinePlayers()) if (isEvade(p)) out.add(p);
        return out;
    }

    // ---- sending ----

    /** Sends one {@code evade:api} message. False (and nothing sent) when {@code p} isn't using Evade Client. */
    boolean send(Player p, JsonObject message) {
        if (!isEvade(p) || !p.isOnline()) return false;
        p.sendPluginMessage(this, API_CHANNEL, message.toString().getBytes(StandardCharsets.UTF_8));
        return true;
    }

    PlayerRules rulesOf(Player p) {
        return playerRules.computeIfAbsent(p.getUniqueId(), k -> new PlayerRules());
    }

    void clearRules(Player p) {
        playerRules.remove(p.getUniqueId());
    }

    /** config.yml's rules for the player's world plus whatever other plugins set for this player. */
    private Set<String> disabledFor(Player p) {
        Set<String> disabled = new LinkedHashSet<>(config.disabledModsFor(p.getWorld().getName()));
        PlayerRules extra = playerRules.get(p.getUniqueId());
        if (extra != null) disabled.addAll(extra.disabled);
        return disabled;
    }

    /** Sends the player's full rule set (it replaces whatever the client had before). */
    boolean sendRules(Player p) {
        if (p == null || !p.isOnline()) return false;
        Set<String> disabled = disabledFor(p);
        if (isEvade(p)) {
            PluginConfig.Settings settings = config.settingsFor(p.getWorld().getName());
            PlayerRules extra = playerRules.get(p.getUniqueId());
            if (extra != null) PluginConfig.merge(settings, extra.settings);

            JsonObject msg = Json.message("rules");
            msg.add("disable", Json.strings(disabled));
            msg.add("settings", Json.value(settings));
            return send(p, msg);
        }
        if (legacy.contains(p.getUniqueId())) {
            JsonObject msg = new JsonObject();
            msg.add("disable", Json.strings(disabled));
            p.sendPluginMessage(this, RULES_CHANNEL, msg.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        }
        return false;
    }

    // ---- incoming ----

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (REPLY_CHANNEL.equals(channel)) {
            onReply(player, message);
            return;
        }
        if (ServerPaste.CHANNEL.equals(channel)) {
            paste.onMessage(player, message);
            return;
        }
        if (!HELLO_CHANNEL.equals(channel)) return;
        EvadeClientInfo info;
        try {
            info = parseHello(message);
        } catch (RuntimeException e) {
            getLogger().log(Level.FINE, "Ignored a malformed evade:hello from " + player.getName(), e);
            return;
        }
        if (info == null) return;

        if (info.guardTripped()) {
            onGuardTrip(player, info);
            return;
        }
        boolean first = clients.put(player.getUniqueId(), info) == null;
        legacy.remove(player.getUniqueId());
        if (first && config.logJoins)
            getLogger().info(player.getName() + " is using Evade Client " + info.version() + " (API " + info.api() + ", features " + info.features() + ")");

        // Clients up to 3.9 say hello a moment before the game tells the server which channels they listen on, and a
        // message sent on a channel nobody listens on is silently dropped: greet them once they listen.
        if (player.getListeningPluginChannels().contains(API_CHANNEL)) {
            greet(player, info, first);
            return;
        }
        waiting.merge(player.getUniqueId(), first, Boolean::logicalOr);
        getServer().getScheduler().runTaskLater(this, () -> greetWaiting(player), 40); // never told us: greet anyway
    }

    private void greetWaiting(Player player) {
        Boolean first = waiting.remove(player.getUniqueId());
        EvadeClientInfo info = clients.get(player.getUniqueId());
        if (first != null && info != null && player.isOnline()) greet(player, info, first);
    }

    /** Everything that answers a hello: the rules, the build check, paste, the welcome and other plugins' own. */
    private void greet(Player player, EvadeClientInfo info, boolean first) {
        sendRules(player);
        if (first && config.buildCheck && info.hasFeature("proof")) send(player, proofs.challenge(player.getUniqueId(), info.version()));
        paste.announce(player, info);
        if (first && config.welcomeEnabled)
            EvadeApi.notify(player, config.welcomeTitle, config.welcomeText, config.welcomeSeconds, config.welcomeLevel);
        getServer().getPluginManager().callEvent(new EvadeHelloEvent(player, info, first));
    }

    /**
     * The player's Evade found a cheat injector or cheat client and is closing itself. Logged, and the player is
     * kicked when {@code guard.kick} is on (the default) so a modified client that ignores its own guard still goes.
     */
    private void onGuardTrip(Player player, EvadeClientInfo info) {
        clients.put(player.getUniqueId(), info);
        if (config.guardLog)
            getLogger().warning(player.getName() + "'s Evade Client found " + info.guardTrip() + " and closed itself");
        getServer().getPluginManager().callEvent(new EvadeHelloEvent(player, info, false));
        if (config.guardKick && player.isOnline())
            player.kick(net.kyori.adventure.text.Component.text()
                    .append(net.kyori.adventure.text.Component.text("Cheat tool found",
                            net.kyori.adventure.text.format.NamedTextColor.RED, net.kyori.adventure.text.format.TextDecoration.BOLD))
                    .append(net.kyori.adventure.text.Component.newline()).append(net.kyori.adventure.text.Component.newline())
                    .append(net.kyori.adventure.text.Component.text(config.guardKickMessage, net.kyori.adventure.text.format.NamedTextColor.GRAY))
                    .build());
    }

    /** Remembers a prompt sent to {@code p} so its answer reaches {@code callback} (and the event). */
    void expect(Player p, String type, String id, java.util.function.Consumer<String> callback) {
        long now = System.currentTimeMillis();
        prompts.values().removeIf(x -> now - x.at() > PROMPT_MS);
        prompts.put(p.getUniqueId() + "/" + type + "/" + id, new Pending(type, callback, now));
    }

    /** An evade:reply: only answers to prompts this server sent and hasn't had an answer for yet count. */
    private void onReply(Player player, byte[] message) {
        if (message.length > 4096) return;
        try {
            JsonElement root = JsonParser.parseString(new String(message, StandardCharsets.UTF_8));
            if (!root.isJsonObject()) return;
            JsonObject o = root.getAsJsonObject();
            String type = o.has("type") && o.get("type").isJsonPrimitive() ? o.get("type").getAsString() : "";
            String id = o.has("id") && o.get("id").isJsonPrimitive() ? o.get("id").getAsString() : "";
            if (type.equals("proof")) {
                BuildCheck r = proofs.answer(player.getUniqueId(), o);
                if (r == BuildCheck.OTHER && config.buildLog) {
                    EvadeClientInfo i = clients.get(player.getUniqueId());
                    getLogger().info(player.getName() + "'s Evade Client " + (i == null ? "" : i.version() + " ") + "isn't a build published on evadeclient.com");
                }
                return;
            }
            Pending pending = prompts.remove(player.getUniqueId() + "/" + type + "/" + id);
            if (pending == null || System.currentTimeMillis() - pending.at() > PROMPT_MS) return;
            String value = null;
            boolean accepted;
            if (type.equals("prompt.transfer")) {
                accepted = o.has("accepted") && o.get("accepted").isJsonPrimitive() && o.get("accepted").getAsBoolean();
                value = String.valueOf(accepted);
            } else {
                if (o.has("value") && o.get("value").isJsonPrimitive()) {
                    value = o.get("value").getAsString();
                    if (value.length() > 256) value = value.substring(0, 256);
                }
                accepted = value != null;
            }
            if (pending.callback() != null) {
                try { pending.callback().accept(value); }
                catch (RuntimeException e) { getLogger().log(Level.WARNING, "A prompt callback failed", e); }
            }
            getServer().getPluginManager().callEvent(new EvadePromptReplyEvent(player, type, id,
                    type.equals("prompt.transfer") ? null : value, accepted));
        } catch (RuntimeException e) {
            getLogger().log(Level.FINE, "Ignored a malformed evade:reply from " + player.getName(), e);
        }
    }

    static EvadeClientInfo parseHello(byte[] body) {
        JsonElement root = JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
        if (!root.isJsonObject()) return null;
        JsonObject o = root.getAsJsonObject();
        if (!o.has("client") || !"evade".equalsIgnoreCase(o.get("client").getAsString())) return null;
        String version = o.has("version") && !o.get("version").isJsonNull() ? o.get("version").getAsString() : "unknown";
        int api = o.has("api") && o.get("api").isJsonPrimitive() ? o.get("api").getAsInt() : 1;
        Set<String> features = new LinkedHashSet<>();
        if (o.has("features") && o.get("features").isJsonArray()) {
            JsonArray a = o.getAsJsonArray("features");
            for (JsonElement e : a) if (e.isJsonPrimitive()) features.add(e.getAsString().toLowerCase(Locale.ROOT));
        }
        boolean guardOn = false;
        String trip = null;
        if (o.has("guard") && o.get("guard").isJsonObject()) {
            JsonObject g = o.getAsJsonObject("guard");
            guardOn = g.has("on") && g.get("on").isJsonPrimitive() && g.get("on").getAsBoolean();
            if (g.has("tripped") && g.get("tripped").isJsonPrimitive() && g.get("tripped").getAsBoolean()) {
                trip = g.has("reason") && g.get("reason").isJsonPrimitive() ? g.get("reason").getAsString() : "a cheat tool";
                if (trip.length() > 200) trip = trip.substring(0, 200);
            }
        }
        return new EvadeClientInfo(version.length() > 64 ? version.substring(0, 64) : version, api, features,
                System.currentTimeMillis(), guardOn, trip);
    }

    @EventHandler
    public void onRegisterChannel(PlayerRegisterChannelEvent event) {
        // The channels of one packet come one by one: a tick later all of them are there.
        if (API_CHANNEL.equals(event.getChannel()) && waiting.containsKey(event.getPlayer().getUniqueId()))
            getServer().getScheduler().runTask(this, () -> greetWaiting(event.getPlayer()));
        if (!RULES_CHANNEL.equals(event.getChannel()) || !config.legacyRules) return;
        Player p = event.getPlayer();
        // Give a current client time to say hello; only an older one (no hello) gets the legacy message.
        getServer().getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline() || isEvade(p)) return;
            legacy.add(p.getUniqueId());
            sendRules(p);
        }, config.legacyRulesDelayTicks);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player p = event.getPlayer();
        if (isEvade(p) || isLegacy(p)) sendRules(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        clients.remove(id);
        waiting.remove(id);
        playerRules.remove(id);
        prompts.keySet().removeIf(k -> k.startsWith(id + "/"));
        legacy.remove(id);
        proofs.forget(id);
        if (paste != null) paste.quit(id);
    }

    /** For /evade list: name -> client info, in join order of the online list. */
    Map<Player, EvadeClientInfo> snapshot() {
        Map<Player, EvadeClientInfo> out = new LinkedHashMap<>();
        Collection<? extends Player> online = getServer().getOnlinePlayers();
        for (Player p : online) {
            EvadeClientInfo i = clients.get(p.getUniqueId());
            if (i != null) out.put(p, i);
        }
        return out;
    }
}
