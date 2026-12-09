package net.evadeclient.installer;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Evade's attach-off launch flag goes on every profile, and options that load cheats into the game come off. */
class GuardFlagTest {
    @Test
    void newProfileGetsTheFlag() {
        assertTrue(InstallerCore.javaArgs(null, 4).endsWith(InstallerCore.GUARD_FLAG));
    }

    @Test
    void existingProfileGetsTheFlagOnceAndLosesAgents() {
        String a = InstallerCore.javaArgs("-Xmx2G -javaagent:C:\\x\\cheat.jar -XX:+UseG1GC -XX:-DisableAttachMechanism"
                + " -agentpath:C:\\x\\inj.dll -Xbootclasspath/a:x.jar -XX:+EnableDynamicAgentLoading -Djdk.attach.allowAttachSelf=true", 6);
        assertTrue(a.contains("-Xmx6G"));
        assertTrue(a.contains("-XX:+UseG1GC"));
        assertFalse(a.toLowerCase().contains("agent"), a);
        assertFalse(a.contains("bootclasspath"), a);
        assertFalse(a.contains("-XX:-DisableAttachMechanism"), a);
        assertEquals(1, a.split(java.util.regex.Pattern.quote(InstallerCore.GUARD_FLAG), -1).length - 1);
        assertEquals(a, InstallerCore.withGuardFlag(a), "running it twice changes nothing");
    }

    @Test
    void instanceExtraArgsCantAddAnAgent() {
        List<String> notes = new ArrayList<>();
        assertEquals("-Dfoo=1", InstanceExtras.cleanArgs("-javaagent:cheat.jar -Dfoo=1 -XX:+DisableAttachMechanism", notes));
        assertEquals(1, notes.size());
    }
}
