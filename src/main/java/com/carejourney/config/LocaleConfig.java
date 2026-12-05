package com.carejourney.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;
import org.springframework.web.servlet.i18n.LocaleChangeInterceptor;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * Configures internationalization (English, French, Arabic) using cookies
 * and the ?lang= query parameter, with Arabic triggering RTL layout.
 */
@Configuration
public class LocaleConfig {

    public static final List<String> SUPPORTED_LOCALES = List.of("en", "fr", "ar");

    @Bean
    public LocaleResolver localeResolver() {
        CookieLocaleResolver resolver = new CookieLocaleResolver("cj_lang") {
            @Override
            protected Locale determineDefaultLocale(HttpServletRequest request) {
                Locale headerLocale = request.getLocale();
                if (headerLocale != null && SUPPORTED_LOCALES.contains(headerLocale.getLanguage())) {
                    return Locale.forLanguageTag(headerLocale.getLanguage());
                }
                return Locale.ENGLISH;
            }
        };
        resolver.setDefaultLocale(Locale.ENGLISH);
        resolver.setCookieMaxAge(Duration.ofDays(30));
        resolver.setCookiePath("/");
        return resolver;
    }

    @Bean
    public LocaleChangeInterceptor localeChangeInterceptor() {
        LocaleChangeInterceptor interceptor = new LocaleChangeInterceptor();
        interceptor.setParamName("lang");
        return interceptor;
    }
}
