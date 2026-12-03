package tn.tukhnanutha.parc.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tn.tukhnanutha.parc.ParcProperties;

/** Autorise le frontend Angular (ng serve sur le port 4200) à appeler l'API. */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final ParcProperties proprietes;

    public CorsConfig(ParcProperties proprietes) {
        this.proprietes = proprietes;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(proprietes.corsOrigines().toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "DELETE");
    }
}
