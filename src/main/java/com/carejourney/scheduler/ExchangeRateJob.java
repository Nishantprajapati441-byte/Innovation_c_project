package com.carejourney.scheduler;

import com.carejourney.entity.ExchangeRate;
import com.carejourney.repository.ExchangeRateRepository;
import com.carejourney.service.CurrencyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * Scheduled job that fetches currency exchange rates once every 24 hours
 * and persists them into the exchange_rate table. Falls back silently to
 * last saved or static rates if the external API is unreachable.
 */
@Component
public class ExchangeRateJob {

    private static final Logger log = LoggerFactory.getLogger(ExchangeRateJob.class);

    private final ExchangeRateRepository exchangeRateRepository;
    private final RestClient restClient;
    private final String apiUrl;

    public ExchangeRateJob(
            ExchangeRateRepository exchangeRateRepository,
            @Value("${carejourney.exchange-rate.api-url:https://open.er-api.com/v6/latest/INR}") String apiUrl) {
        this.exchangeRateRepository = exchangeRateRepository;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
        this.apiUrl = apiUrl;
    }

    /**
     * Runs shortly after startup and then once every 24 hours.
     */
    @Scheduled(initialDelay = 1_500L, fixedRate = 86_400_000L)
    public void refreshRates() {
        try {
            Map<String, Object> body = restClient.get()
                    .uri(apiUrl)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            if (body == null || !(body.get("rates") instanceof Map<?, ?> rawRates)) {
                log.warn("Exchange-rate API returned unexpected payload; keeping cached rates.");
                return;
            }

            LocalDateTime now = LocalDateTime.now();
            for (String code : CurrencyService.getTrackedCurrencies()) {
                Object val = rawRates.get(code);
                if (val instanceof Number num && num.doubleValue() > 0) {
                    ExchangeRate er = exchangeRateRepository.findById(code).orElseGet(ExchangeRate::new);
                    er.setCurrency(code);
                    er.setRatePerInr(BigDecimal.valueOf(num.doubleValue()));
                    er.setUpdatedAt(now);
                    er.setProviderAvailable(true);
                    exchangeRateRepository.save(er);
                } else {
                    exchangeRateRepository.findById(code).ifPresent(er -> {
                        er.setProviderAvailable(false);
                        er.setUpdatedAt(now);
                        exchangeRateRepository.save(er);
                    });
                }
            }
            log.info("Refreshed currency exchange rates from {}", apiUrl);
        } catch (Exception ex) {
            log.warn("Exchange-rate API unavailable ({}); using cached/fallback rates.", ex.getMessage());
        }
    }
}
