package com.hkust.marketplace.ui;

import com.hkust.marketplace.utils.AppConfig;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Attach up to six JPG/PNG photos; the first one is the thumbnail. */
public final class PhotoPicker extends VBox {
    private final List<Path> photos = new ArrayList<>();
    private final FlowPane strip = new FlowPane(8, 8);
    private final Label count = new Label();

    public PhotoPicker() {
        super(8);
        Button add = Ui.button("Add photos…", "btn-outline", "btn-sm");
        add.setOnAction(e -> choose());
        getChildren().addAll(new HBox(10, add, count), strip);
        refresh();
    }

    private void choose() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Choose photos");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images (JPG, PNG)", "*.jpg", "*.jpeg", "*.png",
                "*.JPG", "*.JPEG", "*.PNG"));
        List<File> files = fc.showOpenMultipleDialog(getScene() == null ? null : getScene().getWindow());
        if (files == null) return;
        int room = AppConfig.MAX_PHOTOS - photos.size();
        if (files.size() > room) {
            Dialogs.error("At most " + AppConfig.MAX_PHOTOS + " photos can be attached; only the first " + room + " were added.");
        }
        files.stream().limit(Math.max(room, 0)).forEach(f -> photos.add(f.toPath()));
        refresh();
    }

    private void refresh() {
        strip.getChildren().clear();
        for (int i = 0; i < photos.size(); i++) {
            int index = i;
            Button remove = Ui.button("✕", "btn-danger", "btn-xs");
            remove.setOnAction(e -> {
                photos.remove(index);
                refresh();
            });
            Button first = Ui.button("★", "btn-outline", "btn-xs");
            first.setDisable(i == 0);
            first.setOnAction(e -> {
                photos.add(0, photos.remove(index));
                refresh();
            });
            VBox cell = new VBox(4, new PhotoView(photos.get(i).toString(), PhotoView.Size.THUMB),
                    new HBox(4, first, remove), Ui.small(i == 0 ? "Thumbnail" : "Photo " + (i + 1)));
            strip.getChildren().add(cell);
        }
        count.setText(photos.size() + " / " + AppConfig.MAX_PHOTOS + " photos (★ = make thumbnail)");
    }

    public List<Path> getPhotos() { return List.copyOf(photos); }

    public void setPhotos(List<Path> list) {
        photos.clear();
        photos.addAll(list);
        refresh();
    }
}
