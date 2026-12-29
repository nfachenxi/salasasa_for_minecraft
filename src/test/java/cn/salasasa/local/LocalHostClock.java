package cn.salasasa.local;

/**
 * Deterministic clock for LocalRulesHost integration tests. Mailbox actions execute inline on the
 * test thread; delayed alarms and real-clock opening holds only advance when the inbox is polled.
 */
final class LocalHostClock extends LocalTestClock {
    @Override
    public void execute(Runnable command) {
        command.run();
    }
}
