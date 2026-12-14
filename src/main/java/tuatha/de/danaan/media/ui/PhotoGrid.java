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

import static tuatha.de.danaan.action.DanaanActions.*;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Paint;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.MenuSelectionManager;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.TransferHandler;

import laevatain.api.ComponentHelper;
import laevatain.component.ARXContextMenu;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;
import tuatha.de.danaan.action.ActionId;
import tuatha.de.danaan.action.ActionSurface;
import tuatha.de.danaan.media.Folder;
import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.media.PhotoFilter.SortOrder;

/**
 * A virtualized, Picasa-like thumbnail grid.
 * <p>
 * Only the cells overlapping the clip rectangle are painted and only their thumbnails are
 * requested. A library with tens of thousands of photos therefore scrolls with a small, constant
 * cost.
 * </p>
 */
public final class PhotoGrid extends JComponent implements ComponentHelper<PhotoGrid>, Scrollable {
    /** How the visible photos are divided by headers. */
    public enum GroupMode {
        NONE, DATE, FOLDER
    }

    private static final int OUTER = 26;

    private static final int CELL_GAP = 2;

    private static final int CELL_PADDING = 6;

    private static final int HEADER_HEIGHT = 64;

    /** Horizontal padding, gap and chevron width of the painted sort-order select control. */
    private static final int SELECT_PADDING = 7;

    private static final int SELECT_GAP = 5;

    private static final int SELECT_CHEVRON = 6;

    private static final int TOP = 8;

    private static final DateTimeFormatter RANGE_DATE = DateTimeFormatter.ofPattern("yyyy/M/d");

    /** Badge glyphs are shared: painting hundreds of cells must not create SVG icons each frame. */
    private static final Icon FAVORITE_ICON = Icons.star(17, Theme.GOLD, true);

    private static final Icon VIDEO_ICON = Icons.play(11, Color.WHITE);

    private final ThumbnailCache cache;

    /** Reusable renderer for every piece of text painted inside the grid. */
    private final TextRenderer text = new TextRenderer();

    private List<Photo> photos = List.of();

    /** Photo id to saved playback position, used to mark videos which are only partly watched. */
    private Map<Long, Long> playbackPositions = Map.of();

    private final List<LayoutRow> rows = new ArrayList<>();

    private GroupMode grouping = GroupMode.DATE;

    private List<Folder> sections = List.of();

    /** The order applied to the whole view, and whether folders override it with their own sort. */
    private SortOrder viewOrder;

    private boolean perFolderOrder;

    private Timer scrollAnimator;

    private JScrollBar animatedScrollBar;

    private int scrollTarget;

    private long scrollPhotoId = -1;

    private int scrollStartValue;

    private long scrollStartTime;

    private int scrollDuration;

    private String stickyKey;

    /** Suppresses folder-change notifications while a resize rebuilds the virtual layout. */
    private boolean suppressStickyNotification;

    /**
     * The folder a sidebar selection is bringing into view. Until it reaches the top of the
     * viewport - or the user scrolls by hand - the sticky header must not move the sidebar away
     * from it. A folder close to the end of the library cannot always be scrolled to the top, and
     * following the sticky header there would silently select its neighbour.
     */
    private long pinnedFolder = -1;

    private JScrollPane scrollPane;

    private int thumbSize = 170;

    private int columns = 1;

    private int gridLeft = OUTER;

    private int totalHeight;

    /** The lead selection, used by the inspector and the keyboard. */
    private int selectedIndex = -1;

    private final Set<Integer> selectedIndices = new HashSet<>();

    /** Where a Shift-click range starts. */
    private int anchorIndex = -1;

    private int hoverIndex = -1;

    /** Where a left press on a thumbnail started, used to recognise a drag-out gesture. */
    private Point dragStart;

    /**
     * A thumbnail pressed inside a multi-selection; a plain click collapses the selection on
     * release, while a drag keeps all of it.
     */
    private int pendingCollapse = -1;

    /** Movement in pixels which turns a press into a drag. */
    private static final int DRAG_THRESHOLD = 4;

    /**
     * A refresh is still loading the view; the empty hint would only flash before it arrives.
     * Starts true because the first view is loaded asynchronously after the window is built.
     */
    private boolean loading = true;

    /** Whether any folder is registered, even if it has no photos yet. */
    private boolean hasFolders;

    private Consumer<Photo> onSelection = photo -> {
    };

    private Consumer<Photo> onOpen = photo -> {
    };

    private BiConsumer<Photo, Point> onContextMenu = (photo, point) -> {
    };

    private Consumer<Long> onStickyFolder = folderId -> {
    };

    /** Receives the folder whose header's tag chip was clicked. */
    private BiConsumer<Long, Point> onTagFolder = (folderId, point) -> {
    };

    /**
     * Receives a sort order chosen from a header's sort label. The folder identifier is -1 when the
     * header does not belong to one folder (the "その他" header), meaning the whole view.
     */
    private SortOrderListener onSortOrder = (folderId, order) -> {
    };

    /** Receives the folder and order picked from a header's sort label. */
    @FunctionalInterface
    public interface SortOrderListener {
        void onSortOrder(long folderId, SortOrder order);
    }

    /** Clickable areas of the tag chips painted in the current frame. */
    private final List<TagHit> tagHits = new ArrayList<>();

    private record TagHit(String folderKey, Rectangle bounds) {
    }

    /** Clickable areas of the header sort labels painted in the current frame. */
    private final List<SortHit> sortHits = new ArrayList<>();

    /** A header's sort label: the folder it belongs to (-1 for the whole view) and its order. */
    private record SortHit(long folderId, SortOrder order, Rectangle bounds) {
    }

    private Consumer<List<Photo>> onRemove = photos -> {
    };

    private Consumer<List<Photo>> onDeleteFromDisk = photos -> {
    };

    /** One visual row, either a date header or a row of cells with per-photo heights. */
    private record LayoutRow(int y, int height, int[] indices, String title, int count, String note, String groupKey, int[] cellHeights, List<String> tags, SortOrder order) {
        boolean header() {
            return indices.length == 0;
        }
    }

    /**
     * Renders text through a Swing label instead of {@code Graphics.drawString}, so text metrics,
     * antialiasing and look-and-feel properties come from the same place as the rest of the UI.
     * One instance is reused for every string in a frame; it never joins the component hierarchy,
     * so the virtualized grid still owns all layout and hit testing.
     */
    private static final class TextRenderer {
        private final JLabel label = new JLabel();

        TextRenderer() {
            label.setDoubleBuffered(false);
            label.setOpaque(false);
            label.setBorder(null);
            label.setHorizontalAlignment(SwingConstants.LEFT);
            label.setVerticalAlignment(SwingConstants.TOP);
            // File names and tags are plain text even when they happen to start with "<html>".
            label.putClientProperty("html.disable", Boolean.TRUE);
        }

        /** Draws the value so that its text baseline lands on {@code baseline}. */
        void paint(Graphics2D g, String value, Font font, Color color, int x, int baseline) {
            if (value == null || value.isEmpty()) {
                return;
            }
            label.setFont(font);
            label.setForeground(color);
            label.setText(value);
            FontMetrics metrics = g.getFontMetrics(font);
            Graphics2D textGraphics = (Graphics2D) g.create();
            try {
                textGraphics.translate(x, baseline - metrics.getAscent());
                // A label lays its text out from the top-left corner (TOP/LEFT, no insets), so the
                // extra pixels only protect glyphs with a negative side bearing from being clipped.
                label.setBounds(0, 0, metrics.stringWidth(value) + 2, metrics.getHeight() + 2);
                label.paint(textGraphics);
            } finally {
                textGraphics.dispose();
            }
        }
    }

    public PhotoGrid(ThumbnailCache cache) {
        this.cache = cache;
        opaque(true).background(Theme.SIDEBAR).focusable(true).cursor(Cursor.getDefaultCursor()).border(BorderFactory.createEmptyBorder());
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                requestFocusInWindow();
                dragStart = null;
                pendingCollapse = -1;
                SortHit sortHit = sortHitAt(event.getPoint());
                if (sortHit != null && SwingUtilities.isLeftMouseButton(event)) {
                    showSortMenu(sortHit, event.getPoint());
                    return;
                }
                TagHit hit = tagHitAt(event.getPoint());
                if (hit != null && SwingUtilities.isLeftMouseButton(event)) {
                    try {
                        onTagFolder.accept(Long.parseLong(hit.folderKey()), event.getPoint());
                    } catch (NumberFormatException ignored) {
                    }
                    return;
                }
                int top = getVisibleRect().y;
                if (grouping == GroupMode.FOLDER && stickyKey != null && event.getY() >= top && event.getY() < top + HEADER_HEIGHT) {
                    try {
                        scrollToFolder(Long.parseLong(stickyKey));
                    } catch (NumberFormatException ignored) {
                    }
                    return;
                }
                int index = indexAt(event.getPoint());
                if (index >= 0) {
                    boolean popup = SwingUtilities.isRightMouseButton(event) || event.isPopupTrigger();
                    boolean control = event.isControlDown() || event.isMetaDown();
                    // Only a left press on a thumbnail can become a drag to another application.
                    dragStart = SwingUtilities.isLeftMouseButton(event) ? event.getPoint() : null;
                    if (popup && selectedIndices.contains(index)) {
                        // Clicking a already-selected item with the right button must keep the
                        // whole selection so the context menu can act on all of it.
                    } else if (event.isShiftDown() && anchorIndex >= 0) {
                        selectRange(anchorIndex, index, control);
                    } else if (control && !popup) {
                        toggleIndex(index);
                        anchorIndex = index;
                    } else if (!popup && selectedIndices.size() > 1 && selectedIndices.contains(index)) {
                        // Keep the multi-selection so dragging one of its photos carries all of
                        // them; a plain click without a drag collapses it on release.
                        pendingCollapse = index;
                        selectedIndex = index;
                        anchorIndex = index;
                        repaint();
                    } else {
                        selectIndex(index, true);
                        anchorIndex = index;
                    }
                    if (popup) {
                        onContextMenu.accept(photos.get(index), event.getPoint());
                    }
                } else if (SwingUtilities.isLeftMouseButton(event)) {
                    clearSelection();
                }
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                dragStart = null;
                if (pendingCollapse >= 0) {
                    selectIndex(pendingCollapse, true);
                    pendingCollapse = -1;
                }
            }

            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)) {
                    int index = indexAt(event.getPoint());
                    if (index >= 0) {
                        onOpen.accept(photos.get(index));
                    }
                }
            }
        });
        addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseDragged(MouseEvent event) {
                Point start = dragStart;
                if (start == null) {
                    return;
                }
                if ((event.getModifiersEx() & InputEvent.BUTTON1_DOWN_MASK) == 0) {
                    dragStart = null;
                    return;
                }
                if (Math.abs(event.getX() - start.x) < DRAG_THRESHOLD && Math.abs(event.getY() - start.y) < DRAG_THRESHOLD) {
                    return;
                }
                // The gesture is a drag, not a click: keep any multi-selection and hand the files
                // to the desktop so another application can accept them.
                dragStart = null;
                pendingCollapse = -1;
                TransferHandler handler = getTransferHandler();
                if (handler != null) {
                    handler.exportAsDrag(PhotoGrid.this, event, TransferHandler.COPY);
                }
            }

            @Override
            public void mouseMoved(MouseEvent event) {
                if (sortHitAt(event.getPoint()) != null) {
                    setHover(-1);
                    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    return;
                }
                if (tagHitAt(event.getPoint()) != null) {
                    setHover(-1);
                    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    return;
                }
                int top = getVisibleRect().y;
                if (grouping == GroupMode.FOLDER && stickyKey != null && event.getY() >= top && event.getY() < top + HEADER_HEIGHT) {
                    setHover(-1);
                    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    return;
                }
                int index = indexAt(event.getPoint());
                if (index != hoverIndex) {
                    setHover(index);
                }
            }

            @Override
            public void mouseExited(MouseEvent event) {
                setHover(-1);
            }
        });
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                preserveStickyFolder();
            }
        });
        addMouseWheelListener(this::handleMouseWheel);
        setTransferHandler(new PhotoDragTransferHandler(this::selectedPhotos));
        installKeys();
        InspectorSupport.register(this);
    }

    /**
     * A resize changes the column count, which moves every section header. Keep the same folder at
     * the top of the viewport so the sidebar selection does not jump to a different folder.
     */
    private void preserveStickyFolder() {
        String key = stickyKey;
        LayoutRow before = key == null ? null : headerFor(key);
        int offset = before == null ? 0 : getVisibleRect().y - before.y();
        suppressStickyNotification = true;
        try {
            relayout();
        } finally {
            suppressStickyNotification = false;
        }
        if (before != null) {
            LayoutRow after = headerFor(key);
            if (after != null) {
                JScrollPane pane = scrollPane;
                if (pane == null) {
                    pane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
                }
                if (pane != null) {
                    JScrollBar bar = pane.getVerticalScrollBar();
                    int destination = Math.max(bar.getMinimum(), Math.min(bar.getMaximum() - bar.getVisibleAmount(), after.y() + offset));
                    bar.setValue(destination);
                }
            }
            stickyKey = key;
        }
    }

    @Override
    public void addNotify() {
        super.addNotify();
        installScrollListener();
    }

    private void installScrollListener() {
        JScrollPane pane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
        if (pane == null) {
            return;
        }
        if (scrollPane == pane) {
            return;
        }
        scrollPane = pane;
        // A sticky header cannot tolerate the viewport's blit optimization: old pixels, including
        // a previously drawn header, can be shifted into the wrong place for one frame.
        pane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        pane.getVerticalScrollBar().addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                // Dragging the scroll bar is the user taking over; the sidebar follows again.
                pinnedFolder = -1;
            }
        });
    }

    @Override
    protected void processMouseWheelEvent(MouseWheelEvent event) {
        handleMouseWheel(event);
        if (!event.isConsumed()) {
            super.processMouseWheelEvent(event);
        }
    }

    private void handleMouseWheel(MouseWheelEvent event) {
        if (event.isConsumed()) {
            return;
        }
        JScrollPane pane = scrollPane;
        if (pane == null) {
            pane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
        }
        if (pane == null) {
            return;
        }
        JScrollBar bar = pane.getVerticalScrollBar();
        int units = event.getUnitsToScroll();
        if (units != 0) {
            // The user is taking over the scrolling, so the sidebar follows the view again.
            pinnedFolder = -1;
            int base = scrollAnimator != null && animatedScrollBar == bar ? scrollTarget : bar.getValue();
            int target = base + units * Math.max(1, bar.getUnitIncrement());
            target = Math.max(bar.getMinimum(), Math.min(bar.getMaximum() - bar.getVisibleAmount(), target));
            animateTo(bar, target);
            event.consume();
        }
    }

    public void setOnSelection(Consumer<Photo> listener) {
        this.onSelection = listener == null ? photo -> {
        } : listener;
    }

    public void setOnOpen(Consumer<Photo> listener) {
        this.onOpen = listener == null ? photo -> {
        } : listener;
    }

    public void setOnContextMenu(BiConsumer<Photo, Point> listener) {
        this.onContextMenu = listener == null ? (photo, point) -> {
        } : listener;
    }

    public void setOnRemove(Consumer<List<Photo>> listener) {
        this.onRemove = listener == null ? photos -> {
        } : listener;
    }

    public void setOnDeleteFromDisk(Consumer<List<Photo>> listener) {
        this.onDeleteFromDisk = listener == null ? photos -> {
        } : listener;
    }

    /** Receives the folder whose header is currently sticky at the top of the viewport. */
    public void setOnStickyFolder(Consumer<Long> listener) {
        this.onStickyFolder = listener == null ? folderId -> {
        } : listener;
    }

    /** Receives the folder to open in the tag editor when its header chip is clicked. */
    public void setOnTagFolder(BiConsumer<Long, Point> listener) {
        this.onTagFolder = listener == null ? (folderId, point) -> {
        } : listener;
    }

    /**
     * Receives the folder and order chosen from a header's sort label; the folder is -1 when the
     * choice applies to the whole view.
     *
     * @param listener the listener, or null to ignore picker choices
     */
    public void setOnSortOrder(SortOrderListener listener) {
        this.onSortOrder = listener == null ? (folderId, order) -> {
        } : listener;
    }

    /**
     * Marks the view as loading. While it is, an empty grid stays blank instead of briefly showing
     * the "no photos" hint before the catalog answer arrives.
     *
     * @param value true while a refresh is in flight
     */
    public void setLoading(boolean value) {
        if (loading != value) {
            loading = value;
            repaint();
        }
    }

    /**
     * Records whether folders are registered at all. The empty hint is only meaningful before the
     * first folder has been added; a registered but still empty folder should not show it.
     *
     * @param value true when the library has at least one folder
     */
    public void setHasFolders(boolean value) {
        if (hasFolders != value) {
            hasFolders = value;
            repaint();
        }
    }

    /** Supplies the saved playback positions used to mark partly watched videos. */
    public void setPlaybackPositions(Map<Long, Long> positions) {
        this.playbackPositions = positions == null ? Map.of() : Map.copyOf(positions);
        repaint();
    }

    /**
     * Replaces the visible photos.
     *
     * @param photos the photos
     * @param grouping how to divide the photos with headers
     */
    public void setPhotos(List<Photo> photos, GroupMode grouping) {
        setPhotos(photos, grouping, List.of(), null, false);
    }

    /**
     * Replaces the visible photos.
     *
     * @param photos the photos, ordered by folder when using {@link GroupMode#FOLDER}
     * @param grouping how to divide the photos with headers
     * @param sections the folder sections in display order, including empty folders
     */
    public void setPhotos(List<Photo> photos, GroupMode grouping, List<Folder> sections) {
        setPhotos(photos, grouping, sections, null, false);
    }

    /**
     * Replaces the visible photos and records which sort order is actually applied, so each folder
     * header can show its own order.
     *
     * @param photos the photos, ordered by folder when using {@link GroupMode#FOLDER}
     * @param grouping how to divide the photos with headers
     * @param sections the folder sections in display order, including empty folders
     * @param viewOrder the order used for the whole view, shown when folders do not override it
     * @param perFolderOrder whether each folder is ordered by its own saved sort
     */
    public void setPhotos(List<Photo> photos, GroupMode grouping, List<Folder> sections, SortOrder viewOrder, boolean perFolderOrder) {
        Set<Long> selectedIds = new HashSet<>();
        for (int index : selectedIndices) {
            if (index >= 0 && index < this.photos.size()) {
                selectedIds.add(this.photos.get(index).id());
            }
        }
        long leadId = selectedPhoto() == null ? -1 : selectedPhoto().id();
        this.photos = List.copyOf(photos);
        this.grouping = grouping;
        this.sections = List.copyOf(sections);
        this.viewOrder = viewOrder;
        this.perFolderOrder = perFolderOrder;
        // Installing a view completes the load even when the host never called setLoading(false).
        loading = false;
        selectedIndices.clear();
        int restored = -1;
        int first = -1;
        for (int i = 0; i < this.photos.size(); i++) {
            long id = this.photos.get(i).id();
            if (selectedIds.contains(id)) {
                selectedIndices.add(i);
                if (first < 0) {
                    first = i;
                }
            }
            if (id == leadId) {
                restored = i;
            }
        }
        selectedIndex = selectedIndices.contains(restored) ? restored : first;
        anchorIndex = selectedIndex;
        hoverIndex = -1;
        relayoutKeepingFolder();
        if (grouping != GroupMode.FOLDER || (pinnedFolder >= 0 && headerFor(Long.toString(pinnedFolder)) == null)) {
            // Leaving the folder grouping, or the selected folder was filtered away.
            pinnedFolder = -1;
        }
        repaint();
    }

    /**
     * Sets the size of one thumbnail.
     *
     * @param size the edge in pixels, from 120 to 220
     */
    public void setThumbSize(int size) {
        int value = Math.max(120, Math.min(220, size));
        if (value == thumbSize) {
            return;
        }
        thumbSize = value;
        relayoutKeepingFolder();
        repaint();
    }

    public int thumbSize() {
        return thumbSize;
    }

    /**
     * Returns the selected photo.
     *
     * @return the selected photo, or null
     */
    public Photo selectedPhoto() {
        return selectedIndex >= 0 && selectedIndex < photos.size() ? photos.get(selectedIndex) : null;
    }

    /**
     * Returns every selected photo in display order.
     *
     * @return the selected photos, or an empty list
     */
    public List<Photo> selectedPhotos() {
        return selectedIndices.stream().sorted().map(photos::get).toList();
    }

    /**
     * Selects a photo by identity and scrolls it into view.
     *
     * @param photo a photo
     */
    public void select(Photo photo) {
        if (photo == null) {
            return;
        }
        for (int i = 0; i < photos.size(); i++) {
            if (photos.get(i).id() == photo.id()) {
                selectIndex(i, true);
                return;
            }
        }
    }

    /**
     * Selects the first photo.
     */
    public void selectFirst() {
        if (!photos.isEmpty()) {
            selectIndex(0, true);
        }
    }

    /**
     * Clears the selection.
     */
    public void clearSelection() {
        if (!selectedIndices.isEmpty()) {
            selectedIndices.clear();
            selectedIndex = -1;
            anchorIndex = -1;
            onSelection.accept(null);
            repaint();
        }
    }

    /**
     * Returns the visible photos.
     *
     * @return the photos in display order
     */
    public List<Photo> photos() {
        return photos;
    }

    private void selectIndex(int index, boolean notify) {
        if (index < 0 || index >= photos.size()) {
            return;
        }
        boolean changed = selectedIndex != index || selectedIndices.size() != 1 || !selectedIndices.contains(index);
        selectedIndices.clear();
        selectedIndices.add(index);
        selectedIndex = index;
        anchorIndex = index;
        if (changed) {
            repaint();
        }
        if (notify) {
            onSelection.accept(photos.get(index));
        }
        scrollTo(index);
    }

    /** Adds or removes one item, as a Ctrl-click does. */
    private void toggleIndex(int index) {
        if (index < 0 || index >= photos.size()) {
            return;
        }
        if (selectedIndices.remove(index)) {
            if (selectedIndex == index) {
                selectedIndex = selectedIndices.stream().sorted().mapToInt(Integer::intValue).findFirst().orElse(-1);
            }
        } else {
            selectedIndices.add(index);
            selectedIndex = index;
        }
        onSelection.accept(selectedPhoto());
        repaint(index);
        scrollTo(index);
    }

    /** Selects the span between two items, as a Shift-click does. */
    private void selectRange(int from, int to, boolean additive) {
        if (from < 0 || to < 0 || from >= photos.size() || to >= photos.size()) {
            return;
        }
        if (!additive) {
            selectedIndices.clear();
        }
        int start = Math.min(from, to);
        int end = Math.max(from, to);
        for (int i = start; i <= end; i++) {
            selectedIndices.add(i);
        }
        selectedIndex = to;
        anchorIndex = from;
        onSelection.accept(photos.get(to));
        repaint();
        scrollTo(to);
    }

    private void selectAll() {
        if (photos.isEmpty()) {
            return;
        }
        for (int i = 0; i < photos.size(); i++) {
            selectedIndices.add(i);
        }
        selectedIndex = photos.size() - 1;
        anchorIndex = 0;
        onSelection.accept(photos.get(selectedIndex));
        repaint();
    }

    private void repaint(int index) {
        Rectangle bounds = cellRect(index);
        if (bounds != null) {
            repaint(bounds);
        }
    }

    private void setHover(int index) {
        if (hoverIndex == index) {
            return;
        }
        Rectangle old = cellRect(hoverIndex);
        hoverIndex = index;
        cursor(index < 0 ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        if (old != null) {
            repaint(old);
        }
        Rectangle current = cellRect(index);
        if (current != null) {
            repaint(current);
        }
    }

    private void installKeys() {
        REGISTRY.on(this, ActionSurface.LIBRARY, WHEN_FOCUSED, this::shortcutsActive)
                .bind(ActionId.LIBRARY_LEFT, () -> keyboardAction(() -> move(-1, false)))
                .bind(ActionId.LIBRARY_RIGHT, () -> keyboardAction(() -> move(1, false)))
                .bind(ActionId.LIBRARY_UP, () -> keyboardAction(() -> move(-columns, false)))
                .bind(ActionId.LIBRARY_DOWN, () -> keyboardAction(() -> move(columns, false)))
                .bind(ActionId.LIBRARY_EXTEND_LEFT, () -> keyboardAction(() -> move(-1, true)))
                .bind(ActionId.LIBRARY_EXTEND_RIGHT, () -> keyboardAction(() -> move(1, true)))
                .bind(ActionId.LIBRARY_EXTEND_UP, () -> keyboardAction(() -> move(-columns, true)))
                .bind(ActionId.LIBRARY_EXTEND_DOWN, () -> keyboardAction(() -> move(columns, true)))
                .bind(ActionId.LIBRARY_SELECT_ALL, () -> keyboardAction(this::selectAll))
                .bind(ActionId.LIBRARY_CLEAR_SELECTION, () -> keyboardAction(this::clearSelection))
                .bind(ActionId.LIBRARY_REMOVE, () -> keyboardAction(() -> deleteSelected(false)))
                .bind(ActionId.LIBRARY_DELETE_FROM_DISK, () -> keyboardAction(() -> deleteSelected(true)))
                .bind(ActionId.LIBRARY_FIRST, () -> keyboardAction(() -> moveTo(0, false)))
                .bind(ActionId.LIBRARY_LAST, () -> keyboardAction(() -> moveTo(photos.size() - 1, false)))
                .bind(ActionId.LIBRARY_EXTEND_FIRST, () -> keyboardAction(() -> moveTo(0, true)))
                .bind(ActionId.LIBRARY_EXTEND_LAST, () -> keyboardAction(() -> moveTo(photos.size() - 1, true)))
                .bind(ActionId.LIBRARY_OPEN, () -> keyboardAction(() -> {
                    if (selectedPhoto() != null) {
                        onOpen.accept(selectedPhoto());
                    }
                }));
    }

    private void deleteSelected(boolean fromDisk) {
        List<Photo> targets = selectedPhotos();
        if (targets.isEmpty()) {
            return;
        }
        if (fromDisk) {
            if (targets.stream().anyMatch(Photo::archived)) {
                return;
            }
            onDeleteFromDisk.accept(targets);
        } else {
            onRemove.accept(targets);
        }
    }

    private void keyboardAction(Runnable action) {
        // Keyboard navigation moves the view itself, so the sidebar follows again.
        pinnedFolder = -1;
        action.run();
    }

    private boolean shortcutsActive() {
        return isShowing() && MenuSelectionManager.defaultManager().getSelectedPath().length == 0;
    }

    private void move(int delta, boolean extend) {
        int base = selectedIndex < 0 ? 0 : selectedIndex;
        moveTo(Math.max(0, Math.min(photos.size() - 1, base + delta)), extend);
    }

    private void moveTo(int index, boolean extend) {
        if (index < 0 || index >= photos.size()) {
            return;
        }
        if (extend && anchorIndex >= 0) {
            selectRange(anchorIndex, index, false);
        } else {
            selectIndex(index, true);
            anchorIndex = index;
        }
    }

    /**
     * Scrolls to the header of a folder section. Sections at most three positions away in the
     * display order animate; anything further jumps directly.
     *
     * @param folderId the folder identifier
     * @return true when the folder has a section in the current layout
     */
    public boolean scrollToFolder(long folderId) {
        JScrollPane pane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
        if (pane != null) {
            // Laying out here can reflow the whole grid - the first show, or a divider move - so
            // the target below is measured only after the rows have their final positions.
            pane.validate();
        }
        String key = Long.toString(folderId);
        int target = -1;
        int targetOrder = -1;
        int currentOrder = -1;
        int order = -1;
        for (LayoutRow row : rows) {
            if (!row.header() || row.groupKey() == null) {
                continue;
            }
            order++;
            if (key.equals(row.groupKey())) {
                target = row.y();
                targetOrder = order;
            }
            if (row.groupKey().equals(stickyKey)) {
                currentOrder = order;
            }
        }
        if (target < 0) {
            return false;
        }
        pinnedFolder = folderId;
        if (pane == null) {
            return true;
        }
        JScrollBar bar = pane.getVerticalScrollBar();
        int minimum = bar.getMinimum();
        int maximum = Math.max(minimum, bar.getMaximum() - bar.getVisibleAmount());
        int destination = Math.max(minimum, Math.min(maximum, target));
        // Neighbouring sections animate; anything further is a jump. Folder order is the measure,
        // not pixels: a section can hold hundreds of photos and still be only one step away.
        boolean nearby = currentOrder >= 0 && targetOrder >= 0 && Math.abs(targetOrder - currentOrder) <= 3;
        if (nearby) {
            scrollBarTo(bar, destination);
        } else {
            stopScrollAnimation();
            bar.setValue(destination);
        }
        return true;
    }

    /**
     * Pins the sidebar selection so sticky headers do not move it until the folder reaches the top.
     */
    public void pinFolder(long folderId) {
        pinnedFolder = folderId;
    }

    /** Drops the selection pin, e.g. when the whole-library view is chosen. */
    public void clearPinnedFolder() {
        pinnedFolder = -1;
    }

    /**
     * The folder whose section will sit at the top once the running scroll animation settles, or -1
     * when nothing is animating. A folder jump glides through the sections in between, and the
     * sticky header reports each of them as it passes; persisting the current one while the window
     * closes would reopen a folder the user was only travelling across.
     *
     * @return the destination folder identifier, or -1
     */
    public long scrollTargetFolder() {
        if (pinnedFolder >= 0) {
            return pinnedFolder;
        }
        if (scrollAnimator == null || grouping != GroupMode.FOLDER || rows.isEmpty()) {
            return -1;
        }
        return folderAt(scrollTarget);
    }

    /**
     * The folder whose section currently owns the top of the viewport, read from the layout rather
     * than from the last painted sticky header. The header only catches up on the next paint, so a
     * window closing in between could otherwise persist an older folder.
     *
     * @return the folder identifier, or -1
     */
    public long visibleFolderId() {
        if (grouping != GroupMode.FOLDER || rows.isEmpty()) {
            return -1;
        }
        return folderAt(getVisibleRect().y);
    }

    private long folderAt(int y) {
        LayoutRow header = currentFolderHeader(y);
        if (header == null || header.groupKey() == null) {
            return -1;
        }
        try {
            return Long.parseLong(header.groupKey());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * Brings the view back to the first photo. Selecting the entry the grid is already showing is a
     * deliberate request to return to its start, so it needs the same glide the folder jump gives.
     */
    public void scrollToTop() {
        pinnedFolder = -1;
        JScrollPane pane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
        if (pane == null) {
            return;
        }
        pane.validate();
        JScrollBar bar = pane.getVerticalScrollBar();
        animateTo(bar, bar.getMinimum());
    }

    private void scrollTo(int index) {
        JScrollPane pane = scrollPane;
        if (pane == null) {
            pane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
        }
        if (pane == null) {
            return;
        }
        pane.validate();
        Rectangle bounds = cellRect(index);
        if (bounds == null) {
            return;
        }
        JScrollBar bar = pane.getVerticalScrollBar();
        Rectangle visible = getVisibleRect();
        int destination = bar.getValue();
        // Apply the margin only when the cell itself is clipped.
        int margin = 24;
        if (bounds.y < visible.y) {
            destination += bounds.y - visible.y - margin;
        } else if (bounds.y + bounds.height > visible.y + visible.height) {
            destination += bounds.y + bounds.height - visible.y - visible.height + margin;
        }
        int minimum = bar.getMinimum();
        int maximum = Math.max(minimum, bar.getMaximum() - bar.getVisibleAmount());
        scrollBarTo(bar, Math.max(minimum, Math.min(maximum, destination)));
        if (scrollAnimator != null) {
            scrollPhotoId = photos.get(index).id();
        }
    }

    private void scrollBarTo(JScrollBar bar, int destination) {
        animateTo(bar, destination);
    }

    /** Time-based cubic ease-out: a consistent, smooth glide regardless of the distance. */
    private void animateTo(JScrollBar bar, int destination) {
        if (bar == null) {
            return;
        }
        scrollPhotoId = -1;
        int minimum = bar.getMinimum();
        int maximum = Math.max(minimum, bar.getMaximum() - bar.getVisibleAmount());
        int target = Math.max(minimum, Math.min(maximum, destination));
        int start = bar.getValue();
        if (start == target) {
            stopScrollAnimation();
            return;
        }
        animatedScrollBar = bar;
        scrollTarget = target;
        scrollStartValue = start;
        scrollStartTime = System.nanoTime();
        scrollDuration = Math.max(160, Math.min(420, Math.abs(target - start) / 2 + 120));
        if (scrollAnimator != null) {
            scrollAnimator.stop();
        }
        scrollAnimator = new Timer(10, event -> {
            JScrollBar current = animatedScrollBar;
            if (current == null) {
                stopScrollAnimation();
                return;
            }
            long elapsed = (System.nanoTime() - scrollStartTime) / 1_000_000L;
            double progress = Math.min(1.0, (double) elapsed / scrollDuration);
            double eased = 1 - Math.pow(1 - progress, 3);
            current.setValue((int) Math.round(scrollStartValue + (scrollTarget - scrollStartValue) * eased));
            if (progress >= 1.0) {
                stopScrollAnimation();
            }
        });
        scrollAnimator.setInitialDelay(0);
        scrollAnimator.start();
    }

    private void stopScrollAnimation() {
        scrollPhotoId = -1;
        if (scrollAnimator != null) {
            scrollAnimator.stop();
            scrollAnimator = null;
        }
        if (animatedScrollBar != null) {
            scrollTarget = animatedScrollBar.getValue();
        }
    }

    /**
     * Relays out the rows while keeping the same folder anchored at the top of the viewport. A
     * refresh - a scan importing photos, a folder count changing - grows the sections above the
     * current one, and keeping only the pixel position would silently move the view, and with it
     * the sidebar selection, to a different folder.
     */
    private void relayoutKeepingFolder() {
        long photoId = scrollPhotoId;
        boolean navigatingToFolder = scrollAnimator != null && pinnedFolder >= 0 && photoId < 0;
        int top = getVisibleRect().y;
        LayoutRow before = grouping == GroupMode.FOLDER
                ? navigatingToFolder ? headerFor(Long.toString(pinnedFolder)) : currentFolderHeader(top)
                : null;
        String key = before == null ? null : before.groupKey();
        int offset = before == null || navigatingToFolder ? 0 : top - before.y();
        if (scrollAnimator != null) {
            // Don't reuse a pixel destination measured against the old rows.
            stopScrollAnimation();
        }
        relayout();
        if (key != null) {
            LayoutRow after = headerFor(key);
            if (after != null) {
                scrollBarToY(after.y() + offset);
            }
        }
        Photo selected = selectedPhoto();
        if (photoId >= 0 && selected != null && selected.id() == photoId) {
            scrollTo(selectedIndex);
        }
    }

    private void scrollBarToY(int y) {
        JScrollPane pane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
        if (pane == null) {
            return;
        }
        pane.validate();
        JScrollBar bar = pane.getVerticalScrollBar();
        int minimum = bar.getMinimum();
        int maximum = Math.max(minimum, bar.getMaximum() - bar.getVisibleAmount());
        bar.setValue(Math.max(minimum, Math.min(maximum, y)));
    }

    private void relayout() {
        rows.clear();
        int width = Math.max(320, getWidth());
        int cellWidth = thumbSize + CELL_GAP + CELL_PADDING * 2;
        columns = Math.max(1, (width - OUTER * 2) / cellWidth);
        gridLeft = Math.max(OUTER, (width - columns * cellWidth) / 2);
        int y = TOP;
        if (photos.isEmpty() && !(grouping == GroupMode.FOLDER && !sections.isEmpty())) {
            totalHeight = Math.max(getParent() == null ? 300 : getParent().getHeight(), 300);
        } else if (grouping == GroupMode.FOLDER) {
            if (sections.isEmpty()) {
                y = addPhotoRows(y, 0, photos.size());
            } else {
                int index = 0;
                for (Folder section : sections) {
                    int start = index;
                    while (index < photos.size() && photos.get(index).folderId() == section.id()) {
                        index++;
                    }
                    SortOrder applied = perFolderOrder ? (section.sort() == null ? SortOrder.NAME : section.sort()) : viewOrder;
                    rows.add(new LayoutRow(y, HEADER_HEIGHT, new int[0], section.name(), index - start, dateRange(start, index), Long
                            .toString(section.id()), null, section.tags(), applied));
                    y += HEADER_HEIGHT;
                    y = addPhotoRows(y, start, index);
                    y += 8;
                }
                if (index < photos.size()) {
                    int start = index;
                    index = photos.size();
                    rows.add(new LayoutRow(y, HEADER_HEIGHT, new int[0], "その他", index - start, dateRange(start, index), null, null, List
                            .of(), viewOrder));
                    y += HEADER_HEIGHT;
                    y = addPhotoRows(y, start, index);
                    y += 8;
                }
            }
            totalHeight = y + 24;
        } else if (grouping == GroupMode.DATE) {
            int index = 0;
            while (index < photos.size()) {
                Photo first = photos.get(index);
                String key = first.dateLabel();
                int start = index;
                index++;
                while (index < photos.size() && key.equals(photos.get(index).dateLabel())) {
                    index++;
                }
                rows.add(new LayoutRow(y, HEADER_HEIGHT, new int[0], key, index - start, null, key, null, List.of(), null));
                y += HEADER_HEIGHT;
                y = addPhotoRows(y, start, index);
                y += 8;
            }
            totalHeight = y + 20;
        } else {
            y = addPhotoRows(y, 0, photos.size());
            totalHeight = y + 24;
        }
        preferredSize(width, Math.max(totalHeight, 300));
        revalidate();
    }

    /** Lays out a band of photos with a fixed width and aspect-ratio-dependent heights. */
    private int addPhotoRows(int y, int from, int to) {
        for (int start = from; start < to; start += columns) {
            int end = Math.min(to, start + columns);
            int[] indices = new int[end - start];
            int[] heights = new int[end - start];
            int tallest = 0;
            for (int i = 0; i < indices.length; i++) {
                indices[i] = start + i;
                heights[i] = imageHeight(photos.get(start + i));
                tallest = Math.max(tallest, heights[i]);
            }
            int height = tallest + CELL_PADDING * 2;
            rows.add(new LayoutRow(y, height, indices, null, 0, null, null, heights, List.of(), null));
            y += height;
        }
        return y;
    }

    /**
     * Landscape photos get a shorter cell so rows stay dense; portrait photos are capped at a
     * square cell and are centred with gaps on the left and right.
     */
    private int imageHeight(Photo photo) {
        int width = photo.width();
        int height = photo.height();
        if (width <= 0 || height <= 0) {
            return thumbSize;
        }
        long scaled = Math.round((double) thumbSize * height / width);
        return (int) Math.max(60, Math.min(thumbSize, scaled));
    }

    private String dateRange(int from, int to) {
        LocalDate minimum = null;
        LocalDate maximum = null;
        for (int i = from; i < to; i++) {
            LocalDate date = photos.get(i).capturedLocal().toLocalDate();
            if (minimum == null || date.isBefore(minimum)) {
                minimum = date;
            }
            if (maximum == null || date.isAfter(maximum)) {
                maximum = date;
            }
        }
        if (minimum == null) {
            return null;
        }
        return minimum.equals(maximum) ? minimum.format(RANGE_DATE) : minimum.format(RANGE_DATE) + " – " + maximum.format(RANGE_DATE);
    }

    private int indexAt(Point point) {
        for (LayoutRow row : rows) {
            if (row.header() || point.y < row.y() || point.y >= row.y() + row.height()) {
                continue;
            }
            for (int column = 0; column < row.indices().length; column++) {
                if (cellBounds(row, column).contains(point)) {
                    return row.indices()[column];
                }
            }
            return -1;
        }
        return -1;
    }

    private Rectangle cellRect(int index) {
        if (index < 0 || index >= photos.size()) {
            return null;
        }
        for (LayoutRow row : rows) {
            for (int column = 0; column < row.indices().length; column++) {
                if (row.indices()[column] == index) {
                    return cellBounds(row, column);
                }
            }
        }
        return null;
    }

    private Rectangle cellBounds(LayoutRow row, int column) {
        int cellWidth = thumbSize + CELL_GAP + CELL_PADDING * 2;
        int height = row.cellHeights() == null ? thumbSize : row.cellHeights()[column];
        int tallest = 0;
        if (row.cellHeights() != null) {
            for (int candidate : row.cellHeights()) {
                tallest = Math.max(tallest, candidate);
            }
        }
        // A short landscape photo beside a portrait one is centred in the taller row.
        int top = row.y() + CELL_PADDING + (tallest - height) / 2;
        return new Rectangle(gridLeft + column * cellWidth + CELL_PADDING, top, thumbSize, height);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setColor(getBackground());
            g.fillRect(0, 0, getWidth(), getHeight());
            boolean interactivePaint = !isPaintingForPrint();
            if (interactivePaint) {
                tagHits.clear();
                sortHits.clear();
            }
            if (rows.isEmpty()) {
                // A refresh has not answered yet, or folders are registered but still empty: both
                // are quiet states, not "there is nothing in this library".
                if (!loading && !hasFolders) {
                    paintEmpty(g);
                }
                return;
            }
            Rectangle clip = g.getClipBounds();
            if (clip == null) {
                clip = new Rectangle(0, 0, getWidth(), getHeight());
            }
            int top = getVisibleRect().y;
            if (interactivePaint) {
                updateSticky(top);
            }
            for (LayoutRow row : rows) {
                if (row.y() + row.height() < clip.y || row.y() > clip.y + clip.height) {
                    continue;
                }
                if (row.header()) {
                    if (grouping == GroupMode.FOLDER && stickyKey != null && stickyKey.equals(row.groupKey())) {
                        continue;
                    }
                    paintHeader(g, row, row.y(), false);
                } else {
                    for (int column = 0; column < row.indices().length; column++) {
                        paintCell(g, row.indices()[column], row, column);
                    }
                }
            }
            paintSticky(g, top);
        } finally {
            g.dispose();
        }
    }

    private void updateSticky(int top) {
        if (suppressStickyNotification) {
            return;
        }
        if (grouping != GroupMode.FOLDER || rows.isEmpty()) {
            stickyKey = null;
            pinnedFolder = -1;
            return;
        }
        LayoutRow current = currentFolderHeader(top);
        String key = current == null ? null : current.groupKey();
        boolean changed = key == null ? stickyKey != null : !key.equals(stickyKey);
        stickyKey = key;
        if (pinnedFolder >= 0) {
            if (key == null || !Long.toString(pinnedFolder).equals(key)) {
                // Still travelling towards - or unable to reach the top because the section is too
                // close to the end. Either way the sidebar keeps the folder the user picked.
                return;
            }
            pinnedFolder = -1;
        }
        if (changed && key != null) {
            try {
                onStickyFolder.accept(Long.parseLong(key));
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private LayoutRow currentFolderHeader(int top) {
        LayoutRow first = null;
        LayoutRow passed = null;
        for (LayoutRow row : rows) {
            if (!row.header() || row.groupKey() == null) {
                continue;
            }
            if (first == null) {
                first = row;
            }
            if (row.y() <= top) {
                passed = row;
            } else {
                break;
            }
        }
        return passed == null ? first : passed;
    }

    private void paintSticky(Graphics2D g, int top) {
        if (grouping != GroupMode.FOLDER || stickyKey == null) {
            return;
        }
        LayoutRow current = headerFor(stickyKey);
        if (current == null) {
            return;
        }
        // CSS-like sticky headers are pushed by the next section header as it reaches the top.
        // Drawing the current header at a geometric offset avoids painting a second, time-based
        // copy of the previous header, which caused the flicker.
        int stickyY = stickyHeaderY(current, top);
        java.awt.Shape clip = g.getClip();
        try {
            java.awt.Rectangle band = new java.awt.Rectangle(0, top, getWidth(), HEADER_HEIGHT);
            if (clip != null) {
                band = band.intersection(clip.getBounds());
            }
            if (band.isEmpty()) {
                return;
            }
            g.setClip(band);
            paintHeader(g, current, stickyY, true);
        } finally {
            g.setClip(clip);
        }
    }

    private LayoutRow nextHeaderAfter(String key) {
        boolean found = false;
        for (LayoutRow row : rows) {
            if (row.header() && row.groupKey() != null) {
                if (found) {
                    return row;
                }
                if (row.groupKey().equals(key)) {
                    found = true;
                }
            }
        }
        return null;
    }

    /** The y where a folder header is drawn while it is sticky at the top of the viewport. */
    private int stickyHeaderY(LayoutRow current, int top) {
        LayoutRow next = current.groupKey() == null ? null : nextHeaderAfter(current.groupKey());
        int stickyY = top;
        if (next != null && current.y() <= top) {
            int distance = next.y() - top;
            if (distance >= 0 && distance < HEADER_HEIGHT) {
                stickyY = top - (HEADER_HEIGHT - distance);
            }
        }
        return stickyY;
    }

    private LayoutRow headerFor(String key) {
        for (LayoutRow row : rows) {
            if (row.header() && key.equals(row.groupKey())) {
                return row;
            }
        }
        return null;
    }

    /** Draws a folder's tags as chips on the metadata line, stopping with an ellipsis when full. */
    private void paintTagChips(Graphics2D g, String folderKey, List<String> tags, int x, int baseline, int available) {
        Font font = Theme.font(Font.BOLD, 11);
        g.setFont(font);
        FontMetrics metrics = g.getFontMetrics();
        int gap = 6;
        int chipHeight = 20;
        int chipY = baseline - 14;
        String addText = "+ タグ";
        int addWidth = metrics.stringWidth(addText) + 16;
        int drawn = 0;
        int used = 0;
        for (String tag : tags) {
            int width = metrics.stringWidth(tag) + 24;
            int leading = drawn == 0 ? 0 : gap;
            if (used + leading + width + addWidth > available) {
                break;
            }
            int chipX = x + used + leading;
            Color color = TagColors.of(tag);
            g.setColor(color);
            g.fill(new RoundRectangle2D.Float(chipX, chipY, width, chipHeight, 10, 10));
            int iconSize = 11;
            Icons.tag(iconSize, Color.WHITE).paintIcon(this, g, chipX + 6, chipY + (chipHeight - iconSize) / 2);
            text.paint(g, tag, font, Color.WHITE, chipX + 20, baseline);
            used += leading + width;
            drawn++;
        }
        if (drawn < tags.size()) {
            int leading = drawn == 0 ? 0 : gap;
            text.paint(g, "…", font, Theme.MUTED, x + used + leading, baseline);
            used += leading + metrics.stringWidth("…") + 8;
        }
        // A permanent "add" chip makes tagging a one-click action from the header itself.
        if (used + addWidth <= available) {
            int addX = x + used + (used == 0 ? 0 : gap);
            g.setColor(Theme.SURFACE);
            g.fill(new RoundRectangle2D.Float(addX, chipY, addWidth, chipHeight, 10, 10));
            g.setColor(Theme.ACCENT);
            g.setStroke(new BasicStroke(1.2f));
            g.draw(new RoundRectangle2D.Float(addX, chipY, addWidth, chipHeight, 10, 10));
            g.setStroke(new BasicStroke(1f));
            text.paint(g, addText, font, Theme.ACCENT, addX + 8, baseline);
            used = addX + addWidth - x;
        }
        // The whole metadata line is the click target, not just the visible chips: this keeps the
        // "+ タグ" affordance clickable even when there is not enough room to draw every chip.
        if (!isPaintingForPrint()) {
            tagHits.add(new TagHit(folderKey, new Rectangle(x, chipY, available, chipHeight)));
        }
    }

    /** Opens the sort-order chooser for a header's sort label, marking the order it shows. */
    private void showSortMenu(SortHit hit, Point point) {
        JPopupMenu menu = ARXContextMenu.of(m -> {
            for (SortOrder option : SortOrder.values()) {
                SortOrder chosen = option;
                m.check(Sidebar.sortLabel(chosen), sortIcon(chosen)).selected(chosen == hit.order()).action(() -> {
                    if (chosen != hit.order()) {
                        onSortOrder.onSortOrder(hit.folderId(), chosen);
                    }
                });
            }
        });
        menu.show(this, point.x, point.y);
    }

    /** The icon that represents each sort order in the grid header popup. */
    private static Icon sortIcon(SortOrder order) {
        return switch (order) {
        case NAME -> Icons.sortName();
        case DATE_NEWEST -> Icons.sortNewestFirst();
        case DATE_OLDEST -> Icons.sortOldestFirst();
        case SIZE -> Icons.sortBySize();
        };
    }

    private static String sortLabel(SortOrder order) {
        return order.label();
    }

    /** Width of the painted select control: the label with padding on both sides and a chevron. */
    private static int sortControlWidth(FontMetrics metrics, SortOrder order) {
        return metrics.stringWidth(sortLabel(order)) + SELECT_PADDING * 2 + SELECT_GAP + SELECT_CHEVRON;
    }

    /**
     * How far the metadata after the sort control advances: the control's painted width, or the
     * truncated text width when the control does not fit, plus the usual trailing gap.
     */
    private static int sortAdvance(FontMetrics metrics, SortOrder order, int room) {
        int control = sortControlWidth(metrics, order);
        int width = control <= room ? control : Math.min(metrics.stringWidth(sortLabel(order)), room);
        return width + 10;
    }

    /** The folder a header belongs to, or -1 when its key is missing (the "その他" header). */
    private static long folderIdOf(LayoutRow row) {
        if (row.groupKey() == null) {
            return -1;
        }
        try {
            return Long.parseLong(row.groupKey());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private SortHit sortHitAt(Point point) {
        for (SortHit hit : sortHits) {
            if (hit.bounds().contains(point)) {
                return hit;
            }
        }
        // Fallback for frames whose hit rectangles have not been painted yet: derive the label
        // rectangle from the current layout, exactly as paintHeader places it. The sticky header's
        // label is checked at its painted position so it keeps winning over the scroll-to-folder
        // click.
        FontMetrics countMetrics = getFontMetrics(Theme.font(Font.BOLD, 10));
        FontMetrics orderMetrics = getFontMetrics(Theme.font(Font.PLAIN, 10));
        if (grouping == GroupMode.FOLDER && stickyKey != null) {
            LayoutRow sticky = headerFor(stickyKey);
            if (sticky != null) {
                SortHit hit = sortHitFor(sticky, stickyHeaderY(sticky, getVisibleRect().y), point, countMetrics, orderMetrics);
                if (hit != null) {
                    return hit;
                }
            }
        }
        for (LayoutRow row : rows) {
            if (!row.header()) {
                continue;
            }
            SortHit hit = sortHitFor(row, row.y(), point, countMetrics, orderMetrics);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    /**
     * The sort label rectangle of one header drawn at {@code rowY}, or null when it is not there.
     */
    private SortHit sortHitFor(LayoutRow row, int rowY, Point point, FontMetrics countMetrics, FontMetrics orderMetrics) {
        if (row.order() == null) {
            return null;
        }
        int chipY = rowY + 47 - 14;
        if (point.y < chipY || point.y >= chipY + 20) {
            return null;
        }
        int badgeWidth = countMetrics.stringWidth(row.count() + "枚") + 14;
        int from = OUTER + badgeWidth + 10;
        int room = getWidth() - OUTER - from;
        if (room <= 40) {
            return null;
        }
        int control = sortControlWidth(orderMetrics, row.order());
        // Mirror paintHeader: the full control when it fits, otherwise only its truncated text.
        int width = control <= room ? control : Math.min(orderMetrics.stringWidth(sortLabel(row.order())), room);
        if (point.x < from || point.x > from + width) {
            return null;
        }
        return new SortHit(folderIdOf(row), row.order(), new Rectangle(from, chipY, width, 20));
    }

    private TagHit tagHitAt(Point point) {
        for (TagHit hit : tagHits) {
            if (hit.bounds().contains(point)) {
                return hit;
            }
        }
        // Fallback for frames whose hit rectangles have not been painted yet: derive the metadata
        // line from the current layout so a click is never silently lost.
        FontMetrics countMetrics = getFontMetrics(Theme.font(Font.BOLD, 10));
        FontMetrics orderMetrics = getFontMetrics(Theme.font(Font.PLAIN, 10));
        for (LayoutRow row : rows) {
            if (!row.header() || row.groupKey() == null) {
                continue;
            }
            int y = row.y();
            int chipY = y + 47 - 14;
            if (point.y < chipY || point.y >= chipY + 20) {
                continue;
            }
            int badgeWidth = countMetrics.stringWidth(row.count() + "枚") + 14;
            int from = OUTER + badgeWidth + 10;
            int metaRight = getWidth() - OUTER;
            if (row.order() != null) {
                // The sort control sits between the badge and the chips; clicking it must not be
                // mistaken for a click on the tag line.
                int room = metaRight - from;
                if (room > 40) {
                    from += sortAdvance(orderMetrics, row.order(), room);
                }
            }
            if (point.x >= from && point.x <= metaRight) {
                return new TagHit(row.groupKey(), new Rectangle(from, chipY, metaRight - from, 20));
            }
        }
        return null;
    }

    private void paintHeader(Graphics2D g, LayoutRow row, int y, boolean sticky) {
        // Headers start at the outer edge, independent of how the thumbnail grid is centred.
        int x = OUTER;
        int center = y + HEADER_HEIGHT / 2;
        boolean folderHeader = grouping == GroupMode.FOLDER;
        if (sticky) {
            g.setColor(Theme.SURFACE);
            g.fillRect(0, y, getWidth(), HEADER_HEIGHT);
            g.setColor(Theme.BORDER);
            g.fillRect(0, y + HEADER_HEIGHT - 1, getWidth(), 1);
            g.setColor(new Color(0, 0, 0, 18));
            g.fillRect(0, y + HEADER_HEIGHT, getWidth(), 2);
        }
        if (!folderHeader) {
            Icons.clock(17, Theme.MUTED).paintIcon(this, g, x, center - 9);
        }
        int textX = folderHeader ? x : x + 26;
        int titleBaseline = y + 27;
        Font titleFont = Theme.font(Font.BOLD, 16);
        g.setFont(titleFont);
        FontMetrics titleMetrics = g.getFontMetrics();
        int available = Math.max(0, getWidth() - textX - OUTER);
        g.setColor(Theme.TEXT);
        String title = truncate(row.title(), titleMetrics, available);
        text.paint(g, title, titleFont, Theme.TEXT, textX, titleBaseline);
        // All metadata — count, date range and folder tags — sits on one line under the title.
        String count = row.count() + "枚";
        Font countFont = Theme.font(Font.BOLD, 10);
        g.setFont(countFont);
        FontMetrics countMetrics = g.getFontMetrics();
        int badgeWidth = countMetrics.stringWidth(count) + 14;
        int metaBaseline = y + 47;
        g.setColor(Theme.ACCENT_SOFT);
        g.fill(new RoundRectangle2D.Float(textX, metaBaseline - 13, badgeWidth, 18, 9, 9));
        text.paint(g, count, countFont, Theme.ACCENT_DARK, textX + 7, metaBaseline);
        int metaX = textX + badgeWidth + 10;
        int metaRight = getWidth() - OUTER;
        if (row.order() != null && metaRight - metaX > 40) {
            Font orderFont = Theme.font(Font.PLAIN, 10);
            g.setFont(orderFont);
            FontMetrics orderMetrics = g.getFontMetrics();
            int room = metaRight - metaX;
            int control = sortControlWidth(orderMetrics, row.order());
            if (control <= room) {
                // A painted select control: a subtle rounded box with a chevron, sized to the
                // label.
                // It stays inside the metadata line, and metaX advances by exactly its width.
                int boxY = metaBaseline - 14;
                g.setColor(Theme.SURFACE);
                g.fill(new RoundRectangle2D.Float(metaX, boxY, control, 20, 9, 9));
                g.setColor(Theme.BORDER);
                g.setStroke(new BasicStroke(1f));
                g.draw(new RoundRectangle2D.Float(metaX + 0.5f, boxY + 0.5f, control - 1, 19, 9, 9));
                text.paint(g, sortLabel(row.order()), orderFont, Theme.TEXT, metaX + SELECT_PADDING, metaBaseline);
                int arrowX = metaX + control - SELECT_PADDING - SELECT_CHEVRON;
                int arrowY = metaBaseline - 6;
                g.setColor(Theme.MUTED);
                g.fillPolygon(new int[] {arrowX, arrowX + SELECT_CHEVRON, arrowX + SELECT_CHEVRON / 2}, new int[] {arrowY, arrowY,
                        arrowY + 4}, 3);
                if (!isPaintingForPrint()) {
                    sortHits.add(new SortHit(folderIdOf(row), row.order(), new Rectangle(metaX, boxY, control, 20)));
                }
                metaX += control + 10;
            } else {
                // Too little room for the box: draw the bare truncated label, still clickable.
                String shown = truncate(sortLabel(row.order()), orderMetrics, room);
                int width = orderMetrics.stringWidth(shown);
                text.paint(g, shown, orderFont, Theme.TEXT, metaX, metaBaseline);
                if (!isPaintingForPrint()) {
                    sortHits.add(new SortHit(folderIdOf(row), row.order(), new Rectangle(metaX - 2, metaBaseline - 13, width + 4, 20)));
                }
                metaX += Math.min(orderMetrics.stringWidth(sortLabel(row.order())), room) + 10;
            }
        }
        if (row.note() != null && metaRight - metaX > 30) {
            Font noteFont = Theme.font(Font.PLAIN, 11);
            g.setFont(noteFont);
            FontMetrics noteMetrics = g.getFontMetrics();
            int room = metaRight - metaX;
            String note = truncate(row.note(), noteMetrics, room);
            text.paint(g, note, noteFont, Theme.MUTED, metaX, metaBaseline);
            metaX += Math.min(noteMetrics.stringWidth(row.note()), room) + 10;
        }
        if (folderHeader && row.groupKey() != null && metaRight - metaX > 24) {
            paintTagChips(g, row.groupKey(), row.tags(), metaX, metaBaseline, metaRight - metaX);
        }
        if (!sticky) {
            g.setColor(Theme.BORDER);
            g.fillRect(0, y + HEADER_HEIGHT - 1, getWidth(), 1);
        }
    }

    private void paintCell(Graphics2D g, int index, LayoutRow row, int column) {
        Photo photo = photos.get(index);
        Rectangle cell = cellBounds(row, column);
        int cardX = cell.x;
        int cardY = cell.y;
        int cardWidth = cell.width;
        int cardHeight = cell.height;
        boolean selected = selectedIndices.contains(index);
        boolean hovered = index == hoverIndex;
        // Thumbnails sit directly on the grid background; no card fill or shadow.
        Rectangle inner = new Rectangle(cardX + 3, cardY + 3, cardWidth - 6, cardHeight - 6);
        // The rectangle the thumbnail actually occupies, after letterboxing to the cell's aspect
        // ratio. The video title scrim is drawn over this rectangle, not over the whole cell.
        int imageX = inner.x;
        int imageY = inner.y;
        int imageWidth = inner.width;
        int imageHeight = inner.height;
        BufferedImage image = cache.get(photo.id(), photo.modifiedAt());
        if (image == null) {
            // Request the thumbnail but draw no placeholder for a normal photo: a grey icon
            // flashing before the real image is more distracting than an empty cell. An unreadable
            // photo is the exception: until its generated placeholder thumbnail arrives - or
            // forever, for rows imported before placeholders existed - draw a neutral graphic so
            // the cell is still a clickable, selectable target. The cache deduplicates requests.
            cache.request(photo.id(), photo.modifiedAt(), this::repaint);
            if (photo.isUnreadable()) {
                paintUnreadablePlaceholder(g, inner);
            }
        } else {
            double scale = Math.min((double) inner.width / image.getWidth(), (double) inner.height / image.getHeight());
            imageWidth = Math.max(1, (int) Math.round(image.getWidth() * scale));
            imageHeight = Math.max(1, (int) Math.round(image.getHeight() * scale));
            imageX = inner.x + (inner.width - imageWidth) / 2;
            imageY = inner.y + (inner.height - imageHeight) / 2;
            g.drawImage(image, imageX, imageY, imageWidth, imageHeight, null);
        }
        // Match the sidebar's navigation rows: a translucent rounded tint, not a hard outline.
        if (selected || hovered) {
            g.setColor(selected ? withAlpha(Theme.ACCENT, 80) : withAlpha(Theme.HOVER, 110));
            g.fill(new RoundRectangle2D.Float(cardX + 1, cardY + 1, cardWidth - 2, cardHeight - 2, 12, 12));
        }
        // Videos carry a play-and-duration badge in the top-left corner and their name on a soft
        // scrim along the bottom edge. The favourite star keeps the opposite top corner, so a
        // favourite clip shows all three marks. Painted after the selection tint to stay legible
        // over a bright thumbnail.
        if (photo.isVideo()) {
            String name = withoutExtension(photo.fileName());
            // A partly watched video shows where playback stopped beside its full length.
            long saved = playbackPositions.getOrDefault(photo.id(), 0L);
            long total = photo.durationMillis();
            String duration = saved > 0 && total > 0 ? clock(saved) + "/" + clock(total) : photo.durationLabel();
            Icon play = VIDEO_ICON;
            Font nameFont = Theme.font(Font.BOLD, 11);
            Font durationFont = nameFont;
            g.setFont(durationFont);
            FontMetrics durationMetrics = g.getFontMetrics();
            int iconWidth = play.getIconWidth();
            int iconHeight = play.getIconHeight();
            int textWidth = duration.isEmpty() ? 0 : durationMetrics.stringWidth(duration);
            int badgeHeight = Math.max(18, Math.max(iconHeight, durationMetrics.getHeight()) + 4);
            int badgeWidth = Math.min(cardWidth - 16, iconWidth + textWidth + 8);
            double badgeX = cardX + 8;
            double badgeY = cardY + 8;
            g.setColor(new Color(0, 0, 0, 200));
            g.fill(new RoundRectangle2D.Double(badgeX, badgeY, badgeWidth, badgeHeight, badgeHeight / 2.0, badgeHeight / 2.0));
            play.paintIcon(this, g, (int) Math.round(badgeX + 1), (int) Math.round(badgeY + (badgeHeight - iconHeight) / 2.0));
            if (!duration.isEmpty()) {
                int baseline = (int) Math.round(badgeY + (badgeHeight + durationMetrics.getAscent() - durationMetrics.getDescent()) / 2.0);
                text.paint(g, duration, durationFont, Color.WHITE, (int) Math.round(badgeX + 1 + iconWidth + 1), baseline);
            }
            g.setFont(nameFont);
            FontMetrics nameMetrics = g.getFontMetrics();
            int nameWidth = imageWidth - 10;
            if (nameWidth > 24 && !name.isEmpty()) {
                String[] lines = nameLines(name, nameMetrics, nameWidth);
                int lineHeight = nameMetrics.getHeight();
                int bandHeight = Math.min(imageHeight, lines.length * lineHeight + 10);
                int bandTop = imageY + imageHeight - bandHeight;
                Paint previousPaint = g.getPaint();
                g.setPaint(new GradientPaint(0, bandTop - 12, new Color(0, 0, 0, 0), 0, imageY + imageHeight, new Color(0, 0, 0, 205)));
                g.fill(new Rectangle(imageX, bandTop - 12, imageWidth, bandHeight + 12));
                g.setPaint(previousPaint);
                int bottomBaseline = imageY + imageHeight - 9;
                for (int line = 0; line < lines.length; line++) {
                    text.paint(g, lines[line], nameFont, Color.WHITE, imageX + 5, bottomBaseline - (lines.length - 1 - line) * lineHeight);
                }
            }
        }
        if (photo.favorite()) {
            Icon star = FAVORITE_ICON;
            // FlatSVGIcon reports a display-scaled size, so fixed offsets used to push the star
            // down and right of the badge on HiDPI screens. Centre it from the icon's own bounds.
            int diameter = Math.max(26, Math.max(star.getIconWidth(), star.getIconHeight()) + 9);
            double circleX = cardX + cardWidth - 8 - diameter;
            double circleY = cardY + 8;
            g.setColor(new Color(255, 255, 255, 225));
            g.fill(new Ellipse2D.Double(circleX, circleY, diameter, diameter));
            star.paintIcon(this, g, (int) Math.round(circleX + (diameter - star.getIconWidth()) / 2.0), (int) Math
                    .round(circleY + (diameter - star.getIconHeight()) / 2.0));
        }
    }

    /** Strips the extension from a file name so a video card can show just its title. */
    private static String withoutExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Formats a duration as mm:ss, or h:mm:ss for videos longer than an hour. */
    private static String clock(long millis) {
        long seconds = Math.max(0, millis / 1000);
        long hours = seconds / 3600;
        long minutes = seconds % 3600 / 60;
        return hours > 0 ? String.format(Locale.ROOT, "%1$d:%2$02d:%3$02d", hours, minutes, seconds % 60)
                : String.format(Locale.ROOT, "%1$02d:%2$02d", minutes, seconds % 60);
    }

    /**
     * Draws the fallback for a photo whose pixels cannot be decoded and whose generated thumbnail
     * is not in the cache (yet). It stays deliberately quiet so it reads as "no preview" instead
     * of as an error badge.
     *
     * @param g the grid graphics
     * @param inner the thumbnail area of the cell
     */
    private void paintUnreadablePlaceholder(Graphics2D g, Rectangle inner) {
        g.setColor(withAlpha(Theme.BACKGROUND, 160));
        g.fill(new RoundRectangle2D.Float(inner.x, inner.y, inner.width, inner.height, 10, 10));
        int icon = Math.max(18, Math.min(40, Math.min(inner.width, inner.height) / 3));
        Icons.image(icon, Theme.FAINT).paintIcon(this, g, inner.x + (inner.width - icon) / 2, inner.y + (inner.height - icon) / 2);
    }

    private void paintEmpty(Graphics2D g) {
        int centerX = getWidth() / 2;
        int centerY = Math.max(130, getHeight() / 2 - 40);
        Icons.image(56, Theme.FAINT).paintIcon(this, g, centerX - 28, centerY - 62);
        Font titleFont = Theme.font(Font.BOLD, 18);
        g.setFont(titleFont);
        drawCentered(g, "写真がありません", titleFont, Theme.TEXT, centerX, centerY + 16);
        Font hintFont = Theme.font(Font.PLAIN, 13);
        g.setFont(hintFont);
        drawCentered(g, "フォルダを追加するか、検索条件を変えてください。", hintFont, Theme.MUTED, centerX, centerY + 42);
    }

    private static Color withAlpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha);
    }

    private void drawCentered(Graphics2D g, String value, Font font, Color color, int centerX, int baseline) {
        FontMetrics metrics = g.getFontMetrics(font);
        text.paint(g, value, font, color, centerX - metrics.stringWidth(value) / 2, baseline);
    }

    /**
     * Wraps a video name into at most two lines, preferring a space as the break. A remainder which
     * still does not fit is shortened with an ellipsis instead of being drawn over the card edge.
     */
    private static String[] nameLines(String name, FontMetrics metrics, int maxWidth) {
        if (metrics.stringWidth(name) <= maxWidth) {
            return new String[] {name};
        }
        int fit = 0;
        while (fit < name.length() && metrics.stringWidth(name.substring(0, fit + 1)) <= maxWidth) {
            fit++;
        }
        int split = name.lastIndexOf(' ', Math.max(0, fit - 1));
        if (split <= 0) {
            split = fit;
        }
        String first = name.substring(0, split).trim();
        String second = name.substring(split).trim();
        if (first.isEmpty()) {
            return new String[] {truncate(name, metrics, maxWidth)};
        }
        return second.isEmpty() ? new String[] {first}
                : new String[] {first, metrics.stringWidth(second) <= maxWidth ? second : truncate(second, metrics, maxWidth)};
    }

    private static String truncate(String text, FontMetrics metrics, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (metrics.stringWidth(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        int width = metrics.stringWidth(ellipsis);
        int end = text.length();
        if (width > maxWidth) {
            while (end > 0 && metrics.stringWidth(text.substring(0, end)) > maxWidth) {
                end--;
            }
            return text.substring(0, end);
        }
        while (end > 0 && metrics.stringWidth(text.substring(0, end)) + width > maxWidth) {
            end--;
        }
        return text.substring(0, Math.max(0, end)) + ellipsis;
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return new Dimension(960, 720);
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return 36;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return orientation == SwingConstants.VERTICAL ? Math.max(36, visibleRect.height - 60) : visibleRect.width;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }
}
