package scaletest;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.http.HttpProtocolBuilder;
import io.gatling.javaapi.http.HttpRequestActionBuilder;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.gatling.javaapi.core.CoreDsl.csv;
import static io.gatling.javaapi.core.CoreDsl.feed;
import static io.gatling.javaapi.core.CoreDsl.listFeeder;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

final class InsightApiGet {
    private static final String BASE_URL = "https://edge.scale.cdo.cisco.com";
    private static final String INSIGHTS_PATH = "/api/platform/ai-ops-insights/v1/insights";
    private static final String TENANT_ID = "tenant_id";
    private static final String TOKEN = "API_USER_TOKEN";
    private static final int TARGET_TENANTS = 20;
    private static final int MIN_TENANTS = 10;

    private InsightApiGet() {
    }

    static JsonNode readConfig(String property, String defaultConfig) {
        Path path = Path.of(System.getProperty(property, defaultConfig)).toAbsolutePath().normalize();
        try {
            JsonNode config = new ObjectMapper()
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(path.toFile());
            if (config == null || !config.isObject()) {
                throw new IllegalArgumentException("Expected a JSON object in " + path);
            }
            return config;
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot read Insight API JSON config at " + path);
        }
    }

    static int integer(JsonNode section, String name, int min, int max) {
        JsonNode value = section.path(name);
        if (!value.isIntegralNumber() || !value.canConvertToInt()
                || value.intValue() < min || value.intValue() > max) {
            throw new IllegalArgumentException(name + " must be an integer between " + min + " and " + max);
        }
        return value.intValue();
    }

    static ChainBuilder tenantFeed(JsonNode config) {
        JsonNode tokenCsv = config.path("tokenCsv");
        String resource = tokenCsv.asText("").strip();
        if (!tokenCsv.isTextual() || resource.isEmpty()) {
            throw new IllegalArgumentException("tokenCsv must be a CSV resource name");
        }
        return feed(listFeeder(readTenants(resource)).circular());
    }

    static HttpRequestActionBuilder listInsights(String requestName) {
        return http(requestName)
                .get(INSIGHTS_PATH)
                .header("Authorization", session -> "Bearer " + session.getString(TOKEN))
                .check(status().is(200));
    }

    static HttpProtocolBuilder protocol() {
        return http.baseUrl(BASE_URL)
                .acceptHeader("application/json")
                .disableWarmUp()
                .disableFollowRedirect();
    }

    private static List<Map<String, Object>> readTenants(String resource) {
        List<Map<String, Object>> rows;
        try {
            rows = csv(resource).readRecords();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Cannot read tenant token CSV resource " + resource);
        }

        List<Map<String, Object>> tenants = new ArrayList<>();
        Set<String> tenantIds = new HashSet<>();
        for (Map<String, Object> row : rows) {
            String tenantId = (String) row.get(TENANT_ID);
            String token = (String) row.get(TOKEN);
            if (tenantId == null || tenantId.isBlank() || token == null || token.isBlank()
                    || token.indexOf('\r') >= 0 || token.indexOf('\n') >= 0) {
                throw new IllegalArgumentException("Tenant CSV requires a tenant_id and API_USER_TOKEN on each row");
            }
            if (tenantIds.add(tenantId.strip())) {
                tenants.add(Map.of(TENANT_ID, tenantId.strip(), TOKEN, token.strip()));
            }
            if (tenants.size() == TARGET_TENANTS) {
                break;
            }
        }
        if (tenants.size() < MIN_TENANTS) {
            throw new IllegalArgumentException("Tenant CSV must contain at least " + MIN_TENANTS + " distinct tenants");
        }
        return tenants;
    }
}
