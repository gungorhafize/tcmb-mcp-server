package dev.tcmbmcp.inflation;

/** A place to read monthly consumer prices from. */
public interface CpiSource {

    /** Downloads the data. Throws when the source cannot answer; never returns an empty index. */
    CpiData load();
}
