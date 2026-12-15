/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.List;

import javax.swing.JButton;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import tuatha.de.danaan.mpv.Mpv;

/** Chapter transport buttons follow the chapter list of the loaded file. */
class VideoControlsTest {

    @Test
    void chapterButtonsAreHiddenWithoutChapters() throws Exception {
        ControlHolder holder = new ControlHolder();
        try {
            SwingUtilities.invokeAndWait(() -> {
                holder.controls.chapters(List.of(), 120);
                holder.readButtons();
            });
            assertFalse(holder.prevVisible, "no chapters should hide the previous-chapter button");
            assertFalse(holder.nextVisible, "no chapters should hide the next-chapter button");
        } finally {
            holder.dispose();
        }
    }

    @Test
    void chapterButtonsAppearWhenChaptersExist() throws Exception {
        ControlHolder holder = new ControlHolder();
        try {
            SwingUtilities.invokeAndWait(() -> {
                holder.controls.chapters(List.of(new Mpv.Chapter(10, "OP"), new Mpv.Chapter(90, "ED")), 120);
                holder.readButtons();
            });
            assertTrue(holder.prevVisible, "chapters should show the previous-chapter button");
            assertTrue(holder.nextVisible, "chapters should show the next-chapter button");
        } finally {
            holder.dispose();
        }
    }

    @Test
    void resetHidesChapterButtons() throws Exception {
        ControlHolder holder = new ControlHolder();
        try {
            SwingUtilities.invokeAndWait(() -> {
                holder.controls.chapters(List.of(new Mpv.Chapter(10, "OP")), 120);
                holder.controls.reset();
                holder.readButtons();
            });
            assertFalse(holder.prevVisible, "reset should hide the previous-chapter button");
            assertFalse(holder.nextVisible, "reset should hide the next-chapter button");
        } finally {
            holder.dispose();
        }
    }

    /** Builds the strip on the EDT and exposes its private chapter buttons through reflection. */
    private static final class ControlHolder {

        VideoControls controls;

        boolean prevVisible;

        boolean nextVisible;

        ControlHolder() throws Exception {
            SwingUtilities.invokeAndWait(() -> controls = new VideoControls(new NoActions()));
        }

        void readButtons() {
            prevVisible = button("prevChapter").isVisible();
            nextVisible = button("nextChapter").isVisible();
        }

        private JButton button(String name) {
            try {
                Field field = VideoControls.class.getDeclaredField(name);
                field.setAccessible(true);
                return (JButton) field.get(controls);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }

        void dispose() {
            // The strip only holds lightweight components; nothing to release beyond hiding it.
            SwingUtilities.invokeLater(() -> controls.setVisible(false));
        }
    }

    /** All gestures are ignored; the tests only exercise drawing state. */
    private static class NoActions implements VideoControls.Actions {

        @Override
        public void togglePlayback() {
        }

        @Override
        public void moveSection(int delta) {
        }

        @Override
        public void jump(double seconds) {
        }

        @Override
        public void jumpChapter(int delta) {
        }

        @Override
        public void seekPreview(double fraction) {
        }

        @Override
        public void seekCommit(double fraction) {
        }

        @Override
        public void seekPreviewImage(long seconds) {
        }

        @Override
        public void controlsHover(boolean hovering) {
        }

        @Override
        public void volumeChanged(int level) {
        }

        @Override
        public void toggleMute() {
        }

        @Override
        public void toggleSubtitle() {
        }

        @Override
        public void switchDisplay() {
        }

        @Override
        public void speedChanged(double value) {
        }

        @Override
        public void loopChanged(boolean enabled) {
        }
    }
}
