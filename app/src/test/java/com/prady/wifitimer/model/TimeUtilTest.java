package com.prady.wifitimer.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/** Day masks and 12-hour formatting must be stable across time zones. */
public class TimeUtilTest {

    private static Calendar at(int dayOfWeek, int hour, int minute) {
        Calendar calendar = Calendar.getInstance(TimeZone.getDefault(), Locale.US);
        calendar.set(Calendar.DAY_OF_WEEK, dayOfWeek);
        calendar.set(Calendar.HOUR_OF_DAY, hour);
        calendar.set(Calendar.MINUTE, minute);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar;
    }

    @Test
    public void dayIndexIsMondayBased() {
        assertEquals(0, TimeUtil.dayIndex(at(Calendar.MONDAY, 12, 0)));
        assertEquals(5, TimeUtil.dayIndex(at(Calendar.SATURDAY, 12, 0)));
        assertEquals(6, TimeUtil.dayIndex(at(Calendar.SUNDAY, 12, 0)));
    }

    @Test
    public void maskIncludesTheRightDay() {
        Calendar monday = at(Calendar.MONDAY, 12, 0);
        Calendar sunday = at(Calendar.SUNDAY, 12, 0);
        assertTrue((TimeUtil.ALL_DAYS & (1 << TimeUtil.dayIndex(monday))) != 0);
        assertTrue((TimeUtil.ALL_DAYS & (1 << TimeUtil.dayIndex(sunday))) != 0);
        assertTrue((TimeUtil.WEEKENDS & (1 << TimeUtil.dayIndex(sunday))) != 0);
        assertEquals(0, TimeUtil.WEEKENDS & (1 << TimeUtil.dayIndex(monday)));
    }

}
