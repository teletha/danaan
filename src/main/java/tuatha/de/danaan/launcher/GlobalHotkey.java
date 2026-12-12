/*
 * Copyright (C) 2026 The DANAAN Development Team
 * Copyright (C) 2026 The DIANA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.launcher;

import static com.sun.jna.platform.win32.WinUser.MOD_NOREPEAT;
import static com.sun.jna.platform.win32.WinUser.WM_HOTKEY;
import static com.sun.jna.platform.win32.WinUser.WM_QUIT;

import java.util.Objects;
import java.util.function.Consumer;

import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.LRESULT;
import com.sun.jna.platform.win32.WinDef.WPARAM;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.platform.win32.WinUser.HHOOK;
import com.sun.jna.platform.win32.WinUser.KBDLLHOOKSTRUCT;
import com.sun.jna.platform.win32.WinUser.LowLevelKeyboardProc;
import com.sun.jna.platform.win32.WinUser.MSG;

/** Owns the Windows registration and message queue on the same thread. */
final class GlobalHotkey implements AutoCloseable {

    private static final int ID = 1;

    private static final int REBIND = 0x8001; // WM_APP + 1

    private static final int IME_TRIGGER = 0x8002;

    private record Binding(int modifiers, int key) {
    }

    private final Runnable triggered;

    private final Consumer<Boolean> available;

    private volatile Binding requested;

    private int threadId;

    private volatile boolean closed;

    private final LowLevelKeyboardProc imeCallback = this::onImeKey;

    private int consumedKey;

    GlobalHotkey(Runnable triggered, Consumer<Boolean> available) {
        this.triggered = triggered;
        this.available = available;
        Thread thread = new Thread(this::run, "danaan-launcher-hotkey");
        thread.setDaemon(true);
        thread.start();
    }

    synchronized void bind(boolean enabled, int modifiers, int key) {
        Binding next = enabled ? new Binding(modifiers, key) : null;
        if (Objects.equals(next, requested)) {
            return;
        }
        requested = next;
        if (threadId != 0 && !closed) {
            User32.INSTANCE.PostThreadMessage(threadId, REBIND, null, null);
        }
    }

    private void run() {
        try {
            User32 user = User32.INSTANCE;
            MSG message = new MSG();
            synchronized (this) {
                if (closed) {
                    return;
                }
                user.PeekMessage(message, null, 0, 0, 0); // Create the queue before publishing its id.
                threadId = Kernel32.INSTANCE.GetCurrentThreadId();
            }
            Binding attempted = null;
            boolean registered = false;
            HHOOK imeHook = null;
            try {
                while (!closed) {
                    Binding next = requested;
                    if (!Objects.equals(next, attempted)) {
                        if (registered) {
                            user.UnregisterHotKey(null, ID);
                        }
                        if (imeHook != null) {
                            user.UnhookWindowsHookEx(imeHook);
                            imeHook = null;
                            consumedKey = 0;
                        }
                        attempted = next;
                        registered = next != null && user.RegisterHotKey(null, ID, next.modifiers() | MOD_NOREPEAT, next.key());
                        if (next != null && !registered && isImeKey(next.key())) {
                            // The IME can reserve Convert/Non-convert before Danaan starts. Diana
                            // handled those keys with a low-level hook rather than a registration.
                            imeHook = user.SetWindowsHookEx(WinUser.WH_KEYBOARD_LL, imeCallback,
                                    Kernel32.INSTANCE.GetModuleHandle(null), 0);
                        }
                        available.accept(next == null || registered || imeHook != null);
                    }
                    int result = user.GetMessage(message, null, 0, 0);
                    if (result <= 0) {
                        if (result < 0 && !closed) {
                            available.accept(false);
                        }
                        break;
                    }
                    boolean hotkey = message.message == WM_HOTKEY && registered && message.wParam.intValue() == ID;
                    boolean imeKey = message.message == IME_TRIGGER && imeHook != null && message.wParam.intValue() == attempted.key();
                    if ((hotkey || imeKey) && attempted.equals(requested) && !closed) {
                        triggered.run();
                    }
                }
            } finally {
                if (registered) {
                    user.UnregisterHotKey(null, ID);
                }
                if (imeHook != null) {
                    user.UnhookWindowsHookEx(imeHook);
                }
            }
        } catch (RuntimeException | LinkageError e) {
            System.err.println("Launcher shortcut: " + e.getMessage());
            available.accept(false);
        } finally {
            synchronized (this) {
                threadId = 0;
            }
        }
    }

    private LRESULT onImeKey(int code, WPARAM event, KBDLLHOOKSTRUCT key) {
        User32 user = User32.INSTANCE;
        Binding binding = requested;
        if (code >= 0 && !closed) {
            int message = event.intValue();
            boolean down = message == WinUser.WM_KEYDOWN || message == WinUser.WM_SYSKEYDOWN;
            boolean up = message == WinUser.WM_KEYUP || message == WinUser.WM_SYSKEYUP;
            if (consumedKey != 0 && key.vkCode == consumedKey) {
                if (up) {
                    consumedKey = 0;
                }
                return new LRESULT(1); // Suppress key repeat and the matching release.
            }
            if (down && binding != null && key.vkCode == binding.key() && isImeKey(binding.key())
                    && modifierPressed(user, binding.modifiers())
                    && user.PostThreadMessage(threadId, IME_TRIGGER, new WPARAM(binding.key()), null) != 0) {
                consumedKey = key.vkCode;
                return new LRESULT(1);
            }
        }
        return user.CallNextHookEx(null, code, event, new LPARAM(Pointer.nativeValue(key.getPointer())));
    }

    private static boolean isImeKey(int key) {
        return key == 0x1C || key == 0x1D; // VK_CONVERT / VK_NONCONVERT
    }

    private static boolean modifierPressed(User32 user, int modifiers) {
        int key = switch (modifiers) {
            case WinUser.MOD_SHIFT -> WinUser.VK_SHIFT;
            case WinUser.MOD_CONTROL -> WinUser.VK_CONTROL;
            case WinUser.MOD_ALT -> WinUser.VK_MENU;
            default -> 0;
        };
        return key == 0 || user.GetAsyncKeyState(key) < 0;
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (threadId != 0) {
            User32.INSTANCE.PostThreadMessage(threadId, WM_QUIT, null, null);
        }
    }
}
