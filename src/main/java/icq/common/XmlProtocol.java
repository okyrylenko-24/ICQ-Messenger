package icq.common;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.XMLConstants;
import java.io.StringReader;

public final class XmlProtocol {
    @SuppressWarnings("HttpUrlsUsage")
    private static final String DISALLOW_DOCTYPE =
            "http://apache.org/xml/features/disallow-doctype-decl";

    private static final ErrorHandler SILENT_HANDLER = new ErrorHandler() {
        @Override public void warning(SAXParseException e) { }
        @Override public void error(SAXParseException e) { }
        @Override public void fatalError(SAXParseException e) throws SAXParseException { throw e; }
    };

    private XmlProtocol() {
    }

    public static String toXml(Message message) {
        return "<message"
                + " type=\"" + esc(nullSafe(message.type())) + "\""
                + " from=\"" + esc(nullSafe(message.from())) + "\""
                + " to=\"" + esc(nullSafe(message.to())) + "\""
                + " timestamp=\"" + message.timestamp() + "\""
                + " private=\"" + message.privateMessage() + "\">"
                + esc(nullSafe(message.body()))
                + "</message>";
    }

    public static Message fromXml(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(DISALLOW_DOCTYPE, true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            javax.xml.parsers.DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(SILENT_HANDLER);
            Document doc = builder.parse(new InputSource(new StringReader(xml)));
            Element root = doc.getDocumentElement();
            if (root == null || !"message".equals(root.getTagName())) {
                throw new IllegalArgumentException("Root element must be <message>.");
            }
            return new Message(
                    root.getAttribute("type"),
                    root.getAttribute("from"),
                    root.getAttribute("to"),
                    root.getTextContent(),
                    parseLong(root.getAttribute("timestamp")),
                    Boolean.parseBoolean(root.getAttribute("private"))
            );
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid XML message: " + xml, ex);
        }
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return System.currentTimeMillis();
        }
    }

    private static String esc(String value) {
        return xmlSafe(value)
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;")
                .replace("\r", "&#13;")
                .replace("\n", "&#10;");
    }

    private static String xmlSafe(String value) {
        StringBuilder safe = new StringBuilder(value.length());
        value.codePoints().forEach(cp -> {
            if (cp == 0x9 || cp == 0xa || cp == 0xd
                    || (cp >= 0x20 && cp <= 0xd7ff)
                    || (cp >= 0xe000 && cp <= 0xfffd)
                    || (cp >= 0x10000 && cp <= 0x10ffff)) {
                safe.appendCodePoint(cp);
            } else {
                safe.append('?');
            }
        });
        return safe.toString();
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }
}
