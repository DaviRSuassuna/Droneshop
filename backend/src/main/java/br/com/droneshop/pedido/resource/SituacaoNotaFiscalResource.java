package br.com.droneshop.pedido.resource;

import br.com.droneshop.pedido.model.SituacaoNotaFiscal;
import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@PermitAll
@Path("situacoes-nota-fiscal")
@Produces(MediaType.APPLICATION_JSON)
public class SituacaoNotaFiscalResource {

    @GET
    public SituacaoNotaFiscal[] buscarTodos() {
        return SituacaoNotaFiscal.values();
    }
}
