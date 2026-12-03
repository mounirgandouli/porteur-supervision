package tn.tukhnanutha.telemetrie;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Description OpenAPI du service Télémétrie (BNF5). Servie par la gateway sous GET /api/docs/telemetrie, réservée au rôle ADMIN. */
@Configuration
public class ConfigOpenApi {

    @Bean
    public OpenAPI descriptionOpenApi() {
        return new OpenAPI()
                .info(new Info().title("Service Télémétrie").version("0.1.0").description("Mesures, statut technique et statistiques des Porteurs"))
                .components(new Components().addSecuritySchemes("jeton", new SecurityScheme().type(SecurityScheme.Type.HTTP)
                        .scheme("bearer").bearerFormat("JWT").description("Jeton Keycloak du realm tukhnanutha (audience supervision-api)")))
                .addSecurityItem(new io.swagger.v3.oas.models.security.SecurityRequirement().addList("jeton"));
    }
}
