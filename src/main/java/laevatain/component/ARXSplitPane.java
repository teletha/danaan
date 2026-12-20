/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.component;

import java.awt.Component;
import java.awt.Graphics;

import javax.swing.JSplitPane;
import javax.swing.plaf.basic.BasicSplitPaneDivider;

import com.formdev.flatlaf.ui.FlatSplitPaneUI;

import laevatain.api.ComponentHelper;
import laevatain.util.InspectorSupport;

/**
 * A {@link JSplitPane} with the fluent ARX helper API. Drop-in like the other ARX wrappers: callers
 * set the divider and border through the helpers instead of scattered setters.
 */
public class ARXSplitPane extends JSplitPane implements ComponentHelper<ARXSplitPane> {

    private boolean lineDivider;

    public ARXSplitPane(int orientation) {
        super(orientation);
        InspectorSupport.register(this);
    }

    public ARXSplitPane(int orientation, Component left, Component right) {
        super(orientation, left, right);
        InspectorSupport.register(this);
    }

    /** Paints an ARXDivider hairline while keeping the full divider available for dragging. */
    public ARXSplitPane lineDivider() {
        if (!lineDivider) {
            lineDivider = true;
            updateUI();
        }
        return this;
    }

    public ARXSplitPane dividerSize(int pixels) {
        setDividerSize(pixels);
        return this;
    }

    public ARXSplitPane dividerLocation(int pixels) {
        setDividerLocation(pixels);
        return this;
    }

    public ARXSplitPane resizeWeight(double weight) {
        setResizeWeight(weight);
        return this;
    }

    public ARXSplitPane continuousLayout(boolean continuous) {
        setContinuousLayout(continuous);
        return this;
    }

    @Override
    public void updateUI() {
        super.updateUI();
        if (lineDivider && getUI() instanceof FlatSplitPaneUI) {
            setUI(new LineDividerUI());
        }
    }

    private static final class LineDividerUI extends FlatSplitPaneUI {

        @Override
        public BasicSplitPaneDivider createDefaultDivider() {
            return new FlatSplitPaneDivider(this) {
                @Override
                protected void paintStyle(Graphics graphics, int x, int y, int width, int height) {
                    // Leave centered one-touch controls clear, as in FlatLaf's original divider.
                    if (!isOneTouchButtonsCentered() && width > 0 && height > 0) {
                        // Place the line flush with the second pane so its horizontal rules can meet it.
                        if (getOrientation() == HORIZONTAL_SPLIT) {
                            ARXDivider.paintLine(graphics, true, x + width - 1, y, 1, height);
                        } else {
                            ARXDivider.paintLine(graphics, false, x, y + height - 1, width, 1);
                        }
                    }
                }
            };
        }
    }
}
