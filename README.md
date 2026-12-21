Gatling plugin for Maven - Java demo project
============================================

A simple showcase of a Maven project using the Gatling plugin for Maven. Refer to the plugin documentation
[on the Gatling website](https://docs.gatling.io/reference/integrations/build-tools/maven-plugin/) for usage.

This project is written in Java, others are available for [Kotlin](https://github.com/gatling/gatling-maven-plugin-demo-kotlin)
and [Scala](https://github.com/gatling/gatling-maven-plugin-demo-scala).

It includes:

* [Maven Wrapper](https://maven.apache.org/wrapper/), so that you can immediately run Maven with `./mvnw` without having
  to install it on your computer
* minimal `pom.xml`
* latest version of `io.gatling:gatling-maven-plugin` applied
* sample [Simulation](https://docs.gatling.io/reference/glossary/#simulation) class,
  demonstrating sufficient Gatling functionality
* proper source file layout

## Insight API GET burst

The simulation sends GET requests to the Insights list API in the CDO scale environment.
Run it from the repo root:

```sh
./mvnw gatling:test -Dgatling.simulationClass=scaletest.InsightApiBurst \
  -Dinsights.burst.config=src/test/resources/burst-get.json
```

The JSON sets the request percentages and the warm-up, spike, and recovery phases.
`spikeDuration` is the number of seconds to hold the spike rate.
Rates are totals across the selected tenants. The simulation currently accepts only
100% GET. It expects `tenant_id` and `API_USER_TOKEN` columns in the ignored token CSV.
Set `tokenCsv` to a name relative to the test classpath root, such as
`api_user_tokens.csv` for the CSV in `src/test/resources`. The simulation cycles
through the first 20 distinct tenants in the CSV, and requires at least 10.

## Insight API GET breakpoint

The breakpoint simulation reuses the GET request and tenant rotation from the burst.
Virtual users share HTTP connections, and each request sends its own tenant token.
It runs at 200, 300, 500, 700, 900, and 1,000 requests/sec across the tenant pool.
Each level lasts two minutes, for 12 minutes of scheduled load.
Run it against the CDO scale environment from the repo root:

```sh
./mvnw gatling:test -Dgatling.simulationClass=scaletest.InsightApiBreakpoint \
  -Dinsights.breakpoint.config=src/test/resources/breakpoint-get.json
```

Edit the JSON to set the rates, `spikeDuration` in seconds per level, and limits. The initial limits of
500 ms p95 and 1% failed requests are examples. Replace them with the Insight API
SLOs before using this test to judge capacity.

Gatling reports and checks each rate separately after all configured levels finish.
Read the levels in increasing rate order and record the last passing rate before
the first failing rate. If all levels pass, the breakpoint was not reached at
the configured ceiling. If the first level fails, retry from a lower starting rate.
