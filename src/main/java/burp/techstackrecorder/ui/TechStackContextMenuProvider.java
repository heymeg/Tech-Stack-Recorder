package burp.techstackrecorder.ui;

import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.logging.Logging;
import burp.techstackrecorder.action.SaveTechStackAction;
import burp.api.montoya.ui.contextmenu.ContextMenuEvent;
import burp.api.montoya.ui.contextmenu.ContextMenuItemsProvider;
import burp.api.montoya.ui.contextmenu.MessageEditorHttpRequestResponse;

import javax.swing.JMenuItem;
import java.awt.Component;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Adds "Save Tech Stack" to the right-click context menu wherever Burp
 * exposes one or more HTTP request/response pairs - this covers the
 * Target site map tree (right-click a host/domain/IP node), Proxy HTTP
 * history, Repeater, and Intruder, since all of these surface through the
 * same {@link ContextMenuEvent} in the Montoya API.
 */
public final class TechStackContextMenuProvider implements ContextMenuItemsProvider {

    private final SaveTechStackAction saveTechStackAction;
    private final Logging logging;

    public TechStackContextMenuProvider(SaveTechStackAction saveTechStackAction, Logging logging) {
        this.saveTechStackAction = saveTechStackAction;
        this.logging = logging;
    }

    @Override
    public List<Component> provideMenuItems(ContextMenuEvent event) {
        Set<String> targetUrls = collectTargetUrls(event);
        if (targetUrls.isEmpty()) {
            return List.of();
        }

        JMenuItem menuItem = new JMenuItem(menuLabel(targetUrls.size()));
        menuItem.addActionListener(actionEvent -> {
            for (String url : targetUrls) {
                String displayName = hostOf(url);
                logging.logToOutput("Tech Stack Recorder: queued lookup for " + displayName);
                saveTechStackAction.runAsync(url, displayName);
            }
        });

        List<Component> items = new ArrayList<>();
        items.add(menuItem);
        return items;
    }

    private static String menuLabel(int targetCount) {
        if (targetCount == 1) {
            return "Save Tech Stack";
        }
        return "Save Tech Stack (" + targetCount + " targets)";
    }

    /**
     * Pulls one representative URL per distinct host out of whatever the
     * context menu event exposes: selected request/response pairs (Target
     * site map, Proxy history, Intruder results) or the single message
     * being edited (Repeater's message editor).
     */
    private Set<String> collectTargetUrls(ContextMenuEvent event) {
        // Use host as the dedup key but keep the first full URL seen for
        // that host, so we still send a complete, schemed URL to the API.
        java.util.Map<String, String> urlByHost = new java.util.LinkedHashMap<>();

        for (HttpRequestResponse reqRes : event.selectedRequestResponses()) {
            addIfPresent(urlByHost, reqRes.request());
        }

        event.messageEditorRequestResponse()
                .map(MessageEditorHttpRequestResponse::requestResponse)
                .ifPresent(reqRes -> addIfPresent(urlByHost, reqRes.request()));

        return new LinkedHashSet<>(urlByHost.values());
    }

    private void addIfPresent(java.util.Map<String, String> urlByHost, HttpRequest request) {
        if (request == null) {
            return;
        }
        try {
            String url = request.url();
            String host = hostOf(url);
            urlByHost.putIfAbsent(host, url);
        } catch (RuntimeException e) {
            // Malformed request - skip it rather than failing the whole menu.
            logging.logToError("Tech Stack Recorder: skipped a malformed request when building context menu: " + e.getMessage());
        }
    }

    private static String hostOf(String url) {
        try {
            java.net.URI uri = java.net.URI.create(url);
            String host = uri.getHost();
            return host != null ? host : url;
        } catch (RuntimeException e) {
            return url;
        }
    }
}
