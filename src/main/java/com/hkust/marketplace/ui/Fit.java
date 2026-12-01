package com.hkust.marketplace.ui;

import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.Observable;
import javafx.geometry.Orientation;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.control.skin.TableColumnHeader;
import javafx.scene.layout.Pane;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.stage.Screen;

import java.time.LocalDate;
import java.util.Arrays;

/**
 * Sizes controls to their content instead of fixed pixel sizes, for every portal: text is
 * measured in the font the control is actually styled with, so nothing is cut off whatever the
 * data, the font or the screen. Design sizes that are not content (card widths, photo frames)
 * live in styles.css in em units, so they follow the font size too.
 */
public final class Fit {
    private Fit() { }

    /** Width of {@code text} in {@code font}. */
    public static double textWidth(String text, Font font) {
        Text t = new Text(text == null ? "" : text);
        if (font != null) t.setFont(font);
        return Math.ceil(t.getLayoutBounds().getWidth());
    }

    // ---------------------------------------------------------------- text fields

    /** A search box at least as wide as its prompt. */
    public static TextField searchField(String prompt) {
        return new PromptField(prompt);
    }

    /**
     * A text field never narrower than its prompt text, measured in the field's own font when it
     * is laid out, and always with room to type a short word.
     */
    public static final class PromptField extends TextField {
        /** Room to type, in characters of the field's font (so it scales with the font). */
        private static final int MIN_COLUMNS = 8;

        public PromptField(String prompt) {
            setPromptText(prompt);
            setPrefColumnCount(MIN_COLUMNS);
        }

        @Override protected double computePrefWidth(double height) {
            return Math.max(super.computePrefWidth(height),
                    snappedLeftInset() + textWidth(getPromptText(), getFont()) + snappedRightInset());
        }
    }

    /**
     * Makes {@code field} exactly wide enough for the longest of {@code samples} (e.g. "00:00:00"
     * for a time) or its prompt, in the font and padding it is styled with; it follows them if
     * the stylesheet changes.
     */
    public static void widthForText(TextField field, String... samples) {
        InvalidationListener fit = o -> {
            double widest = Arrays.stream(samples).mapToDouble(s -> textWidth(s, field.getFont())).max().orElse(0);
            widest = Math.max(widest, textWidth(field.getPromptText(), field.getFont()));
            // One more character's width keeps the caret clear of the border.
            double caret = textWidth("0", field.getFont());
            field.setPrefWidth(field.snappedLeftInset() + widest + caret + field.snappedRightInset());
        };
        field.fontProperty().addListener(fit);
        field.insetsProperty().addListener(fit);
        field.promptTextProperty().addListener(fit);
        fit.invalidated(null);
    }

    /**
     * A date picker whose text box fits its prompt and the longest date it can show (the picker's
     * skin passes its prompt to the text box, which widthForText follows).
     */
    public static DatePicker dateField(DatePicker picker) {
        // 28 Dec: the widest day and month numbers, whatever the date format.
        widthForText(picker.getEditor(), picker.getConverter().toString(LocalDate.of(LocalDate.now().getYear(), 12, 28)));
        return picker;
    }

    // ---------------------------------------------------------------- dialogs

    /** Share of the screen a dialog may take before its content scrolls. */
    private static final double MAX_SCREEN_WIDTH = 0.6, MAX_SCREEN_HEIGHT = 0.8;

    /**
     * A scroll pane for dialog content that is exactly as large as its content (measured when it
     * is laid out, so with the real fonts) but never larger than most of the screen.
     */
    public static ScrollPane dialogContent(Node content) {
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        ScrollPane sp = new ScrollPane(content) {
            @Override protected double computePrefWidth(double height) {
                return Math.min(super.computePrefWidth(height), screen.getWidth() * MAX_SCREEN_WIDTH);
            }

            @Override protected double computePrefHeight(double width) {
                // Wrapped text is as tall as the width it gets, so measure it at this pane's width.
                double w = width >= 0 ? width : computePrefWidth(-1);
                return Math.min(super.computePrefHeight(w), screen.getHeight() * MAX_SCREEN_HEIGHT);
            }
        };
        sp.setFitToWidth(true);
        sp.getStyleClass().add("page-scroll");
        return sp;
    }

    // ---------------------------------------------------------------- tables

    /**
     * Makes every column of {@code table} at least as wide as its widest cell or its header,
     * measured with the table's own cell factories, styles and fonts, so no value is ever cut off.
     * When the columns fit, extra width is shared out among them; when they do not (a narrow
     * window), the table scrolls sideways instead of squeezing them. Call it after the items
     * change; if the table is not on screen yet, it runs as soon as it is.
     */
    public static <S> void columns(TableView<S> table) {
        if (table.getScene() == null || !(table.getParent() instanceof Pane host)) {
            table.sceneProperty().addListener(new InvalidationListener() {
                @Override public void invalidated(Observable o) {
                    if (table.getScene() == null) return;
                    table.sceneProperty().removeListener(this);
                    Platform.runLater(() -> columns(table)); // after the scene graph change completes
                }
            });
            return;
        }
        table.applyCss(); // creates the skin and the column headers if needed
        table.layout();
        Label probe = new Label(); // a stand-in cell: same style class, so same font and padding
        probe.getStyleClass().add("table-cell");
        probe.setManaged(false);
        host.getChildren().add(probe);
        try {
            for (TableColumn<S, ?> col : table.getColumns()) {
                double width = Math.max(headerWidth(table, col), widestCell(table, col, probe));
                col.setMinWidth(width);
                col.setPrefWidth(width);
            }
        } finally {
            host.getChildren().remove(probe);
        }
        if (table.getProperties().putIfAbsent("fit-columns", Boolean.TRUE) == null) {
            table.widthProperty().addListener(o -> chooseResizePolicy(table)); // once per table
        }
        chooseResizePolicy(table);
    }

    /** The widest cell of the column: each row is rendered by the column's own cell factory. */
    private static <S, T> double widestCell(TableView<S> table, TableColumn<S, T> col, Label probe) {
        TableCell<S, T> cell = col.getCellFactory().call(col);
        TableRow<S> row = new TableRow<>();
        row.updateTableView(table);
        cell.updateTableView(table);
        cell.updateTableColumn(col);
        cell.updateTableRow(row);
        double widest = 0;
        for (int i = 0; i < table.getItems().size(); i++) {
            row.updateIndex(i);
            cell.updateIndex(i);
            probe.setText(cell.getText());
            probe.setGraphic(cell.getGraphic());
            probe.applyCss();
            widest = Math.max(widest, probe.prefWidth(-1));
        }
        probe.setGraphic(null);
        return Math.ceil(widest);
    }

    /** Width of the column's header: its title, room for the sort arrow, and the header's padding. */
    private static double headerWidth(TableView<?> table, TableColumn<?, ?> col) {
        for (Node n : table.lookupAll(".column-header")) {
            if (n instanceof TableColumnHeader header && header.getTableColumn() == col) {
                Node label = header.lookup(".label");
                double title = label == null ? 0 : label.prefWidth(-1);
                double arrow = label instanceof Labeled l ? l.getFont().getSize() : 0; // shown when sorted by it
                return Math.ceil(header.snappedLeftInset() + title + arrow + header.snappedRightInset());
            }
        }
        return 0;
    }

    /**
     * Fill mode (columns stretched to the table's width) only works while the columns fit: it
     * never shows a horizontal scroll bar, so it would cut off the last column. When they do not
     * fit, the columns keep their widths and the table scrolls sideways.
     */
    private static void chooseResizePolicy(TableView<?> table) {
        double needed = table.getColumns().stream().mapToDouble(TableColumn::getMinWidth).sum();
        double vertical = table.lookupAll(".scroll-bar").stream()
                .filter(n -> n instanceof ScrollBar sb && sb.getOrientation() == Orientation.VERTICAL && sb.isVisible())
                .mapToDouble(n -> ((ScrollBar) n).getWidth()).sum();
        double available = table.getWidth() - table.snappedLeftInset() - table.snappedRightInset() - vertical;
        var policy = needed <= available ? TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS
                : TableView.UNCONSTRAINED_RESIZE_POLICY;
        if (table.getColumnResizePolicy() != policy) table.setColumnResizePolicy(policy);
    }
}
