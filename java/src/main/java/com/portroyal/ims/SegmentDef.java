package com.portroyal.ims;

/** DBD SEGM statement: segment name, its sequence (key) field and its parent (null for the root). */
public record SegmentDef(String name, String keyField, String parent, int level) {
}
