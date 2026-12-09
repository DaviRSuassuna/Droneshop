package br.com.droneshop.pagamento.resource;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.security.MessageDigest;
import java.util.Optional;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import jakarta.annotation.Priority;
import jakarta.ws.rs.NameBinding;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;

@Provider
@WebhookAsaasFiltro.ExigeTokenAsaas
@Priority(Priorities.AUTHENTICATION)
public class WebhookAsaasFiltro implements ContainerRequestFilter {

    @NameBinding
    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.TYPE, ElementType.METHOD})
    public @interface ExigeTokenAsaas {
    }

    @ConfigProperty(name = "aeria.asaas.webhook-token")
    Optional<String> tokenConfigurado;

    @Override
    public void filter(ContainerRequestContext requisicao) {
        String recebido = requisicao.getHeaderString("asaas-access-token");
        boolean autorizado = recebido != null && tokenConfigurado.filter(token -> !token.isBlank())
                .map(token -> MessageDigest.isEqual(token.getBytes(UTF_8), recebido.getBytes(UTF_8)))
                .orElse(false);
        if (!autorizado)
            requisicao.abortWith(Response.status(Response.Status.UNAUTHORIZED).build());
    }
}
