package com.evadenetwork.discord;

import java.util.List;

/** Decides when an open ticket needs a nudge. No Discord calls in here, so it can be tested on its own. */
final class TicketReminders {
    enum Who { MEMBER, STAFF, STAFF_REMINDER, MEMBER_REMINDER, LEFT_NOTICE }

    enum Action { NONE, REMIND_STAFF, ASK_MEMBER, CLOSE, TELL_STAFF_MEMBER_LEFT }

    /** One message in the ticket, oldest first. Other bot messages are left out. */
    record Entry(long time, Who who) {
    }

    /** Hours to wait; 0 switches that step off. */
    record Rules(double staffHours, double memberHours, double closeHours) {
    }

    private TicketReminders() {
    }

    static Action next(long now, long opened, boolean memberHere, List<Entry> log, Rules rules) {
        if (!memberHere) {
            return log.stream().anyMatch(e -> e.who() == Who.LEFT_NOTICE) ? Action.NONE : Action.TELL_STAFF_MEMBER_LEFT;
        }
        int answered = -1;
        for (int i = 0; i < log.size(); i++) if (log.get(i).who() == Who.STAFF) answered = i;
        List<Entry> since = log.subList(answered + 1, log.size());
        Entry question = first(since, Who.MEMBER);
        if (question != null || answered < 0) {   // the member is waiting for staff
            long from = question != null ? question.time() : opened;
            return first(since, Who.STAFF_REMINDER) == null && waited(now, from, rules.staffHours())
                    ? Action.REMIND_STAFF : Action.NONE;
        }
        Entry asked = first(since, Who.MEMBER_REMINDER);
        if (asked == null) return waited(now, log.get(answered).time(), rules.memberHours()) ? Action.ASK_MEMBER : Action.NONE;
        return waited(now, asked.time(), rules.closeHours()) ? Action.CLOSE : Action.NONE;
    }

    private static Entry first(List<Entry> log, Who who) {
        return log.stream().filter(e -> e.who() == who).findFirst().orElse(null);
    }

    private static boolean waited(long now, long from, double hours) {
        return hours > 0 && now - from >= hours * 3_600_000;
    }
}
