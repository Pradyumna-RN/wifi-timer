package com.prady.wifitimer.model;

import static org.junit.Assert.assertEquals;

import com.prady.wifitimer.core.Radio;

import org.junit.Test;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

/** One-off events pick the next matching instant after now. */
public class RadioEventTest {

    private static Calendar at(int year, int month, int day, int hour, int minute) {
        Calendar calendar = new GregorianCalendar(TimeZone.getDefault(), Locale.US);
        calendar.clear();
        calendar.set(year, month, day, hour, minute, 0);
        return calendar;
    }

    private static RadioEvent event(int hour, int minute, int days) {
        RadioEvent event = new RadioEvent();
        event.radio = Radio.WIFI;
        event.minuteOfDay = hour * 60 + minute;
        event.daysMask = days;
        event.enabled = true;
        return event;
    }

    @Test
    public void nextInstantIsTomorrowWhenTodaysTimeHasPassed() {
        // Monday 23 April 2026 is a Monday. 11 PM has passed at 11:30 PM.
        Calendar now = at(2026, Calendar.APRIL, 23, 23, 30);
        long next = event(23, 0, TimeUtil.ALL_DAYS).nextInstant(now);
        Calendar expected = at(2026, Calendar.APRIL, 24, 23, 0);
        assertEquals(expected.getTimeInMillis(), next);
    }

    @Test
    public void nextInstantSkipsDaysThatAreNotSelected() {
        // Friday: the next Monday at 7 AM is three days later.
        Calendar now = at(2026, Calendar.APRIL, 24, 8, 0);
        int mondayOnly = 1 << TimeUtil.dayIndex(at(2026, Calendar.APRIL, 27, 0, 0));
        long next = event(7, 0, mondayOnly).nextInstant(now);
        Calendar expected = at(2026, Calendar.APRIL, 27, 7, 0);
        assertEquals(expected.getTimeInMillis(), next);
    }

    @Test
    public void disabledEventNeverFires() {
        RadioEvent event = event(12, 0, TimeUtil.ALL_DAYS);
        event.enabled = false;
        assertEquals(Long.MAX_VALUE,
                event.nextInstant(at(2026, Calendar.APRIL, 23, 0, 0)));
        assertEquals(Long.MIN_VALUE,
                event.lastInstant(at(2026, Calendar.APRIL, 23, 23, 59)));
    }

    @Test
    public void sinceStopsAlreadyElapsedTimesFromBeingApplied() {
        Calendar now = at(2026, Calendar.APRIL, 23, 23, 30);
        RadioEvent event = event(23, 0, TimeUtil.ALL_DAYS);
        assertEquals(at(2026, Calendar.APRIL, 23, 23, 0).getTimeInMillis(),
                event.lastInstant(now));
        // An event created after its time today must wait for tomorrow.
        event.since = now.getTimeInMillis();
        assertEquals(Long.MIN_VALUE, event.lastInstant(now));
        assertEquals(at(2026, Calendar.APRIL, 24, 23, 0).getTimeInMillis(),
                event.nextInstant(now));
    }
}
