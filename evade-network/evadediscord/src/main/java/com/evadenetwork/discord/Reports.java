package com.evadenetwork.discord;

import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Emoji;
import github.scarsz.discordsrv.dependencies.jda.api.entities.Message;
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed;
import github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel;
import github.scarsz.discordsrv.dependencies.jda.api.events.interaction.ButtonClickEvent;
import github.scarsz.discordsrv.dependencies.jda.api.hooks.ListenerAdapter;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.ActionRow;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.components.Button;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * 1.8.0: the posts in #reports (/report, /helpop, /appeal) have buttons, so everyone sees who is on it and what is still open.
 * Nothing is stored: the state is in the message, and the player's id is in the button. The player gets a short line in game
 * if they're online. It never says what staff decided, and nothing here punishes anyone.
 */
final class Reports extends ListenerAdapter {
    static final int DONE = 0x6C757D;
    private static final String HANDLED = "Handled by";

    private final EvadeDiscord pl;

    Reports(EvadeDiscord pl) {
        this.pl = pl;
    }

    static List<Button> buttons(UUID from, boolean taken) {
        List<Button> b = new ArrayList<>();
        if (!taken) b.add(Button.primary("report:take:" + from, "I'm on it").withEmoji(Emoji.fromUnicode("✋")));
        b.add(Button.secondary("report:done:" + from, "Done").withEmoji(Emoji.fromUnicode("✅")));
        b.add(Button.secondary("report:none:" + from, "Nothing to do"));
        return b;
    }

    void post(String content, MessageEmbed embed, UUID from) {
        TextChannel tc = pl.channel("reports");
        if (tc == null) return;
        tc.sendMessage(content.isEmpty() ? "New" : content).setEmbeds(embed).setActionRow(buttons(from, false))
                .allowedMentions(EnumSet.of(Message.MentionType.ROLE)).queue(null, err -> pl.getLogger().warning("Couldn't post in #reports: " + err));
    }

    /** What a press does to the post: who has it, or how it ended. */
    static MessageEmbed after(MessageEmbed old, String what, String who) {
        EmbedBuilder e = new EmbedBuilder(old);
        e.getFields().removeIf(f -> HANDLED.equals(f.getName()));
        String line = switch (what) {
            case "take" -> who + " is on it";
            case "done" -> who + " · ✅ done";
            default -> who + " · nothing to do";
        };
        e.addField(HANDLED, line, false);
        if (!what.equals("take")) e.setColor(DONE);
        return e.build();
    }

    @Override
    public void onButtonClick(ButtonClickEvent e) {
        String[] id = e.getComponentId().split(":");
        if (id.length != 3 || !id[0].equals("report")) return;
        if (!pl.tickets.staff(e.getMember())) {
            e.reply("Only staff can do that.").setEphemeral(true).queue();
            return;
        }
        if (e.getMessage() == null || e.getMessage().getEmbeds().isEmpty()) return;
        UUID from;
        try {
            from = UUID.fromString(id[2]);
        } catch (IllegalArgumentException bad) {
            return;
        }
        MessageEmbed now = after(e.getMessage().getEmbeds().get(0), id[1], e.getUser().getAsMention());
        if (id[1].equals("take")) e.editMessageEmbeds(now).setActionRow(buttons(from, true)).queue(null, err -> { });
        else e.editMessageEmbeds(now).setActionRows(new ActionRow[0]).queue(null, err -> { });
        tell(from, id[1].equals("take") ? "A staff member is looking at what you sent." : "Staff looked at what you sent. Thanks for telling us!");
    }

    private void tell(UUID from, String line) {
        Bukkit.getScheduler().runTask(pl, () -> {
            Player p = Bukkit.getPlayer(from);
            if (p != null) p.sendMessage(Component.text("[Staff] ", NamedTextColor.RED).append(Component.text(line, NamedTextColor.GRAY)));
        });
    }
}
