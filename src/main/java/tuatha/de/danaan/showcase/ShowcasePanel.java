/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.showcase;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;

import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXContextMenu;
import laevatain.component.ARXDialog;
import laevatain.component.ARXFileChooser;
import laevatain.component.ARXLabel;
import laevatain.component.ARXList;
import laevatain.component.ARXMenuItem;
import laevatain.component.ARXMultiComboBox;
import laevatain.component.ARXPopup;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXSplitPane;
import laevatain.component.ARXSpinner;
import laevatain.component.ARXTable;
import laevatain.component.ARXTextField;
import laevatain.component.ARXToast;
import laevatain.component.ARXToggle;
import laevatain.component.ARXToggleButton;
import laevatain.component.ARXWrapLabel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.util.ThemedColor;
import net.miginfocom.swing.MigLayout;

/** Interactive ARX demos grouped by use, with feedback in the status bar. */
public final class ShowcasePanel extends JPanel {

    private static final String IDLE_STATUS = "操作するとここに結果が表示されます";

    private final ARXLabel status = new ARXLabel(IDLE_STATUS);

    private final List<ARXPopup> popups = new ArrayList<>();

    public ShowcasePanel() {
        super(new BorderLayout());
        setBackground(Theme.BACKGROUND);

        add(header(), BorderLayout.NORTH);
        add(new ARXScrollPane(body()).background(Theme.BACKGROUND), BorderLayout.CENTER);
        add(statusBar(), BorderLayout.SOUTH);
    }

    // ------------------------------------------------------------------
    // page structure
    // ------------------------------------------------------------------

    private JComponent header() {
        JPanel header = new JPanel(new MigLayout("insets 22 24 16 24, gap 0 4, wrap 1", "[grow,fill]"));
        header.setBackground(Theme.BACKGROUND);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        header.add(label("ARX コンポーネント", Theme.font(Font.BOLD, 11), Theme.ACCENT));
        header.add(label("UI ショーケース", Theme.font(Font.BOLD, 24), Theme.TEXT));
        header.add(wrapped("ウィジェットを操作すると、結果が画面下部に表示されます。", Theme.font(Font.PLAIN, 12), Theme.MUTED), "wmin 0");
        return header;
    }

    private JComponent body() {
        JPanel body = new ScrollBody();
        body.setBackground(Theme.BACKGROUND);

        body.add(section("入力・操作", Icons.pencil(16, Theme.ACCENT)), "span, wrap");
        body.add(new Card("ボタン", "バリエーション・アイコン付き・無効状態", buttons()), "sgy cardHeights");
        body.add(new Card("入力", "テキスト・検索・ボタン付き入力・単一選択・複数選択", inputs()), "sgy cardHeights");
        body.add(new Card("スイッチ", "オン／オフの切り替え", switches()), "sgy cardHeights");
        body.add(new Card("トグルボタン", "複数の選択肢から1つを選ぶセグメント", toggleButtons()), "sgy cardHeights");
        body.add(new Card("タイポグラフィ", "文字の階層とアイコン付きラベル", typography()), "sgy cardHeights");

        body.add(section("通知・オーバーレイ", Icons.grid(16, Theme.ACCENT)), "newline, span, wrap, gaptop 8");
        body.add(new Card("ポップアップ", "アンカーの上下左右に開きます", popupDemo()), "sgy cardHeights");
        body.add(new Card("コンテキストメニュー", "右クリックでサブメニューやラジオ選択を試せます", contextMenu()), "sgy cardHeights");
        body.add(new Card("ダイアログ", "情報表示と確認操作", dialogDemo()), "sgy cardHeights");
        body.add(new Card("トースト", "四隅への通知と進捗表示・キャンセル", toastDemo()), "sgy cardHeights");

        body.add(section("データ・レイアウト", Icons.folder(16, Theme.ACCENT)), "newline, span, wrap, gaptop 8");
        body.add(new Card("リスト", "項目を選択すると結果が表示されます", listWidget()), "sgy cardHeights");
        body.add(new Card("テーブル", "検索で絞り込み、列見出しで並べ替え", table()), "sgy cardHeights");
        body.add(new Card("分割ペイン", "項目を選択し、仕切りをドラッグして幅を調整", splitPaneDemo()), "sgy cardHeights");
        body.add(new Card("ファイル選択", "ファイルやフォルダを選ぶシステムダイアログ", fileChooserDemo()), "sgy cardHeights");
        return body;
    }

    private static JComponent section(String text, Icon icon) {
        ARXLabel heading = new ARXLabel(text, icon, SwingConstants.LEADING);
        heading.setFont(Theme.font(Font.BOLD, 14));
        heading.setForeground(Theme.TEXT);
        heading.setIconTextGap(8);
        return heading;
    }

    private JComponent statusBar() {
        JPanel bar = new JPanel(new MigLayout("insets 6 24, gap 12", "[][grow,fill][]"));
        bar.setBackground(Theme.BACKGROUND);
        bar.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        bar.add(label("操作結果", Theme.font(Font.BOLD, 11), Theme.ACCENT));
        status.setFont(Theme.font(Font.PLAIN, 12));
        status.setForeground(Theme.TEXT);
        bar.add(status, "wmin 0");
        bar.add(new ARXButton("クリア", null, ARXButton.Variant.SECONDARY, () -> report(IDLE_STATUS)));
        return bar;
    }

    // ------------------------------------------------------------------
    // card contents
    // ------------------------------------------------------------------

    private JComponent buttons() {
        JPanel column = transparent(new MigLayout("insets 0, gap 10", "[grow,fill]"));

        JPanel variants = transparent(new MigLayout("insets 0, gap 8, wrap 2", "[grow,fill,sg btn][grow,fill,sg btn]"));
        variants.add(button("プライマリ", ARXButton.Variant.PRIMARY));
        variants.add(button("セカンダリ", ARXButton.Variant.SECONDARY));
        variants.add(button("ティント", ARXButton.Variant.TINTED));
        variants.add(button("デンジャー", ARXButton.Variant.DANGER));
        ARXButton disabled = button("無効", ARXButton.Variant.PRIMARY);
        disabled.setEnabled(false);
        variants.add(disabled);
        column.add(variants, "wrap");

        JPanel icons = transparent(new MigLayout("insets 0, gap 8, wrap 3", "[grow,fill,sg icon][grow,fill,sg icon][grow,fill,sg icon]"));
        icons.add(button("追加", Icons.plus(), ARXButton.Variant.SECONDARY));
        icons.add(button("更新", Icons.refresh(), ARXButton.Variant.SECONDARY));
        icons.add(button("削除", Icons.trash(14, Theme.DANGER), ARXButton.Variant.DANGER));
        column.add(icons, "growx");
        return column;
    }

    private JComponent inputs() {
        JPanel form = transparent(new MigLayout("insets 0, gap 12 10", "[72!][grow,fill]"));

        ARXTextField text = new ARXTextField("テキストを入力して Enter", 18);
        text.onAction(() -> report("テキスト: " + text.getText()));
        form.add(fieldLabel("テキスト"));
        form.add(text, "growx, wmin 0, wrap");

        ARXTextField withButtonField = new ARXTextField("パスを入力して Enter", 18);
        withButtonField.onAction(() -> report("ボタン付きテキスト: " + withButtonField.getText()));
        ARXButton fieldAction = new ARXButton("参照", Icons.folder(14, Theme.MUTED), ARXButton.Variant.SECONDARY,
                () -> report("ボタン付きテキスト: " + withButtonField.getText()));
        JPanel withButton = transparent(new MigLayout("insets 0, gap 6", "[grow,fill][]"));
        withButton.add(withButtonField, "growx, wmin 0");
        withButton.add(fieldAction);
        form.add(fieldLabel("ボタン付き"));
        form.add(withButton, "growx, wmin 0, wrap");

        ARXSearchField search = new ARXSearchField("検索キーワード", Icons.search());
        search.onAction(() -> report("検索: " + search.getText()));
        form.add(fieldLabel("検索"));
        form.add(search, "growx, wmin 0, wrap");

        ARXComboBox<String> combo = new ARXComboBox<>(new String[] {"one", "two", "three"});
        combo.addActionListener(event -> report("コンボボックス: " + combo.getSelectedItem()));
        form.add(fieldLabel("選択"));
        form.add(combo, "growx, wmin 0, wrap");

        String[] many = new String[30];
        for (int i = 0; i < many.length; i++) {
            many[i] = "アイテム " + (i + 1);
        }
        ARXComboBox<String> manyCombo = new ARXComboBox<>(many);
        manyCombo.addActionListener(event -> report("多数の選択: " + manyCombo.getSelectedItem()));
        form.add(fieldLabel("多数の選択"));
        form.add(manyCombo, "growx, wmin 0, wrap");

        ARXMultiComboBox<String> multiCombo = new ARXMultiComboBox<>(new String[] {"りんご", "バナナ", "ぶどう", "みかん", "いちご", "もも"});
        multiCombo.onSelectionChange(values -> report("複数選択: " + values));
        form.add(fieldLabel("複数選択"));
        form.add(multiCombo, "growx, wmin 0");
        return form;
    }

    private JComponent switches() {
        JPanel rows = transparent(new MigLayout("insets 0, gap 0 14", "[grow,fill][]"));

        ARXToggle toggle = new ARXToggle(false);
        toggle.onChange(event -> report("トグル: " + (toggle.isSelected() ? "ON" : "OFF")));
        rows.add(label("トグルスイッチ", Theme.font(Font.PLAIN, 13), Theme.TEXT));
        rows.add(toggle, "wrap");

        ARXCheckBox box = new ARXCheckBox("チェックボックス", false);
        box.onChange(event -> report("チェックボックス: " + (box.isSelected() ? "ON" : "OFF")));
        rows.add(box, "span 2, wrap");

        ARXCheckBox disabled = new ARXCheckBox("無効なチェックボックス", true);
        disabled.setEnabled(false);
        rows.add(disabled, "span 2");
        return rows;
    }

    private JComponent toggleButtons() {
        JPanel rows = transparent(new MigLayout("insets 0, gap 0 12, wrap 1"));

        ARXToggleButton<String> mode = new ARXToggleButton<>("名前順", "日付順", "サイズ順");
        mode.onSelected(value -> report("トグルボタン: " + value));
        rows.add(mode);

        ARXToggleButton<String> disabled = new ARXToggleButton<>("左", "右");
        disabled.setEnabled(false);
        rows.add(disabled);
        return rows;
    }

    private JComponent listWidget() {
        ARXList<String> list = new ARXList<>(new String[] {"りんご", "バナナ", "ぶどう", "みかん", "いちご", "もも"});
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                report("リスト: " + list.getSelectedValue());
            }
        });
        ARXScrollPane pane = new ARXScrollPane(list);
        pane.setPreferredSize(new Dimension(0, 150));
        return pane;
    }

    private JComponent table() {
        DefaultTableModel model = new DefaultTableModel(new Object[][] {
                {"海辺", "写真", 24}, {"散歩", "写真", 8}, {"花火", "動画", 3},
                {"夜景", "写真", 12}, {"旅の記録", "動画", 5}, {"庭", "写真", 16}
        }, new Object[] {"名前", "種類", "件数"}) {
            @Override
            public Class<?> getColumnClass(int column) {
                return column == 2 ? Integer.class : String.class;
            }

            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        ARXTable table = new ARXTable(model);
        TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
        table.setRowSorter(sorter);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(event -> {
            int row = table.getSelectedRow();
            if (!event.getValueIsAdjusting() && row >= 0) {
                report("テーブル: " + table.getValueAt(row, 0));
            }
        });

        ARXSearchField search = new ARXSearchField("名前・種類を検索", Icons.search());
        ARXLabel count = fieldLabel(model.getRowCount() + " 件");
        search.onTextChanged(() -> {
            String query = search.getText().strip();
            sorter.setRowFilter(query.isEmpty() ? null : RowFilter.regexFilter("(?iu)" + Pattern.quote(query), 0, 1));
            count.setText(table.getRowCount() + " / " + model.getRowCount() + " 件");
        });
        JPanel column = transparent(new MigLayout("insets 0, gap 8, wrap 1", "[grow,fill]"));
        column.add(search, "wmin 0");
        column.add(new ARXScrollPane(table), "height 150!, wmin 0");
        column.add(count);
        return column;
    }

    private JComponent splitPaneDemo() {
        String[] names = {"写真", "動画", "資料"};
        String[] details = {"旅行や日常の写真をまとめたサンプルです。", "短いクリップや撮影素材のサンプルです。", "制作メモや参考資料のサンプルです。"};
        ARXList<String> list = new ARXList<>(names);
        ARXLabel title = label(names[0], Theme.font(Font.BOLD, 13), Theme.TEXT);
        ARXWrapLabel detail = wrapped(details[0], Theme.font(Font.PLAIN, 12), Theme.MUTED);
        JPanel preview = transparent(new MigLayout("insets 10, wrap 1", "[grow,fill]"));
        preview.add(title);
        preview.add(detail, "wmin 0");
        list.setSelectedIndex(0);
        list.addListSelectionListener(event -> {
            int index = list.getSelectedIndex();
            if (!event.getValueIsAdjusting() && index >= 0) {
                title.setText(names[index]);
                detail.setText(details[index]);
                report("分割ペイン: " + names[index]);
            }
        });
        ARXSplitPane split = new ARXSplitPane(JSplitPane.HORIZONTAL_SPLIT, new ARXScrollPane(list), preview);
        split.setContinuousLayout(true);
        split.setDividerLocation(84);
        split.setPreferredSize(new Dimension(0, 150));
        return split;
    }

    private JComponent fileChooserDemo() {
        JPanel column = transparent(new MigLayout("insets 0, gap 8, wrap 1", "[grow,fill]"));
        ARXWrapLabel result = wrapped("選択されていません", Theme.font(Font.PLAIN, 12), Theme.MUTED);
        column.add(new ARXButton("ファイルを選ぶ", Icons.image(), ARXButton.Variant.SECONDARY,
                () -> chooseFile(ARXFileChooser.FILES_ONLY, result)));
        column.add(new ARXButton("フォルダを選ぶ", Icons.folder(), ARXButton.Variant.SECONDARY,
                () -> chooseFile(ARXFileChooser.DIRECTORIES_ONLY, result)));
        column.add(result, "wmin 0");
        return column;
    }

    private void chooseFile(int mode, ARXWrapLabel result) {
        ARXFileChooser chooser = new ARXFileChooser("showcase");
        chooser.setFileSelectionMode(mode);
        if (chooser.showOpenDialog(this) == ARXFileChooser.APPROVE_OPTION) {
            String path = chooser.getSelectedFile().getAbsolutePath();
            result.setText(path);
            report("ファイル選択: " + path);
        } else {
            report("ファイル選択をキャンセルしました");
        }
    }

    private JComponent typography() {
        JPanel column = transparent(new MigLayout("insets 0, gap 0 6", "[grow,fill]"));
        column.add(label("見出しテキスト", Theme.font(Font.BOLD, 18), Theme.TEXT), "wrap");
        column.add(wrapped("本文テキスト。読みやすさを基準にした標準の大きさです。", Theme.font(Font.PLAIN, 13), Theme.TEXT), "wrap, wmin 0");
        column.add(label("補足の説明テキスト", Theme.font(Font.PLAIN, 12), Theme.MUTED), "wrap, gapbottom 8");

        ARXLabel icon = new ARXLabel("アイコン付きラベル", Icons.folder(16, Theme.MUTED), SwingConstants.LEFT);
        icon.setFont(Theme.font(Font.PLAIN, 12));
        icon.setForeground(Theme.TEXT);
        column.add(icon);
        return column;
    }

    private JComponent popupDemo() {
        JPanel column = transparent(new MigLayout("insets 0, gap 0 14", "[grow,fill]"));

        JPanel sides = transparent(new MigLayout("insets 0, gap 8, wrap 2", "[grow,fill,sg side][grow,fill,sg side]"));
        sides.add(popupButton("上", ARXPopup.Side.TOP));
        sides.add(popupButton("下", ARXPopup.Side.BOTTOM));
        sides.add(popupButton("左", ARXPopup.Side.LEFT));
        sides.add(popupButton("右", ARXPopup.Side.RIGHT));
        column.add(sides, "wrap");

        ARXToggle slide = new ARXToggle(false);
        slide.onChange(event -> {
            ARXPopup.Animation animation = slide.isSelected() ? ARXPopup.Animation.HORIZONTAL : ARXPopup.Animation.DIRECTIONAL;
            popups.forEach(popup -> popup.animation(animation));
            report("ポップアップのアニメーション: " + (slide.isSelected() ? "横スライド" : "アンカーから展開"));
        });
        JPanel option = transparent(new MigLayout("insets 0, gap 10", "[grow,fill][]"));
        option.add(label("横スライドで開く", Theme.font(Font.PLAIN, 13), Theme.TEXT));
        option.add(slide);
        column.add(option);
        return column;
    }

    private JComponent contextMenu() {
        JPopupMenu menu = ARXContextMenu.of(m -> {
            m.menu(I.translate("Open"), Icons.folder()).action(() -> report("コンテキストメニュー: 開く"));
            m.menu(I.translate("Copy"), Icons.clipboard())
                    .action(() -> report("コンテキストメニュー: コピー"));
            m.separator();
            m.menu(I.translate("Sort"), Icons.sortOrder(), sub -> {
                for (String order : new String[] {"By name", "By date", "By size"}) {
                    var label = I.translate(order);
                    sub.radio(label).selected(order.equals("By name")).action(() -> report("並べ替え: " + label.get()));
                }
            });
            m.separator();
            m.menu(I.translate("Disabled item"), Icons.close()).disableWhen(true);
            m.menu(I.translate("Delete"), Icons.trash(14, Theme.DANGER)).action(() -> report("コンテキストメニュー: 削除"));
        });

        ARXButton trigger = new ARXButton("ここを右クリック", null, ARXButton.Variant.SECONDARY, () -> report("左クリックです。右クリックでメニューが開きます"));
        trigger.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                showMenu(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                showMenu(event);
            }

            private void showMenu(MouseEvent event) {
                if (event.isPopupTrigger()) {
                    report("コンテキストメニューを開きました");
                    menu.show(event.getComponent(), event.getX(), event.getY());
                }
            }
        });
        JPanel row = transparent(new MigLayout("insets 0", "[grow,fill]"));
        row.add(trigger, "growx");
        return row;
    }

    private JComponent dialogDemo() {
        JPanel row = transparent(new MigLayout("insets 0, gap 10", "[][]"));
        row.add(new ARXButton("情報ダイアログ", null, ARXButton.Variant.SECONDARY, () -> messageDialog("情報", "これは ARXDialog のサンプルです。", false)));
        row.add(new ARXButton("確認ダイアログ", null, ARXButton.Variant.SECONDARY, () -> messageDialog("確認", "この操作を実行しますか？", true)));
        return row;
    }

    private void messageDialog(String title, String message, boolean confirm) {
        JPanel content = transparent(new MigLayout("insets 4, gap 12", "[grow,fill]"));
        content.add(label(message, Theme.font(Font.PLAIN, 13), Theme.TEXT));

        ARXDialog dialog = new ARXDialog(this, content).title(title);
        Runnable ok = () -> report("ダイアログ: OK を押しました");
        if (confirm) {
            dialog.confirm(ok);
        } else {
            dialog.acknowledge(ok);
        }
        dialog.show();
    }

    private JComponent toastDemo() {
        JPanel column = transparent(new MigLayout("insets 0, gap 10", "[grow,fill]"));
        ARXComboBox<ARXToast.Corner> corner = new ARXComboBox<>(ARXToast.Corner.values());
        corner.setSelectedItem(ARXToast.Corner.BOTTOM_RIGHT);
        ARXSpinner seconds = new ARXSpinner(3).range(0, 60);
        ARXSpinner maximum = new ARXSpinner(5).range(1, 10);
        JPanel options = transparent(new MigLayout("insets 0, gap 8, wrap 2", "[][grow,fill]"));
        options.add(fieldLabel("表示位置"));
        options.add(corner);
        options.add(fieldLabel("表示時間 (秒・0で固定)"));
        options.add(seconds);
        options.add(fieldLabel("通知の上限"));
        options.add(maximum);
        column.add(options, "wrap");

        JPanel actions = transparent(new MigLayout("insets 0, gap 8", "[grow,fill,sg toast][grow,fill,sg toast][grow,fill,sg toast]"));
        actions.add(new ARXButton("通知", null, ARXButton.Variant.SECONDARY, () -> {
            ARXToast.setMaxToasts(maximum.intValue());
            showNotice((ARXToast.Corner) corner.getSelectedItem(), seconds(seconds));
        }));
        actions.add(new ARXButton("進捗タスク", null, ARXButton.Variant.SECONDARY, () -> showProgress((ARXToast.Corner) corner
                .getSelectedItem())));
        actions.add(new ARXButton("画面端", null, ARXButton.Variant.SECONDARY, () -> {
            ARXToast.setMaxToasts(maximum.intValue());
            showScreenNotice((ARXToast.Corner) corner.getSelectedItem(), seconds(seconds));
        }));
        column.add(actions, "growx, wrap");

        column.add(fieldLabel("重大度"), "wrap");
        JPanel severities = transparent(new MigLayout("insets 0, gap 8",
                "[grow,fill,sg severity][grow,fill,sg severity][grow,fill,sg severity][grow,fill,sg severity]"));
        for (ARXToast.Severity severity : ARXToast.Severity.values()) {
            severities.add(new ARXButton(I.translate(severity.label()).get(), severity.icon(14),
                    ARXButton.Variant.SECONDARY, () -> {
                        ARXToast.setMaxToasts(maximum.intValue());
                        showSeverity(severity, (ARXToast.Corner) corner.getSelectedItem(), seconds(seconds));
                    }));
        }
        column.add(severities, "growx");
        return column;
    }

    private static int seconds(ARXSpinner spinner) {
        return spinner.intValue() * 1000;
    }

    private void showSeverity(ARXToast.Severity severity, ARXToast.Corner corner, int timeout) {
        String message = switch (severity) {
        case INFO -> "通常のお知らせです。";
        case SUCCESS -> "処理が完了しました。";
        case WARNING -> "確認が必要な項目があります。";
        case ERROR -> "操作に失敗しました。";
        };
        new ARXToast(this, corner == null ? ARXToast.Corner.BOTTOM_RIGHT : corner).timeout(timeout)
                .show(severity, message);
    }

    private void showNotice(ARXToast.Corner corner, int timeout) {
        new ARXToast(this, corner == null ? ARXToast.Corner.BOTTOM_RIGHT : corner).timeout(timeout)
                .show("お知らせ", "これはトースト通知です。", Icons.check(14, Theme.ACCENT));
    }

    private void showScreenNotice(ARXToast.Corner corner, int timeout) {
        new ARXToast(this, corner == null ? ARXToast.Corner.BOTTOM_RIGHT : corner).screen()
                .timeout(timeout)
                .show("画面端の通知", "アプリの外、ディスプレイの端に表示します。", Icons.check(14, Theme.ACCENT));
    }

    private void showProgress(ARXToast.Corner corner) {
        SwingWorker<Integer, Void> worker = new SwingWorker<>() {
            @Override
            protected Integer doInBackground() throws Exception {
                for (int i = 0; i <= 100; i++) {
                    if (isCancelled()) {
                        return 0;
                    }
                    setProgress(i);
                    Thread.sleep(40);
                }
                return 100;
            }
        };
        new ARXToast(this, corner == null ? ARXToast.Corner.BOTTOM_RIGHT : corner).show(worker, "ファイルを処理中");
        worker.execute();
    }

    // ------------------------------------------------------------------
    // widgets
    // ------------------------------------------------------------------

    private ARXButton button(String text, ARXButton.Variant variant) {
        return button(text, null, variant);
    }

    private ARXButton button(String text, Icon icon, ARXButton.Variant variant) {
        return new ARXButton(text, icon, variant, () -> report(text + " ボタンを押しました"));
    }

    private JMenuItem menuItem(String text, Icon icon, Runnable action) {
        ARXMenuItem item = new ARXMenuItem(text, icon);
        item.addActionListener(event -> action.run());
        return item;
    }

    private ARXButton popupButton(String text, ARXPopup.Side side) {
        ARXPopup[] holder = new ARXPopup[1];
        ARXButton button = new ARXButton(text, null, ARXButton.Variant.SECONDARY, () -> {
            report("ポップアップを開きました(" + text + ")");
            holder[0].show();
        });
        holder[0] = buildPopup(button, side);
        popups.add(holder[0]);
        return button;
    }

    private ARXPopup buildPopup(Component owner, ARXPopup.Side side) {
        return new ARXPopup(owner, () -> {
            JPanel panel = transparent(new MigLayout("insets 6, gap 4, fillx", "[fill]", "[]"));
            for (String text : new String[] {"項目 1", "項目 2", "項目 3"}) {
                ARXButton item = new ARXButton(text, null, ARXButton.Variant.SECONDARY, () -> report("ポップアップ項目: " + text));
                item.setForeground(ThemedColor.of("PopupMenu.foreground", Color.WHITE));
                panel.add(item, "wrap, growx");
            }
            return panel;
        }).size(150, 120).anchor(owner, side).gap(8);
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private void report(String message) {
        status.setText(message);
        status.setToolTipText(message);
    }

    private static ARXWrapLabel wrapped(String text, Font font, Color color) {
        ARXWrapLabel label = new ARXWrapLabel();
        label.setText(text);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    private static ARXLabel label(String text, Font font, Color color) {
        ARXLabel label = new ARXLabel(text);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    private static ARXLabel fieldLabel(String text) {
        return label(text, Theme.font(Font.PLAIN, 12), Theme.MUTED);
    }

    private static JPanel transparent(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setOpaque(false);
        return panel;
    }

    // ------------------------------------------------------------------
    // building blocks
    // ------------------------------------------------------------------

    /** A rounded surface with a title, a one-line description and one block of content. */
    private static final class Card extends JPanel {

        private static final int ARC = 16;

        Card(String title, String description, JComponent content) {
            super(new MigLayout("insets 16, gap 0 6, wrap 1", "[grow,fill]"));
            setOpaque(false);
            add(label(title, Theme.font(Font.BOLD, 14), Theme.TEXT), "gapbottom 2");
            add(wrapped(description, Theme.font(Font.PLAIN, 12), Theme.MUTED), "gapbottom 8, wmin 0");
            add(content, "wmin 0");
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                g.setColor(Theme.SURFACE);
                g.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), ARC, ARC));
                g.setColor(Theme.BORDER);
                g.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, ARC - 1, ARC - 1));
            } finally {
                g.dispose();
            }
        }
    }

    /** The scrolled page: follows the viewport's width so the grid never scrolls sideways. */
    private static final class ScrollBody extends JPanel implements Scrollable {

        private int columns;

        ScrollBody() {
            super(new MigLayout());
            updateColumns(2);
        }

        @Override
        public Dimension getPreferredSize() {
            JScrollPane scroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
            if (scroll != null && scroll.getWidth() > 0) {
                int width = scroll.getWidth() - scroll.getVerticalScrollBar().getPreferredSize().width;
                int count = width >= 1440 ? 4 : width >= 740 ? 2 : 1;
                if (columns != count) {
                    updateColumns(count);
                    // Wrapped labels report their new heights after the grid has laid them out.
                    SwingUtilities.invokeLater(scroll::revalidate);
                }
            }
            return super.getPreferredSize();
        }

        private void updateColumns(int count) {
            columns = count;
            MigLayout layout = (MigLayout) getLayout();
            layout.setLayoutConstraints("insets 16 24 24 24, gap 14, fillx, wrap " + count);
            layout.setColumnConstraints("[0,grow,fill,sg cards]".repeat(count));
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(24, (orientation == SwingConstants.VERTICAL ? visible.height : visible.width) - 24);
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
}
