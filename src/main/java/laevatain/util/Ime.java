/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.util;

import java.awt.Component;
import java.awt.Window;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.SwingUtilities;

import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.win32.StdCallLibrary;

/**
 * Turns the Windows IME off for controls which only take keyboard navigation.
 *
 * <p>
 * {@code enableInputMethods(false)} stops AWT from handing composition to the field, while the
 * native message also clears an IME which the previous window left switched on. Both are best
 * effort: platforms without an IME simply ignore them.
 * </p>
 */
public final class Ime {

    private static final int WM_IME_CONTROL = 0x02B;

    private static final int IMC_SETOPENSTATUS = 0x006;

    private static final ExecutorService WORKER = Executors
            .newSingleThreadExecutor(runnable -> Thread.ofVirtual().name("laevatain-ime").unstarted(runnable));

    private Ime() {
    }

    /** Stops composition on the given component and clears an already-open IME window. */
    public static void disable(Component component) {
        if (component == null) {
            return;
        }
        try {
            component.enableInputMethods(false);
        } catch (RuntimeException ignored) {
            // The native reset below is still attempted.
        }
        setOpenStatus(component, 0);
    }

    /**
     * Closes the IME window without disabling input methods, so the user can reopen it explicitly
     * with an IME hotkey such as the conversion or kana key while the component keeps focus.
     */
    public static void close(Component component) {
        setOpenStatus(component, 0);
    }

    private static void setOpenStatus(Component component, int status) {
        if (component == null) {
            return;
        }
        Window window = component instanceof Window w ? w : SwingUtilities.getWindowAncestor(component);
        if (window == null || !window.isDisplayable()) {
            return;
        }
        try {
            com.sun.jna.Pointer handle = Native.getWindowPointer(window);
            if (handle == null) {
                return;
            }
            WORKER.execute(() -> reset(new HWND(handle), status));
        } catch (RuntimeException | LinkageError ignored) {
            // No native IME on this platform.
        }
    }

    private static void reset(HWND window, int status) {
        try {
            HWND ime = Imm32.INSTANCE.ImmGetDefaultIMEWnd(window);
            if (ime != null) {
                User32.INSTANCE.SendMessageTimeout(ime, WM_IME_CONTROL, new WPARAM(IMC_SETOPENSTATUS), new LPARAM(status),
                        WinUser.SMTO_BLOCK | WinUser.SMTO_ABORTIFHUNG, 200, null);
            }
        } catch (RuntimeException | LinkageError ignored) {
            // The IME window may be gone; nothing else to try.
        }
    }

    private interface Imm32 extends StdCallLibrary {
        Imm32 INSTANCE = Native.load("imm32", Imm32.class);

        HWND ImmGetDefaultIMEWnd(HWND window);
    }
}
