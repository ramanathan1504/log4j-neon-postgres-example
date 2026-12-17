package example;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class App {

    private static final Logger LOGGER = LogManager.getLogger(App.class);

    private App() {}

    public static void main(final String[] args) {
        LOGGER.info("Application started");
        LOGGER.warn("Disk usage at {} percent", 91);
        try {
            Integer.parseInt("not-a-number");
        } catch (final NumberFormatException e) {
            LOGGER.error("Could not parse the order quantity", e);
        }
        LOGGER.info("Application finished");
        LogManager.shutdown();
    }
}
