package br.com.droneshop.pedido.resource;

import br.com.droneshop.identidade.resource.UsuarioAtual;

import br.com.droneshop.exception.ResourceNotFoundException;
import br.com.droneshop.pedido.model.NotaFiscal;
import br.com.droneshop.pedido.service.NotaFiscalService;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Response;

/** XML e DANFE da nota: o admin vê todas; o cliente, só as dos próprios pedidos (#35). */
@Path("notas-fiscais/{id}")
@RolesAllowed({ "ADMINISTRATIVO", "CLIENTE" })
public class ArquivoNotaFiscalResource {

    @Inject
    NotaFiscalService notas;

    @Inject
    SecurityIdentity identidade;

    @Inject
    UsuarioAtual usuarioAtual;

    private NotaFiscal permitida(Long id) {
        NotaFiscal n = notas.buscar(id);
        boolean dono = n.getPedido().getCliente().getUsuario().getId().equals(usuarioAtual.id());
        if (!identidade.hasRole("ADMINISTRATIVO") && !dono)
            throw new ResourceNotFoundException("Nota fiscal não encontrada.");
        return n;
    }

    @GET
    @Path("xml")
    @Produces("application/xml")
    public Response xml(@PathParam("id") Long id) {
        var arquivo = QuarkusTransaction.requiringNew().call(() -> notas.prepararArquivo(permitida(id), false));
        return Response.ok(arquivo.baixar(), "application/xml")
                .header("Content-Disposition", "inline; filename=\"nfe-" + arquivo.numero() + ".xml\"").build();
    }

    @GET
    @Path("danfe")
    @Produces("application/pdf")
    public Response danfe(@PathParam("id") Long id) {
        var arquivo = QuarkusTransaction.requiringNew().call(() -> notas.prepararArquivo(permitida(id), true));
        return Response.ok(arquivo.baixar(), "application/pdf")
                .header("Content-Disposition", "inline; filename=\"danfe-" + arquivo.numero() + ".pdf\"").build();
    }
}
