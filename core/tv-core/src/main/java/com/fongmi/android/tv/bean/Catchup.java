package com.fongmi.android.tv.bean;

import com.google.gson.annotations.SerializedName;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class Catchup {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("(\\$?\\{[^}]*\\})");
    private static final Pattern TAG_PATTERN = Pattern.compile("\\{([^}]+)\\}");

    @SerializedName("type")
    private String type;
    @SerializedName("days")
    private String days;
    @SerializedName("regex")
    private String regex;
    @SerializedName("source")
    private String source;
    @SerializedName("replace")
    private String replace;

    public static Catchup PLTV() {
        return PLTV(7);
    }

    public static Catchup PLTV(int days) {
        Catchup item = new Catchup();
        if (days > 0) item.setDays(String.valueOf(days));
        item.setType("append");
        item.setRegex("/PLTV/");
        item.setReplace("/PLTV/,/TVOD/");
        item.setSource("?playseek=${(b)yyyyMMddHHmmss}-${(e)yyyyMMddHHmmss}");
        return item;
    }

    public static Catchup create() {
        return new Catchup();
    }

    public static Catchup decide(Catchup major, Catchup minor) {
        Catchup template = major.isEmpty() ? minor : major;
        String days = major.getDays().isEmpty() ? minor.days : major.days;
        if (template.isEmpty() && (days == null || days.isEmpty())) return null;
        if (Objects.equals(template.days, days)) return template;
        Catchup item = new Catchup();
        item.type = template.type;
        item.days = days;
        item.regex = template.regex;
        item.source = template.source;
        item.replace = template.replace;
        return item;
    }

    public String getType() {
        return type == null ? "" : type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getDays() {
        return days == null ? "" : days;
    }

    public int getDayCount() {
        if (getDays().isEmpty()) return 0;
        try {
            return Math.max(0, Integer.parseInt(days.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public void setDays(String days) {
        this.days = days;
    }

    public String getRegex() {
        return regex == null ? "" : regex;
    }

    public void setRegex(String regex) {
        this.regex = regex;
    }

    public String getReplace() {
        return replace == null ? "" : replace;
    }

    public void setReplace(String replace) {
        this.replace = replace;
    }

    public String getSource() {
        return source == null ? "" : source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public boolean match(String url) {
        String regex = getRegex();
        if (url.contains(regex)) return true;
        try {
            return Pattern.compile(regex).matcher(url).find();
        } catch (PatternSyntaxException e) {
            return false;
        }
    }

    public boolean isEmpty() {
        return getSource().isEmpty();
    }

    private boolean isDefault() {
        return getType().equals("default");
    }

    private String append(String url, String result) {
        String[] splits = getReplace().split(",", 2);
        if (splits.length == 2) url = url.replaceAll(splits[0], splits[1]);
        if (url.contains("?") && result.startsWith("?")) result = "&" + result.substring(1);
        return url + result;
    }

    public String format(String url, EpgData data) {
        String result = getSource();
        Matcher matcher = TOKEN_PATTERN.matcher(result);
        while (matcher.find()) result = result.replace(matcher.group(1), formatToken(matcher.group(1), data));
        return isDefault() ? result : append(url, result);
    }

    private String formatTime(long millis, String fmt, ZoneId zoneId) {
        boolean utc = fmt.endsWith("|UTC");
        if (utc) fmt = fmt.substring(0, fmt.length() - 4);
        if (fmt.equals("timestamp")) return String.valueOf(millis / 1000);
        if (utc) zoneId = ZoneOffset.UTC;
        return DateTimeFormatter.ofPattern(fmt, Locale.ROOT).format(Instant.ofEpochMilli(millis).atZone(zoneId));
    }

    private String formatToken(String group, EpgData data) {
        Matcher matcher = TAG_PATTERN.matcher(group);
        if (!matcher.find()) return "";
        String tag = matcher.group(1);
        int paren = tag.indexOf(')');
        if (tag.startsWith("(b") && paren >= 0) return formatTime(data.getStartTime(), tag.substring(paren + 1), data.getZoneId());
        if (tag.startsWith("(e") && paren >= 0) return formatTime(data.getEndTime(), tag.substring(paren + 1), data.getZoneId());
        if (tag.equals("utcend") || tag.startsWith("utcend:")) return String.valueOf(data.getEndTime() / 1000);
        if (tag.equals("utc") || tag.startsWith("utc:")) return String.valueOf(data.getStartTime() / 1000);
        return "";
    }
}
