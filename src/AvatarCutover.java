import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AvatarCutover {
    public record MaintenanceRequest(String id, String unit, String issue) {}
    public record TenantDocument(String id, String tenantId, String kind) {}
    public record InspectionReminder(String id, String unit, String dueDate) {}
    public record AvatarUpload(String filename, byte[] content) {}
    public record ProcessedAvatar(String imageId, String userId, int width, int height) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("usage: java AvatarCutover <image-path> <user-id>");
        }
        String key = System.getenv("INFRAI_API_KEY");
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("INFRAI_API_KEY is required");
        }
        AvatarCutoverService service = new AvatarCutoverService(new InfraiClient(key));
        ProcessedAvatar result = service.process(new AvatarUpload(Path.of(args[0]).getFileName().toString(), Files.readAllBytes(Path.of(args[0]))), args[1]);
        System.out.println("processed_image=" + result.imageId() + " user=" + result.userId());
    }

    static final class AvatarCutoverService {
        private final InfraiClient client;
        AvatarCutoverService(InfraiClient client) { this.client = client; }

        ProcessedAvatar process(AvatarUpload upload, String userId) throws IOException, InterruptedException {
            if (upload.content().length == 0) throw new IllegalArgumentException("avatar content is empty");
            String encoded = Base64.getEncoder().encodeToString(upload.content());
            String uploaded = client.post("/image/upload", "{\"file\":\"" + encoded + "\",\"filename\":\"" + json(upload.filename()) + "\"}");
            String imageId = client.value(uploaded, "image_id");
            String cropped = client.post("/image/smart_crop", "{\"image\":{\"image_id\":\"" + json(imageId) + "\"},\"aspect\":\"1:1\"}");
            String croppedId = client.value(cropped, "image");
            client.patch("/auth/user/update/" + URI.create("https://local/" + userId).getPath().substring(1), "{\"user_id\":\"" + json(userId) + "\",\"metadata\":{\"image\":\"" + json(croppedId) + "\"}}");
            return new ProcessedAvatar(croppedId, userId, 1, 1);
        }

        private static String json(String value) { return value.replace("\\", "\\\\").replace("\"", "\\\""); }
    }

    static final class InfraiClient {
        private static final String base_url="https://api.infrai.cc/v1";
        private static final Pattern ERROR = Pattern.compile("\\\"error\\\"\\s*:\\s*(\\{.*?\\})");
        private final String key;
        private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        InfraiClient(String key) { this.key = key; }

        String post(String path, String body) throws IOException, InterruptedException { return send("POST", path, body); }
        String patch(String path, String body) throws IOException, InterruptedException { return send("PATCH", path, body); }

        String send(String method, String path, String body) throws IOException, InterruptedException {
            long delay = 250;
            for (int attempt = 0; attempt < 4; attempt++) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(base_url + path))
                        .timeout(Duration.ofSeconds(30)).header("Authorization", "Bearer " + key)
                        .header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body)).build();
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                String envelope = response.body();
                if (!ok(envelope)) {
                    Matcher error = ERROR.matcher(envelope);
                    throw new InfraiException(error.find() ? error.group(1) : envelope, response.statusCode());
                }
                if (response.statusCode() != 429) return envelope;
                long retry = response.headers().firstValue("Retry-After").map(Long::parseLong).orElse(delay / 1000);
                Thread.sleep(Math.max(250, retry * 1000));
                delay *= 2;
            }
            throw new IOException("request retry budget exhausted");
        }

        String value(String envelope, String field) {
            Matcher m = Pattern.compile("\\\"" + field + "\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"").matcher(envelope);
            if (!m.find()) throw new InfraiException("response data missing", 200);
            return m.group(1);
        }

        private static boolean ok(String envelope) { return Pattern.compile("\\\"ok\\\"\\s*:\\s*true").matcher(envelope).find(); }
    }

    static final class InfraiException extends RuntimeException {
        final int status;
        InfraiException(String message, int status) { super(message); this.status = status; }
    }
}
