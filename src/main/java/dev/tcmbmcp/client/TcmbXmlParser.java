package dev.tcmbmcp.client;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import dev.tcmbmcp.model.CurrencyRate;
import dev.tcmbmcp.model.RateBulletin;

/**
 * Parses TCMB's {@code today.xml} / {@code ddMMyyyy.xml} format.
 * The parser is hardened against XXE: DOCTYPEs and external entities are rejected.
 */
@Component
public class TcmbXmlParser {

    private static final DateTimeFormatter TCMB_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    public RateBulletin parse(byte[] xml) {
        try {
            Document doc = newSecureBuilder().parse(new ByteArrayInputStream(xml));
            Element root = doc.getDocumentElement();
            if (!"Tarih_Date".equals(root.getTagName())) {
                throw new TcmbClientException("Unexpected TCMB response: root element <" + root.getTagName() + ">");
            }
            LocalDate date = LocalDate.parse(root.getAttribute("Tarih"), TCMB_DATE);

            Map<String, CurrencyRate> rates = new LinkedHashMap<>();
            NodeList currencies = root.getElementsByTagName("Currency");
            for (int i = 0; i < currencies.getLength(); i++) {
                CurrencyRate rate = toRate((Element) currencies.item(i));
                rates.put(rate.code(), rate);
            }
            return new RateBulletin(date, root.getAttribute("Bulten_No"), rates);
        } catch (TcmbClientException e) {
            throw e;
        } catch (DateTimeParseException | NumberFormatException e) {
            throw new TcmbClientException("TCMB response contains an unreadable value: " + e.getMessage(), e);
        } catch (Exception e) {
            throw new TcmbClientException("TCMB response is not valid XML: " + e.getMessage(), e);
        }
    }

    private static CurrencyRate toRate(Element el) {
        String unit = text(el, "Unit");
        return new CurrencyRate(
                el.getAttribute("CurrencyCode").trim(),
                text(el, "Isim"),
                text(el, "CurrencyName"),
                unit == null ? 1 : Integer.parseInt(unit),
                decimal(el, "ForexBuying"),
                decimal(el, "ForexSelling"),
                decimal(el, "BanknoteBuying"),
                decimal(el, "BanknoteSelling"));
    }

    private static BigDecimal decimal(Element parent, String tag) {
        String value = text(parent, tag);
        return value == null ? null : new BigDecimal(value);
    }

    /** Trimmed text of the first child element with this tag, or null when missing or empty. */
    private static String text(Element parent, String tag) {
        NodeList nodes = parent.getElementsByTagName(tag);
        if (nodes.getLength() == 0) {
            return null;
        }
        String value = nodes.item(0).getTextContent().trim();
        return value.isEmpty() ? null : value;
    }

    private static DocumentBuilder newSecureBuilder() throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature("http://xml.org/sax/features/external-general-entities", false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        f.setXIncludeAware(false);
        f.setExpandEntityReferences(false);
        DocumentBuilder builder = f.newDocumentBuilder();
        builder.setErrorHandler(null);
        return builder;
    }
}
