package net.evadeclient.clips.core;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Pointer;
import com.sun.jna.win32.StdCallLibrary;

/**
 * The open windows, asked from Windows directly. Starting PowerShell for this took one to three seconds each time
 * capture (re)started, seconds missing from the replay; this takes a few milliseconds.
 */
final class WindowList {
    private WindowList() {}

    /** Called by EnumWindows for every top-level window; true keeps going. */
    public interface EnumProc extends StdCallLibrary.StdCallCallback { boolean callback(Pointer window, Pointer data); }

    /** A line per titled, visible main window: "pid TAB program TAB left,top,right,bottom TAB title" (screen pixels). */
    static String read() {
        Function enumWindows = user32("EnumWindows"), visible = user32("IsWindowVisible"), related = user32("GetWindow"),
                text = user32("GetWindowTextW"), pidOf = user32("GetWindowThreadProcessId"), rectOf = user32("GetWindowRect");
        Function dwm = Function.getFunction("dwmapi", "DwmGetWindowAttribute", Function.ALT_CONVENTION);
        StringBuilder out = new StringBuilder();
        Memory title = new Memory(512 * 2L), pid = new Memory(4), rect = new Memory(16);
        EnumProc each = (w, data) -> {
            try {
                if (visible.invokeInt(new Object[]{w}) == 0) return true;
                if (related.invoke(Pointer.class, new Object[]{w, 4 /* GW_OWNER */}) != null) return true; // a dialog
                if (text.invokeInt(new Object[]{w, title, 512}) <= 0) return true;
                pid.setInt(0, 0);
                pidOf.invokeInt(new Object[]{w, pid});
                long id = pid.getInt(0) & 0xFFFFFFFFL;
                rect.clear();
                // DWMWA_EXTENDED_FRAME_BOUNDS: what's seen of the window, without its invisible resize border
                if (dwm.invokeInt(new Object[]{w, 9, rect, 16}) != 0) rectOf.invokeInt(new Object[]{w, rect});
                String path = ProcessHandle.of(id).flatMap(p -> p.info().command()).orElse("");
                out.append(id).append('\t').append(path).append('\t')
                        .append(rect.getInt(0)).append(',').append(rect.getInt(4)).append(',').append(rect.getInt(8)).append(',').append(rect.getInt(12))
                        .append('\t').append(title.getWideString(0).replaceAll("[\t\r\n]", " ")).append('\n');
            } catch (RuntimeException ignored) { } // that window just closed
            return true;
        };
        enumWindows.invokeInt(new Object[]{each, Pointer.NULL});
        return out.toString();
    }

    private static Function user32(String name) { return Function.getFunction("user32", name, Function.ALT_CONVENTION); }
}
