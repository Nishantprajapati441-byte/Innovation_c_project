package com.carejourney;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies Phase 1 application startup, Thymeleaf rendering, and i18n RTL switching.
 */
@SpringBootTest
@AutoConfigureMockMvc
class CareJourneyApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void homePageLoadsInEnglishLtr() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("lang=\"en\"")))
                .andExpect(content().string(containsString("dir=\"ltr\"")))
                .andExpect(content().string(containsString("bootstrap.min.css")))
                .andExpect(content().string(containsString("CareJourney India")));
    }

    @Test
    void homePageSwitchesToArabicRtl() throws Exception {
        mockMvc.perform(get("/?lang=ar"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("lang=\"ar\"")))
                .andExpect(content().string(containsString("dir=\"rtl\"")))
                .andExpect(content().string(containsString("bootstrap.rtl.min.css")));
    }

    @Test
    void homePageSwitchesToFrenchLtr() throws Exception {
        mockMvc.perform(get("/?lang=fr"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("lang=\"fr\"")))
                .andExpect(content().string(containsString("dir=\"ltr\"")))
                .andExpect(content().string(containsString("Demander un devis")));
    }
}
