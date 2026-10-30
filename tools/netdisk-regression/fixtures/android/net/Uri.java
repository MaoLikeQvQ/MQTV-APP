package android.net;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public final class Uri {
    private final URI value;
    private Uri(String value) { this.value = URI.create(value); }
    public static Uri parse(String value) { return new Uri(value); }
    public String getHost() { return value.getHost(); }
    public String getPath() { return value.getPath(); }
    public String getQueryParameter(String key) {
        for (String pair : (value.getRawQuery() == null ? "" : value.getRawQuery()).split("&")) {
            String[] parts = pair.split("=", 2);
            if (URLDecoder.decode(parts[0], StandardCharsets.UTF_8).equals(key))
                return parts.length < 2 ? "" : URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
        }
        return null;
    }
    public static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20"); }
}
