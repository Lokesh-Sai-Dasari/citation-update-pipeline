package citations;

/** One article record. {@code revised} is the day the publisher or library last changed it, as yyyy-MM-dd. */
public record Citation(int pmid, int version, String revised, String status, String journal, Integer year, String title, String doi, int authors, boolean retracted) {}
