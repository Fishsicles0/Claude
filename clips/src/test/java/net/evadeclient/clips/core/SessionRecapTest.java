package net.evadeclient.clips.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which clips the Session recap button takes, also for people who play past midnight. */
class SessionRecapTest {
    private static long at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 5, day, hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static Clip kill(long created) {
        Clip c = new Clip();
        c.id = "k" + created;
        c.file = c.id + ".mp4";
        c.kind = Clip.Kind.REPLAY;
        c.duration = 10;
        c.created = created;
        c.tags.add("kill");
        return c;
    }

    private static List<Clip> recap(long now, Clip... clips) {
        return SessionRecap.pick(List.of(clips), SessionRecap.sessionStart(List.of(clips), now));
    }

    @Test
    void aSessionThatRunsPastMidnightStaysWhole() {
        Clip a = kill(at(8, 22, 10)), b = kill(at(8, 23, 50)), c = kill(at(9, 0, 20));
        assertEquals(List.of(a, b, c), recap(at(9, 0, 40), a, b, c));
        assertEquals(List.of(a, b), recap(at(9, 0, 5), a, b), "no clip after midnight yet");
    }

    @Test
    void lastNightIsNotToday() {
        Clip night = kill(at(8, 23, 50)), noon = kill(at(9, 12, 0));
        assertEquals(List.of(noon), recap(at(9, 12, 30), night, noon));
        assertEquals(List.of(), recap(at(9, 9, 0), night), "the next morning starts empty");
    }

    @Test
    void theWholeDayCountsHoweverLongTheBreaks() {
        Clip morning = kill(at(9, 8, 0)), evening = kill(at(9, 21, 0));
        assertEquals(List.of(morning, evening), recap(at(9, 21, 5), evening, morning));
    }
}
