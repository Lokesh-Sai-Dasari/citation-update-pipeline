package citations;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** The library's public folder of daily update files. Every download is checked against its published MD5 sum. */
public final class Source {
    private static final String BASE = "https://ftp.ncbi.nlm.nih.gov/pubmed/updatefiles/";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).followRedirects(HttpClient.Redirect.NORMAL).build();
    private final Path folder;

    public record Download(Path path, String md5) {}

    public Source(Path folder) throws IOException { this.folder = Files.createDirectories(folder); }

    /** File number to file name, in order. */
    public TreeMap<Integer, String> list() throws IOException, InterruptedException {
        var m = Pattern.compile("href=\"(pubmed\\d+n(\\d+)\\.xml\\.gz)\"").matcher(text(BASE));
        var out = new TreeMap<Integer, String>();
        while (m.find()) out.put(Integer.valueOf(m.group(2)), m.group(1));
        return out;
    }

    public Download get(String name) throws IOException, InterruptedException {
        String want = parseMd5(text(BASE + name + ".md5"));
        Path to = folder.resolve(name);
        if (Files.exists(to) && md5(to).equals(want)) return new Download(to, want);
        Path part = folder.resolve(name + ".part");
        for (int attempt = 1; attempt <= 3; attempt++) {
            var r = http.send(HttpRequest.newBuilder(URI.create(BASE + name)).timeout(Duration.ofMinutes(10)).build(), HttpResponse.BodyHandlers.ofFile(part));
            if (r.statusCode() == 200 && md5(part).equals(want)) {
                Files.move(part, to, StandardCopyOption.REPLACE_EXISTING);
                return new Download(to, want);
            }
        }
        Files.deleteIfExists(part);
        throw new IOException(name + " did not match its published checksum after 3 downloads");
    }

    static String parseMd5(String s) {
        var m = Pattern.compile("\\b[0-9a-f]{32}\\b").matcher(s);
        if (!m.find()) throw new IllegalArgumentException("No checksum in: " + s);
        return m.group();
    }

    static String md5(Path p) throws IOException {
        try (var in = Files.newInputStream(p)) {
            var d = MessageDigest.getInstance("MD5");
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) d.update(b, 0, n);
            return HexFormat.of().formatHex(d.digest());
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private String text(String url) throws IOException, InterruptedException {
        var r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(1)).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() != 200) throw new IOException("GET " + url + " returned " + r.statusCode());
        return r.body();
    }
}
