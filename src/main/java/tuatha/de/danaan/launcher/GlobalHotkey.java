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

    private static final int ID_A = 1;

    private static final int ID_B = 2;

    private static final int REBIND = 0x8001; // WM_APP + 1

    private static final int IME_TRIGGER = 0x8002;

    record Binding(int modifiers, int key) {
    }

    private final Runnable triggered;

    private final Consumer<Boolean> available;

    private final Consumer<Binding> effectiveChanged;

    private final Binding restored;

    private volatile Binding requested;

    /** The binding actually registered right now, which may differ from the requested one. */
    private volatile Binding effective;

    private volatile boolean imeActive;

    private volatile int consumedKey;

    private int threadId;

    private volatile boolean closed;

    private final LowLevelKeyboardProc imeCallback = this::onImeKey;

    GlobalHotkey(Runnable triggered, Consumer<Boolean> available, Consumer<Binding> effectiveChanged,
            Binding requested, Binding restored) {
        this.triggered = triggered;
        this.available = available;
        this.effectiveChanged = effectiveChanged;
        this.requested = requested;
        this.restored = restored;
        Thread thread = new Thread(this::run, "danaan-launcher-hotkey");
        thread.setDaemon(true);
        thread.start();
    }

    synchronized void bind(Binding next) {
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
            HHOOK imeHook = null;
            int nativeId = 0;
            int nextId = ID_A;
            Binding processed = null;
            boolean processedOnce = false;
            try {
                if (restored != null) {
                    // Re-register the binding that was effective before the last restart. The
                    // requested binding is checked below and only replaces it when available.
                    if (user.RegisterHotKey(null, nextId, restored.modifiers() | MOD_NOREPEAT, restored.key())) {
                        nativeId = nextId;
                        nextId = nextId == ID_A ? ID_B : ID_A;
                        effective = restored;
                    } else if (isImeKey(restored.key())) {
                        HHOOK hook = user.SetWindowsHookEx(WinUser.WH_KEYBOARD_LL, imeCallback,
                                Kernel32.INSTANCE.GetModuleHandle(null), 0);
                        if (hook != null) {
                            imeHook = hook;
                            imeActive = true;
                            effective = restored;
                        }
                    }
                }
                while (!closed) {
                    Binding target = requested;
                    if (!processedOnce || !Objects.equals(target, processed)) {
                        processedOnce = true;
                        processed = target;
                        boolean ok;
                        if (target == null) {
                            // An explicit disable drops even a preserved previous binding.
                            if (nativeId != 0) {
                                user.UnregisterHotKey(null, nativeId);
                                nativeId = 0;
                            }
                            if (imeHook != null) {
                                user.UnhookWindowsHookEx(imeHook);
                                imeHook = null;
                            }
                            imeActive = false;
                            consumedKey = 0;
                            effective = null;
                            rememberEffective(null);
                            ok = true;
                        } else if (Objects.equals(target, effective)
                                && (nativeId != 0 || imeHook != null && imeActive)) {
                            ok = true;
                        } else {
                            // Reserve the new registration before dropping the previous one so a
                            // failed request keeps the working shortcut alive.
                            int candidateId = nextId;
                            boolean installedNative = user.RegisterHotKey(null, candidateId,
                                    target.modifiers() | MOD_NOREPEAT, target.key());
                            HHOOK newHook = null;
                            if (installedNative) {
                                nextId = candidateId == ID_A ? ID_B : ID_A;
                            } else if (isImeKey(target.key())) {
                                newHook = imeHook != null ? imeHook : user.SetWindowsHookEx(WinUser.WH_KEYBOARD_LL,
                                        imeCallback, Kernel32.INSTANCE.GetModuleHandle(null), 0);
                            }
                            if (installedNative || newHook != null) {
                                int installedId = installedNative ? candidateId : 0;
                                if (nativeId != 0) {
                                    user.UnregisterHotKey(null, nativeId);
                                    nativeId = 0;
                                }
                                if (imeHook != null && imeHook != newHook) {
                                    user.UnhookWindowsHookEx(imeHook);
                                    consumedKey = 0;
                                }
                                if (!installedNative) {
                                    consumedKey = 0;
                                }
                                nativeId = installedId;
                                imeHook = newHook;
                                imeActive = newHook != null;
                                effective = target;
                                rememberEffective(target);
                                ok = true;
                            } else {
                                ok = false;
                            }
                        }
                        available.accept(ok);
                    }
                    int result = user.GetMessage(message, null, 0, 0);
                    if (result <= 0) {
                        if (result < 0 && !closed) {
                            available.accept(false);
                        }
                        break;
                    }
                    boolean hotkey = message.message == WM_HOTKEY && nativeId != 0
                            && message.wParam.intValue() == nativeId;
                    boolean imeKey = message.message == IME_TRIGGER && imeActive && effective != null
                            && message.wParam.intValue() == effective.key();
                    if ((hotkey || imeKey) && effective != null && !closed) {
                        triggered.run();
                    }
                }
            } finally {
                if (nativeId != 0) {
                    user.UnregisterHotKey(null, nativeId);
                }
                if (imeHook != null) {
                    user.UnhookWindowsHookEx(imeHook);
                }
                imeActive = false;
                consumedKey = 0;
                effective = null;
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

    private void rememberEffective(Binding binding) {
        if (effectiveChanged != null) {
            effectiveChanged.accept(binding);
        }
    }

    private LRESULT onImeKey(int code, WPARAM event, KBDLLHOOKSTRUCT key) {
        User32 user = User32.INSTANCE;
        Binding binding = effective;
        if (code >= 0 && !closed && imeActive && binding != null) {
            int message = event.intValue();
            boolean down = message == WinUser.WM_KEYDOWN || message == WinUser.WM_SYSKEYDOWN;
            boolean up = message == WinUser.WM_KEYUP || message == WinUser.WM_SYSKEYUP;
            if (consumedKey != 0 && key.vkCode == consumedKey) {
                if (up) {
                    consumedKey = 0;
                }
                return new LRESULT(1); // Suppress key repeat and the matching release.
            }
            if (down && key.vkCode == binding.key() && isImeKey(binding.key())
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
