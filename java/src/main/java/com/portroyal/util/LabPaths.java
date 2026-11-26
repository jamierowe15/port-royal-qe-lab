package com.portroyal.util;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Locates the lab's "host" tree (copybooks, datasets, JCL, sysout).
 * Resolution order: -Dpr.home, $PR_HOME, then walk up from the working directory.
 */
public final class LabPaths {
    private static volatile Path home;

    private LabPaths() {
    }

    public static Path home() {
        if (home == null) {
            String p = System.getProperty("pr.home", System.getenv("PR_HOME"));
            if (p != null && !p.isBlank()) {
                home = Path.of(p).toAbsolutePath().normalize();
            } else {
                Path dir = Path.of("").toAbsolutePath();
                while (dir != null && !Files.isDirectory(dir.resolve("host/copybooks"))) {
                    dir = dir.getParent();
                }
                if (dir == null) {
                    throw new IllegalStateException("cannot find the lab root (host/copybooks); set PR_HOME");
                }
                home = dir;
            }
        }
        return home;
    }

    public static Path host() { return home().resolve("host"); }
    public static Path copybook(String member) { return host().resolve("copybooks").resolve(member.toUpperCase() + ".cpy"); }
    public static Path datasets() { return host().resolve("datasets"); }
    public static Path sysout(String job) { return host().resolve("sysout").resolve(job.toUpperCase()); }
    public static Path jcl(String member) { return host().resolve("jcl").resolve(member.toUpperCase() + ".jcl"); }

    /** z/OS style catalog lookup: PRQE.TEST.ACCT.MASTER -> host/datasets/PRQE.TEST.ACCT.MASTER */
    public static Path dataset(String dsn) {
        return datasets().resolve(dsn.toUpperCase());
    }
}
