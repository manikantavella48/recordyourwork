package com.recordyourwork.config;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Serves the static web UI directly from Spring Boot when app.web.static-dir is configured,
 * allowing a single free cloud container to host both the frontend and REST API same-origin.
 */
@Configuration
public class WebStaticConfig implements WebMvcConfigurer {

    private final String staticDir;

    public WebStaticConfig(@Value("${app.web.static-dir:}") String staticDir) {
        this.staticDir = staticDir;
    }

    private Path resolvedStaticRoot() {
        if (!StringUtils.hasText(staticDir)) {
            return null;
        }
        Path root = Path.of(staticDir.trim()).toAbsolutePath().normalize();
        return Files.isDirectory(root) ? root : null;
    }

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        if (resolvedStaticRoot() != null) {
            registry.addViewController("/").setViewName("forward:/index.html");
        }
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path root = resolvedStaticRoot();
        if (root == null) {
            return;
        }

        String rootUri = root.toUri().toString();
        if (!rootUri.endsWith("/")) {
            rootUri += "/";
        }

        registry.addResourceHandler("/index.html", "/manifest.json", "/service-worker.js", "/favicon.ico")
                .addResourceLocations(rootUri)
                .setCacheControl(CacheControl.noCache());

        registry.addResourceHandler("/pages/**")
                .addResourceLocations(rootUri + "pages/")
                .setCacheControl(CacheControl.noCache());

        for (String folder : new String[]{"css", "js", "services", "storage"}) {
            registry.addResourceHandler("/" + folder + "/**")
                    .addResourceLocations(rootUri + folder + "/")
                    .setCacheControl(CacheControl.noCache());
        }

        registry.addResourceHandler("/assets/**")
                .addResourceLocations(rootUri + "assets/")
                .setCacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic());
    }
}
