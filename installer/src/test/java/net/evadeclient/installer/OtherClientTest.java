package net.evadeclient.installer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OtherClientTest {
    @Test void lunarGameIsNamed() {
        assertEquals("Lunar Client", ProfileCheck.otherClientName(
                "C:\\Users\\p\\.lunarclient\\jre\\abc\\bin\\javaw.exe --add-modules jdk.naming.dns -cp lunar.jar com.moonsworth.lunar.genesis.Genesis --gameDir C:\\Users\\p\\AppData\\Roaming\\.minecraft"));
        assertEquals("Lunar Client", ProfileCheck.otherClientName("C:\\Users\\p\\AppData\\Local\\Programs\\Lunar Client\\Lunar Client.exe"));
        assertEquals("Badlion Client", ProfileCheck.otherClientName("C:\\Program Files\\Badlion Client\\Badlion Client.exe"));
    }

    @Test void evadeAndVanillaAreNot() {
        assertNull(ProfileCheck.otherClientName("C:\\Users\\p\\AppData\\Roaming\\.minecraft\\runtime\\java-runtime-delta\\bin\\javaw.exe -cp x net.fabricmc.loader.impl.launch.knot.KnotClient --gameDir C:\\Users\\p\\AppData\\Roaming\\.minecraft\\evade"));
        assertNull(ProfileCheck.otherClientName("C:\\Program Files (x86)\\Minecraft Launcher\\MinecraftLauncher.exe"));
    }
}
