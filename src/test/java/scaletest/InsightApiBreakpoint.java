package scaletest;

import com.fasterxml.jackson.databind.JsonNode;
import io.gatling.javaapi.core.Assertion;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.OpenInjectionStep;
import io.gatling.javaapi.core.PopulationBuilder;
import io.gatling.javaapi.core.Simulation;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static io.gatling.javaapi.core.CoreDsl.constantUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.details;
import static io.gatling.javaapi.core.CoreDsl.nothingFor;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static scaletest.InsightApiGet.integer;

public class InsightApiBreakpoint extends Simulation {
    private static final String DEFAULT_CONFIG = "src/test/resources/breakpoint-get.json";

    public InsightApiBreakpoint() {
        JsonNode config = InsightApiGet.readConfig("insights.breakpoint.config", DEFAULT_CONFIG);
        JsonNode load = config.path("load");
        List<Integer> rates = rates(load);
        Duration spikeDuration = Duration.ofSeconds(integer(load, "spikeDuration", 1, Integer.MAX_VALUE));
        JsonNode limits = config.path("limits");
        int maxP95Millis = integer(limits, "maxP95Millis", 1, Integer.MAX_VALUE);
        double maxFailedPercent = limits.path("maxFailedPercent").asDouble(Double.NaN);
        if (!limits.path("maxFailedPercent").isNumber() || !Double.isFinite(maxFailedPercent)
                || maxFailedPercent < 0 || maxFailedPercent > 100) {
            throw new IllegalArgumentException("maxFailedPercent must be a number between 0 and 100");
        }

        ChainBuilder tenantFeed = InsightApiGet.tenantFeed(config);
        List<PopulationBuilder> populations = new ArrayList<>();
        List<Assertion> assertions = new ArrayList<>();
        Duration delay = Duration.ZERO;
        for (int rate : rates) {
            // Each rate has its own request name so Gatling can report and check it separately.
            String level = rate + " req/s";
            String request = "GET insights list at " + level;
            List<OpenInjectionStep> injection = new ArrayList<>();
            if (!delay.isZero()) {
                injection.add(nothingFor(delay));
            }
            injection.add(constantUsersPerSec(rate).during(spikeDuration));
            populations.add(scenario("Breakpoint " + level)
                    .exec(tenantFeed)
                    .exec(InsightApiGet.listInsights(request))
                    .injectOpen(injection));
            assertions.add(details(request).responseTime().percentile(95.0).lte(maxP95Millis));
            assertions.add(details(request).failedRequests().percent().lte(maxFailedPercent));
            delay = delay.plus(spikeDuration);
        }
        setUp(populations)
                .protocols(InsightApiGet.protocol().shareConnections())
                .assertions(assertions);
    }

    private static List<Integer> rates(JsonNode load) {
        JsonNode configuredRates = load.path("requestsPerSecond");
        if (!configuredRates.isArray() || configuredRates.size() < 2) {
            throw new IllegalArgumentException("requestsPerSecond must contain at least two increasing rates");
        }
        List<Integer> rates = new ArrayList<>();
        int previous = 0;
        for (JsonNode value : configuredRates) {
            if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() <= previous) {
                throw new IllegalArgumentException("requestsPerSecond must contain strictly increasing positive integers");
            }
            previous = value.intValue();
            rates.add(previous);
        }
        return rates;
    }
}
