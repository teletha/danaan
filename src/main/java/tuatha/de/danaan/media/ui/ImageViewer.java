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

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOError;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;

import imagify.ImageFormat;
import imagify.ImageReader;
import imagify.Imagify;
import imagify.jpeg.ffm.JpegliCodec;
import laevatain.preference.Theme;
import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.media.store.Archives;
import tuatha.de.danaan.media.store.Exif;
import tuatha.de.danaan.media.store.PhotoImporter;
import tuatha.de.danaan.util.ImageTransforms;

/**
 * The image side of {@link ViewerWindow}: decodes a photo, draws it with fit or zoom, and pans it
 * with the mouse. It knows nothing about video or window chrome.
 */
final class ImageViewer implements ViewerContent {

    /** The prepared pixels plus the original, oriented dimensions for fit and zoom geometry. */
    record Frame(BufferedImage image, int width, int height) {
    }

    record Viewport(int width, int height, double deviceScale) {
        static Viewport fullscreen(GraphicsConfiguration configuration) {
            Rectangle bounds = configuration.getBounds();
            return new Viewport(bounds.width, bounds.height, scaleOf(configuration));
        }

        private static double scaleOf(GraphicsConfiguration configuration) {
            if (configuration == null) {
                return 1;
            }
            var transform = configuration.getDefaultTransform();
            return Math.max(transform.getScaleX(), transform.getScaleY());
        }
    }

    private final Canvas canvas = new Canvas();

    private final ExecutorService originals = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "danaan-viewer-zoom");
        thread.setDaemon(true);
        return thread;
    });

    private Photo photo;

    private Frame frame;

    private BufferedImage original;

    private String errorTitle;

    private String error;

    private boolean fit = true;

    private double zoom = 1;

    private Point dragStart;

    private double panX;

    private double panY;

    private double panStartX;

    private double panStartY;

    private long frameVersion;

    private boolean awaitingPaint;

    private boolean originalRequested;

    private boolean originalLoading;

    private boolean closed;

    ImageViewer() {
        canvas.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                dragStart = event.getPoint();
                panStartX = panX;
                panStartY = panY;
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                dragStart = null;
            }
        });
        canvas.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseDragged(MouseEvent event) {
                if (dragStart != null && !fit) {
                    panX = panStartX + event.getX() - dragStart.x;
                    panY = panStartY + event.getY() - dragStart.y;
                    canvas.repaint();
                }
            }
        });
        canvas.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                if (fit) {
                    panX = 0;
                    panY = 0;
                }
                requestOriginal();
                canvas.repaint();
            }
        });
    }

    @Override
    public JComponent component() {
        return canvas;
    }

    void showFrame(Photo target, Frame prepared) {
        stop();
        photo = target;
        frame = prepared;
        resetView();
        awaitingPaint = true;
        requestOriginal();
        canvas.repaint();
    }

    boolean awaitingPaint() {
        return awaitingPaint && canvas.isShowing();
    }

    void showError(String title, String detail) {
        stop();
        errorTitle = title;
        error = detail;
        awaitingPaint = true;
        canvas.repaint();
    }

    @Override
    public void stop() {
        frameVersion++;
        frame = null;
        original = null;
        originalRequested = false;
        awaitingPaint = false;
        photo = null;
        errorTitle = null;
        error = null;
    }

    @Override
    public void close() {
        closed = true;
        stop();
        originals.shutdownNow();
    }

    @Override
    public void zoomBy(double factor) {
        if (frame == null) {
            return;
        }
        double current = fit ? fitScale() : zoom;
        fit = false;
        zoom = Math.max(0.05, Math.min(8, current * factor));
        requestOriginal();
        canvas.repaint();
    }

    @Override
    public void setFit() {
        fit = true;
        zoom = fitScale();
        panX = 0;
        panY = 0;
        canvas.repaint();
    }

    private void resetView() {
        fit = true;
        zoom = 1;
        dragStart = null;
        panX = 0;
        panY = 0;
    }

    private double fitScale() {
        return frame == null ? 1 : fitScale(canvas.getWidth(), canvas.getHeight(), frame.width(), frame.height());
    }

    private static double fitScale(int viewWidth, int viewHeight, int width, int height) {
        double x = Math.max(100, viewWidth - 80) / (double) width;
        double y = Math.max(100, viewHeight - 60) / (double) height;
        return Math.min(2.5, Math.min(x, y));
    }

    /** Requests the original when zoom or a higher-DPI display outgrows the prepared frame. */
    private void requestOriginal() {
        if (!originalRequested && needsOriginal()) {
            originalRequested = true;
            loadOriginal();
        }
    }

    private boolean needsOriginal() {
        if (frame == null || canvas.getWidth() <= 0 || canvas.getHeight() <= 0) {
            return false;
        }
        double scale = Math.min(1, (fit ? fitScale() : zoom) * Viewport.scaleOf(canvas.getGraphicsConfiguration()));
        return Math.round(frame.width() * scale) > frame.image().getWidth()
                || Math.round(frame.height() * scale) > frame.image().getHeight();
    }

    private void loadOriginal() {
        if (closed || originalLoading || !originalRequested) {
            return;
        }
        originalLoading = true;
        long version = frameVersion;
        Photo target = photo;
        originals.execute(() -> {
            BufferedImage loaded = readOriginal(target);
            SwingUtilities.invokeLater(() -> {
                originalLoading = false;
                if (version == frameVersion) {
                    original = loaded;
                    canvas.repaint();
                } else {
                    loadOriginal();
                }
            });
        });
    }

    private static BufferedImage readOriginal(Photo target) {
        try {
            byte[] encoded = Archives.read(target);
            return ImageTransforms.orient(Imagify.read(encoded).toBufferedImage(), orientation(target, encoded));
        } catch (IOException | RuntimeException | IOError | LinkageError | OutOfMemoryError e) {
            // A failed zoom upgrade can leave the prepared frame in place.
            return null;
        }
    }

    static Frame prepare(Photo photo, byte[] encoded, Viewport viewport) {
        int orientation = orientation(photo, encoded);
        int[] jpegSize = PhotoImporter.jpegDimensions(encoded);
        BufferedImage decoded = null;
        if (jpegSize != null && JpegliCodec.isAvailable() && JpegliCodec.supportsScaledDecode()) {
            double scale = displayScale(jpegSize[0], jpegSize[1], orientation, viewport);
            int denominator = 8;
            while (1.0 / denominator < scale) {
                denominator /= 2;
            }
            if (denominator > 1) {
                try {
                    decoded = ImageReader.read(encoded, ImageFormat.JPEG, 1, denominator).toBufferedImage();
                } catch (IOException | RuntimeException | IOError | LinkageError ignored) {
                    // The ordinary decode also handles JPEGs the scaled reader cannot read.
                }
            }
        }
        boolean reducedDecode = decoded != null;
        if (decoded == null) {
            decoded = Imagify.read(encoded).toBufferedImage();
        }
        int width = reducedDecode ? jpegSize[0] : decoded.getWidth();
        int height = reducedDecode ? jpegSize[1] : decoded.getHeight();
        double scale = displayScale(width, height, orientation, viewport);
        if (swapsAxes(orientation)) {
            int swap = width;
            width = height;
            height = swap;
        }
        int targetWidth = Math.max(1, (int) Math.round(width * scale));
        int targetHeight = Math.max(1, (int) Math.round(height * scale));
        int prepass = (int) Math.min(Integer.MAX_VALUE, 2L * Math.max(targetWidth, targetHeight));
        BufferedImage smaller = ImageTransforms.downscale(decoded, prepass);
        BufferedImage oriented = ImageTransforms.orient(smaller, orientation);
        boolean opaque = jpegSize != null || !oriented.getColorModel().hasAlpha();
        return new Frame(forDisplay(oriented, targetWidth, targetHeight, opaque), width, height);
    }

    private static double displayScale(int width, int height, int orientation, Viewport viewport) {
        double scale = swapsAxes(orientation) ? fitScale(viewport.width(), viewport.height(), height, width)
                : fitScale(viewport.width(), viewport.height(), width, height);
        return Math.min(1, scale * viewport.deviceScale());
    }

    private static int orientation(Photo photo, byte[] encoded) {
        return photo.catalogued() ? photo.orientation() : Exif.read(encoded).orientation();
    }

    private static boolean swapsAxes(int orientation) {
        return orientation >= 5 && orientation <= 8;
    }

    private static BufferedImage forDisplay(BufferedImage image, int width, int height, boolean opaque) {
        int type = opaque ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB_PRE;
        if (image.getType() == type && image.getWidth() == width && image.getHeight() == height) {
            return image;
        }
        BufferedImage ready = new BufferedImage(width, height, type);
        Graphics2D g = ready.createGraphics();
        try {
            g.setComposite(AlphaComposite.Src);
            // The progressive reduction already filtered a large source. Finish cheaply so the
            // workers can replenish the next screen-sized frame during continuous navigation.
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        return ready;
    }

    private final class Canvas extends JComponent {

        Canvas() {
            setBackground(ViewerWindow.VIEWER_BACKGROUND);
            setOpaque(true);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(ViewerWindow.VIEWER_BACKGROUND);
                g.fillRect(0, 0, getWidth(), getHeight());
                if (frame == null) {
                    if (errorTitle != null) {
                        paintCentered(g, errorTitle, new Color(0xC9CDD3));
                        if (error != null) {
                            paintCentered(g, error, new Color(0x777D86), 24);
                        }
                    } else if (photo == null) {
                        paintCentered(g, "写真を選択してください", Theme.FAINT);
                    }
                    return;
                }
                BufferedImage image = original != null && (!fit || needsOriginal()) ? original : frame.image();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, fit && image == frame.image()
                        ? RenderingHints.VALUE_INTERPOLATION_BILINEAR : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                double scale = fit ? fitScale() : zoom;
                int w = Math.max(1, (int) Math.round(frame.width() * scale));
                int h = Math.max(1, (int) Math.round(frame.height() * scale));
                int x = (getWidth() - w) / 2 + (int) Math.round(panX);
                int y = (getHeight() - h) / 2 + (int) Math.round(panY);
                g.setColor(new Color(0, 0, 0, 130));
                g.fillRoundRect(x + 6, y + 10, w, h, 8, 8);
                g.drawImage(image, x, y, w, h, null);
            } finally {
                g.dispose();
                if (!isPaintingForPrint()) {
                    awaitingPaint = false;
                }
            }
        }

        private void paintCentered(Graphics2D g, String text, Color color) {
            paintCentered(g, text, color, 0);
        }

        private void paintCentered(Graphics2D g, String text, Color color, int offsetY) {
            g.setFont(Theme.font(Font.PLAIN, 13));
            g.setColor(color);
            int width = g.getFontMetrics().stringWidth(text);
            g.drawString(text, (getWidth() - width) / 2, getHeight() / 2 + offsetY);
        }
    }
}
