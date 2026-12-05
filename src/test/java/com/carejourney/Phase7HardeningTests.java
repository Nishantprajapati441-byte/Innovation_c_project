package com.carejourney;

import com.carejourney.repository.ExchangeRateRepository;
import com.carejourney.scheduler.ExchangeRateJob;
import com.carejourney.service.CurrencyService;
import com.carejourney.service.PriceProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Phase 7 security headers (CSP, X-Frame-Options, X-Content-Type-Options),
 * no-store caching on live APIs, and admin live-polling protection.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Phase7HardeningTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PriceProvider priceProvider;

    @Autowired
    private ExchangeRateRepository exchangeRateRepository;

    @Autowired
    private CurrencyService currencyService;

    @Test
    void securityHeadersAndNoStoreAreApplied() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "SAMEORIGIN"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(content().string(containsString("Rates updated:")))
                .andExpect(content().string(containsString("Rates By Exchange Rate API")));

        mockMvc.perform(get("/api/hospitals").param("city", "delhi"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void priceProviderAndExchangeRateFallbackWorkCleanly() {
        assertThat(priceProvider.fetchPrices()).isNotEmpty();

        ExchangeRateJob failingJob = new ExchangeRateJob(exchangeRateRepository, "http://127.0.0.1:1/unreachable");
        failingJob.refreshRates();
        assertThat(currencyService.getRatePerInr("USD")).isPositive();
    }

    @Test
    void adminLivePollingRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/admin/api/latest-requests"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/admin/login"));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void adminLivePollingReturnsJsonForAuthenticatedAdmin() throws Exception {
        mockMvc.perform(get("/admin/api/latest-requests"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.newCount").isNumber())
                .andExpect(jsonPath("$.requests").isArray());
    }

    @Test
    void footerAdminLinkAppearsOnPublicPagesInEnFrAr() throws Exception {
        for (String path : new String[]{"/", "/hospitals", "/quote"}) {
            mockMvc.perform(get(path).param("lang", "en"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("cj-footer-admin-link")))
                    .andExpect(content().string(containsString("href=\"/admin/login\"")))
                    .andExpect(content().string(containsString("bi-lock-fill")))
                    .andExpect(content().string(containsString("Admin Login")));

            mockMvc.perform(get(path).param("lang", "ar"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("dir=\"rtl\"")))
                    .andExpect(content().string(containsString("دخول المسؤول")));
        }

        mockMvc.perform(get("/").param("lang", "fr"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Connexion admin")));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void footerShowsGoToAdminWhenLoggedInAndHiddenInAdminPages() throws Exception {
        mockMvc.perform(get("/").param("lang", "en"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/admin/dashboard\"")))
                .andExpect(content().string(containsString("Go to Admin")));

        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("cj-footer-admin-link"))));
    }
}
