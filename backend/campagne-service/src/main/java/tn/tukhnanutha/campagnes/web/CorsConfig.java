package tn.tukhnanutha.campagnes.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tn.tukhnanutha.campagnes.CampagnesProperties;

/** Autorise le frontend Angular (ng serve sur le port 4200) à appeler l'API. */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final CampagnesProperties proprietes;

    public CorsConfig(CampagnesProperties proprietes) {
        this.proprietes = proprietes;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns(proprietes.originesAutorisees().toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE");
    }
}
