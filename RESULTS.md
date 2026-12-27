# Results

27 December 2026, Windows 11 laptop, Java 24 with `-Xmx256m`, SQLite. `mvn test`: 8 passed.

`update 14` from an empty copy: 75 seconds including about 600 MB of downloads; 46 seconds of that was reading and storing.

| File | New | Changed | Same | Older | Deleted | Seconds |
|---|---|---|---|---|---|---|
| 1767 | 21,665 | 0 | 0 | 0 | 67 | 5.6 |
| 1768 | 20,086 | 1,766 | 608 | 0 | 1,165 | 4.8 |
| 1769 | 18,206 | 3,564 | 2,195 | 0 | 1,165 | 4.5 |
| 1770 | 15,992 | 11,709 | 2,298 | 1 | 3,250 | 6.3 |
| 1771 | 1,303 | 0 | 0 | 0 | 0 | 0.2 |
| 1772 | 9,824 | 5,416 | 2,210 | 0 | 2,877 | 4.3 |
| 1773 | 7,686 | 1,864 | 934 | 0 | 0 | 1.9 |
| 1774 | 11,638 | 7,861 | 18 | 0 | 3,382 | 4.2 |
| 1775 | 15,007 | 4,592 | 5,071 | 0 | 1,968 | 5.0 |
| 1776 | 12,135 | 2,262 | 1,394 | 0 | 733 | 3.4 |
| 1777 | 13,577 | 3,548 | 469 | 0 | 30 | 3.1 |
| 1778 | 4,218 | 1,442 | 955 | 0 | 15 | 1.2 |
| 1779 | 3,617 | 1,494 | 78 | 0 | 7 | 1.1 |
| 1780 | 3,285 | 570 | 22 | 0 | 1 | 0.7 |

Final copy: 154,513 live articles, 380 of them marked retracted; 8,954 numbers marked deleted. Fingerprint `1d922c49e3ed75d5`.

Crash test: the Java process was killed after 9, 13 and 11 seconds, then run to the end. Same counts, same fingerprint.
Second writer: two updates run at the same moment ended with one refused by the database ("database is locked") and rolled back; the other finished with the same fingerprint.
