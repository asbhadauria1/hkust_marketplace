package com.hkust.marketplace.controllers.seller;

import com.hkust.marketplace.models.DealType;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.services.StatsService;
import com.hkust.marketplace.ui.MetricCard;
import com.hkust.marketplace.ui.Ui;
import com.hkust.marketplace.utils.Format;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.DoubleBinding;
import javafx.geometry.Pos;
import javafx.scene.chart.*;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.*;
import javafx.util.StringConverter;

import java.util.*;

/**
 * UC-S07 View Seller Statistics (Task 2.8): summary figures, a bar chart comparing the views and
 * requests of each listing (which listings attract buyers) and a pie chart of completed deals by
 * type (how items are passed on). A listing can be selected to see its own figures.
 */
final class SellerStatsView extends VBox {
    // Chart sizes in lines of the axis font, so they follow the font size and the number of listings.
    /** Room for the chart's title, legend, axis and padding. */
    private static final double CHART_FRAME_LINES = 11;
    /** Room for one listing's two bars and the gap after them. */
    private static final double LINES_PER_LISTING = 4;
    /** The pie chart is square, between these sizes, and otherwise as tall as the bar chart. */
    private static final double PIE_MIN_LINES = 16, PIE_MAX_LINES = 24;

    SellerStatsView(Session session) {
        super(18);
        StatsService.SellerStats st = Services.get().stats().forSeller(session);
        String rating = st.averageRating().isPresent()
                ? String.format("%.1f ★", st.averageRating().getAsDouble()) : "—";
        FlowPane metrics = new FlowPane(14, 14,
                new MetricCard("Listings", String.valueOf(st.listings()), "#003974"),
                new MetricCard("Total views", String.valueOf(st.views()), "#1565c0"),
                new MetricCard("Requests received", String.valueOf(st.requests()), "#A68137"),
                new MetricCard("Completed deals", String.valueOf(st.finishedDeals()), "#2e7d32"),
                new MetricCard("Average rating (" + st.ratingCount() + ")", rating, "#A68137"));
        getChildren().addAll(metrics, Ui.muted("Requests: " + Format.plural(st.offers(), "offer") + " · "
                + Format.plural(st.borrowRequests(), "borrow request") + " · " + Format.plural(st.claims(), "claim")));

        if (!st.hasActivity()) {
            getChildren().add(Ui.card(6, Ui.bold("No activity yet"),
                    Ui.muted("The charts will appear once your listings receive views, requests or deals.")));
            return;
        }

        // Horizontal bars: each listing gets a row labelled with its full title, so long or
        // similar titles stay readable and never share a bar.
        NumberAxis x = new NumberAxis();
        CategoryAxis y = new CategoryAxis();
        x.setLabel("Count");
        x.setMinorTickVisible(false);
        x.setTickLabelFormatter(new NumberAxis.DefaultFormatter(x) {
            // Only whole numbers are labelled. The axis adds up steps such as 0.1 to place its ticks, so a
            // whole number can arrive as 0.9999999999999999: with small counts (a new marketplace) an exact
            // test would leave the axis without a single label but 0.
            @Override public String toString(Number n) {
                double v = n.doubleValue(), whole = Math.rint(v);
                return Math.abs(v - whole) < 1e-9 ? String.valueOf((long) whole) : "";
            }
        });
        x.setAnimated(false); // animated axes lose their tick labels when data is added up front
        y.setAnimated(false);
        BarChart<Number, String> bar = new BarChart<>(x, y);
        bar.setAnimated(false);
        bar.setTitle("Views and requests per listing");
        XYChart.Series<Number, String> views = new XYChart.Series<>();
        views.setName("Views");
        XYChart.Series<Number, String> requests = new XYChart.Series<>();
        requests.setName("Requests");
        List<StatsService.ListingStats> listings = st.perListing();
        List<String> names = uniqueTitles(listings);
        for (int i = listings.size() - 1; i >= 0; i--) { // the axis runs upwards: first listing on top
            views.getData().add(new XYChart.Data<>(listings.get(i).views(), names.get(i)));
            requests.getData().add(new XYChart.Data<>(listings.get(i).requests(), names.get(i)));
        }
        bar.getData().addAll(List.of(views, requests));
        DoubleBinding barHeight = Bindings.createDoubleBinding(() -> y.getTickLabelFont().getSize()
                * (CHART_FRAME_LINES + LINES_PER_LISTING * listings.size()), y.tickLabelFontProperty());
        bar.minHeightProperty().bind(barHeight);
        bar.prefHeightProperty().bind(barHeight);
        VBox barCard = Ui.card(0, bar);
        VBox.setVgrow(bar, Priority.ALWAYS);
        HBox.setHgrow(barCard, Priority.ALWAYS);

        VBox pieCard;
        if (st.finishedDeals() > 0) {
            PieChart pie = new PieChart();
            pie.setAnimated(false);
            // The title sits above the chart, so the card is as wide as the title and it is never cut off.
            Label title = new Label("Completed deals by type");
            title.getStyleClass().add("chart-title");
            for (DealType t : DealType.values()) {
                long n = st.finishedByType().get(t);
                if (n > 0) pie.getData().add(new PieChart.Data(t.sellerLabel() + " (" + n + ")", n));
            }
            DoubleBinding pieSize = Bindings.createDoubleBinding(() -> {
                double line = y.getTickLabelFont().getSize();
                return Math.max(PIE_MIN_LINES * line, Math.min(barHeight.get(), PIE_MAX_LINES * line));
            }, barHeight, y.tickLabelFontProperty());
            pie.minWidthProperty().bind(pieSize);
            pie.prefWidthProperty().bind(pieSize);
            pie.prefHeightProperty().bind(pieSize);
            pieCard = Ui.card(0, title, pie);
            pieCard.setAlignment(Pos.TOP_CENTER);
        } else {
            pieCard = Ui.card(6, Ui.bold("Completed deals by type"), Ui.muted("No completed deals yet."));
        }
        getChildren().addAll(new HBox(16, barCard, pieCard), listingDetail(st));
    }

    /** Full titles, with " (2)", " (3)"… added to repeats so every listing keeps its own bar. */
    static List<String> uniqueTitles(List<StatsService.ListingStats> listings) {
        Set<String> used = new HashSet<>();
        List<String> names = new ArrayList<>();
        for (StatsService.ListingStats l : listings) {
            String name = l.title();
            for (int n = 2; !used.add(name); n++) name = l.title() + " (" + n + ")";
            names.add(name);
        }
        return names;
    }

    private VBox listingDetail(StatsService.SellerStats st) {
        ComboBox<StatsService.ListingStats> pick = Ui.combo(st.perListing(), "Choose a listing");
        pick.setConverter(new StringConverter<>() {
            @Override public String toString(StatsService.ListingStats l) { return l == null ? "" : l.title(); }
            @Override public StatsService.ListingStats fromString(String s) { return null; }
        });
        pick.setMaxWidth(Region.USE_PREF_SIZE); // as wide as the longest title
        Label out = Ui.muted("");
        pick.valueProperty().addListener((o, a, l) -> out.setText(l == null ? "" : !l.hasActivity()
                ? "This listing has no activity yet."
                : Format.plural(l.views(), "view") + " · " + Format.plural(l.offers(), "offer") + " · "
                + Format.plural(l.borrowRequests(), "borrow request") + " · " + Format.plural(l.claims(), "claim")
                + " · " + Format.plural(l.finishedDeals(), "completed deal") + " · status " + l.status().label()));
        HBox row = new HBox(10, pick, out);
        row.setAlignment(Pos.CENTER_LEFT);
        return Ui.card(10, Ui.title("Listing details"), row);
    }
}
