package de.anton.wannpasstes;

import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/** Shared rolling request budget for the two local Open-Meteo clients. */
final class OpenMeteoQuota implements ClientHttpRequestInterceptor {

    static final OpenMeteoQuota INSTANCE = new OpenMeteoQuota();
    static final String REQUEST_COST = "X-Local-Forecast-Cost";

    private final List<Budget> budgets = List.of(
            new Budget(Duration.ofMinutes(1), 580),
            new Budget(Duration.ofHours(1), 4800),
            new Budget(Duration.ofDays(1), 9600));

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        String cost = request.getHeaders().getFirst(REQUEST_COST);
        request.getHeaders().remove(REQUEST_COST);
        reserve(cost == null ? 1 : Integer.parseInt(cost));
        return execution.execute(request, body);
    }

    private synchronized void reserve(int cost) {
        long now = System.nanoTime();
        for (Budget budget : budgets) {
            while (!budget.charges.isEmpty() && now - budget.charges.getFirst().time >= budget.window) {
                budget.used -= budget.charges.removeFirst().cost;
            }
            if (budget.used + cost > budget.limit) {
                throw new RestClientException("Local Open-Meteo request budget exhausted");
            }
        }
        Charge charge = new Charge(now, cost);
        for (Budget budget : budgets) {
            budget.charges.addLast(charge);
            budget.used += cost;
        }
    }

    private record Charge(long time, int cost) {
    }

    private static final class Budget {
        private final long window;
        private final int limit;
        private final Deque<Charge> charges = new ArrayDeque<>();
        private int used;

        private Budget(Duration window, int limit) {
            this.window = window.toNanos();
            this.limit = limit;
        }
    }
}
