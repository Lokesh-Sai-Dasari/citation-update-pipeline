package citations;

import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** The local copy. A file is applied completely or not at all, and only in order. */
public final class Store implements AutoCloseable {
    public record Applied(String file, int added, int changed, int same, int older, int deleted, long millis) {}

    private final Connection db;

    public Store(String path) throws SQLException {
        db = DriverManager.getConnection("jdbc:sqlite:" + path);
        try (var s = db.createStatement()) {
            s.execute("PRAGMA journal_mode=WAL");
            s.execute("PRAGMA synchronous=NORMAL");
            s.execute("CREATE TABLE IF NOT EXISTS citation(pmid INTEGER PRIMARY KEY, version INTEGER NOT NULL, revised TEXT NOT NULL, status TEXT, journal TEXT, year INTEGER, title TEXT, doi TEXT, authors INTEGER NOT NULL, retracted INTEGER NOT NULL, deleted INTEGER NOT NULL DEFAULT 0, file INTEGER NOT NULL)");
            s.execute("CREATE TABLE IF NOT EXISTS applied(number INTEGER PRIMARY KEY, file TEXT NOT NULL, md5 TEXT NOT NULL, added INTEGER, changed INTEGER, same INTEGER, older INTEGER, deleted INTEGER, millis INTEGER)");
        }
        db.setAutoCommit(false);
    }

    /** Number of the last file applied, or 0. */
    public int last() throws SQLException { return (int) one("SELECT COALESCE(MAX(number), 0) FROM applied"); }

    public Applied apply(int number, String name, String md5, InputStream xml) throws IOException, SQLException {
        int last = last();
        if (last != 0 && number != last + 1) throw new IllegalStateException("File " + number + " cannot follow file " + last + ": updates must be applied in order, with none missing");
        long start = System.nanoTime();
        int[] n = new int[5]; // added, changed, same, older, deleted
        try (var find = db.prepareStatement("SELECT version, revised, status, journal, year, title, doi, authors, retracted, deleted FROM citation WHERE pmid = ?");
             var put = db.prepareStatement("INSERT OR REPLACE INTO citation VALUES(?,?,?,?,?,?,?,?,?,?,0,?)");
             var drop = db.prepareStatement("INSERT INTO citation VALUES(?,1,'',NULL,NULL,NULL,NULL,NULL,0,0,1,?) ON CONFLICT(pmid) DO UPDATE SET deleted = 1, file = excluded.file");
             var log = db.prepareStatement("INSERT INTO applied VALUES(?,?,?,?,?,?,?,?,?)")) {
            UpdateReader.read(xml, c -> run(() -> n[save(c, number, find, put)]++), pmid -> run(() -> {
                drop.setInt(1, pmid); drop.setInt(2, number); drop.executeUpdate();
                n[4]++;
            }));
            Applied a = new Applied(name, n[0], n[1], n[2], n[3], n[4], (System.nanoTime() - start) / 1_000_000);
            Object[] v = {number, name, md5, a.added, a.changed, a.same, a.older, a.deleted, a.millis};
            for (int i = 0; i < v.length; i++) log.setObject(i + 1, v[i]);
            log.executeUpdate();
            db.commit();
            return a;
        } catch (IOException | SQLException | RuntimeException e) {
            db.rollback();
            if (e instanceof Wrapped w) throw w.cause;
            throw e;
        }
    }

    private static int save(Citation c, int number, PreparedStatement find, PreparedStatement put) throws SQLException {
        find.setInt(1, c.pmid());
        boolean known;
        try (ResultSet r = find.executeQuery()) {
            known = r.next();
            if (known && r.getInt("deleted") == 0) {
                int newer = c.version() != r.getInt("version") ? c.version() - r.getInt("version") : c.revised().compareTo(r.getString("revised"));
                if (newer < 0) return 3;
                Integer year = (Integer) r.getObject("year");
                if (new Citation(c.pmid(), r.getInt("version"), r.getString("revised"), r.getString("status"), r.getString("journal"), year, r.getString("title"), r.getString("doi"), r.getInt("authors"), r.getInt("retracted") == 1).equals(c)) return 2;
            }
        }
        Object[] v = {c.pmid(), c.version(), c.revised(), c.status(), c.journal(), c.year(), c.title(), c.doi(), c.authors(), c.retracted() ? 1 : 0, number};
        for (int i = 0; i < v.length; i++) put.setObject(i + 1, v[i]);
        put.executeUpdate();
        return known ? 1 : 0;
    }

    public long one(String sql) throws SQLException {
        try (var s = db.createStatement(); var r = s.executeQuery(sql)) { r.next(); return r.getLong(1); }
    }

    /** One line per live record, in number order: equal fingerprints mean equal copies. */
    public String fingerprint() throws SQLException {
        try (var s = db.createStatement(); var r = s.executeQuery("SELECT pmid, version, revised, status, journal, year, title, doi, authors, retracted FROM citation WHERE deleted = 0 ORDER BY pmid")) {
            var d = java.security.MessageDigest.getInstance("SHA-256");
            while (r.next()) for (int i = 1; i <= 10; i++) { d.update(Objects.toString(r.getString(i), "\0").getBytes(java.nio.charset.StandardCharsets.UTF_8)); d.update((byte) 31); }
            return java.util.HexFormat.of().formatHex(d.digest());
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public List<Applied> history() throws SQLException {
        var out = new ArrayList<Applied>();
        try (var s = db.createStatement(); var r = s.executeQuery("SELECT * FROM applied ORDER BY number")) {
            while (r.next()) out.add(new Applied(r.getString("file"), r.getInt("added"), r.getInt("changed"), r.getInt("same"), r.getInt("older"), r.getInt("deleted"), r.getLong("millis")));
        }
        return out;
    }

    @Override public void close() throws SQLException { db.rollback(); db.close(); }

    private interface Sql { void run() throws SQLException; }
    private static final class Wrapped extends RuntimeException { final SQLException cause; Wrapped(SQLException e) { super(e); cause = e; } }
    private static void run(Sql s) { try { s.run(); } catch (SQLException e) { throw new Wrapped(e); } }
}
