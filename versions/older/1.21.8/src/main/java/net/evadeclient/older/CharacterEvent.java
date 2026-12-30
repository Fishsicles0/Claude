package net.evadeclient.older;

/** A typed character as 1.21.9 and newer pass it on (older versions type one UTF-16 unit at a time). */
public record CharacterEvent(int codepoint, int modifiers) {
    public String codepointAsString() { return Character.toString(codepoint); }
    public boolean isAllowedChatCharacter() { return net.minecraft.util.StringUtil.isAllowedChatCharacter((char) codepoint); }
}
