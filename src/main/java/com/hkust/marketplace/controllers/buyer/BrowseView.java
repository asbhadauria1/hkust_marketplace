package com.hkust.marketplace.controllers.buyer;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.ListingService.BrowseQuery;
import com.hkust.marketplace.services.ListingService.Sort;
import com.hkust.marketplace.services.Services;
import com.hkust.marketplace.services.ValidationException;
import com.hkust.marketplace.ui.*;
import com.hkust.marketplace.utils.Format;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.List;

/**
 * UC-B03 Browse Marketplace (Task 1.3): the live listings, newest first, as cards showing every
 * field Task 1.3 lists. The buyer searches by keyword (title or description), filters by
 * category, type, condition and price range, and sorts by date or price; the list follows each
 * change and keeps the other criteria. Selecting a card opens the listing's detail page (UC-B04).
 */
final class BrowseView extends VBox {
    /** What a price box accepts while typing: an optional minus (so A3 can be shown), digits, two decimals. */
    private static final String PRICE_TYPING = "-?\\d{0,7}(\\.\\d{0,2})?";

    private final Session session;
    private final BuyerDashboardController shell;
    private final TextField keyword = Filters.search("Search title or description…", this::refresh);
    private final ComboBox<Category> category = Filters.choice(Category.class, "All categories", this::refresh);
    private final ComboBox<ListingType> type = Filters.choice(ListingType.class, "All types", this::refresh);
    private final ComboBox<ItemCondition> condition = Filters.choice(ItemCondition.class, "Any condition", this::refresh);
    private final TextField minPrice = priceField("Min price (HK$)");
    private final TextField maxPrice = priceField("Max price (HK$)");
    private final ComboBox<Sort> sort = sortBox();
    private final Label error = Ui.errorLine();
    private final Label summary = Ui.muted("");
    private final FlowPane grid = new FlowPane(16, 16);
    private final VBox results = new VBox();
    /** True while Clear filters resets the controls, so the list is rebuilt once, not per control. */
    private boolean clearing;

    BrowseView(Session session, BuyerDashboardController shell) {
        super(12);
        this.session = session;
        this.shell = shell;
        Button clear = Ui.button("Clear filters", "btn-outline", "btn-sm");
        clear.setOnAction(e -> clear());
        Label priceNote = Ui.small("A price range shows Sell listings only.");
        HBox foot = new HBox(10, summary, Ui.hgrow(), priceNote);
        foot.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(Filters.bar(keyword, category, type, condition, minPrice, maxPrice, sort, clear),
                error, foot, results);
    }

    private TextField priceField(String prompt) {
        TextField f = Filters.search(prompt, this::refresh);
        f.setTextFormatter(new TextFormatter<String>(c -> c.getControlNewText().matches(PRICE_TYPING) ? c : null));
        return f;
    }

    private ComboBox<Sort> sortBox() {
        ComboBox<Sort> c = Ui.enumCombo(Sort.class, "Sort", null);
        c.setValue(Sort.NEWEST);
        c.setMaxWidth(Region.USE_PREF_SIZE);
        c.valueProperty().addListener((o, a, b) -> refresh());
        return c;
    }

    private void clear() {
        clearing = true;
        try {
            keyword.clear();
            minPrice.clear();
            maxPrice.clear();
            category.setValue(null);
            type.setValue(null);
            condition.setValue(null);
            sort.setValue(Sort.NEWEST);
        } finally {
            clearing = false;
        }
        refresh();
    }

    /** Runs the search again with the current keyword, filters and order. */
    void refresh() {
        if (clearing) return;
        BigDecimal min, max;
        try {
            min = price(minPrice);
            max = price(maxPrice);
        } catch (NumberFormatException e) {
            show(List.of(), "Enter the prices as numbers, such as 50 or 49.50.");
            return;
        }
        Sort order = sort.getValue() == null ? Sort.NEWEST : sort.getValue();
        try {
            show(Services.get().listings().browse(session, new BrowseQuery(keyword.getText(), category.getValue(),
                    type.getValue(), min, max, condition.getValue(), order)), null);
        } catch (ValidationException e) { // A3: Invalid Price Range
            show(List.of(), e.getMessage());
        }
    }

    /** The amount in a price box, null when it is empty; throws if it holds something like "-" or ".". */
    private static BigDecimal price(TextField f) {
        if (f.getText().isBlank()) return null;
        return Ui.amount(f.getText()).orElseThrow(NumberFormatException::new);
    }

    private void show(List<Listing> listings, String problem) {
        Ui.showError(error, problem);
        if (problem != null) {
            summary.setText("");
            results.getChildren().clear();
            return;
        }
        boolean filtered = !keyword.getText().isBlank() || category.getValue() != null || type.getValue() != null
                || condition.getValue() != null || !minPrice.getText().isBlank() || !maxPrice.getText().isBlank();
        if (listings.isEmpty()) {
            summary.setText("");
            boolean anyLive = !filtered || !Services.get().listings().browse(session, BrowseQuery.all()).isEmpty();
            results.getChildren().setAll(anyLive && filtered
                    ? new EmptyState("🔎", "No listing matches", "Change the keyword or the filters, or clear them.") // A2
                    : new EmptyState("🛍", "There are currently no listings",                                      // A1
                    "New listings appear here once the administrator approves them."));
            return;
        }
        summary.setText(Format.plural(listings.size(), "listing") + (filtered ? (listings.size() == 1 ? " matches" : " match") : ""));
        grid.getChildren().setAll(listings.stream().map(this::card).toList());
        if (results.getChildren().size() != 1 || results.getChildren().get(0) != grid) results.getChildren().setAll(grid);
    }

    private ListingCard card(Listing l) {
        ListingCard card = new ListingCard(l);
        Button open = Ui.button("View details", "btn-primary", "btn-sm");
        open.setOnAction(e -> shell.showListing(l.getId()));
        card.getChildren().add(open);
        BuyerUi.clickable(card, () -> shell.showListing(l.getId()));
        return card;
    }
}
