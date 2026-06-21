package burp.techstackrecorder.action;

import burp.api.montoya.logging.Logging;
import burp.techstackrecorder.client.WappalyzerClient;
import burp.techstackrecorder.model.TargetRecord;
import burp.techstackrecorder.model.Technology;
import burp.techstackrecorder.settings.Settings;
import burp.techstackrecorder.store.TechStackStore;
import burp.techstackrecorder.ui.TechStackRecorderPanel;

import java.util.List;
import java.util.concurrent.ExecutorService;

/**
 * Looks up the tech stack for a target and saves it to the store.
 *
 * Per the BApp Store acceptance criteria, this always runs on a background
 * thread (never the Swing Event Dispatch Thread or a Burp callback thread),
 * and any exception is caught and logged rather than allowed to escape silently.
 */
public final class SaveTechStackAction {

    private final WappalyzerClient client;
    private final TechStackStore store;
    private final Settings settings;
    private final Logging logging;
    private final ExecutorService executor;
    private final TechStackRecorderPanel panel; 

    public SaveTechStackAction(WappalyzerClient client,
                                TechStackStore store,
                                Settings settings,
                                Logging logging,
                                ExecutorService executor,
                                TechStackRecorderPanel panel) {
        this.client = client;
        this.store = store;
        this.settings = settings;
        this.logging = logging;
        this.executor = executor;
        this.panel = panel;
    }

    /**
     * Kicks off the lookup+save in the background and returns immediately.
     *
     * @param targetUrl   a fully-qualified URL to send to Wappalyzer, e.g. https://example.com
     * @param displayName the short target label to store/show, e.g. example.com
     */
    public void runAsync(String targetUrl, String displayName) {
        executor.submit(() -> {
            try {
                runSafely(targetUrl, displayName);
            } catch (Throwable t) {
                // Defensive: background thread exceptions are never caught by Burp,
                // so everything must be caught and logged here.
                logging.logToError("Tech Stack Recorder: unexpected error saving tech stack for "
                        + displayName + ": " + t);
            }
        });
    }

    private void runSafely(String targetUrl, String displayName) {
        if (!settings.hasApiKey()) {
            logging.logToError("Tech Stack Recorder: cannot save tech stack for " + displayName
                    + " - no Wappalyzer API key configured. Open the Tech Stack Recorder tab to set one.");
            notifyUi("Missing API key - configure it in the Tech Stack Recorder tab before saving.");
            return;
        }

        logging.logToOutput("Tech Stack Recorder: looking up " + targetUrl + " ...");

        List<Technology> technologies;
        try {
            technologies = client.lookup(targetUrl, settings.getApiKey());
        } catch (WappalyzerClient.WappalyzerApiException e) {
            logging.logToError("Tech Stack Recorder: lookup failed for " + targetUrl + ": " + e.getMessage());
            notifyUi("Lookup failed for " + displayName + ": " + e.getMessage());
            return;
        }

        TargetRecord existing = store.get(displayName);
        TargetRecord record = existing != null ? existing : new TargetRecord(displayName);
        record.setTechnologies(technologies);
        record.setLastScannedEpochMillis(System.currentTimeMillis());
        record.setSourceUrl(targetUrl);

        store.upsert(record);

        logging.logToOutput("Tech Stack Recorder: saved " + technologies.size()
                + " technologies for " + displayName);

        notifyUi(null);
    }

    private void notifyUi(String statusMessage) {
        if (panel != null) {
            panel.onRecordsChanged(statusMessage);
        }
    }
}
