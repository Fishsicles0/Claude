package com.evadenetwork.discord;

import com.evadenetwork.discord.EventPlan.*;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EventPlanTest {
    private static final ZoneId ET = ZoneId.of("America/New_York");
    private static final Rules RULES = new Rules(Set.of("koth", "citadel", "cup"), 15, 3 * 3_600_000L, 0, 9, ET);
    private static final long MIN = 60_000, TWO_PM = ZonedDateTime.of(2026, 12, 30, 14, 0, 0, 0, ET).toInstant().toEpochMilli();

    private final State s = new State();

    private static Event soon(String id, long at) {
        return new Event(id, "HCF", id, false, at, 6, "", "", "");
    }

    private static Event live(String id) {
        return new Event(id, "HCF", id, true, 0, 6, "", "", "");
    }

    private static Result won(String id, long at) {
        return new Result(at, id, "HCF", "KOTH", "Richards", "Jxmp", "");
    }

    private Out run(long now, int online, List<Event> ev, Result... res) {
        return EventPlan.next(now, new Feed(now, online, ev, List.of(res)), s, RULES);
    }

    // ---- EvadeHCF 2.9.6: a KOTH needs two teams out on the map (need = 2) and waits up to 12 minutes for the second one

    private static Event teams(long at) {
        return new Event("koth", "HCF", "KOTH Ember", false, at, 2, "", "", "");
    }

    private static String text(Post p) {
        return EventText.post(p, "ip").build().getDescription();
    }

    @Test
    void aKothThatWaitsForASecondTeamIsNotCalledOff() {
        Post p = run(TWO_PM - 10 * MIN, 3, List.of(teams(TWO_PM))).steps().get(0).post();
        assertTrue(text(p).contains("two teams"), text(p));
        long next = TWO_PM + 360 * MIN;
        Out w = run(TWO_PM + MIN, 3, List.of(teams(next)));
        assertEquals(1, w.steps().size());
        assertFalse(w.steps().get(0).ping());
        assertEquals(Stage.SOON, p.stage);
        assertTrue(text(p).contains("Waiting"), text(p));
        assertTrue(text(p).contains("<t:" + (TWO_PM + 12 * MIN) / 1000 + ":t>"), text(p));
        assertTrue(run(TWO_PM + 5 * MIN, 3, List.of(teams(next))).steps().isEmpty());
        Step go = run(TWO_PM + 9 * MIN, 4, List.of(new Event("koth", "HCF", "KOTH Ember", true, 0, 2, "", "", ""))).steps().get(0);
        assertSame(p, go.post());
        assertTrue(go.ping() && !go.isNew());
        assertEquals(Stage.LIVE, p.stage);
    }

    @Test
    void aKothWithoutASecondTeamSaysSoAfterTheWait() {
        Post p = run(TWO_PM - 10 * MIN, 3, List.of(teams(TWO_PM))).steps().get(0).post();
        long next = TWO_PM + 360 * MIN;
        run(TWO_PM + MIN, 3, List.of(teams(next)));
        assertTrue(run(TWO_PM + 12 * MIN, 3, List.of(teams(next))).steps().isEmpty());
        assertEquals(1, run(TWO_PM + 13 * MIN, 3, List.of(teams(next))).steps().size());
        assertEquals(Stage.SKIPPED, p.stage);
        assertTrue(text(p).contains("two teams"), text(p));
    }

    @Test
    void twoPlayersAreNotTwoTeamsSoTheKothPingWaitsUntilItIsLive() {
        assertTrue(run(TWO_PM - 14 * MIN, 1, List.of(teams(TWO_PM))).steps().isEmpty());
        assertFalse(run(TWO_PM - 13 * MIN, 2, List.of(teams(TWO_PM))).steps().get(0).ping());
        assertTrue(run(TWO_PM - 5 * MIN, 5, List.of(teams(TWO_PM))).steps().isEmpty());
    }

    @Test
    void theBoardSaysTwoTeams() {
        String b = EventText.board(new Feed(TWO_PM, 1, List.of(teams(TWO_PM + 60 * MIN)), List.of()), TWO_PM, "ip").build().getFields().get(1).getValue();
        assertTrue(b.contains("needs two teams") && !b.contains("2 online"), b);
    }

    @Test
    void kitPvpEventsDoNotWait() {
        Event cup = new Event("cup", "Kit PvP", "cup", false, TWO_PM, 4, "", "", "");
        Post p = run(TWO_PM - 10 * MIN, 3, List.of(cup)).steps().get(0).post();
        assertEquals(1, run(TWO_PM + 3 * MIN, 3, List.of()).steps().size());
        assertEquals(Stage.SKIPPED, p.stage);
    }

    @Test
    void oneEventIsOnePostFromNoticeToResult() {
        run(TWO_PM - 60 * MIN, 5, List.of());
        Out a = run(TWO_PM - 15 * MIN, 3, List.of(soon("koth", TWO_PM)));
        assertEquals(1, a.steps().size());
        assertTrue(a.steps().get(0).isNew());
        assertFalse(a.steps().get(0).ping()); // 3 of the 6 it needs
        Post p = a.steps().get(0).post();
        assertEquals(Stage.SOON, p.stage);
        assertTrue(run(TWO_PM - 14 * MIN, 3, List.of(soon("koth", TWO_PM))).steps().isEmpty());
        Out b = run(TWO_PM, 6, List.of(live("koth")));
        assertSame(p, b.steps().get(0).post());
        assertFalse(b.steps().get(0).isNew());
        assertTrue(b.steps().get(0).ping());
        assertEquals(Stage.LIVE, p.stage);
        Result r = won("koth", TWO_PM + 10 * MIN);
        Out c = run(TWO_PM + 10 * MIN, 6, List.of(live("koth")), r);
        assertEquals(Stage.WON, p.stage);
        assertEquals(List.of(r), c.wins());
        Out d = run(TWO_PM + 10 * MIN + 15_000, 6, List.of(live("koth")), r); // still winding down
        assertTrue(d.steps().isEmpty() && d.wins().isEmpty());
        assertTrue(s.open.isEmpty());
    }

    @Test
    void noNoticeWhenTooFewAreOnToStartIt() {
        assertTrue(run(TWO_PM - 10 * MIN, 2, List.of(soon("koth", TWO_PM))).steps().isEmpty());
        assertEquals(1, run(TWO_PM - 9 * MIN, 3, List.of(soon("koth", TWO_PM))).steps().size());
    }

    @Test
    void anEventThatNeverStartsSaysSo() {
        Post p = run(TWO_PM - 10 * MIN, 4, List.of(soon("koth", TWO_PM))).steps().get(0).post();
        long next = TWO_PM + 360 * MIN;
        run(TWO_PM + MIN, 4, List.of(soon("koth", next))); // the post now says it's waiting
        assertTrue(run(TWO_PM + 12 * MIN, 4, List.of(soon("koth", next))).steps().isEmpty());
        assertEquals(1, run(TWO_PM + 13 * MIN, 4, List.of(soon("koth", next))).steps().size());
        assertEquals(Stage.SKIPPED, p.stage);
    }

    @Test
    void thePingWaitsForEnoughPlayersAndComesOnce() {
        Post p = run(TWO_PM - 15 * MIN, 3, List.of(soon("koth", TWO_PM))).steps().get(0).post();
        assertTrue(run(TWO_PM - 10 * MIN, 5, List.of(soon("koth", TWO_PM))).steps().isEmpty());
        Step six = run(TWO_PM - 5 * MIN, 6, List.of(soon("koth", TWO_PM))).steps().get(0);
        assertSame(p, six.post());
        assertTrue(six.ping() && !six.isNew());
        assertEquals(6, p.online);
        assertTrue(run(TWO_PM - 4 * MIN, 5, List.of(soon("koth", TWO_PM))).steps().isEmpty());
        assertTrue(run(TWO_PM - 3 * MIN, 6, List.of(soon("koth", TWO_PM))).steps().isEmpty());
        assertFalse(run(TWO_PM, 6, List.of(live("koth"))).steps().get(0).ping());
    }

    @Test
    void enoughPlayersFromTheStartPingsInThePostItself() {
        Step a = run(TWO_PM - 15 * MIN, 6, List.of(soon("koth", TWO_PM))).steps().get(0);
        assertTrue(a.isNew() && a.ping());
    }

    @Test
    void anEventThatNeverStartsPingsNobodyAndUsesUpNoPing() {
        run(TWO_PM - 15 * MIN, 3, List.of(soon("koth", TWO_PM)));
        assertFalse(run(TWO_PM + 3 * MIN, 3, List.of()).steps().get(0).ping());
        assertEquals(0, s.lastPing);
        assertTrue(run(TWO_PM + 5 * MIN, 6, List.of(live("citadel"))).steps().get(0).ping());
    }

    @Test
    void aPingHeldBackByTheGapDoesNotComeLate() {
        s.lastPing = TWO_PM - 175 * MIN;
        run(TWO_PM - 15 * MIN, 6, List.of(soon("koth", TWO_PM)));
        assertFalse(run(TWO_PM + 10 * MIN, 6, List.of(live("koth"))).steps().get(0).ping());
    }

    @Test
    void smallEventsGetNoPost() {
        assertTrue(run(TWO_PM, 9, List.of(live("dtc"), soon("stairway", TWO_PM + 5 * MIN)), won("dtc", TWO_PM)).steps().isEmpty());
    }

    @Test
    void anEventWithNoWinnerEnds() {
        Post p = run(TWO_PM, 6, List.of(live("citadel"))).steps().get(0).post();
        assertTrue(run(TWO_PM + 60 * MIN, 6, List.of()).steps().isEmpty()); // the win may still come
        run(TWO_PM + 61 * MIN, 6, List.of());
        assertEquals(Stage.OVER, p.stage);
        assertTrue(s.open.isEmpty());
    }

    @Test
    void aWinJustAfterTheEventLeavesStillCounts() {
        Post p = run(TWO_PM, 6, List.of(live("citadel"))).steps().get(0).post();
        run(TWO_PM + 30 * MIN, 6, List.of());
        run(TWO_PM + 30 * MIN + 15_000, 6, List.of(), won("citadel", TWO_PM + 30 * MIN));
        assertEquals(Stage.WON, p.stage);
    }

    @Test
    void pingsAreCappedAndOffAtNight() {
        assertTrue(run(TWO_PM, 6, List.of(live("koth"))).steps().get(0).ping());
        assertFalse(run(TWO_PM + 60 * MIN, 6, List.of(live("koth"), live("citadel"))).steps().get(0).ping());
        assertTrue(run(TWO_PM + 181 * MIN, 6, List.of(live("koth"), live("citadel"), live("cup"))).steps().get(0).ping());
        State night = new State();
        long twoAm = TWO_PM - 720 * MIN;
        Out o = EventPlan.next(twoAm, new Feed(twoAm, 6, List.of(live("koth")), List.of()), night, RULES);
        assertTrue(o.steps().get(0).isNew());
        assertFalse(o.steps().get(0).ping());
    }

    @Test
    void oldWinsAreNotPostedOnTheFirstRun() {
        assertTrue(run(TWO_PM, 6, List.of(), won("koth", TWO_PM - 5000 * MIN), won("citadel", TWO_PM - 10 * MIN)).wins().isEmpty());
        assertEquals(1, run(TWO_PM + MIN, 6, List.of(), won("koth", TWO_PM + 1), won("citadel", TWO_PM - 10 * MIN)).wins().size());
    }

    @Test
    void aRestartCarriesOnWithTheSamePost() {
        Post p = run(TWO_PM, 6, List.of(live("koth"))).steps().get(0).post();
        p.message = "123";
        Gson g = new Gson();
        State after = new State();
        after.seen = s.seen;
        after.open.put("koth", g.fromJson(g.toJson(p), Post.class));
        Out o = EventPlan.next(TWO_PM + 5 * MIN, new Feed(0, 6, List.of(live("koth")), List.of(won("koth", TWO_PM + 5 * MIN))), after, RULES);
        assertEquals("123", o.steps().get(0).post().message);
        assertEquals(Stage.WON, o.steps().get(0).post().stage);
        g.fromJson(g.toJson(o.steps().get(0).post()), Post.class); // a result saves and loads too
    }

    @Test
    void everyPostFitsDiscordsLimits() {
        List<Event> many = new ArrayList<>();
        for (int i = 0; i < 40; i++) many.add(new Event("e" + i, "HCF", "A very long event name number " + i + " ".repeat(20) + "x".repeat(60), i < 20, TWO_PM + i * MIN, 6, "100, -200", "h", "p"));
        List<Result> res = new ArrayList<>();
        for (int i = 0; i < 40; i++) res.add(new Result(TWO_PM - i, "koth", "HCF", "KOTH " + "y".repeat(80), "t".repeat(200), "p", "f"));
        var b = EventText.board(new Feed(TWO_PM, 6, many, res), TWO_PM, "ip").build();
        b.getFields().forEach(f -> assertTrue(f.getValue().length() <= 1024));
        assertTrue(b.getLength() < 6000);
        for (Stage st : Stage.values()) {
            Post p = new Post();
            p.id = "koth";
            p.name = "KOTH";
            p.how = "word ".repeat(500);
            p.prize = "w".repeat(3000);
            p.need = 6;
            p.stage = st;
            p.result = won("koth", TWO_PM);
            assertTrue(EventText.post(p, "ip").build().getLength() < 6000);
        }
    }
}
