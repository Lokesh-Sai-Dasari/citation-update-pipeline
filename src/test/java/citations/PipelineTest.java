package citations;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PipelineTest {
    @TempDir Path dir;

    static String article(int pmid, String day, String title) {
        return """
            <PubmedArticle><MedlineCitation Status="MEDLINE"><PMID Version="1">%d</PMID><DateRevised><Year>2026</Year><Month>12</Month><Day>%s</Day></DateRevised>
            <Article><Journal><JournalIssue><PubDate><MedlineDate>2025 Nov-Dec</MedlineDate></PubDate></JournalIssue><ISOAbbreviation>J Test</ISOAbbreviation></Journal>
            <ArticleTitle>%s</ArticleTitle><ELocationID EIdType="pii">x</ELocationID><ELocationID EIdType="doi">10.1/%d</ELocationID><AuthorList><Author><LastName>A</LastName></Author><Author><LastName>B</LastName></Author></AuthorList></Article>
            <CommentsCorrectionsList><CommentsCorrections><PMID Version="1">999</PMID></CommentsCorrections></CommentsCorrectionsList></MedlineCitation>
            <PubmedData><ReferenceList><Reference><ArticleIdList><ArticleId IdType="pubmed">888</ArticleId></ArticleIdList></Reference></ReferenceList></PubmedData></PubmedArticle>""".formatted(pmid, day, title, pmid);
    }
    static InputStream file(String... parts) { return new ByteArrayInputStream(("<?xml version=\"1.0\"?><!DOCTYPE PubmedArticleSet PUBLIC \"-//NLM//DTD\" \"https://example.invalid/x.dtd\"><PubmedArticleSet>" + String.join("", parts) + "</PubmedArticleSet>").getBytes(StandardCharsets.UTF_8)); }
    static String delete(int pmid) { return "<DeleteCitation><PMID Version=\"1\">" + pmid + "</PMID></DeleteCitation>"; }
    Store store(String name) throws Exception { return new Store(dir.resolve(name).toString()); }
    static String title(Store s, int pmid) throws Exception { return s.one("SELECT COUNT(*) FROM citation WHERE deleted = 0 AND pmid = " + pmid) + ""; }

    @Test void readsOneRecordAndIgnoresTheArticlesItMentions() throws Exception {
        var got = new ArrayList<Citation>();
        UpdateReader.read(file(article(7, "05", "Effect of <i>all-rac</i>-H<sub>2</sub>O &amp; more")), got::add, p -> fail());
        assertEquals(1, got.size());
        assertEquals(new Citation(7, 1, "2026-12-05", "MEDLINE", "J Test", 2025, "Effect of all-rac-H2O & more", "10.1/7", 2, false), got.getFirst());
    }

    @Test void addsChangesAndDeletes() throws Exception {
        try (var s = store("a")) {
            assertEquals(2, s.apply(10, "f10", "", file(article(1, "01", "One"), article(2, "01", "Two"))).added());
            var a = s.apply(11, "f11", "", file(article(1, "02", "One, corrected"), article(2, "01", "Two"), article(3, "02", "Three"), delete(2)));
            assertEquals(java.util.List.of(1, 1, 1, 0, 1), java.util.List.of(a.added(), a.changed(), a.same(), a.older(), a.deleted()));
            assertEquals(2, s.one("SELECT COUNT(*) FROM citation WHERE deleted = 0"));
        }
    }

    @Test void anOlderCopyNeverOverwritesANewerOne() throws Exception {
        try (var s = store("a")) {
            s.apply(1, "f1", "", file(article(1, "09", "Newest")));
            String before = s.fingerprint();
            assertEquals(1, s.apply(2, "f2", "", file(article(1, "03", "Out of date"))).older());
            assertEquals(before, s.fingerprint());
        }
    }

    @Test void aSkippedOrRepeatedFileIsRefused() throws Exception {
        try (var s = store("a")) {
            s.apply(5, "f5", "", file(article(1, "01", "One")));
            assertThrows(IllegalStateException.class, () -> s.apply(7, "f7", "", file()));
            assertThrows(IllegalStateException.class, () -> s.apply(5, "f5", "", file()));
            assertEquals(5, s.last());
        }
    }

    @Test void aFileThatBreaksHalfwayLeavesNothingBehind() throws Exception {
        try (var s = store("a"); var clean = store("b")) {
            for (var x : new Store[] {s, clean}) x.apply(1, "f1", "", file(article(1, "01", "One")));
            var broken = new ByteArrayInputStream(("<PubmedArticleSet>" + article(1, "05", "Changed") + article(2, "05", "Two") + "<PubmedArt").getBytes(StandardCharsets.UTF_8));
            assertThrows(IOException.class, () -> s.apply(2, "f2", "", broken));
            assertEquals(1, s.last());
            assertEquals(clean.fingerprint(), s.fingerprint());
            for (var x : new Store[] {s, clean}) x.apply(2, "f2", "", file(article(1, "05", "Changed"), article(2, "05", "Two")));
            assertEquals(clean.fingerprint(), s.fingerprint());
        }
    }

    @Test void aDeletedArticleCanComeBack() throws Exception {
        try (var s = store("a")) {
            s.apply(1, "f1", "", file(article(1, "05", "One")));
            s.apply(2, "f2", "", file(delete(1)));
            assertEquals("0", title(s, 1));
            s.apply(3, "f3", "", file(article(1, "06", "One again")));
            assertEquals("1", title(s, 1));
        }
    }

    @Test void filesOnTheWebCannotBePulledInThroughTheXml() {
        var evil = new ByteArrayInputStream("<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><PubmedArticleSet><PubmedArticle><PMID>1</PMID><ArticleTitle>&x;</ArticleTitle></PubmedArticle></PubmedArticleSet>".getBytes(StandardCharsets.UTF_8));
        var got = new ArrayList<Citation>();
        try { UpdateReader.read(evil, got::add, p -> { }); } catch (IOException e) { return; }
        assertFalse(got.getFirst().title().contains("root"));
    }

    @Test void checksums() throws Exception {
        assertEquals("bdd45b610602672db699ad7290deaaa7", Source.parseMd5("MD5(pubmed26n1780.xml.gz)= bdd45b610602672db699ad7290deaaa7\n"));
        assertEquals("5d41402abc4b2a76b9719d911017c592", Source.md5(Files.writeString(dir.resolve("h"), "hello")));
    }
}
