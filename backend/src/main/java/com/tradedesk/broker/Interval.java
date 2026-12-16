package com.tradedesk.broker;

/** Angel interval names; maxDays is Angel's per-request limit, defaultDays what the chart loads. */
public enum Interval {
    ONE_MINUTE(60, 30, 5), FIVE_MINUTE(300, 100, 20), FIFTEEN_MINUTE(900, 200, 45),
    ONE_HOUR(3600, 400, 120), ONE_DAY(86400, 2000, 730);

    public final int seconds;
    public final int maxDays;
    public final int defaultDays;

    Interval(int seconds, int maxDays, int defaultDays) {
        this.seconds = seconds;
        this.maxDays = maxDays;
        this.defaultDays = defaultDays;
    }
}
