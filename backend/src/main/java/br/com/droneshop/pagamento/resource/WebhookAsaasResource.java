package br.com.droneshop.pagamento.resource;

import br.com.droneshop.pagamento.dto.WebhookAsaasDTO;
import br.com.droneshop.pagamento.resource.WebhookAsaasFiltro.ExigeTokenAsaas;
import br.com.droneshop.pagamento.service.PagamentoService;
import jakarta.annotation.security.PermitAll;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/webhooks/asaas")
@PermitAll
public class WebhookAsaasResource {

    @Inject
    PagamentoService pagamentos;

    @POST
    @ExigeTokenAsaas
    @Consumes(MediaType.APPLICATION_JSON)
    public Response receber(WebhookAsaasDTO dto) {
        if (dto != null && dto.payment() != null)
            pagamentos.webhook(dto.payment().id());
        return Response.ok().build();
    }
}
