package br.com.droneshop.pagamento;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import br.com.droneshop.pagamento.client.AsaasClient.Cartao;
import br.com.droneshop.pagamento.client.AsaasClient.CartaoGateway;
import br.com.droneshop.pagamento.client.AsaasClient.ClienteGateway;
import br.com.droneshop.pagamento.client.AsaasClient.ClientesGateway;
import br.com.droneshop.pagamento.client.AsaasClient.ErroGateway;
import br.com.droneshop.pagamento.client.AsaasClient.ErrosGateway;
import br.com.droneshop.pagamento.client.AsaasClient.NovoCliente;
import br.com.droneshop.pagamento.client.AsaasClient.NovoEstorno;
import br.com.droneshop.pagamento.client.AsaasClient.NovoPagamento;
import br.com.droneshop.pagamento.client.AsaasClient.PagamentoGateway;
import br.com.droneshop.pagamento.client.AsaasClient.PixGateway;
import br.com.droneshop.pagamento.client.AsaasClient.StatusGateway;
import br.com.droneshop.pagamento.client.AsaasClient.Titular;
import br.com.droneshop.pagamento.client.AsaasClient.Tokenizacao;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@PermitAll
@Path("/asaas-falso")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class AsaasFalso {

    static final String IMAGEM_PIX =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAACklEQVR4nGNgAAIAAAUAAen63NgAAAAASUVORK5CYII=";
    private static final AtomicLong SEQ = new AtomicLong();
    private static final Map<String, NovoCliente> CLIENTES = new ConcurrentHashMap<>();
    private static final Map<String, CartaoTokenizado> CARTOES = new ConcurrentHashMap<>();
    private static final Map<String, Pagamento> PAGAMENTOS = new ConcurrentHashMap<>();
    private static final Set<String> FALHAR_PROXIMA_COBRANCA = ConcurrentHashMap.newKeySet();
    private static final Map<String, Integer> REQUISICOES_COBRANCA = new ConcurrentHashMap<>();

    public record Cobranca(String customer, String billingType, BigDecimal value, BigDecimal totalValue,
            Integer installmentCount, LocalDate dueDate, String remoteIp, String externalReference,
            Titular creditCardHolderInfo, boolean usouToken) {
        static Cobranca de(NovoPagamento dados) {
            return new Cobranca(dados.customer(), dados.billingType(), dados.value(), dados.totalValue(),
                    dados.installmentCount(), dados.dueDate(), dados.remoteIp(), dados.externalReference(),
                    dados.creditCardHolderInfo(), dados.creditCardToken() != null);
        }
    }

    private record Pagamento(PagamentoGateway dados, PixGateway pix, Cobranca cobranca) {
    }

    private record CartaoTokenizado(String customer, CartaoGateway cartao) {
    }

    @GET
    @Path("/customers")
    public ClientesGateway listarClientes(@QueryParam("cpfCnpj") String documento, @QueryParam("limit") int limite) {
        return new ClientesGateway(CLIENTES.entrySet().stream()
                .filter(cliente -> cliente.getValue().cpfCnpj().equals(documento))
                .limit(limite).map(cliente -> new ClienteGateway(cliente.getKey())).toList());
    }

    @POST
    @Path("/customers")
    public ClienteGateway criarCliente(NovoCliente cliente) {
        String id = "cus_" + SEQ.incrementAndGet();
        CLIENTES.put(id, cliente);
        return new ClienteGateway(id);
    }

    @POST
    @Path("/payments")
    public Response criar(NovoPagamento pedido) {
        if (pedido.externalReference() != null) {
            REQUISICOES_COBRANCA.merge(pedido.externalReference(), 1, Integer::sum);
            if (FALHAR_PROXIMA_COBRANCA.remove(pedido.externalReference()))
                return Response.serverError().build();
        }
        if (pedido.customer() == null || !CLIENTES.containsKey(pedido.customer())) {
            return erro("Cliente inexistente.");
        }
        if ("PIX".equals(pedido.billingType())) {
            String id = "pay_" + SEQ.incrementAndGet();
            PagamentoGateway dados = new PagamentoGateway(id, "PENDING", "https://pagamento.example/pix/" + id,
                    pedido.externalReference(), null);
            PixGateway pix = new PixGateway(IMAGEM_PIX, "pix-falso-" + id, pedido.dueDate() + " 23:59:59");
            PAGAMENTOS.put(id, new Pagamento(dados, pix, Cobranca.de(pedido)));
            return Response.ok(dados).build();
        }
        if (!"CREDIT_CARD".equals(pedido.billingType())) {
            return erro("Forma de pagamento inválida.");
        }
        if (recusado(pedido.creditCard())) {
            return erro("Cartão recusado.");
        }
        CartaoGateway cartao;
        if (pedido.creditCardToken() == null) {
            cartao = gerarToken(pedido.customer(), pedido.creditCard());
        } else {
            CartaoTokenizado tokenizado = CARTOES.get(pedido.creditCardToken());
            if (tokenizado == null || !tokenizado.customer().equals(pedido.customer()))
                return erro("Cartão inválido para este cliente.");
            cartao = tokenizado.cartao();
        }
        if (cartao == null) {
            return erro("Cartão inválido.");
        }
        String id = "pay_" + SEQ.incrementAndGet();
        PagamentoGateway dados = new PagamentoGateway(id, "CONFIRMED", null, pedido.externalReference(), cartao);
        PAGAMENTOS.put(id, new Pagamento(dados, null, Cobranca.de(pedido)));
        return Response.ok(dados).build();
    }

    @POST
    @Path("/creditCard/tokenizeCreditCard")
    public Response tokenizar(Tokenizacao pedido) {
        if (pedido.customer() == null || !CLIENTES.containsKey(pedido.customer())) {
            return erro("Cliente inexistente.");
        }
        if (recusado(pedido.creditCard())) {
            return erro("Cartão recusado.");
        }
        CartaoGateway cartao = gerarToken(pedido.customer(), pedido.creditCard());
        return cartao == null ? erro("Cartão inválido.") : Response.ok(cartao).build();
    }

    @GET
    @Path("/payments/{id}")
    public Response consultar(@PathParam("id") String id) {
        Pagamento pagamento = PAGAMENTOS.get(id);
        return pagamento == null ? Response.status(404).build() : Response.ok(pagamento.dados()).build();
    }

    @GET
    @Path("/payments/{id}/status")
    public Response consultarStatus(@PathParam("id") String id) {
        Pagamento pagamento = PAGAMENTOS.get(id);
        return pagamento == null ? Response.status(404).build()
                : Response.ok(new StatusGateway(pagamento.dados().status())).build();
    }

    @GET
    @Path("/payments/{id}/pixQrCode")
    public Response consultarPix(@PathParam("id") String id) {
        Pagamento pagamento = PAGAMENTOS.get(id);
        return pagamento == null || pagamento.pix() == null ? Response.status(404).build()
                : Response.ok(pagamento.pix()).build();
    }

    @POST
    @Path("/payments/{id}/refund")
    public Response estornar(@PathParam("id") String id, NovoEstorno estorno) {
        return mudarStatus(id, "REFUNDED");
    }

    @POST
    @Path("/sandbox/payment/{id}/confirm")
    @Consumes(MediaType.WILDCARD)
    public Response confirmarPix(@PathParam("id") String id) {
        Pagamento pagamento = PAGAMENTOS.get(id);
        if (pagamento == null || pagamento.pix() == null) {
            return Response.status(404).build();
        }
        return mudarStatus(id, "RECEIVED");
    }

    @GET
    @Path("/teste/cobrancas/{id}")
    public Cobranca cobranca(@PathParam("id") String id) {
        return PAGAMENTOS.get(id).cobranca();
    }

    @GET
    @Path("/teste/clientes/{id}")
    public NovoCliente cliente(@PathParam("id") String id) {
        return CLIENTES.get(id);
    }

    @POST
    @Path("/teste/{referencia}/falhar-proxima-cobranca")
    @Consumes(MediaType.WILDCARD)
    public void falharProximaCobranca(@PathParam("referencia") String referencia) {
        FALHAR_PROXIMA_COBRANCA.add(referencia);
    }

    @GET
    @Path("/teste/{referencia}/requisicoes")
    public Map<String, Integer> requisicoes(@PathParam("referencia") String referencia) {
        return Map.of("total", REQUISICOES_COBRANCA.getOrDefault(referencia, 0));
    }

    private static Response mudarStatus(String id, String status) {
        Pagamento pagamento = PAGAMENTOS.computeIfPresent(id, (chave, anterior) -> {
            PagamentoGateway dados = anterior.dados();
            return new Pagamento(new PagamentoGateway(id, status, dados.invoiceUrl(), dados.externalReference(),
                    dados.creditCard()), anterior.pix(), anterior.cobranca());
        });
        return pagamento == null ? Response.status(404).build() : Response.ok().build();
    }

    private static boolean recusado(Cartao cartao) {
        return cartao != null && "RECUSADO".equals(cartao.holderName());
    }

    private static CartaoGateway gerarToken(String customer, Cartao cartao) {
        if (cartao == null || cartao.number() == null || cartao.number().length() < 4) {
            return null;
        }
        String numero = cartao.number();
        String token = "tok_" + SEQ.incrementAndGet();
        CartaoGateway dados = new CartaoGateway(numero.substring(numero.length() - 4), "MASTERCARD", token);
        CARTOES.put(token, new CartaoTokenizado(customer, dados));
        return dados;
    }

    private static Response erro(String descricao) {
        return Response.status(400).entity(new ErrosGateway(List.of(new ErroGateway(descricao)))).build();
    }
}
