package com.portroyal.ims;

/** Program communication block: what the application sees after every DL/I call. */
public final class Pcb {
    public static final String OK = "  ";

    private final String dbName;
    private String status = OK;
    private String segmentName = "";
    private int level;
    private String keyFeedback = "";
    Segment position;     // current position in the database
    Segment parentage;    // set by GU/GN, used by GNP
    Segment held;         // set by GHU/GHN/GHNP, required for REPL/DLET

    public Pcb(String dbName) {
        this.dbName = dbName;
    }

    void ok(Segment s) {
        status = OK;
        segmentName = s.name();
        level = s.def().level();
        keyFeedback = s.concatenatedKey();
    }

    void status(String code) {
        this.status = code;
    }

    public String getDbName() { return dbName; }
    public String getStatus() { return status; }
    public boolean isOk() { return OK.equals(status); }
    public String getSegmentName() { return segmentName; }
    public int getLevel() { return level; }
    public String getKeyFeedback() { return keyFeedback; }

    @Override
    public String toString() {
        return String.format("PCB %s STATUS='%s' SEG=%s LEVEL=%d KFB=%s", dbName, status, segmentName, level, keyFeedback);
    }
}
