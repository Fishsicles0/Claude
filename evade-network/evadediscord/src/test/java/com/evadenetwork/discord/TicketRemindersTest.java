package com.evadenetwork.discord;

import com.evadenetwork.discord.TicketReminders.Action;
import com.evadenetwork.discord.TicketReminders.Entry;
import com.evadenetwork.discord.TicketReminders.Rules;
import com.evadenetwork.discord.TicketReminders.Who;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Times are hours since the ticket opened. */
class TicketRemindersTest {
    private static final Rules RULES = new Rules(6, 72, 0);

    private static Entry at(double hour, Who who) {
        return new Entry((long) (hour * 3_600_000L), who);
    }

    private static Action next(double hour, Rules rules, boolean ownerHere, Entry... log) {
        return TicketReminders.next((long) (hour * 3_600_000L), 0, ownerHere, List.of(log), rules);
    }

    @Test
    void nothingBeforeTheWaitIsUp() {
        assertEquals(Action.NONE, next(5.9, RULES, true, at(0.1, Who.MEMBER)));
    }

    @Test
    void staffArePingedWhenNobodyAnswered() {
        assertEquals(Action.REMIND_STAFF, next(6.2, RULES, true, at(0.1, Who.MEMBER)));
    }

    @Test
    void anEmptyTicketCountsFromWhenItOpened() {
        assertEquals(Action.REMIND_STAFF, next(6, RULES, true));
    }

    @Test
    void theWaitCountsFromTheFirstUnansweredMessage() {
        assertEquals(Action.REMIND_STAFF, next(9, RULES, true,
                at(1, Who.MEMBER), at(2, Who.STAFF), at(3, Who.MEMBER), at(8.9, Who.MEMBER)));
    }

    @Test
    void staffArePingedOnlyOncePerWait() {
        assertEquals(Action.NONE, next(40, RULES, true, at(0.1, Who.MEMBER), at(6.2, Who.STAFF_REMINDER)));
    }

    @Test
    void anotherMessageFromTheMemberDoesNotPingAgain() {
        assertEquals(Action.NONE, next(40, RULES, true,
                at(0.1, Who.MEMBER), at(6.2, Who.STAFF_REMINDER), at(7, Who.MEMBER)));
    }

    @Test
    void aNewQuestionAfterAnAnswerStartsANewWait() {
        assertEquals(Action.REMIND_STAFF, next(20, RULES, true,
                at(0.1, Who.MEMBER), at(6.2, Who.STAFF_REMINDER), at(7, Who.STAFF), at(8, Who.MEMBER)));
    }

    @Test
    void theMemberIsAskedOnceAfterThreeQuietDays() {
        assertEquals(Action.NONE, next(71, RULES, true, at(0.1, Who.MEMBER), at(1, Who.STAFF)));
        assertEquals(Action.ASK_MEMBER, next(74, RULES, true, at(0.1, Who.MEMBER), at(1, Who.STAFF)));
        assertEquals(Action.NONE, next(500, RULES, true,
                at(0.1, Who.MEMBER), at(1, Who.STAFF), at(74, Who.MEMBER_REMINDER)));
    }

    @Test
    void autoCloseOnlyWhenSwitchedOn() {
        Rules closes = new Rules(6, 72, 48);
        Entry[] log = {at(0.1, Who.MEMBER), at(1, Who.STAFF), at(74, Who.MEMBER_REMINDER)};
        assertEquals(Action.NONE, next(121, closes, true, log));
        assertEquals(Action.CLOSE, next(122, closes, true, log));
        assertEquals(Action.NONE, next(122, RULES, true, log));
    }

    @Test
    void staffAreToldOnceWhenTheMemberHasLeft() {
        assertEquals(Action.TELL_STAFF_MEMBER_LEFT, next(2, RULES, false, at(0.1, Who.MEMBER), at(1, Who.STAFF)));
        assertEquals(Action.NONE, next(500, RULES, false,
                at(0.1, Who.MEMBER), at(1, Who.STAFF), at(2, Who.LEFT_NOTICE)));
    }

    @Test
    void zeroSwitchesAReminderOff() {
        Rules off = new Rules(0, 0, 0);
        assertEquals(Action.NONE, next(500, off, true, at(0.1, Who.MEMBER)));
        assertEquals(Action.NONE, next(500, off, true, at(0.1, Who.MEMBER), at(1, Who.STAFF)));
    }
}
