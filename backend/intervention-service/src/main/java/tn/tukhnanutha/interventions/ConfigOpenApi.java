package tn.tukhnanutha.interventions;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Description OpenAPI du service Interventions (BNF5). Servie par la gateway sous GET /api/docs/interventions, réservée au rôle ADMIN. */
@Configuration
public class ConfigOpenApi {

    @Bean
    public OpenAPI descriptionOpenApi() {
        return new OpenAPI()
                .info(new Info().title("Service Interventions").version("0.1.0").description("Interventions des techniciens (BF7)"))
                .components(new Components().addSecuritySchemes("jeton", new SecurityScheme().type(SecurityScheme.Type.HTTP)
                        .scheme("bearer").bearerFormat("JWT").description("Jeton Keycloak du realm tukhnanutha (audience supervision-api)")))
                .addSecurityItem(new io.swagger.v3.oas.models.security.SecurityRequirement().addList("jeton"));
    }
}
