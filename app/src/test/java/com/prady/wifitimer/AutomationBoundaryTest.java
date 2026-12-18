package com.prady.wifitimer;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Only strictly newer occurrences may be applied, so opening the app is inert. */
public class AutomationBoundaryTest {

    @Test
    public void eventsAtOrBeforeTheBoundaryAreIgnored() {
        long boundary = 1_000L;
        assertFalse(Automation.pending(boundary, boundary));
        assertFalse(Automation.pending(boundary - 1, boundary));
        assertFalse(Automation.pending(Long.MIN_VALUE, boundary));
    }

    @Test
    public void newerEventsArePending() {
        long boundary = 1_000L;
        assertTrue(Automation.pending(boundary + 1, boundary));
        assertTrue(Automation.pending(Long.MAX_VALUE, boundary));
    }
}
