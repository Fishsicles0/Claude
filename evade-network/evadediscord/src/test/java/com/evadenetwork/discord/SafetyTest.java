package com.evadenetwork.discord;

import github.scarsz.discordsrv.dependencies.jda.api.EmbedBuilder;
import github.scarsz.discordsrv.dependencies.jda.api.entities.MessageEmbed;
import github.scarsz.discordsrv.dependencies.jda.api.interactions.commands.OptionType;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SafetyTest {
    private final MessageEmbed report = new EmbedBuilder().setTitle("🚨 Report: Bad").setDescription("flying").addField("From", "Good", false).setColor(1).build();

    @Test
    void aReportShowsWhoHasItAndThenHowItEnded() {
        MessageEmbed a = Reports.after(report, "take", "<@1>");
        assertEquals("<@1> is on it", a.getFields().get(1).getValue());
        assertEquals("flying", a.getDescription());
        MessageEmbed b = Reports.after(a, "done", "<@2>");
        assertEquals(2, b.getFields().size(), "the old line is replaced, not added to");
        assertTrue(b.getFields().get(1).getValue().startsWith("<@2>"));
        assertEquals(Reports.DONE, b.getColorRaw());
    }

    @Test
    void takeGoesAwayOncePressed() {
        UUID u = UUID.randomUUID();
        assertEquals(3, Reports.buttons(u, false).size());
        assertEquals(List.of("report:done:" + u, "report:none:" + u), Reports.buttons(u, true).stream().map(b -> b.getId()).toList());
    }

    @Test
    void staffCommandsAreHiddenFromMembers() {
        var d = new StaffCommand("warn", "Staff").addOption(OptionType.STRING, "reason", "Why", true).toData();
        assertEquals("1099511627776", d.getString("default_member_permissions"));
        assertEquals("warn", d.getString("name"));
        assertEquals(1, d.getArray("options").length());
    }

    @Test
    void onlyStaffReportsAndApplicationsArePrivateToAdmins() {
        assertEquals(List.of("staff", "apply"), Tickets.TYPES.stream().filter(Tickets.Type::adminsOnly).map(Tickets.Type::key).toList());
    }

    @Test
    void filesAreSplitSoEachUploadFits() {
        assertEquals(List.of(List.of(0, 1), List.of(3)), Tickets.batches(List.of(4, 5, 99, 6), 10));
        assertEquals(List.of(), Tickets.batches(List.of(), 10));
        assertEquals(List.of(10, 2), Tickets.batches(java.util.Collections.nCopies(12, 1), 100).stream().map(List::size).toList());
    }

    @Test
    void historyIsNewestFirstAndNeverNamesTheStaffMember() {
        UUID u = UUID.randomUUID();
        YamlConfiguration y = new YamlConfiguration();
        y.set("players." + u, List.of(Map.of("at", 1000L, "by", "SomeMod", "reason", "spam", "command", "mute X 30m spam"),
                Map.of("at", 2000L, "by", "SomeMod", "reason", "cheating", "command", "ban X cheating", "undone", true)));
        List<String> l = PunishHistory.lines(y, u, 5);
        assertEquals(2, l.size());
        assertTrue(l.get(0).contains("Permanent ban") && l.get(0).contains("(undone)"), l.get(0));
        assertTrue(l.get(1).contains("Mute, 30m"), l.get(1));
        assertFalse(String.join("", l).contains("SomeMod"));
        assertEquals(1, PunishHistory.lines(y, u, 1).size());
        assertEquals(List.of(), PunishHistory.lines(y, UUID.randomUUID(), 5));
    }
}
