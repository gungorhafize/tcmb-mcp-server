package dev.tcmbmcp.evds;

import java.util.List;

/** Reads series from EVDS. */
public interface EvdsClient {

    /** Observations of the series in date order. Empty when EVDS has nothing in the range. */
    List<Observation> fetch(EvdsQuery query);
}
