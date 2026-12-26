package de.cayu.cms.core.media.control;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

import de.cayu.cms.core.common.ApiErrors;

/**
 * An uploaded SVG made safe (ticket #43): only a fixed list of elements and attributes stays — shapes, paths, colours, gradients, text. Scripts,
 * event attributes, {@code foreignObject}, pictures and links to other servers go. What cannot be read safely is refused, each time with its reason
 * as the code of the error ({@code media.svg.…}), so the admin can say why.
 */
public final class SvgCleaner {

    /** Largest SVG taken (bytes): a logo is a few kilobytes; more is a picture saved as SVG or an attack on the parser. */
    public static final int MAX_BYTES = 1024 * 1024;
    /** Deepest nesting of elements: drawings have a handful of groups; thousands only serve to exhaust the parser. */
    static final int MAX_DEPTH = 50;
    /** Largest width or height taken (units of the drawing): far beyond any real one, and well within a whole number of the database. */
    static final int MAX_SIDE = 1_000_000;

    public static final String TOO_LARGE = "media.svg.tooLarge";
    static final String DOCTYPE = "media.svg.doctype";
    static final String UNREADABLE = "media.svg.unreadable";
    static final String NOT_SVG = "media.svg.notSvg";
    static final String TOO_DEEP = "media.svg.tooDeep";
    static final String NO_SIZE = "media.svg.noSize";
    /** The picture of the drawing the admin's browser sends along is no PNG. */
    static final String RASTER_NOT_PNG = "media.svg.rasterNotPng";

    private static final String SVG_NAMESPACE = "http://www.w3.org/2000/svg";
    private static final String XLINK_NAMESPACE = "http://www.w3.org/1999/xlink";
    private static final String ROOT = "svg";
    private static final String STYLE = "style";
    private static final String HREF = "href";
    private static final String VIEW_BOX = "viewBox";
    private static final String WIDTH = "width";
    private static final String HEIGHT = "height";

    /** Elements that stay: structure, shapes, text, colours. */
    private static final Set<String> ELEMENTS = Set.of(ROOT, "g", "defs", "symbol", "use", "title", "desc",
            "path", "rect", "circle", "ellipse", "line", "polyline", "polygon",
            "text", "tspan",
            "linearGradient", "radialGradient", "stop", "clipPath", "mask", "pattern", STYLE);

    /** Properties of colour, stroke and text — as attributes and inside {@code style}. */
    private static final Set<String> PAINT = Set.of("fill", "fill-opacity", "fill-rule", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin",
            "stroke-miterlimit", "stroke-dasharray", "stroke-dashoffset", "stroke-opacity", "opacity", "color", "stop-color", "stop-opacity",
            "clip-path", "clip-rule", "mask", "font-family", "font-size", "font-weight", "font-style", "text-anchor", "dominant-baseline",
            "letter-spacing", "display", "visibility");

    /** Attributes that stay (besides PAINT): geometry, references inside the file, units of gradients, masks and patterns. */
    private static final Set<String> ATTRIBUTES = Set.of("id", "class", VIEW_BOX, WIDTH, HEIGHT, "x", "y", "x1", "x2", "y1", "y2", "cx", "cy", "r", "rx",
            "ry", "d", "points", "transform", "preserveAspectRatio", "offset", "gradientUnits", "gradientTransform", "spreadMethod", "fx", "fy",
            "clipPathUnits", "maskUnits", "maskContentUnits", "patternUnits", "patternContentUnits", "patternTransform", STYLE, HREF);

    /** A reference inside the file: "#" and an id. "#logo-1" ✓, "https://x/#a" ✗, "#a b" ✗ */
    private static final Pattern LOCAL_REFERENCE = Pattern.compile("#[A-Za-z0-9_.:-]+");
    /** Every {@code url(…)} in a value, with what is inside. "url(#grad)" ✓ (group 1 = "#grad"), "url( 'https://x' )" ✓ (group 1 = "https://x") */
    private static final Pattern URL = Pattern.compile("url\\(\\s*['\"]?([^'\")]*)['\"]?\\s*\\)", Pattern.CASE_INSENSITIVE);
    /**
     * A number without a sign, with one point at most: "64" ✓, "64.5" ✓, ".5" ✓, "1.2.3" ✗, "." ✗. Read without going back (++, *+): a million
     * digits take no longer than reading them once.
     */
    private static final String NUMBER = "(?:[0-9]++(?:\\.[0-9]*+)?+|\\.[0-9]++)";
    /** A size in the units of the drawing or pixels. "120" ✓, "64.5px" ✓, "50%" ✗, "10em" ✗ */
    private static final Pattern PLAIN_SIZE = Pattern.compile("\\s*+(" + NUMBER + ")\\s*+(px)?+\\s*+");
    /** The parts of a viewBox: four numbers apart by spaces or commas. "0 0 64 32" ✓, "0,0,64,32" ✓, "0 0 64" ✗, "0 0 1.2.3 4" ✗ */
    private static final Pattern VIEW_BOX_PARTS = Pattern.compile("\\s*+(-?" + NUMBER + ")[\\s,]++(-?" + NUMBER + ")[\\s,]++(" + NUMBER + ")[\\s,]++("
            + NUMBER + ")\\s*+");

    /** What in CSS could load or run something, or hide it behind escapes — such a style goes as a whole. */
    private static final List<String> UNSAFE_CSS = List.of("@import", "expression", "\\", "javascript:", "behavior", "-moz-binding", "</");

    private SvgCleaner() {
    }

    /** The safe SVG and its size (from viewBox, else width and height — whole pixels, at least 1). */
    public record Cleaned(byte[] svg, int width, int height) {
    }

    public static Cleaned clean(final byte[] upload) {
        if (upload.length > MAX_BYTES) {
            throw ApiErrors.badRequest(TOO_LARGE);
        }
        final String text = new String(upload, StandardCharsets.UTF_8);
        // checked before parsing: a DOCTYPE brings entities, the way to "billion laughs" and to reading files of the server
        if (text.contains("<!DOCTYPE") || text.contains("<!ENTITY")) {
            throw ApiErrors.badRequest(DOCTYPE);
        }
        final Document document = parse(upload);
        final Element root = document.getDocumentElement();
        if (!ROOT.equals(root.getLocalName()) || !SVG_NAMESPACE.equals(root.getNamespaceURI())) {
            throw ApiErrors.badRequest(NOT_SVG);
        }
        final int[] size = size(root);
        cleanElement(root, 1);
        return new Cleaned(written(document), size[0], size[1]);
    }

    private static Document parse(final byte[] upload) {
        try {
            final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            final DocumentBuilder builder = factory.newDocumentBuilder();
            // no messages of the parser on the console: a broken file is answered with the code
            builder.setErrorHandler(null);
            return builder.parse(new ByteArrayInputStream(upload));
        } catch (final SAXException | IOException exception) {
            throw ApiErrors.badRequest(UNREADABLE);
        } catch (final ParserConfigurationException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** Width and height: from the viewBox (its own units, as browsers draw it without a size), else from width and height in pixels. */
    static int[] size(final Element root) {
        final Matcher box = VIEW_BOX_PARTS.matcher(root.getAttribute(VIEW_BOX));
        if (box.matches()) {
            // the width and height of the viewBox, after its x and y
            final int boxWidth = 3;
            final int boxHeight = 4;
            final double width = Double.parseDouble(box.group(boxWidth));
            final double height = Double.parseDouble(box.group(boxHeight));
            if (usable(width) && usable(height)) {
                return new int[] {pixels(width), pixels(height)};
            }
        }
        final Matcher width = PLAIN_SIZE.matcher(root.getAttribute(WIDTH));
        final Matcher height = PLAIN_SIZE.matcher(root.getAttribute(HEIGHT));
        if (width.matches() && height.matches()) {
            // the number before the unit
            final int number = 1;
            final double widthValue = Double.parseDouble(width.group(number));
            final double heightValue = Double.parseDouble(height.group(number));
            if (usable(widthValue) && usable(heightValue)) {
                return new int[] {pixels(widthValue), pixels(heightValue)};
            }
        }
        throw ApiErrors.badRequest(NO_SIZE);
    }

    /** A side of a drawing: more than nothing, and not beyond the largest taken. */
    private static boolean usable(final double side) {
        return side > 0 && side <= MAX_SIDE;
    }

    private static int pixels(final double value) {
        return Math.max(1, (int) Math.round(value));
    }

    /** Keeps the element's allowed attributes and children; everything else goes — comments and processing instructions too. */
    private static void cleanElement(final Element element, final int depth) {
        if (depth > MAX_DEPTH) {
            throw ApiErrors.badRequest(TOO_DEEP);
        }
        cleanAttributes(element);
        final List<Node> children = new ArrayList<>();
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            children.add(child);
        }
        for (final Node child : children) {
            switch (child.getNodeType()) {
                case Node.ELEMENT_NODE -> {
                    final Element childElement = (Element) child;
                    if (allowedElement(childElement)) {
                        cleanElement(childElement, depth + 1);
                    } else {
                        element.removeChild(child);
                    }
                }
                // the drawing's texts, and the rules inside <style> (checked with the element)
                case Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    // text stays as it is: the writer escapes it
                }
                default -> element.removeChild(child);
            }
        }
    }

    private static boolean allowedElement(final Element element) {
        if (!SVG_NAMESPACE.equals(element.getNamespaceURI()) || !ELEMENTS.contains(element.getLocalName())) {
            return false;
        }
        return !STYLE.equals(element.getLocalName()) || safeCss(element.getTextContent());
    }

    private static void cleanAttributes(final Element element) {
        final NamedNodeMap attributes = element.getAttributes();
        final List<Attr> removed = new ArrayList<>();
        for (int index = 0; index < attributes.getLength(); index++) {
            final Attr attribute = (Attr) attributes.item(index);
            if (!allowedAttribute(attribute)) {
                removed.add(attribute);
            }
        }
        for (final Attr attribute : removed) {
            element.removeAttributeNode(attribute);
        }
    }

    static boolean allowedAttribute(final Attr attribute) {
        final String namespace = attribute.getNamespaceURI();
        final String name = attribute.getLocalName() == null ? attribute.getName() : attribute.getLocalName();
        final String value = attribute.getValue();
        if (XMLConstants.XMLNS_ATTRIBUTE_NS_URI.equals(namespace)) {
            // the declarations the drawing needs: SVG itself and xlink for older references
            return SVG_NAMESPACE.equals(value) || XLINK_NAMESPACE.equals(value);
        }
        if (XLINK_NAMESPACE.equals(namespace)) {
            return HREF.equals(name) && LOCAL_REFERENCE.matcher(value).matches();
        }
        if (namespace != null) {
            return false;
        }
        if (HREF.equals(name)) {
            return LOCAL_REFERENCE.matcher(value).matches();
        }
        if (STYLE.equals(name)) {
            return safeStyle(value);
        }
        return (ATTRIBUTES.contains(name) || PAINT.contains(name)) && onlyLocalUrls(value);
    }

    /** A style attribute: only properties of PAINT, each value without a way out. "fill:#000;stroke-width:2" ✓, "fill:url(https://x)" ✗ */
    static boolean safeStyle(final String style) {
        if (!safeCss(style)) {
            return false;
        }
        // the declarations apart by ";": "fill:#000;stroke:red" ✓ two, "fill:#000" ✓ one — ";" is no special sign in a regular expression
        for (final String declaration : style.split(";")) {
            if (declaration.isBlank()) {
                continue;
            }
            final int colon = declaration.indexOf(':');
            if (colon < 0 || !PAINT.contains(declaration.substring(0, colon).strip().toLowerCase(Locale.ROOT))) {
                return false;
            }
        }
        return true;
    }

    /** CSS without anything that loads or runs, and with url() only inside the file. */
    static boolean safeCss(final String css) {
        final String lower = css.toLowerCase(Locale.ROOT);
        for (final String unsafe : UNSAFE_CSS) {
            if (lower.contains(unsafe)) {
                return false;
            }
        }
        return onlyLocalUrls(css);
    }

    /** Every url(…) in the value points into the file ("url(#a)"), none elsewhere. */
    static boolean onlyLocalUrls(final String value) {
        final Matcher url = URL.matcher(value);
        // what is inside the brackets
        final int target = 1;
        while (url.find()) {
            if (!LOCAL_REFERENCE.matcher(url.group(target).strip()).matches()) {
                return false;
            }
        }
        // an url( the pattern could not read — rather out than guessed
        final int found = (int) URL.matcher(value).results().count();
        return countOf(value.toLowerCase(Locale.ROOT), "url(") == found;
    }

    private static int countOf(final String text, final String part) {
        int count = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            count++;
        }
        return count;
    }

    private static byte[] written(final Document document) {
        try {
            final TransformerFactory factory = TransformerFactory.newInstance();
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
            final Transformer transformer = factory.newTransformer();
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
            transformer.setOutputProperty(OutputKeys.ENCODING, StandardCharsets.UTF_8.name());
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            transformer.transform(new DOMSource(document), new StreamResult(out));
            return out.toByteArray();
        } catch (final TransformerException exception) {
            // a document just read and only made smaller: the writer has no reason to fail
            throw new IllegalStateException(exception);
        }
    }
}
