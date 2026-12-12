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

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListSelectionModel;

import laevatain.component.ARXButton;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXList;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.media.Tag;
import tuatha.de.danaan.media.store.LibraryTasks;
/**
 * Edits one-way links between tags. Linking {@code 井上和彦 → 漫画} makes folders tagged with the
 * former show up in a search for the latter; the reverse is not implied.
 */
final class TagLinkEditor extends JDialog {
    private final LibraryTasks tasks;
    private final Runnable onChange;
    private final DefaultListModel<Tag> sourceModel = new DefaultListModel<>();
    private final ARXList<Tag> sources = new ARXList<>(sourceModel);
    private final ARXFlexPanel targetList = new ARXFlexPanel().vertical().gap(0);
    private final List<Entry> targets = new ArrayList<>();
    private final JLabel reverse = new ARXLabel();
    TagLinkEditor(Window owner, LibraryTasks tasks, Runnable onChange) {
        super(owner, "タグの結びつけ", java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        this.tasks = tasks;
        this.onChange = onChange;
        // The heading, the two lists and the footer stack vertically; the insets hold the padding.
        setLayout(new MigLayout("insets 18 18 14 18, gap 0, hideMode 3"));
        ARXFlexPanel header = new ARXFlexPanel().vertical().gap(0);
        JLabel title = new ARXLabel("タグの結びつけ");
        title.setFont(Theme.font(Font.BOLD, 18));
        title.setForeground(Theme.TEXT);
        JLabel hint = new ARXLabel("<html>左のタグを右のタグに結びつけます。例えば「井上和彦」→「漫画」とすると、"
                + "「漫画」で検索したときに井上和彦のフォルダも見つかります。結びつきは一方通行です。</html>");
        hint.setFont(Theme.font(Font.PLAIN, 11));
        hint.setForeground(Theme.MUTED);
        hint.setBorder(BorderFactory.createEmptyBorder(4, 0, 12, 0));
        header.add(title);
        header.add(hint);
        add(header, "dock north, growx");
        sources.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        sources.setFont(Theme.font(Font.PLAIN, 13));
        sources.setBackground(Theme.SURFACE);
        sources.setForeground(Theme.TEXT);
        sources.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                if (value instanceof Tag tag) {
                    setText(tag.name());
                    setIcon(Icons.tag(13, TagColors.of(tag.name())));
                }
                return this;
            }
        });
        sources.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                loadTargets();
            }
        });
        ARXScrollPane sourceScroll = new ARXScrollPane(sources)
                .border(BorderFactory.createLineBorder(Theme.BORDER)).preferredSize(190, 320);
        targetList.setOpaque(false);
        ARXScrollPane targetScroll = new ARXScrollPane(targetList)
                .border(BorderFactory.createLineBorder(Theme.BORDER)).preferredSize(260, 320);
        JPanel center = new ARXPanel(new MigLayout("insets 0, gap 14 0, filly, hideMode 3", "[grow,fill][grow,fill]"));
        center.setOpaque(false);
        ARXFlexPanel left = new ARXFlexPanel().vertical().gap(6);
        left.add(new ARXLabel("元になるタグ"));
        left.fill(sourceScroll);
        ARXFlexPanel right = new ARXFlexPanel().vertical().gap(6);
        right.add(new ARXLabel("結びつける先"));
        right.fill(targetScroll);
        center.add(left, "grow");
        center.add(right, "grow");
        add(center, "grow, push");
        reverse.setFont(Theme.font(Font.PLAIN, 11));
        reverse.setForeground(Theme.MUTED);
        JButton save = new ARXButton("保存", Icons.check(14, Color.WHITE), ARXButton.Variant.PRIMARY, this::save)
                .font(Theme.font(Font.BOLD, 12)).focusable(true);
        JButton close = new ARXButton("閉じる", null, ARXButton.Variant.SECONDARY, this::dispose)
                .font(Theme.font(Font.PLAIN, 12)).focusable(true);
        ARXFlexPanel footer = new ARXFlexPanel().gap(0).padding(12, 0, 0, 0);
        footer.add(reverse);
        ARXFlexPanel actions = new ARXFlexPanel().gap(8);
        actions.add(close);
        actions.add(save);
        footer.spacer();
        footer.add(actions);
        footer.setBorder(BorderFactory.createEmptyBorder(12, 0, 0, 0));
        add(footer, "dock south, growx");
        loadSources();
        setSize(new Dimension(520, 500));
        setLocationRelativeTo(owner);
    }
    private void loadSources() {
        Tag selected = sources.getSelectedValue();
        tasks.query(() -> tasks.library().tags(), tags -> {
            if (tags == null) {
                return;
            }
            sourceModel.clear();
            for (Tag tag : tags) {
                sourceModel.addElement(tag);
            }
            if (!sourceModel.isEmpty()) {
                sources.setSelectedIndex(0);
            }
            if (selected != null) {
                for (int i = 0; i < sourceModel.size(); i++) {
                    if (sourceModel.get(i).id() == selected.id()) {
                        sources.setSelectedIndex(i);
                        break;
                    }
                }
            }
            loadTargets();
        });
    }
    private void loadTargets() {
        Tag source = sources.getSelectedValue();
        targets.clear();
        targetList.removeAll();
        reverse.setText("");
        if (source == null) {
            return;
        }
        long sourceId = source.id();
        tasks.query(() -> {
            List<Tag> linked = tasks.library().linkedTargets(sourceId);
            List<Tag> all = tasks.library().tags();
            List<Tag> incoming = tasks.library().linkedSources(sourceId);
            return new TargetData(linked, all, incoming);
        }, data -> {
            if (data == null) {
                return;
            }
            Tag current = sources.getSelectedValue();
            if (current == null || current.id() != sourceId) {
                return;
            }
            for (Tag tag : data.all()) {
                if (tag.id() == sourceId) {
                    continue;
                }
                JCheckBox box = new ARXCheckBox(tag.name(),
                        data.linked().stream().anyMatch(item -> item.id() == tag.id()));
                box.setOpaque(false);
                box.setFont(Theme.font(Font.PLAIN, 12));
                box.setForeground(Theme.TEXT);
                box.setAlignmentX(LEFT_ALIGNMENT);
                targets.add(new Entry(tag, box));
                targetList.add(box);
            }
            if (!data.incoming().isEmpty()) {
                List<String> names = data.incoming().stream().map(Tag::name).toList();
                reverse.setText("このタグを指すタグ: " + String.join(", ", names));
            }
            targetList.revalidate();
            targetList.repaint();
        });
    }
    private void save() {
        Tag source = sources.getSelectedValue();
        if (source == null) {
            return;
        }
        List<Long> ids = new ArrayList<>();
        for (Entry entry : targets) {
            if (entry.box().isSelected()) {
                ids.add(entry.tag().id());
            }
        }
        long sourceId = source.id();
        tasks.execute(() -> tasks.library().setTagLinks(sourceId, ids), () -> {
            onChange.run();
            dispose();
        });
    }
    private record TargetData(List<Tag> linked, List<Tag> all, List<Tag> incoming) {
    }
    private record Entry(Tag tag, JCheckBox box) {
    }
}
