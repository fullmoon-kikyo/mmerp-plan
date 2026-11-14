import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Container health check using the JRE only. It never prints response bodies or request URLs. */
public final class HttpProbe {
    private HttpProbe() {}

    public static void main(String[] args) {
        System.exit(check(args));
    }

    private static int check(String[] args) {
        final URI target;
        final int expected;
        try {
            if (args.length > 2) throw new IllegalArgumentException();
            target = URI.create(args.length == 0 ? "http://127.0.0.1:8080/actuator/health" : args[0]);
            expected = args.length < 2 ? 200 : Integer.parseInt(args[1]);
            if (!("http".equals(target.getScheme()) || "https".equals(target.getScheme()))
                    || target.getHost() == null || target.getUserInfo() != null
                    || target.getFragment() != null || expected < 100 || expected > 599) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException invalid) {
            System.err.println("health_probe_invalid_arguments");
            return 2;
        }

        try (var client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build()) {
            var request = HttpRequest.newBuilder(target).timeout(Duration.ofSeconds(3)).GET().build();
            var response = client.send(request, HttpResponse.BodyHandlers.discarding());
            System.out.println("health_probe_http_status=" + response.statusCode());
            return response.statusCode() == expected ? 0 : 1;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            System.err.println("health_probe_error=InterruptedException");
            return 1;
        } catch (Exception failure) {
            System.err.println("health_probe_error=" + failure.getClass().getSimpleName());
            return 1;
        }
    }
}
