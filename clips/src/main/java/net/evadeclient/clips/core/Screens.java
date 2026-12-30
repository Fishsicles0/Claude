package net.evadeclient.clips.core;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Pointer;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * The screens Desktop Duplication can record, numbered the way ffmpeg's ddagrab numbers them: the outputs of the first
 * graphics card in DXGI's order, with their areas in physical pixels. Java's own list can be in another order (the main
 * screen isn't always first) and its positions are off when screens use different scaling, which recorded the wrong one.
 */
final class Screens {
    private Screens() {}

    private static final String IID_IDXGIFactory1 = "770aae78-f26f-4dba-a829-253c83d1b387";
    // vtable slots (dxgi.h): IDXGIFactory::EnumAdapters, IDXGIAdapter::EnumOutputs, IDXGIOutput::GetDesc
    private static final int RELEASE = 2, ENUM_ADAPTERS = 7, ENUM_OUTPUTS = 7, GET_DESC = 7;

    private static volatile boolean broken;

    /** Their areas, by ddagrab's output number; empty when Windows couldn't say (the caller then goes by Java's list). */
    static List<Rectangle> duplicable() {
        if (!Ffmpeg.WINDOWS || broken) return List.of();
        try {
            return read();
        } catch (Throwable t) {
            broken = true;
            System.err.println("[clips] couldn't ask Windows for its screens, going by Java's list: " + t);
            return List.of();
        }
    }

    private static List<Rectangle> read() {
        List<Rectangle> out = new ArrayList<>();
        Memory iid = new Memory(16), ref = new Memory(8);
        iid.write(0, WasapiLoopback.guidBytes(IID_IDXGIFactory1), 0, 16);
        ref.clear();
        if (Function.getFunction("dxgi", "CreateDXGIFactory1", Function.ALT_CONVENTION).invokeInt(new Object[]{iid, ref}) < 0) return out;
        Pointer factory = ref.getPointer(0), adapter = null;
        try {
            ref.clear();
            if (WasapiLoopback.call(factory, ENUM_ADAPTERS, 0, ref) < 0) return out;
            adapter = ref.getPointer(0);
            Memory desc = new Memory(128); // DXGI_OUTPUT_DESC: name (32 wide characters), area, attached, rotation, monitor
            for (int i = 0; i < 16; i++) {
                ref.clear();
                if (WasapiLoopback.call(adapter, ENUM_OUTPUTS, i, ref) < 0) break; // no more
                Pointer output = ref.getPointer(0);
                try {
                    desc.clear();
                    // a screen it can't describe still takes up its number
                    if (WasapiLoopback.call(output, GET_DESC, desc) < 0) { out.add(new Rectangle()); continue; }
                    int l = desc.getInt(64), t = desc.getInt(68), r = desc.getInt(72), b = desc.getInt(76);
                    out.add(new Rectangle(l, t, r - l, b - t));
                } finally {
                    WasapiLoopback.call(output, RELEASE);
                }
            }
        } finally {
            if (adapter != null) WasapiLoopback.call(adapter, RELEASE);
            WasapiLoopback.call(factory, RELEASE);
        }
        return out;
    }
}
