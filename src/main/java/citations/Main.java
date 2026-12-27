package citations;

import java.io.BufferedInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;

/** update [how many files to start with] : bring the local copy up to date.   status : what has been applied. */
public final class Main {
    public static void main(String[] args) throws Exception {
        String command = args.length > 0 ? args[0] : "status";
        Files.createDirectories(Path.of("data"));
        try (var store = new Store("data/citations.sqlite")) {
            if (command.equals("update")) update(store, args.length > 1 ? Integer.parseInt(args[1]) : 7);
            else if (!command.equals("status")) { System.err.println("Use: update [files] | status"); System.exit(2); }
            System.out.printf("%-24s %8s %8s %8s %7s %7s %8s%n", "file", "new", "changed", "same", "older", "deleted", "seconds");
            for (var a : store.history()) System.out.printf("%-24s %8d %8d %8d %7d %7d %8.1f%n", a.file(), a.added(), a.changed(), a.same(), a.older(), a.deleted(), a.millis() / 1000.0);
            System.out.printf("Copy holds %,d articles (%,d marked retracted); %,d were deleted. Fingerprint %s%n", store.one("SELECT COUNT(*) FROM citation WHERE deleted = 0"),
                store.one("SELECT COUNT(*) FROM citation WHERE deleted = 0 AND retracted = 1"), store.one("SELECT COUNT(*) FROM citation WHERE deleted = 1"), store.fingerprint().substring(0, 16));
        }
    }

    private static void update(Store store, int first) throws Exception {
        var source = new Source(Path.of("data", "files"));
        var files = source.list();
        int last = store.last();
        var todo = last > 0 ? files.tailMap(last, false) : files.tailMap(files.lastKey() - first + 1, true);
        if (todo.isEmpty()) System.out.println("Already up to date");
        for (var f : todo.entrySet()) {
            var d = source.get(f.getValue());
            try (var in = new GZIPInputStream(new BufferedInputStream(Files.newInputStream(d.path()), 1 << 16), 1 << 16)) { store.apply(f.getKey(), f.getValue(), d.md5(), in); }
            System.out.println("Applied " + f.getValue());
        }
    }
}
