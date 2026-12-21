package scaletest;

import com.fasterxml.jackson.databind.JsonNode;
import io.gatling.javaapi.core.OpenInjectionStep;
import io.gatling.javaapi.core.Simulation;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static io.gatling.javaapi.core.CoreDsl.constantUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static scaletest.InsightApiGet.integer;

public class InsightApiBurst extends Simulation {
    private static final String DEFAULT_CONFIG = "src/test/resources/burst-get.json";

    public InsightApiBurst() {
        JsonNode config = InsightApiGet.readConfig("insights.burst.config", DEFAULT_CONFIG);
        validateOperationMix(config.path("operations"));
        List<OpenInjectionStep> phases = burstPhases(config.path("load"));

        setUp(scenario("Insights API GET burst")
                .exec(InsightApiGet.tenantFeed(config))
                .exec(InsightApiGet.listInsights("GET insights list"))
                .injectOpen(phases))
                .protocols(InsightApiGet.protocol());
    }

    private static void validateOperationMix(JsonNode operations) {
        int get = integer(operations, "get", 0, 100);
        int post = integer(operations, "post", 0, 100);
        int put = integer(operations, "put", 0, 100);
        if (get + post + put != 100) {
            throw new IllegalArgumentException("GET, POST and PUT percentages must total 100");
        }
        if (get != 100) {
            throw new IllegalArgumentException("InsightApiBurst currently supports only 100% GET");
        }
    }

    private static List<OpenInjectionStep> burstPhases(JsonNode load) {
        int baselineRate = integer(load, "baselineRequestsPerSecond", 1, Integer.MAX_VALUE);
        int spikeRate = integer(load, "spikeRequestsPerSecond", 1, Integer.MAX_VALUE);
        if (spikeRate <= baselineRate) {
            throw new IllegalArgumentException("Spike rate must be higher than the baseline rate");
        }
        Duration warmup = Duration.ofSeconds(integer(load, "warmupSeconds", 1, Integer.MAX_VALUE));
        Duration spikeDuration = Duration.ofSeconds(integer(load, "spikeDuration", 1, Integer.MAX_VALUE));
        Duration recovery = Duration.ofSeconds(integer(load, "recoverySeconds", 1, Integer.MAX_VALUE));
        int cycles = integer(load, "cycles", 1, Integer.MAX_VALUE);

        List<OpenInjectionStep> phases = new ArrayList<>();
        phases.add(constantUsersPerSec(baselineRate).during(warmup));
        for (int cycle = 0; cycle < cycles; cycle++) {
            phases.add(constantUsersPerSec(spikeRate).during(spikeDuration));
            phases.add(constantUsersPerSec(baselineRate).during(recovery));
        }
        return phases;
    }
}
