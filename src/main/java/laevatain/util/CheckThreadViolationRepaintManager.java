/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.util;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.swing.JComponent;
import javax.swing.RepaintManager;
import javax.swing.SwingUtilities;

/**
 * The {@link RepaintManager} used by every run: it reports components invalidated or dirtied from a
 * thread other than the event dispatch thread. Swing tolerates such calls often enough to hide the
 * bug until a repaint race corrupts the view, so the offending stack is printed the first time each
 * call site is seen. Logging rather than throwing keeps an existing violation from stopping the
 * application.
 * <p>
 * Start with {@code -Ddev.checkEdt.strict=true} to make the first violation fail fast instead, which
 * is convenient while fixing them. The check itself is always active and costs only a thread test on
 * the event dispatch thread.
 * </p>
 */
public final class CheckThreadViolationRepaintManager extends RepaintManager {

    /** Whether a violation should throw instead of being logged once. */
    private static final boolean STRICT = Boolean.getBoolean("dev.checkEdt.strict");

    /** Distinct offending call sites already reported, so a background loop cannot flood stderr. */
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    @Override
    public synchronized void addInvalidComponent(JComponent component) {
        checkThread();
        super.addInvalidComponent(component);
    }

    @Override
    public void addDirtyRegion(JComponent component, int x, int y, int width, int height) {
        checkThread();
        super.addDirtyRegion(component, x, y, width, height);
    }

    private static void checkThread() {
        if (SwingUtilities.isEventDispatchThread()) {
            return;
        }
        String thread = Thread.currentThread().getName();
        Throwable violation = new Throwable("Swing EDT violation on thread: " + thread);
        if (STRICT) {
            throw new IllegalStateException(violation.getMessage(), violation);
        }
        if (REPORTED.add(signature(violation, thread))) {
            System.err.println("=== " + violation.getMessage() + " ===");
            violation.printStackTrace();
            System.err.println("=== end of EDT violation ===");
        }
    }

    /** A key for the call site, including the thread so two producers are reported separately. */
    private static String signature(Throwable violation, String thread) {
        StringBuilder signature = new StringBuilder(thread).append('\n');
        StackTraceElement[] frames = violation.getStackTrace();
        for (int index = 1; index < frames.length && index <= 8; index++) {
            signature.append(frames[index]).append('\n');
        }
        return signature.toString();
    }
}
