package com.carejourney.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.LocaleChangeInterceptor;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Registers Spring MVC interceptors (locale switcher) and serves ONLY public
 * hospital-media images; private medical reports are never exposed statically.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final LocaleChangeInterceptor localeChangeInterceptor;
    private final String uploadDir;

    public WebConfig(
            LocaleChangeInterceptor localeChangeInterceptor,
            @Value("${carejourney.upload-dir:./uploads}") String uploadDir) {
        this.localeChangeInterceptor = localeChangeInterceptor;
        this.uploadDir = uploadDir;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(localeChangeInterceptor);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path mediaPath = Paths.get(uploadDir).toAbsolutePath().normalize().resolve("hospital-media");
        registry.addResourceHandler("/uploads/hospital-media/**")
                .addResourceLocations(mediaPath.toUri().toString());
    }
}
