package br.com.droneshop.pagamento.resource;

import java.util.List;

import br.com.droneshop.administracao.ModuloAdmin;
import br.com.droneshop.administracao.model.ModuloSistema;
import br.com.droneshop.identidade.resource.UsuarioAtual;
import br.com.droneshop.pagamento.dto.PagamentoCheckoutRequestDTO;
import br.com.droneshop.pagamento.dto.PagamentoCheckoutResponseDTO;
import br.com.droneshop.pagamento.dto.PagamentoResponseDTO;
import br.com.droneshop.pagamento.dto.SincronizarPagamentoRequestDTO;
import br.com.droneshop.pagamento.service.PagamentoService;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** Pagamentos do pedido: o cliente dono paga, o admin consulta (#27). */
@Path("pedidos/{id}/pagamentos")
@Produces(MediaType.APPLICATION_JSON)
public class PagamentoResource {

    @Inject
    UsuarioAtual usuarioAtual;

    @Inject
    PagamentoService pagamentos;

    @Inject
    HttpServerRequest requisicao;

    @POST
    @Path("checkout")
    @RolesAllowed("CLIENTE")
    @Consumes(MediaType.APPLICATION_JSON)
    public PagamentoCheckoutResponseDTO checkout(@PathParam("id") Long idPedido,
            @NotNull(message = "Informe o pagamento (back)") @Valid PagamentoCheckoutRequestDTO dto) {
        String ipCliente = requisicao.remoteAddress().host();
        return pagamentos.checkout(usuarioAtual.id(), idPedido, dto, ipCliente);
    }

    @POST
    @Path("simular-pix")
    @RolesAllowed("CLIENTE")
    public PagamentoResponseDTO simularPix(@PathParam("id") Long idPedido) {
        return PagamentoResponseDTO.de(pagamentos.simularPix(usuarioAtual.id(), idPedido));
    }

    @POST
    @Path("sincronizar")
    @RolesAllowed("CLIENTE")
    @Consumes(MediaType.APPLICATION_JSON)
    public PagamentoResponseDTO sincronizar(@PathParam("id") Long idPedido,
            @NotNull(message = "Informe o pagamento (back)") @Valid SincronizarPagamentoRequestDTO dto) {
        return PagamentoResponseDTO.de(pagamentos.sincronizar(usuarioAtual.id(), idPedido, dto.idPagamentoGateway()));
    }

    @GET
    @RolesAllowed("ADMINISTRATIVO")
    @ModuloAdmin(ModuloSistema.PAGAMENTO)
    @Transactional
    public List<PagamentoResponseDTO> listar(@PathParam("id") Long idPedido) {
        return pagamentos.doPedido(idPedido).stream().map(PagamentoResponseDTO::de).toList();
    }
}
