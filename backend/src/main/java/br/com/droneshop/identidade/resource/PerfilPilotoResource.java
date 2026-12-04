package br.com.droneshop.identidade.resource;

import br.com.droneshop.identidade.model.PerfilPiloto;
import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

// Lista do perfil de piloto da tela de perfil (D31).
@PermitAll
@Path("perfis-piloto")
@Produces(MediaType.APPLICATION_JSON)
public class PerfilPilotoResource {

    @GET
    public PerfilPiloto[] buscarTodos() {
        return PerfilPiloto.values();
    }
}
