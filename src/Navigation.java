package ru.pmtools.holsttablet;

import java.net.URI;
import java.util.Locale;

final class Navigation {
    enum Route { HOLST, BROWSER, BLOCK }

    static Route route(String link) {
        if (link == null) return Route.BLOCK;
        try {
            URI u = URI.create(link);
            String scheme = u.getScheme();
            if (u.getHost() == null || u.getRawUserInfo() != null || u.getPort() > 65535
                    || u.getPort() == 0) return Route.BLOCK;
            if (Boards.trusted(u)) return Route.HOLST;
            if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                return Route.BROWSER;
        } catch (IllegalArgumentException ignored) { }
        return Route.BLOCK;
    }

    static boolean identityProvider(String link) {
        if (route(link) != Route.BROWSER) return false;
        String host = URI.create(link).getHost().toLowerCase(Locale.ROOT);
        return host.equals("accounts.google.com") || host.equals("oauth2.googleapis.com")
            || host.matches("(passport|oauth|id)\\.yandex\\.(ru|com|com\\.tr|kz|by)");
    }

    // Bookmarks open through Android. Never persist an OAuth URL from a redirect.
    static String bookmark(String input) {
        String board = Boards.normalize(input);
        if (!board.isEmpty()) return board;
        String link = input.trim();
        if (route(link) != Route.BROWSER || identityProvider(link)) return "";
        URI u = URI.create(link);
        if (!"https".equalsIgnoreCase(u.getScheme()) || "app.holst.so".equalsIgnoreCase(u.getHost()))
            return "";
        return u.toASCIIString();
    }
}
