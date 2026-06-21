package burp.techstackrecorder;

import burp.api.montoya.BurpExtension;
import burp.api.montoya.MontoyaApi;
import burp.api.montoya.extension.ExtensionUnloadingHandler;
import burp.api.montoya.logging.Logging;
import burp.techstackrecorder.action.SaveTechStackAction;
import burp.techstackrecorder.client.WappalyzerClient;
import burp.techstackrecorder.settings.Settings;
import burp.techstackrecorder.store.TechStackStore;
import burp.techstackrecorder.ui.TechStackContextMenuProvider;
import burp.techstackrecorder.ui.TechStackRecorderPanel;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tech Stack Recorder
 *
 * Looks up the technology stack of targets (via the Wappalyzer API) from
 * a right-click context menu in the Target site map, Proxy history,
 * Repeater, or Intruder, and saves the results to a local JSON file that
 * is browsable and searchable from this extension's own Burp tab.
 */
public class TechStackRecorderExtension implements BurpExtension, ExtensionUnloadingHandler {

    private static final String EXTENSION_NAME = "Tech Stack Recorder";

    private ExecutorService lookupExecutor;
    private Logging logging;

    @Override
    public void initialize(MontoyaApi api) {
        api.extension().setName(EXTENSION_NAME);
        this.logging = api.logging();

        Settings settings = new Settings(api.persistence().preferences());

        TechStackStore store = new TechStackStore(settings.getStorageFilePath(), logging);
        WappalyzerClient client = new WappalyzerClient(api.http());

        // A small, named, daemon thread pool for background lookups. 
        // Daemon threads ensure they never block JVM shutdown by themselves;
        // still explicitly shut the pool down in extensionUnloaded() so
        // in-flight work is cancelled promptly when the user unloads from within a running Burp instance.
        AtomicInteger threadCounter = new AtomicInteger(1);
        ThreadFactory threadFactory = runnable -> {
            Thread thread = new Thread(runnable, "tech-stack-recorder-lookup-" + threadCounter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
        this.lookupExecutor = Executors.newFixedThreadPool(4, threadFactory);

        TechStackRecorderPanel panel = new TechStackRecorderPanel(
                store, settings, logging, api.userInterface().swingUtils());

        SaveTechStackAction saveTechStackAction = new SaveTechStackAction(
                client, store, settings, logging, lookupExecutor, panel);

        api.userInterface().registerContextMenuItemsProvider(
                new TechStackContextMenuProvider(saveTechStackAction, logging));

        api.userInterface().registerSuiteTab(EXTENSION_NAME, panel);

        api.extension().registerUnloadingHandler(this);

        logging.logToOutput(EXTENSION_NAME + " loaded. Storage file: " + store.getFilePath());
    }

    @Override
    public void extensionUnloaded() {
        if (lookupExecutor != null) {
            lookupExecutor.shutdownNow();
            try {
                lookupExecutor.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (logging != null) {
            logging.logToOutput("Tech Stack Recorder unloaded; background lookup threads stopped.");
        }
    }
}
