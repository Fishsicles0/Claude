package net.evadeclient.installer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Tells evadeclient.com once per start that an Evade Launcher opened, so the site can count launcher opens per day.
 * The request carries only the launcher's version: no player name, UUID, PC id or anything else, and the site keeps
 * just the day's total (see /privacy, "The Evade Launcher and installer"). Never blocks or fails the launcher.
 * Off for builds run from classes (version "dev") and with {@code -Devade.noLaunchCount=true}.
 */
final class LaunchCount {
    private LaunchCount() {}

    static void send() {
        if (Boolean.getBoolean("evade.noLaunchCount") || Boolean.getBoolean("evade.noSelfUpdate")) return;
        if (!LauncherInfo.VERSION.matches("[0-9][0-9.]{0,15}")) return;
        try {
            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            HttpRequest req = HttpRequest.newBuilder(URI.create(InstallerCore.SITE + "/api/stats/launch"))
                    .timeout(Duration.ofSeconds(8))
                    .header("content-type", "application/json")
                    .header("user-agent", LauncherInfo.USER_AGENT)
                    .POST(HttpRequest.BodyPublishers.ofString("{\"v\":\"" + LauncherInfo.VERSION + "\"}"))
                    .build();
            http.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception e) {
            // offline or the site is down: nothing to count, nothing to tell the player
        }
    }
}
