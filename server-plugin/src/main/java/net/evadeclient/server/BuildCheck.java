/*
 * Evade Server API - Copyright (c) 2026 Evade Client contributors
 * SPDX-License-Identifier: MIT (see LICENSE)
 */
package net.evadeclient.server;

/** What the build check found out about a player's Evade Client (see {@link EvadeApi#buildCheck}). */
public enum BuildCheck {
    /** Not asked: not an Evade player, an Evade from before 3.10, or {@code build-check.enabled} is off. */
    NOT_ASKED,
    /** Asked a moment ago, no answer yet. */
    WAITING,
    /** The answer is right for a build published on evadeclient.com. */
    OFFICIAL,
    /** The answer fits no published build: a development build, one newer than the list, or an edited one. */
    OTHER,
    /** The client says it can answer but didn't. */
    SILENT,
    /** Answered, but this server hasn't been able to download the list of published builds yet. */
    UNKNOWN
}
