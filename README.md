# citation-update-pipeline

PubMed, the US National Library of Medicine's index of more than 40 million medical articles, changes every day. Articles are added, corrected, retracted and sometimes deleted, and the library publishes each day's changes as a large XML file. Anyone who keeps their own copy has to apply those files in the right order, without losing or doubling anything, even if the job crashes halfway. This Java program does that.

Built with AI pair-programming (Claude Code); I reviewed and ran it.

## What happened over two weeks of real updates

14 files published from 15 to 27 December 2026 were applied in 75 seconds, including the download, with Java limited to 256 MB of memory:

- 158,239 articles were new to the copy, **46,088 records replaced an earlier version**, and 14,660 deletions were applied. A copy that is not kept up to date goes stale quickly.
- 16,252 records were sent again with nothing changed in the fields kept here. They are recognised and not written again.
- **A crash does no harm.** The program was killed three times in the middle of its work and started again. The finished copy matched the uninterrupted one exactly, compared by a SHA-256 fingerprint over every record.

## The rules it follows

- Each file is checked against its published MD5 checksum before it is read.
- Each file is applied completely or not at all, in a single database transaction.
- Files must arrive in order. File 1770 is refused if 1769 has not been applied.
- An older version of a record never overwrites a newer one.
- The XML is read as a stream, one article at a time, so a large file needs no more memory than a small one. Links to outside files inside the XML are never followed.

## Run it (needs Java 21 or later and Maven)

```
mvn test
mvn compile exec:java -Dexec.args="update 14"   # start with the last 14 daily files; later runs continue from there
mvn compile exec:java -Dexec.args="status"
```

## Limits

The copy starts from recent daily files and not from the full 40-million-article baseline, so "new" means new to this copy. Only one update can run at a time. If a second one starts, the database refuses it and it stops without changing anything.

Data: courtesy of the U.S. National Library of Medicine. This project is not endorsed by NLM, and the copy it makes does not reflect the most current data unless it is updated.
