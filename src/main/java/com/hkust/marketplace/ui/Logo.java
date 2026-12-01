package com.hkust.marketplace.ui;

import javafx.geometry.Orientation;
import javafx.scene.Group;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.scene.text.Font;
import javafx.scene.transform.Scale;
import javafx.scene.transform.Translate;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The HKUST logo, drawn as vector shapes straight from images/hkust_logo.svg, so it is sharp at
 * any size. Its height comes from the stylesheet (.logo, in em, so it follows the font size) and
 * its width from the SVG's own proportions.
 *
 * <p>Each shape keeps the SVG's colour and gets a style class by brightness, "logo-dark" (the navy
 * parts) or "logo-light" (the gold parts), so a stylesheet can draw the logo's reversed form on a
 * dark background (see .logo-on-dark in styles.css).
 */
public final class Logo extends Region {
    private static final Art ART = Art.load("/images/hkust_logo.svg");
    /** Used only when no stylesheet gives the logo a height: this many lines of the default font. */
    private static final double FALLBACK_LINES = 3;

    private final Group art = new Group();

    public Logo() {
        getStyleClass().add("logo");
        for (Art.Shape s : ART.shapes()) {
            SVGPath p = new SVGPath();
            p.setContent(s.path());
            Color fill = Color.web(s.fill());
            p.setFill(fill);
            p.getStyleClass().add(fill.getBrightness() < 0.5 ? "logo-dark" : "logo-light");
            art.getChildren().add(p);
        }
        art.setManaged(false); // placed and scaled by layoutChildren
        getChildren().add(art);
    }

    /** The width follows from the height. */
    @Override public Orientation getContentBias() {
        return Orientation.VERTICAL;
    }

    @Override protected double computePrefHeight(double width) {
        if (width >= 0) {
            double inner = Math.max(0, width - snappedLeftInset() - snappedRightInset());
            return snappedTopInset() + inner * ART.height() / ART.width() + snappedBottomInset();
        }
        return snappedTopInset() + FALLBACK_LINES * Font.getDefault().getSize() + snappedBottomInset();
    }

    @Override protected double computePrefWidth(double height) {
        double h = height >= 0 ? height : prefHeight(-1);
        double inner = Math.max(0, h - snappedTopInset() - snappedBottomInset());
        return snappedLeftInset() + inner * ART.width() / ART.height() + snappedRightInset();
    }

    // Never squeezed or stretched by a layout: the logo keeps the size the stylesheet gives it.
    @Override protected double computeMinHeight(double width) { return prefHeight(width); }
    @Override protected double computeMaxHeight(double width) { return prefHeight(width); }
    @Override protected double computeMinWidth(double height) { return computePrefWidth(height); }
    @Override protected double computeMaxWidth(double height) { return computePrefWidth(height); }

    /** Scales the drawing to the space the logo has, keeping its proportions, and centres it. */
    @Override protected void layoutChildren() {
        double x = snappedLeftInset(), y = snappedTopInset();
        double w = getWidth() - x - snappedRightInset(), h = getHeight() - y - snappedBottomInset();
        double scale = Math.max(0, Math.min(w / ART.width(), h / ART.height()));
        art.getTransforms().setAll(
                new Translate(x + (w - ART.width() * scale) / 2, y + (h - ART.height() * scale) / 2),
                new Scale(scale, scale),
                new Translate(-ART.minX(), -ART.minY()));
    }

    /** The filled paths of an SVG file and its view box: all the logo needs (it has no strokes or transforms). */
    private record Art(double minX, double minY, double width, double height, List<Shape> shapes) {
        record Shape(String path, String fill) { }

        static Art load(String resource) {
            try (InputStream in = Logo.class.getResourceAsStream(resource)) {
                if (in == null) throw new IllegalStateException("Missing resource " + resource);
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                Element svg = factory.newDocumentBuilder().parse(in).getDocumentElement();
                List<Shape> shapes = new ArrayList<>();
                NodeList paths = svg.getElementsByTagName("path");
                for (int i = 0; i < paths.getLength(); i++) {
                    Element p = (Element) paths.item(i);
                    shapes.add(new Shape(p.getAttribute("d"), p.getAttribute("fill")));
                }
                String[] box = svg.getAttribute("viewBox").trim().split("[\\s,]+");
                return new Art(Double.parseDouble(box[0]), Double.parseDouble(box[1]),
                        Double.parseDouble(box[2]), Double.parseDouble(box[3]), List.copyOf(shapes));
            } catch (Exception e) {
                throw new IllegalStateException("Cannot read the logo " + resource, e);
            }
        }
    }
}
