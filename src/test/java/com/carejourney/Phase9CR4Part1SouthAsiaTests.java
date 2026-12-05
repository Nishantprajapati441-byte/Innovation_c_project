package com.carejourney;

import com.carejourney.entity.ExchangeRate;
import com.carejourney.entity.Region;
import com.carejourney.repository.AdminAuditLogRepository;
import com.carejourney.repository.ExchangeRateRepository;
import com.carejourney.service.CountryRegionMapper;
import com.carejourney.service.RegionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Verifies Change Request 4 Part 1: SOUTH_ASIA region, India's neighbours optgroup,
 * Bangladesh -> SOUTH_ASIA / BDT suggestion, hiding unavailable currencies,
 * SOUTH_ASIA home-cost comparisons, and /admin/countries disable/region updates.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Phase9CR4Part1SouthAsiaTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private CountryRegionMapper countryRegionMapper;
    @Autowired private ExchangeRateRepository exchangeRateRepository;
    @Autowired private RegionService regionService;
    @Autowired private AdminAuditLogRepository auditLogRepository;

    private void seedRate(String code, String rate, boolean available) {
        ExchangeRate er = exchangeRateRepository.findById(code).orElseGet(ExchangeRate::new);
        er.setCurrency(code);
        er.setRatePerInr(new BigDecimal(rate));
        er.setUpdatedAt(LocalDateTime.now());
        er.setProviderAvailable(available);
        exchangeRateRepository.save(er);
    }

    @Test
    void neighboursOptgroupAppearsFirstAndBangladeshSuggestsSouthAsiaAndBdt() throws Exception {
        seedRate("BDT", "1.42000000", true);
        seedRate("MMK", "24.80000000", false);

        assertThat(countryRegionMapper.suggestRegion("BD")).isEqualTo(Region.SOUTH_ASIA);
        assertThat(countryRegionMapper.suggestCurrencyForCountry("BD")).isEqualTo("BDT");
        assertThat(countryRegionMapper.getNeighbourCountries(Locale.ENGLISH))
                .extracting(CountryRegionMapper.CountryOption::code)
                .containsExactlyInAnyOrder("NP", "BT", "BD", "LK", "MV", "PK", "AF", "MM", "CN");

        // Unavailable MMK must be hidden while available BDT appears
        assertThat(regionService.getAvailableCurrencies(Region.SOUTH_ASIA))
                .contains("BDT", "USD")
                .doesNotContain("MMK");

        String quoteHtml = mockMvc.perform(get("/quote").param("lang", "en"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("India&#39;s neighbours")))
                .andExpect(content().string(containsString("Medical visa and travel rules depend on your nationality.")))
                .andReturn().getResponse().getContentAsString();

        assertThat(quoteHtml.indexOf("optgroup label=\"India&#39;s neighbours\""))
                .isLessThan(quoteHtml.indexOf("optgroup label=\"All countries\""));

        // Comparison in SOUTH_ASIA converts to BDT cleanly
        mockMvc.perform(get("/api/comparison")
                        .param("treatment", "knee-replacement")
                        .param("region", "south_asia")
                        .param("currency", "BDT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("BDT"))
                .andExpect(jsonPath("$.indiaCheapestFormatted").value(containsString("BDT")));
    }

    @Test
    @WithMockUser(username = "admin@carejourney.in", roles = "ADMIN")
    void adminCanDisableCountryInSupportedCountriesAndLogsAudit() throws Exception {
        mockMvc.perform(get("/admin/countries"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Supported Countries")))
                .andExpect(content().string(containsString("Nepal")));

        mockMvc.perform(post("/admin/countries/PK/update")
                        .param("region", "SOUTH_ASIA")
                        .param("enabled", "false")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/countries"));

        mockMvc.perform(get("/quote"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("value=\"PK\""))));

        assertThat(auditLogRepository.findTop200ByOrderByTimeDesc())
                .anyMatch(l -> "SupportedCountry".equals(l.getEntityType())
                        && l.getSummary().contains("Country PK"));
    }
}
