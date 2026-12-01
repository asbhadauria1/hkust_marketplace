package com.hkust.marketplace.ui;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.services.ListingDraft;
import com.hkust.marketplace.services.ListingService;
import com.hkust.marketplace.utils.AppConfig;
import com.hkust.marketplace.utils.Format;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The listing form (UC-S09 Enter Listing Details), shared by the seller's Create / Edit Listing
 * (Tasks 2.3, 2.4) and the Admin's Add / Edit Listing (Task 3.7). The listing type is chosen
 * first and shows only the fields that apply; changing it clears price or lending duration.
 */
public final class ListingForm extends VBox {
    private final ComboBox<ListingType> type = Ui.enumCombo(ListingType.class, "Choose Sell, Lend or Give Away", null);
    private final TextField title = new TextField();
    private final ComboBox<Category> category = Ui.enumCombo(Category.class, "Category", null);
    private final ComboBox<ItemCondition> condition = Ui.enumCombo(ItemCondition.class, "Condition", null);
    private final TextArea description = new TextArea();
    private final TextField price = new TextField();
    private final DurationField lending = new DurationField();
    private final ComboBox<MeetupLocation> meetup = Ui.enumCombo(MeetupLocation.class, "Meet-up location", null);
    private final PhotoPicker photos = new PhotoPicker();
    private final VBox priceRow = Ui.field("Price (HK$) *", price);
    private final VBox lendingRow = Ui.field("Maximum lending duration * (at least "
            + Format.duration(AppConfig.MIN_BORROW) + ")", lending);
    private final Label errors = new Label();
    private static final String NOT_A_NUMBER = "Price must be a number, such as 150 or 99.50.";

    public ListingForm() {
        super(12);
        title.setPromptText("What are you listing?");
        description.setPromptText("Describe the item, its condition, anything a buyer should know");
        description.setPrefRowCount(4);
        description.setWrapText(true);
        price.setPromptText("e.g. 150");
        price.textProperty().addListener((o, a, b) -> {
            if (!b.matches("\\d{0,7}(\\.\\d{0,2})?")) price.setText(a);
        });
        errors.getStyleClass().add("form-errors");
        errors.setWrapText(true);
        errors.setManaged(false);
        errors.setVisible(false);
        type.valueProperty().addListener((o, a, b) -> {
            if (a != null && a != b) {
                price.clear();
                lending.clear();
            }
            showTypeFields();
        });
        getChildren().addAll(
                Ui.field("Listing type *", type),
                Ui.field("Item name *", title),
                Ui.field("Category *", category),
                Ui.field("Condition *", condition),
                Ui.field("Description *", description),
                priceRow, lendingRow,
                Ui.field("Meet-up location *", meetup),
                Ui.field("Photos (up to " + AppConfig.MAX_PHOTOS + ", JPG or PNG)", photos),
                errors);
        showTypeFields();
    }

    private void showTypeFields() {
        ListingType t = type.getValue();
        for (var row : List.of(priceRow, lendingRow)) {
            boolean show = row == priceRow ? t == ListingType.SELL : t == ListingType.LEND;
            row.setVisible(show);
            row.setManaged(show);
        }
    }

    /** Fills the form from an existing listing (edit). */
    public void load(Listing l) {
        type.setValue(l.getListingType());
        title.setText(l.getTitle());
        category.setValue(l.getCategory());
        condition.setValue(l.getCondition());
        description.setText(l.getDescription());
        price.setText(l.getPrice() == null ? "" : l.getPrice().stripTrailingZeros().toPlainString());
        lending.setValue(l.getLendingDuration());
        meetup.setValue(l.getMeetupLocation());
        photos.setPhotos(l.getPhotos().stream().map(p -> Path.of(p.getImageFile())).toList());
    }

    public ListingDraft draft() {
        BigDecimal p = Ui.amount(price.getText()).orElse(null);
        return new ListingDraft(type.getValue(), title.getText(), description.getText(), category.getValue(),
                condition.getValue(), p, lending.getValue(), meetup.getValue(), photos.getPhotos());
    }

    /** The draft if valid; otherwise shows every problem, highlights empty required fields and returns empty. */
    public Optional<ListingDraft> validDraft() {
        ListingDraft d = draft();
        List<String> problems = new ArrayList<>(ListingService.validate(d));
        if (d.type() == ListingType.SELL && !price.getText().isBlank() && d.price() == null) {
            problems.removeIf(e -> e.startsWith("Price")); // typed, but not a number (e.g. just ".")
            problems.add(NOT_A_NUMBER);
        }
        mark(type, d.type() == null);
        mark(title, d.title() == null || d.title().isBlank());
        mark(category, d.category() == null);
        mark(condition, d.condition() == null);
        mark(description, d.description() == null || d.description().isBlank());
        mark(meetup, d.meetupLocation() == null);
        mark(price, d.type() == ListingType.SELL && problems.stream().anyMatch(e -> e.startsWith("Price")));
        mark(lending, d.type() == ListingType.LEND && problems.stream().anyMatch(e -> e.startsWith("Lending")));
        errors.setText(String.join("\n", problems));
        errors.setVisible(!problems.isEmpty());
        errors.setManaged(!problems.isEmpty());
        return problems.isEmpty() ? Optional.of(d) : Optional.empty();
    }

    private static void mark(javafx.scene.Node n, boolean bad) {
        n.getStyleClass().remove("field-error");
        if (bad) n.getStyleClass().add("field-error");
    }
}
