package citations;

import java.io.IOException;
import java.io.InputStream;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** Reads an update file as a stream, one record at a time, so memory use does not grow with the size of the file. */
public final class UpdateReader {
    private UpdateReader() {}

    public static void read(InputStream in, Consumer<Citation> onCitation, IntConsumer onDelete) throws IOException {
        XMLInputFactory f = XMLInputFactory.newFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false); // never fetch or expand anything the file points to
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        f.setProperty(XMLInputFactory.IS_COALESCING, true);
        try {
            XMLStreamReader x = f.createXMLStreamReader(in, "UTF-8");
            while (x.hasNext()) {
                if (x.next() != XMLStreamConstants.START_ELEMENT) continue;
                if (x.getLocalName().equals("PubmedArticle")) onCitation.accept(article(x));
                else if (x.getLocalName().equals("DeleteCitation")) deletes(x, onDelete);
            }
        } catch (XMLStreamException e) {
            throw new IOException("The update file is not valid XML: " + e.getMessage(), e);
        }
    }

    private static void deletes(XMLStreamReader x, IntConsumer onDelete) throws XMLStreamException {
        while (x.next() != XMLStreamConstants.END_ELEMENT || !x.getLocalName().equals("DeleteCitation"))
            if (x.isStartElement() && x.getLocalName().equals("PMID")) onDelete.accept(Integer.parseInt(text(x)));
    }

    private static Citation article(XMLStreamReader x) throws XMLStreamException {
        int pmid = 0, version = 1, authors = 0;
        String revised = null, completed = null, status = null, journal = null, title = null, doi = null;
        Integer year = null;
        boolean retracted = false;
        while (true) {
            int e = x.next();
            if (e == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals("PubmedArticle")) break;
            if (e != XMLStreamConstants.START_ELEMENT) continue;
            switch (x.getLocalName()) {
                case "MedlineCitation" -> status = x.getAttributeValue(null, "Status");
                // The record's own number comes first. Later PMID elements belong to related articles such as corrections.
                case "PMID" -> { if (pmid == 0) { String v = x.getAttributeValue(null, "Version"); version = v == null ? 1 : Integer.parseInt(v); pmid = Integer.parseInt(text(x)); } }
                case "DateRevised" -> revised = date(x, "DateRevised");
                case "DateCompleted" -> completed = date(x, "DateCompleted");
                case "ISOAbbreviation" -> { if (journal == null) journal = text(x); }
                case "PubDate" -> { if (year == null) year = year(x); }
                case "ArticleTitle" -> { if (title == null) title = text(x); }
                case "ELocationID" -> { if (doi == null && "doi".equals(x.getAttributeValue(null, "EIdType"))) doi = text(x); }
                case "Author" -> authors++;
                case "PublicationType" -> retracted |= text(x).equals("Retracted Publication");
                // Reference lists name other articles, with their own identifiers. Investigators are not authors.
                case "ReferenceList", "CommentsCorrectionsList", "InvestigatorList" -> skip(x);
                default -> { }
            }
        }
        if (pmid == 0) throw new XMLStreamException("A record has no PMID");
        return new Citation(pmid, version, revised != null ? revised : completed != null ? completed : "", status, journal, year, title, doi, authors, retracted);
    }

    /** All text inside an element, including text inside italics and superscripts, which titles are full of. */
    static String text(XMLStreamReader x) throws XMLStreamException {
        StringBuilder b = new StringBuilder();
        for (int depth = 1; depth > 0; ) {
            int e = x.next();
            if (e == XMLStreamConstants.START_ELEMENT) depth++;
            else if (e == XMLStreamConstants.END_ELEMENT) depth--;
            else if (e == XMLStreamConstants.CHARACTERS || e == XMLStreamConstants.CDATA) b.append(x.getText());
        }
        return b.toString().strip().replaceAll("\\s+", " ");
    }

    private static void skip(XMLStreamReader x) throws XMLStreamException { text(x); }

    private static String date(XMLStreamReader x, String end) throws XMLStreamException {
        int[] p = {0, 1, 1};
        while (x.next() != XMLStreamConstants.END_ELEMENT || !x.getLocalName().equals(end)) {
            if (!x.isStartElement()) continue;
            int i = switch (x.getLocalName()) { case "Year" -> 0; case "Month" -> 1; case "Day" -> 2; default -> -1; };
            if (i >= 0) p[i] = Integer.parseInt(text(x));
        }
        return "%04d-%02d-%02d".formatted(p[0], p[1], p[2]);
    }

    /** A date can be structured or free text such as "2025 Nov-Dec". */
    private static Integer year(XMLStreamReader x) throws XMLStreamException {
        var m = java.util.regex.Pattern.compile("\\b(1[6-9]|20)\\d\\d\\b").matcher(text(x));
        return m.find() ? Integer.valueOf(m.group()) : null;
    }
}
