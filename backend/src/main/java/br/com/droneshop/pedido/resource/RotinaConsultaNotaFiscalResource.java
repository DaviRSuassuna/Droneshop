package br.com.droneshop.pedido.resource;

import br.com.droneshop.dto.RotinaResponseDTO;
import br.com.droneshop.pedido.service.ConsultaNotaFiscal;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("admin/rotinas/consultar-nfe")
@RolesAllowed("ADMIN")
@Produces(MediaType.APPLICATION_JSON)
public class RotinaConsultaNotaFiscalResource {

    @Inject
    ConsultaNotaFiscal consulta;

    @POST
    public RotinaResponseDTO consultar() {
        return new RotinaResponseDTO(consulta.consultarAgora());
    }
}
