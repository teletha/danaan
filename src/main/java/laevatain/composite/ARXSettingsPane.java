/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.composite;

import static laevatain.preference.Theme.Key.*;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;

import com.formdev.flatlaf.ui.FlatLineBorder;

import kiss.I;
import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ComponentHelper;
import laevatain.component.ARXDivider;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXWrapLabel;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;

/**
 * A Windows 11-style settings surface: an {@link ARXNavList} rail on the left and one continuous,
 * scrollable document on the right. Every section registers a rail entry; choosing an entry glides
 * the viewport to that section, scrolling keeps the rail in sync, and the search field in its own
 * pane above the document narrows the whole page to the rows which answer to the query.
 * <p>
 * A page is built from {@link Row rows} inside rounded {@link Card cards}, and rows carry the words
 * they answer to: their caption, their description, the English origin of both and whatever
 * {@link Row#keywords extra terms} the host registers. That way "フォント", "font" and "typeface"
 * all find the same setting, whatever language the page is currently shown in.
 */
public final class ARXSettingsPane extends JPanel implements ComponentHelper<ARXSettingsPane> {

    /**
     * A caption with its English origin kept for search. The displayed wording follows a live
     * translation, while the origin stays stable so a query finds a row in every language.
     */
    public record Text(String source, Variable<String> value) {

        /** The wording currently shown, falling back to the origin while it is being fetched. */
        public String display() {
            String resolved = value == null ? null : value.get();
            return resolved == null || resolved.isBlank() ? source : resolved;
        }

        /** Creates a caption whose wording follows the active interface language. */
        public static Text of(String source) {
            return new Text(source, I.translate(source));
        }
    }

    /** One searchable settings row. */
    public static final class Row extends JPanel implements ComponentHelper<Row> {

        private final ARXWrapLabel caption = new ARXWrapLabel();

        private final ARXWrapLabel description = new ARXWrapLabel();

        /** The phrases this row answers to: captions, their origins and the registered keywords. */
        private final Set<String> terms = new LinkedHashSet<>();

        private Row(Variable<String> title, Variable<String> hint, Component control) {
            // Padding lives in MigLayout's insets: a Swing border offset would make MigLayout clamp
            // the row's controls, shrinking input fields and buttons by the border's top inset.
            opaque(false).layout(new MigLayout("insets 13 16 13 16, gap 16, hideMode 3")).alignmentX(Component.LEFT_ALIGNMENT);

            ARXFlexPanel text = new ARXFlexPanel().vertical().gap(0);
            caption.setFont(labelFont());
            caption.color(textColor());
            description.setFont(hintFont());
            description.color(mutedColor());
            text.stretch(caption, description);

            if (title != null) {
                ARXTextBinding.onEDT(title, value -> {
                    caption.setSource(value);
                    remember(value);
                });
            }
            if (hint != null) {
                ARXTextBinding.onEDT(hint, value -> {
                    description.setSource(value);
                    // A row without a description stays on one line.
                    description.visible(value != null && !value.isEmpty());
                    remember(value);
                });
            } else {
                description.visible(false);
            }
            // The caption stays at the top even when the control is taller than the text (a
            // stacked control, for example), instead of drifting to the vertical middle.
            add(text, "growx, pushx, shrinkx, aligny top");
            // The control keeps its preferred size at the right edge and is centred against the
            // two-line caption, the way the previous east anchor did.
            add(control, "aligny center, w pref!");
        }

        /**
         * Registers terms this row should answer to which appear in no caption: synonyms, old
         * names, or the words a user is most likely to type.
         */
        public Row keywords(String... words) {
            for (String word : words) {
                remember(word);
            }
            return this;
        }

        /** The caption currently shown. */
        public String caption() {
            return caption.source();
        }

        /** Whether this row answers to the query; an empty query matches everything. */
        public boolean matches(String needle) {
            if (needle.isEmpty()) {
                return true;
            }
            String query = needle.toLowerCase(Locale.ROOT);
            for (String term : terms) {
                if (term != null && term.toLowerCase(Locale.ROOT).contains(query)) {
                    return true;
                }
            }
            return false;
        }

        private void remember(String value) {
            if (value != null && !value.isBlank()) {
                terms.add(value);
            }
        }
    }

    /** A rounded card which re-lays itself around the rows a query leaves standing. */
    public static final class Card extends JPanel implements ComponentHelper<Card> {

        private final List<Row> rows = new ArrayList<>();

        /**
         * The hairlines between the rows, created once and reused: the rebuild below compares the
         * card's children by identity, and a freshly made divider would never match.
         */
        private final List<JPanel> hairlines = new ArrayList<>();

        private boolean shown = true;

        private Card(List<Row> entries) {
            rows.addAll(entries);
            for (int index = 1; index < entries.size(); index++) {
                hairlines.add(divider());
            }
            opaque(true).background(surfaceColor())
                    .border(new FlatLineBorder(new Insets(1, 1, 1, 1), hairlineColor(), 1, 8))
                    .layout(new MigLayout("insets 0, gap 0, flowy, fillx, hideMode 3"))
                    .alignmentX(Component.LEFT_ALIGNMENT);
            layout(true);
        }

        /**
         * FlatLaf's line border is a UIResource, so a theme update replaces it with the (absent)
         * panel border. Put the card outline back after every look-and-feel change.
         */
        @Override
        public void updateUI() {
            super.updateUI();
            setBorder(new FlatLineBorder(new Insets(1, 1, 1, 1), hairlineColor(), 1, 8));
        }

        /** Rebuilds the card from the rows which are still in the query, hairlines between them. */
        private void layout(boolean all) {
            List<Component> wanted = new ArrayList<>();
            int used = 0;
            for (Row row : rows) {
                if (!all && !row.isVisible()) {
                    continue;
                }
                if (!wanted.isEmpty() && used < hairlines.size()) {
                    wanted.add(hairlines.get(used++));
                }
                wanted.add(row);
            }
            // Rebuilding a card means removing and re-adding components, which drags the focus
            // along with it. Only do it when the content actually changed.
            if (same(wanted)) {
                shown = !wanted.isEmpty();
                visible(shown);
                return;
            }
            removeAll();
            for (Component child : wanted) {
                add(child, "growx, wmax " + (MAXIMUM_COLUMN - 2));
            }
            shown = !wanted.isEmpty();
            visible(shown);
            revalidate();
            repaint();
        }

        /** Whether the card already holds exactly these components, dividers included. */
        private boolean same(List<Component> wanted) {
            Component[] current = getComponents();
            if (current.length != wanted.size()) {
                return false;
            }
            for (int index = 0; index < current.length; index++) {
                if (current[index] != wanted.get(index)) {
                    return false;
                }
            }
            return true;
        }

        /** Applies a query to the rows and reports whether the card still shows anything. */
        public boolean filter(String needle) {
            for (Row row : rows) {
                row.setVisible(needle.isEmpty() || row.matches(needle));
            }
            layout(needle.isEmpty());
            return shown;
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    }

    /** A block of a section which is not a card: a tile grid, a chart, anything with keywords. */
    public static final class Block extends JPanel implements ComponentHelper<Block> {

        private final Set<String> terms = new LinkedHashSet<>();

        private Block(Component component, List<String> keywords, String origin) {
            opaque(false).layout(new MigLayout("insets 0, hideMode 3")).alignmentX(Component.LEFT_ALIGNMENT);
            add(component, "grow, push");
            remember(origin);
            keywords.forEach(this::remember);
        }

        /** Registers extra words this block should answer to. */
        public Block keywords(String... words) {
            for (String word : words) {
                remember(word);
            }
            return this;
        }

        private void remember(String value) {
            if (value != null && !value.isBlank()) {
                terms.add(value);
            }
        }

        /** Whether the query touches this block. */
        public boolean matches(String needle) {
            if (needle.isEmpty()) {
                return true;
            }
            String query = needle.toLowerCase(Locale.ROOT);
            for (String term : terms) {
                if (term.toLowerCase(Locale.ROOT).contains(query)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        public Dimension getMinimumSize() {
            // The document is a flowing column; a short viewport must not crush a block below its
            // preferred height.
            return new Dimension(0, getPreferredSize().height);
        }
    }

    /** One anchored page of the document. */
    public static final class Section extends JPanel implements ComponentHelper<Section> {

        private final String id;

        private final JLabel heading = new JLabel();

        private final JLabel hint = new JLabel();

        /** Small actions placed beside the page heading. */
        private final ARXFlexPanel accessory = new ARXFlexPanel().gap(6);

        /** The searchable parts of the page, in document order: cards and blocks. */
        private final List<JComponent> parts = new ArrayList<>();

        private final Set<String> terms = new LinkedHashSet<>();

        private String pendingGroup;

        private Section(String id, Text title, Text subtitle) {
            this.id = id;
            name(id);
            opaque(false).layout(new MigLayout("insets 0, gap 0, flowy, fillx, hideMode 3")).alignmentX(Component.LEFT_ALIGNMENT);
            heading.setFont(titleFont());
            heading.setForeground(textColor());
            hint.setFont(subtitleFont());
            hint.setForeground(mutedColor());
            ARXTextBinding.onEDT(title.value(), value -> {
                heading.setText(value);
                remember(value);
            });
            remember(title.source());
            if (subtitle == null) {
                hint.setVisible(false);
            } else {
                ARXTextBinding.onEDT(subtitle.value(), value -> {
                    hint.setText(value);
                    remember(value);
                });
                remember(subtitle.source());
            }
            add(header(heading, hint, accessory), "growx, wmax " + MAXIMUM_COLUMN);
        }

        /** Places a small action, typically an icon button, beside the section heading. */
        public Section accessory(Component component) {
            accessory.removeAll();
            if (component != null) {
                accessory.add(component);
            }
            accessory.revalidate();
            accessory.repaint();
            return this;
        }

        /** Appends a card built from the given rows. */
        public Card addCard(Row... entries) {
            return addCard(List.of(entries));
        }

        /** Appends a card built from the given rows. */
        public Card addCard(List<Row> entries) {
            Card card = new Card(entries);
            parts.add(card);
            attach(card);
            return card;
        }

        /** Appends a component which brings its own chrome, e.g. a pair of preview tiles. */
        public Block addContent(Component component, String... keywords) {
            Block block = new Block(component, List.of(keywords), pendingGroup);
            pendingGroup = null;
            parts.add(block);
            attach(block);
            return block;
        }

        /** Appends a heading above the next block, e.g. "Other options". */
        public void addGroup(Text group) {
            remember(group.source());
            pendingGroup = group.source();
            ARXTextBinding.onEDT(group.value(), this::remember);
        }

        /** Appends a heading above the next block. */
        public void addGroup(String group) {
            addGroup(Text.of(group));
        }

        /** The identifier this section registered under. */
        public String id() {
            return id;
        }

        /**
         * Applies a query: cards drop the rows which do not answer, blocks hide themselves unless
         * the query names the page or a card next to them still shows something. Returns whether
         * the page shows anything.
         */
        public boolean filter(String needle) {
            boolean named = needle.isEmpty() || matches(needle);
            boolean anyCard = false;
            for (JComponent part : parts) {
                if (part instanceof Card card) {
                    // Every card has to run through the filter: writing this as
                    // `anyCard = anyCard || card.filter(...)` short-circuits once one card matched
                    // and leaves the later cards stuck in their previous hidden state.
                    boolean shown = card.filter(named ? "" : needle);
                    anyCard = anyCard || shown;
                }
            }
            boolean any = anyCard;
            for (JComponent part : parts) {
                if (part instanceof Block block) {
                    // A block belongs to the page: it stays while a card next to it answers, so a
                    // search for "theme" keeps the tile grid with the theme rows above it.
                    boolean visible = named || anyCard || block.matches(needle);
                    block.visible(visible);
                    any = any || visible;
                }
            }
            visible(any);
            revalidate();
            return any;
        }

        private boolean matches(String needle) {
            String query = needle.toLowerCase(Locale.ROOT);
            for (String term : terms) {
                if (term.toLowerCase(Locale.ROOT).contains(query)) {
                    return true;
                }
            }
            return false;
        }

        private void remember(String value) {
            if (value != null && !value.isBlank()) {
                terms.add(value);
            }
        }

        private void attach(JComponent part) {
            if (pendingGroup != null && part instanceof Block) {
                // A group heading belongs to the block below it, so both share the block's terms.
                remember(pendingGroup);
            }
            add(part, "growx, gaptop 18, wmax " + MAXIMUM_COLUMN);
            revalidate();
            repaint();
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        /** Packs the two heading labels, and any accessory actions, into the section's top row. */
        private static JComponent header(JLabel heading, JLabel hint, JComponent accessory) {
            ARXFlexPanel text = new ARXFlexPanel().vertical().gap(0);
            text.add(heading);
            text.add(hint, "gaptop 4");
            ARXFlexPanel block = new ARXFlexPanel().gap(10);
            block.add(text, "growx, pushx");
            block.add(accessory, "aligny top");
            return block;
        }
    }

    private static final int DEFAULT_RAIL_WIDTH = 246;

    private static final int MINIMUM_COLUMN = 360;

    private static final int MAXIMUM_COLUMN = 720;

    private static final int SCROLL_STEP = 32;

    private final ARXNavList rail = new ARXNavList();

    private final Map<String, Section> sections = new LinkedHashMap<>();

    private final JPanel document = new JPanel(new MigLayout("insets 0, gap 0, flowy, fillx, hideMode 3")) {

        /** Keeps the reading column within the same width bounds as before. */
        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            size.width = Math.min(MAXIMUM_COLUMN, Math.max(MINIMUM_COLUMN, size.width));
            return size;
        }
    };

    private final JPanel column;

    private final JLabel none = new JLabel();

    /** The next row index in the document column. */
    private int documentRow;

    private final JScrollPane scroll;

    private final JPanel searchPane = new JPanel(new MigLayout("insets 10 30, gap 0, hideMode 3"));

    private ARXSearchField search;

    private String appliedQuery = "";

    private Timer glide;

    private int target;

    private boolean animating;

    public ARXSettingsPane() {
        this("Settings", DEFAULT_RAIL_WIDTH);
    }

    public ARXSettingsPane(String railTitle) {
        this(Variable.of(railTitle), DEFAULT_RAIL_WIDTH);
    }

    /** A rail whose heading follows a variable, e.g. a translated sentence. */
    public ARXSettingsPane(Variable<String> railTitle) {
        this(railTitle, DEFAULT_RAIL_WIDTH);
    }

    public ARXSettingsPane(String railTitle, int railWidth) {
        this(Variable.of(railTitle), railWidth);
    }

    private ARXSettingsPane(Variable<String> railTitle, int railWidth) {
        layout(new MigLayout("insets 0, gap 0, hideMode 3")).opaque(true).background(pageColor());

        rail.setSection(railTitle.get());
        ARXTextBinding.onEDT(railTitle, rail::setSection);
        rail.setOnSelect(this::show);
        ARXSectionListPanel railPane = new ARXSectionListPanel(rail.scrolled());
        railPane.opaque(true)
                .background(navColor())
                .border(BorderFactory.createMatteBorder(0, 0, 0, 1, hairlineColor()))
                .padding(20, 16, 16, 16)
                .minimumSize(new Dimension(railWidth, 0))
                .preferredSize(new Dimension(railWidth, 0))
                .maximumSize(new Dimension(railWidth, Integer.MAX_VALUE));
        add(railPane, "dock west, growy");

        document.setOpaque(false);
        document.setAlignmentX(Component.LEFT_ALIGNMENT);
        document.setMinimumSize(new Dimension(MINIMUM_COLUMN, 0));
        document.setMaximumSize(new Dimension(MAXIMUM_COLUMN, Integer.MAX_VALUE));
        none.setFont(labelFont());
        none.setForeground(mutedColor());
        none.setHorizontalAlignment(SwingConstants.LEFT);
        none.setBorder(BorderFactory.createEmptyBorder(6, 2, 6, 2));
        none.setVisible(false);
        // The hint lives in the document itself: the flow skips invisible components, so it only
        // takes space when a query truly leaves nothing on screen.
        attach(none, 0);
        // The hint already holds row 0, so the pages start below it.
        documentRow = 1;

        column = new DocumentViewport();
        column.setOpaque(false);
        column.add(document, "growx, pushx");

        scroll = new ARXScrollPane(column).opaque(false).background(pageColor());
        scroll.getVerticalScrollBar().setUnitIncrement(SCROLL_STEP);
        scroll.getVerticalScrollBar().addAdjustmentListener(event -> {
            if (!animating) {
                trackVisible(event.getValue() + 60);
            }
        });
        glide = new Timer(16, event -> glideScrollBar());

        searchPane.setBackground(pageColor());
        searchPane.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, hairlineColor()));
        searchPane.setVisible(false);

        JPanel content = new JPanel(new MigLayout("insets 16 30 20 30, hideMode 3"));
        content.setOpaque(false);
        content.add(scroll, "grow, push");
        JPanel right = new JPanel(new MigLayout("insets 0, gap 0, hideMode 3"));
        right.setOpaque(false);
        right.add(searchPane, "dock north, growx");
        right.add(content, "grow, push");
        add(right, "grow, push");
        InspectorSupport.register(this);
    }

    /** Keeps the right edge of every settings section inside the viewport as the window narrows. */
    private static final class DocumentViewport extends JPanel implements Scrollable {
        DocumentViewport() {
            super(new MigLayout("insets 0, gap 0, fillx, hideMode 3"));
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return SCROLL_STEP;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(SCROLL_STEP, visible.height - SCROLL_STEP);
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

    @Override
    public void removeNotify() {
        // A glide is short-lived, but a settings pane can be replaced while it runs; do not let the
        // timer keep the removed panel alive.
        if (glide != null) {
            glide.stop();
        }
        super.removeNotify();
    }

    /**
     * Installs the search field in its own pane above the document. Typing narrows every page to
     * the rows which answer to the query, hides the pages and rail entries left empty, and glides
     * to the first hit; clearing the field restores the whole document. Both captions follow their
     * variables, so the field reads in the current language, and Ctrl+F reaches it from anywhere
     * inside the page.
     */
    public final void search(Text placeholder, Text noneMessage) {
        search = new ARXSearchField(placeholder.display(), null);
        search.setFont(labelFont());
        search.onTextChanged(() -> {
            String query = search.query();
            if (!query.equals(appliedQuery)) {
                filter(query);
            }
        });
        ARXTextBinding.onEDT(placeholder.value(), search::setPlaceholder);
        ARXTextBinding.onEDT(noneMessage.value(), none::setText);
        search.setPreferredSize(new Dimension(340, 30));
        searchPane.add(search, "aligny center");
        searchPane.setVisible(true);
        pinSearchPaneHeight();
        searchPane.revalidate();
        searchPane.repaint();
    }

    /** Reveals and focuses the settings search field. */
    public final void focusSearch() {
        if (search != null) {
            search.reveal();
        }
    }

    /** Restores the full settings document before navigating to a specific section. */
    public final void clearSearch() {
        if (search != null && !search.getText().isEmpty()) {
            search.setText("");
        }
        if (!appliedQuery.isEmpty()) {
            filter("");
        }
    }

    /**
     * Places a component at the right edge of the search row. Danaan uses this for the actions which
     * apply to the whole settings page, keeping them on the same line as the search field.
     *
     * @param component the accessory, e.g. a small toolbar of icon buttons
     */
    public final void searchAccessory(Component component) {
        searchPane.add(component, "pushx, alignx right, aligny center");
        pinSearchPaneHeight();
        searchPane.revalidate();
        searchPane.repaint();
    }

    /**
     * A MigLayout dock gives up height when the scrolling document below asks for more than the
     * viewport can show; without a minimum the search field is crushed to a few pixels. The pane's
     * content is a single fixed-height row, so its preferred height is its floor.
     */
    private void pinSearchPaneHeight() {
        searchPane.setMinimumSize(new Dimension(0, searchPane.getPreferredSize().height));
    }

    /** Applies a query to the document; an empty query shows everything again. */
    public void filter(String needle) {
        String query = needle == null ? "" : needle.trim();
        appliedQuery = query;
        // Filtering rebuilds cards and rail rows, and removing a component from the tree hands its
        // focus elsewhere. Remember who had it, and give it back when the query is done.
        Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        String first = null;
        for (Map.Entry<String, Section> entry : sections.entrySet()) {
            boolean visible = entry.getValue().filter(query);
            rail.setVisible(entry.getKey(), visible);
            if (visible && first == null) {
                first = entry.getKey();
            }
        }
        none.setVisible(first == null && !query.isEmpty());
        if (first != null) {
            rail.setSelected(first);
            show(first);
        } else {
            // Nothing to anchor on: take the hint into view instead of leaving the old position.
            scroll.getVerticalScrollBar().setValue(0);
        }
        document.revalidate();
        column.revalidate();
        scroll.revalidate();
        scroll.repaint();
        restoreFocus(owner);
    }

    /**
     * Puts the focus back where it was before the rebuild, as long as that component is still on
     * screen. Without this, typing one character into the search field ends the edit: the card
     * layout takes the field's rows away and Swing moves the focus on.
     */
    private void restoreFocus(Component owner) {
        if (owner == null || owner == this || !owner.isShowing()) {
            return;
        }
        if (KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() != owner) {
            owner.requestFocusInWindow();
        }
    }

    /** The query currently in the search field. */
    public String query() {
        return search == null ? "" : search.query();
    }

    /** Registers a page: a rail entry, an anchored section heading and the scroll tracking. */
    public Section addSection(String id, Text title, Text subtitle, Icon icon) {
        Section section = new Section(id, title, subtitle);
        sections.put(id, section);
        // The gap between pages comes from the cell constraint below: an unconstrained strut would
        // simply become another flow cell and fight the spacing.
        attach(section, documentRow++);
        ARXNavList.Row entry = rail.add(id, title.display(), icon);
        ARXTextBinding.onEDT(title.value(), text -> {
            if (entry != null) {
                entry.setTitle(text);
            }
        });
        return section;
    }

    /** Selects the rail entry and glides the document to that section. */
    public void show(String id) {
        rail.setSelected(id);
        Section section = sections.get(id);
        if (section == null || !section.isVisible()) {
            return;
        }
        JScrollBar bar = scroll.getVerticalScrollBar();
        int limit = Math.max(0, bar.getMaximum() - bar.getVisibleAmount());
        target = Math.min(sectionTop(section), limit);
        if (bar.getValue() == target) {
            animating = false;
            return;
        }
        animating = true;
        glide.restart();
    }

    /** The section currently nearest the top of the viewport. */
    public String getSelected() {
        return rail.getSelected();
    }

    /** One settings row: caption and description on the left, control vertically centred right. */
    public static Row row(Text caption, Text description, Component control) {
        return new Row(caption == null ? null : caption.value(), description == null ? null : description.value(), control);
    }

    /** A row whose caption is translated live and whose description is a plain label. */
    public static Row row(Text caption, String description, Component control) {
        return new Row(caption.value(), description == null || description.isEmpty() ? null : Variable.of(description), control);
    }

    /** A row whose text never changes: captions and descriptions are searchable as written. */
    public static Row row(String caption, String description, Component control) {
        return new Row(Variable.of(caption), Variable.of(description), control);
    }

    /** Stacks rows with hairlines between them, the usual body of a card. */
    public static JPanel rows(Component... entries) {
        ARXFlexPanel panel = new ARXFlexPanel().vertical().gap(0);
        for (Component entry : entries) {
            panel.add(entry, "growx");
        }
        return panel;
    }

    /** A hairline between rows. */
    public static JPanel divider() {
        JPanel line = new ARXDivider();
        line.setAlignmentX(Component.LEFT_ALIGNMENT);
        return line;
    }

    /** A muted, right-aligned value label used in information rows. */
    public static JLabel value(String text) {
        JLabel label = new JLabel(text);
        label.setFont(valueFont());
        label.setForeground(mutedColor());
        label.setHorizontalAlignment(SwingConstants.RIGHT);
        return label;
    }

    /** A value label whose text follows a variable, e.g. a translated status. */
    public static JLabel value(Variable<String> text) {
        JLabel label = value("");
        ARXTextBinding.onEDT(text, label::setText);
        return label;
    }

    /**
     * Puts a component in the next row of the document column. The gap between pages is carried by
     * the cell rather than a strut.
     */
    private void attach(JComponent component, int row) {
        document.add(component, row > 0 && component != none ? "growx, gaptop 36, wmax " + MAXIMUM_COLUMN
                : "growx, wmax " + MAXIMUM_COLUMN);
        document.revalidate();
        document.repaint();
    }

    /** Moves the bar a fraction closer to the target, always landing on it without overshoot. */
    private void glideScrollBar() {
        JScrollBar bar = scroll.getVerticalScrollBar();
        int current = bar.getValue();
        int remaining = target - current;
        if (Math.abs(remaining) <= 2) {
            bar.setValue(target);
            animating = false;
            glide.stop();
            return;
        }
        int step = (int) Math.copySign(Math.max(8, Math.abs(remaining) * 0.3), remaining);
        // Clamping the step to the target is essential: a fixed minimum step would otherwise
        // oscillate around the destination forever and keep the animation flag stuck on.
        int next = step > 0 ? Math.min(current + step, target) : Math.max(current + step, target);
        bar.setValue(next);
        if (bar.getValue() == current) {
            // The layout has not settled yet and the bar cannot move; stop instead of spinning.
            animating = false;
            glide.stop();
        }
    }

    /** Highlights the rail entry which owns the section nearest the top of the viewport. */
    private void trackVisible(int position) {
        String current = null;
        for (Map.Entry<String, Section> entry : sections.entrySet()) {
            Section section = entry.getValue();
            if (!section.isVisible()) {
                continue;
            }
            if (sectionTop(section) <= position) {
                current = entry.getKey();
            } else {
                break;
            }
        }
        if (current != null) {
            rail.setSelected(current);
        }
    }

    private int sectionTop(Section section) {
        return SwingUtilities.convertPoint(section, 0, 0, column).y;
    }

    private static Color pageColor() {
        return color(BACKGROUND, new Color(0xF7F8FA));
    }

    private static Color navColor() {
        return color(NAV_BACKGROUND, new Color(0xF1F3F6));
    }

    private static Color surfaceColor() {
        return color(SURFACE, Color.WHITE);
    }

    private static Color hairlineColor() {
        return color(HAIRLINE, new Color(0xE2E5EA));
    }

    private static Color textColor() {
        return color(TEXT, new Color(0x25282D));
    }

    private static Color mutedColor() {
        return color(TEXT_MUTED, new Color(0x7B818B));
    }

    private static Color color(String key, Color fallback) {
        Color value = UIManager.getColor(key);
        return value == null ? fallback : value;
    }

    private static Font titleFont() {
        return uiFont(FONT_TITLE, Font.BOLD, 19);
    }

    private static Font subtitleFont() {
        return uiFont(FONT_SUBTITLE, Font.PLAIN, 12);
    }

    private static Font labelFont() {
        return uiFont(FONT_LABEL, Font.PLAIN, 13);
    }

    private static Font hintFont() {
        return uiFont(FONT_HINT, Font.PLAIN, 11);
    }

    private static Font valueFont() {
        return uiFont(FONT_VALUE, Font.PLAIN, 12);
    }

    private static Font uiFont(String key, int style, int size) {
        Font value = UIManager.getFont(key);
        if (value != null) {
            return value;
        }
        Font base = UIManager.getFont("defaultFont");
        String family = base == null ? Font.SANS_SERIF : base.getFamily();
        return new Font(family, style, size);
    }

}
