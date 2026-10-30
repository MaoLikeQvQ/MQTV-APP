package okhttp3;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** No socket implementation: every production request must match an explicit test route. */
public final class OkHttpClient {
    public interface Route { Response respond(Request request) throws IOException; }
    public static Route route = request -> { throw new AssertionError("Unconfigured request: " + request.url().encodedPath()); };
    public FixtureCall newCall(Request request) { return new FixtureCall(request); }
    public static final class FixtureCall {
        private final Request request;
        private FixtureCall(Request request) { this.request = request; }
        public Response execute() throws IOException { return route.respond(request); }
    }
    public static final class Builder {
        public Builder connectTimeout(long value, TimeUnit unit) { return this; }
        public Builder readTimeout(long value, TimeUnit unit) { return this; }
        public Builder callTimeout(long value, TimeUnit unit) { return this; }
        public Builder followRedirects(boolean value) { return this; }
        public OkHttpClient build() { return new OkHttpClient(); }
    }
}
