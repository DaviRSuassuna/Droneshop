package br.com.droneshop.pedido.resource;

import java.time.LocalDateTime;

import br.com.droneshop.dto.RotinaResponseDTO;
import br.com.droneshop.pedido.service.PedidoService;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

@Path("admin/rotinas/pedidos-vencidos")
@RolesAllowed("ADMIN")
@Produces(MediaType.APPLICATION_JSON)
public class RotinaPedidoResource {

    @Inject
    PedidoService pedidos;

    @POST
    public RotinaResponseDTO cancelar(@QueryParam("referencia") LocalDateTime referencia) {
        return new RotinaResponseDTO(pedidos.cancelarVencidos(referencia == null ? LocalDateTime.now() : referencia));
    }
}
