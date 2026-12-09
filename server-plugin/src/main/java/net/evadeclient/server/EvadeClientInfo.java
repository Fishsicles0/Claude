/*
 * Evade Server API - Copyright (c) 2026 Evade Client contributors
 * SPDX-License-Identifier: MIT (see LICENSE)
 */
package net.evadeclient.server;

import java.util.Set;

/**
 * What an Evade Client told the server in its {@code evade:hello} message.
 *
 * @param version  the client's version, e.g. {@code "2.0.1"}
 * @param api      the Evade Server API level the client speaks (1 for now)
 * @param features the message types / features the client supports, e.g. {@code "waypoint"}, {@code "cooldown"}
 * @param since    when the hello arrived ({@link System#currentTimeMillis()})
 * @param guardOn  whether the client's injection guard runs (false for Evade from before 3.7, or a dev build)
 * @param guardTrip what the guard found (a cheat injector or cheat client), or null; the client closes itself
 */
public record EvadeClientInfo(String version, int api, Set<String> features, long since, boolean guardOn, String guardTrip) {
    public EvadeClientInfo {
        features = Set.copyOf(features);
    }

    /** A client that said nothing about its injection guard (the format before Evade 3.7). */
    public EvadeClientInfo(String version, int api, Set<String> features, long since) {
        this(version, api, features, since, false, null);
    }

    /** Whether the client reported that its injection guard found a cheat tool. */
    public boolean guardTripped() { return guardTrip != null; }

    /** Whether the client listed {@code feature} in its hello (case-insensitive). */
    public boolean hasFeature(String feature) {
        if (feature == null) return false;
        for (String f : features) if (f.equalsIgnoreCase(feature)) return true;
        return false;
    }
}
