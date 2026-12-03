package xyz.zood.george;

import android.content.Context;
import android.text.format.DateUtils;

/** Consistent weekday, month, day, year and time for explicit timestamps. */
public final class DisplayDate {
    private DisplayDate() {}

    public static String format(Context context, long time) {
        return DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_WEEKDAY
                | DateUtils.FORMAT_ABBREV_WEEKDAY | DateUtils.FORMAT_SHOW_DATE
                | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_SHOW_TIME);
    }
}
