/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.mpv;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import kiss.I;

/**
 * A libmpv render context which draws video frames into a caller supplied memory buffer.
 * <p>
 * The software backend ({@code MPV_RENDER_API_TYPE_SW}) is used on purpose: it needs no OpenGL
 * context, so the frames can be painted by an ordinary lightweight Swing component. One context
 * belongs to one {@link Mpv} core and has to be freed before that core is destroyed.
 * </p>
 * <p>
 * {@link #render} is not thread safe. Call it from a single render thread, and stop that thread
 * before {@link #close()}. {@link #onUpdate} may be called from any thread and only wakes the
 * renderer; it never touches libmpv itself.
 * </p>
 */
final class MpvRenderContext implements AutoCloseable {

    private final MpvBindings bindings;

    private final MemorySegment context;

    /** Shared so the render thread can use the parameter blocks the creating thread allocated. */
    private final Arena arena = Arena.ofShared();

    private final MemorySegment params;

    private final MemorySegment size;

    private final MemorySegment stride;

    private final MemorySegment format;

    /** Keeps the native callback stub alive for as long as the context. */
    private final Arena callbackArena = Arena.ofShared();

    private volatile Runnable listener;

    private volatile boolean closed;

    /**
     * Creates the software render context for a libmpv core.
     *
     * @param bindings the native bindings
     * @param mpv the libmpv handle
     * @return the ready context
     */
    static MpvRenderContext create(MpvBindings bindings, MemorySegment mpv) {
        try (Arena local = Arena.ofConfined()) {
            MemorySegment result = local.allocate(ADDRESS);
            MemorySegment create = local.allocate(MpvBindings.RENDER_PARAM_SIZE * 2);
            setParam(create, 0, MpvBindings.RENDER_PARAM_API_TYPE, local.allocateFrom(MpvBindings.RENDER_API_SW));
            setParam(create, 1, 0, MemorySegment.NULL);
            int code = bindings.renderCreate(result, mpv, create);
            if (code < 0) {
                throw new Mpv.MpvException("Cannot create the mpv render context: " + bindings.error(code));
            }
            return new MpvRenderContext(bindings, result.get(ADDRESS, 0));
        } catch (Mpv.MpvException e) {
            throw e;
        } catch (Throwable e) {
            throw new Mpv.MpvException("Cannot create the mpv render context", e);
        }
    }

    private MpvRenderContext(MpvBindings bindings, MemorySegment context) {
        this.bindings = bindings;
        this.context = context;
        this.params = arena.allocate(MpvBindings.RENDER_PARAM_SIZE * 5);
        this.size = arena.allocate(JAVA_INT, 2);
        this.stride = arena.allocate(JAVA_LONG);
        this.format = arena.allocateFrom("bgr0");
        setParam(params, 0, MpvBindings.RENDER_PARAM_SW_SIZE, size);
        setParam(params, 1, MpvBindings.RENDER_PARAM_SW_FORMAT, format);
        setParam(params, 2, MpvBindings.RENDER_PARAM_SW_STRIDE, stride);
        // The surface pointer is filled in for every frame.
        setParam(params, 3, MpvBindings.RENDER_PARAM_SW_POINTER, MemorySegment.NULL);
        setParam(params, 4, 0, MemorySegment.NULL);
    }

    /**
     * Registers a listener which is invoked when libmpv has a frame to draw. The listener runs on
     * an mpv thread, so it must only wake the render thread and never call libmpv.
     *
     * @param listener the wake-up action
     */
    void onUpdate(Runnable listener) {
        this.listener = listener;
        try {
            MethodHandle update = MethodHandles.lookup().findVirtual(MpvRenderContext.class, "update",
                    MethodType.methodType(void.class, MemorySegment.class));
            MemorySegment stub = Linker.nativeLinker().upcallStub(update.bindTo(this),
                    FunctionDescriptor.ofVoid(ADDRESS), callbackArena);
            bindings.renderSetUpdateCallback(context, stub, MemorySegment.NULL);
        } catch (Throwable e) {
            throw new Mpv.MpvException("Cannot observe mpv video frames", e);
        }
    }

    /** The native update callback. Exceptions must not escape into mpv. */
    private void update(MemorySegment ignored) {
        Runnable current = listener;
        if (current == null || closed) {
            return;
        }
        try {
            current.run();
        } catch (RuntimeException e) {
            I.warn("danaan", e);
        }
    }

    /**
     * Renders the current frame into a native buffer.
     *
     * @param width the target width in pixels
     * @param height the target height in pixels
     * @param strideBytes the number of bytes between two rows; must be 64-byte aligned
     * @param buffer the first pixel of a buffer with {@code strideBytes * height} bytes
     */
    void render(int width, int height, int strideBytes, MemorySegment buffer) {
        if (closed) {
            return;
        }
        size.setAtIndex(JAVA_INT, 0, width);
        size.setAtIndex(JAVA_INT, 1, height);
        stride.set(JAVA_LONG, 0, strideBytes);
        setParam(params, 3, MpvBindings.RENDER_PARAM_SW_POINTER, buffer);
        try {
            int code = bindings.render(context, params);
            if (code < 0) {
                throw new Mpv.MpvException("mpv render failed: " + bindings.error(code));
            }
        } catch (Mpv.MpvException e) {
            throw e;
        } catch (Throwable e) {
            throw new Mpv.MpvException("mpv render failed", e);
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        listener = null;
        try {
            bindings.renderSetUpdateCallback(context, MemorySegment.NULL, MemorySegment.NULL);
            bindings.renderFree(context);
        } catch (Throwable e) {
            I.warn("danaan", e);
        } finally {
            callbackArena.close();
            arena.close();
        }
    }

    private static void setParam(MemorySegment params, int index, int type, MemorySegment data) {
        MemorySegment param = params.asSlice(index * MpvBindings.RENDER_PARAM_SIZE, MpvBindings.RENDER_PARAM_SIZE);
        param.set(JAVA_INT, MpvBindings.RENDER_PARAM_TYPE, type);
        param.set(ADDRESS, MpvBindings.RENDER_PARAM_DATA, data);
    }
}
