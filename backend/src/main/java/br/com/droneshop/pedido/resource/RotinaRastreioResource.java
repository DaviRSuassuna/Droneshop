package br.com.droneshop.pedido.resource;

import br.com.droneshop.dto.RotinaResponseDTO;
import br.com.droneshop.pedido.service.SimuladorRastreio;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

@Path("admin/rotinas/simular-rastreio")
@RolesAllowed("ADMIN")
@Produces(MediaType.APPLICATION_JSON)
public class RotinaRastreioResource {

    @Inject
    SimuladorRastreio simulador;

    @POST
    public RotinaResponseDTO simular(@QueryParam("idPedido") Long idPedido) {
        return new RotinaResponseDTO(simulador.simularAgora(idPedido));
    }
}
