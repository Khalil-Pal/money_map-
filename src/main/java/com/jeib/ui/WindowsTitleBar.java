package com.jeib.ui;

import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

/** Applies Jeib's theme to the native Windows frame using the Desktop Window Manager. */
public final class WindowsTitleBar {

    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;
    private static final int DWMWA_BORDER_COLOR = 34;
    private static final int DWMWA_CAPTION_COLOR = 35;
    private static final int DWMWA_TEXT_COLOR = 36;

    private WindowsTitleBar() { }

    public static void applyTo(Scene scene, Theme theme) {
        if (!(scene.getWindow() instanceof Stage stage) || !stage.isShowing() || !Platform.isWindows()) {
            return;
        }

        var root = scene.getRoot();
        if (!(root.lookup(".topbar") instanceof Region topBar) ||
                !(root.lookup(".brand-name") instanceof Label brand)) {
            return;
        }

        try {
            HWND window = findOwnWindow(stage.getTitle());
            if (window == null) {
                return;
            }
            set(window, DWMWA_USE_IMMERSIVE_DARK_MODE, theme == Theme.DARK ? 1 : 0);

            // Windows 11 can also use the exact CSS colors. Older builds ignore these attributes.
            root.applyCss();
            if (topBar.getBackground() != null && !topBar.getBackground().getFills().isEmpty() &&
                    topBar.getBackground().getFills().getFirst().getFill() instanceof Color caption) {
                set(window, DWMWA_CAPTION_COLOR, colorRef(caption));
            }
            if (brand.getTextFill() instanceof Color text) {
                set(window, DWMWA_TEXT_COLOR, colorRef(text));
            }
            if (topBar.getBorder() != null && !topBar.getBorder().getStrokes().isEmpty() &&
                    topBar.getBorder().getStrokes().getFirst().getBottomStroke() instanceof Color border) {
                set(window, DWMWA_BORDER_COLOR, colorRef(border));
            }
        } catch (LinkageError error) {
            System.getLogger(WindowsTitleBar.class.getName()).log(System.Logger.Level.DEBUG,
                    "Windows title bar integration is unavailable", error);
        }
    }

    private static HWND findOwnWindow(String title) {
        long processId = ProcessHandle.current().pid();
        IntByReference owner = new IntByReference();
        HWND candidate = null;
        while ((candidate = User32.INSTANCE.FindWindowEx(null, candidate, null, title)) != null) {
            User32.INSTANCE.GetWindowThreadProcessId(candidate, owner);
            if (Integer.toUnsignedLong(owner.getValue()) == processId) {
                return candidate;
            }
        }
        return null;
    }

    private static int colorRef(Color color) {
        int red = (int) Math.round(color.getRed() * 255);
        int green = (int) Math.round(color.getGreen() * 255);
        int blue = (int) Math.round(color.getBlue() * 255);
        return red | (green << 8) | (blue << 16);
    }

    private static void set(HWND window, int attribute, int value) {
        DwmApi.INSTANCE.DwmSetWindowAttribute(window, attribute, new IntByReference(value), Integer.BYTES);
    }

    private interface DwmApi extends StdCallLibrary {
        DwmApi INSTANCE = Native.load("dwmapi", DwmApi.class);

        int DwmSetWindowAttribute(HWND window, int attribute, IntByReference value, int size);
    }
}
