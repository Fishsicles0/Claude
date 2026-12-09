package net.evadeclient.clips.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** "pause recording" / "resume recording" voice commands, and they don't fire on talk around them. */
class VoicePauseTest {
    private static String said(String... words) {
        StringBuilder sb = new StringBuilder("{\"result\":[");
        double t = 0;
        for (int i = 0; i < words.length; i++) {
            if (i > 0) sb.append(',');
            sb.append("{\"word\":\"").append(words[i]).append("\",\"conf\":0.95,\"start\":").append(t).append(",\"end\":").append(t + 0.4).append('}');
            t += 0.5;
        }
        return sb.append("]}").toString();
    }

    @Test
    void pauseAndResumeAreHeard() {
        assertEquals(VoiceCommands.Command.RECORD_PAUSE, VoiceCommands.parse(said("pause", "recording")));
        assertEquals(VoiceCommands.Command.RECORD_RESUME, VoiceCommands.parse(said("resume", "recording")));
        assertEquals(VoiceCommands.Command.RECORD_STOP, VoiceCommands.parse(said("stop", "recording")));
    }

    @Test
    void notOnALoneWordOrInConversation() {
        assertNull(VoiceCommands.parse(said("pause")));
        assertNull(VoiceCommands.parse(said("resume")));
        assertNull(VoiceCommands.parse(said("pause", "recording", "later")));
        assertNull(VoiceCommands.parse(said("clip", "recording")));
    }
}
