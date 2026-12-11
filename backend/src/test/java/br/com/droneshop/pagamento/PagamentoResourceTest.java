package br.com.droneshop.pagamento;

import static br.com.droneshop.testes.Api.anonimo;
import static br.com.droneshop.testes.Api.como;
import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import br.com.droneshop.testes.Dados;
import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

@QuarkusTest
@Tag("issue-27")
class PagamentoResourceTest {

    private static final Map<String, String> PIX = Map.of("metodo", "PIX");

    @ConfigProperty(name = "aeria.asaas.webhook-token")
    String tokenWebhook;

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void checkoutCartaoUsaTotalDoPedidoEAplicaSaidaUmaVez(int parcelas) {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 2, Fixtures.CARTAO, parcelas);
        var dados = given().when().get("/pedidos/{id}", pedido).then().statusCode(200).extract().jsonPath();
        var pagamento = cartao();
        Object cpfTitular = ((Map<?, ?>) pagamento.get("titular")).get("cpf");
        pagamento.put("parcelas", parcelas);
        pagamento.put("valor", 1);
        pagamento.put("totalValue", 2);
        String id = checkout(cliente, pedido, pagamento).statusCode(200)
                .body("status.id", equalTo(2)).body("status.nome", equalTo("APROVADO"))
                .body("detalheStatus", equalTo("CONFIRMED"))
                .extract().path("idPagamentoGateway");

        String clienteGateway = cobranca(id).statusCode(200)
                .body("externalReference", equalTo(Long.toString(pedido)))
                .body("billingType", equalTo("CREDIT_CARD"))
                .body("creditCardHolderInfo.email", equalTo(cliente.email()))
                .body("creditCardHolderInfo.cpfCnpj", equalTo(cpfTitular))
                .body("creditCardHolderInfo.addressNumber", equalTo("10"))
                .body("remoteIp", notNullValue())
                .body("usouToken", equalTo(false))
                .body("value", parcelas == 1 ? equalTo(dados.getFloat("valorTotal")) : nullValue())
                .body("totalValue", parcelas > 1 ? equalTo(dados.getFloat("valorTotal")) : nullValue())
                .body("installmentCount", parcelas > 1 ? equalTo(parcelas) : nullValue())
                .extract().path("customer");
        anonimo().when().get("/asaas-falso/teste/clientes/{id}", clienteGateway).then().statusCode(200)
                .body("email", equalTo(cliente.email()))
                .body("name", notNullValue())
                .body("cpfCnpj", equalTo(cpfTitular));

        sincronizar(cliente, pedido, id).statusCode(200).body("status.nome", equalTo("APROVADO"));
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PAGO"));
        given().queryParam("idProduto", produto).queryParam("idTipo", Fixtures.MOV_SAIDA).when()
                .get("/estoque/movimentos").then().statusCode(200)
                .body("totalItems", equalTo(1))
                .body("items[0].origem.nome", equalTo("SISTEMA"))
                .body("items[0].autor", nullValue());
        assertEquals(8, estoque(produto));
        given().queryParam("idProduto", produto).when().get("/estoque/reservas")
                .then().statusCode(200).body("totalItems", equalTo(0));
        given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200)
                .body("$", hasSize(1))
                .body("[0].vigente", equalTo(true))
                .body("[0].status.nome", equalTo("APROVADO"))
                .body("[0].gatewayTransacaoId", equalTo(id));
    }

    @Test
    void checkoutESincronizacaoExigemDonoECheckoutRejeitaPedidoPago() {
        Fixtures.Cliente dono = Fixtures.novoCliente();
        Fixtures.Cliente outro = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(dono, produto, 1, Fixtures.CARTAO);
        checkout(outro, pedido, cartao()).statusCode(404);
        sincronizar(outro, pedido, "pay_inexistente").statusCode(404);

        Fixtures.pagarComCartao(dono, pedido).then().statusCode(200);
        checkout(dono, pedido, cartao()).statusCode(409);
    }

    @Test
    void cartaoRecusadoPermiteNovaTentativaComOutroPagamentoVigente() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.CARTAO);
        checkout(cliente, pedido, Fixtures.pagamentoComCartao("RECUSADO")).statusCode(200)
                .body("status.nome", equalTo("RECUSADO"))
                .body("detalheStatus", equalTo("Cartão recusado."))
                .body("idPagamentoGateway", nullValue());
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PENDENTE"));
        String aprovado = checkout(cliente, pedido, cartao()).statusCode(200)
                .body("status.nome", equalTo("APROVADO"))
                .extract().path("idPagamentoGateway");
        given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200)
                .body("$", hasSize(2))
                .body("findAll { it.vigente }", hasSize(1))
                .body("find { it.vigente }.status.nome", equalTo("APROVADO"))
                .body("find { it.vigente }.gatewayTransacaoId", equalTo(aprovado))
                .body("find { !it.vigente }.status.nome", equalTo("RECUSADO"))
                .body("find { !it.vigente }.gatewayTransacaoId", nullValue());
    }

    @Test
    void pixSemDocumentoNoRequestENoPerfilResponde400() {
        var cliente = Fixtures.novoClienteSemDocumento();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.PIX);

        checkout(cliente, pedido, PIX).statusCode(400).body("errors.field", hasItem("documentoPagador"));
        checkout(cliente, pedido, Map.of("metodo", "PIX", "documentoPagador", "00000000000"))
                .statusCode(400).body("errors.field", hasItem("documentoPagador"));
    }

    @Test
    void pixCongelaDocumentoDoRequestEEnviaAoAsaas() {
        var cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.PIX);
        String perfil = como(cliente.token()).when().get("/conta/perfil").then().statusCode(200)
                .extract().path("documento");
        String documento = Dados.cnpjValido();
        String transacao = checkout(cliente, pedido, Map.of("metodo", "PIX", "documentoPagador",
                Dados.mascararCnpj(documento)))
                .statusCode(200).extract().path("idPagamentoGateway");
        String customer = cobranca(transacao).statusCode(200).extract().path("customer");

        checkout(cliente, pedido, PIX).statusCode(200).body("idPagamentoGateway", equalTo(transacao));
        aprovarPixNoGateway(transacao);
        sincronizar(cliente, pedido, transacao).statusCode(200).body("status.nome", equalTo("APROVADO"));
        anonimo().when().get("/asaas-falso/teste/clientes/{id}", customer).then().statusCode(200)
                .body("cpfCnpj", equalTo(documento));
        como(cliente.token()).when().get("/conta/pedidos/{id}", pedido).then().statusCode(200)
                .body("documentoPagador", equalTo(documento));
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200)
                .body("documentoPagador", equalTo(documento));
        como(cliente.token()).when().get("/conta/perfil").then().statusCode(200).body("documento", equalTo(perfil));
    }

    @Test
    void pixPreenchePerfilUmaVezEPermiteDocumentoDeOutroCliente() {
        var titular = Fixtures.novoCliente();
        String usado = como(titular.token()).when().get("/conta/perfil").then().statusCode(200)
                .extract().path("documento");
        var cliente = Fixtures.novoClienteSemDocumento();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedidoTitular = Fixtures.pedidoPendente(titular, produto, 1, Fixtures.PIX);
        String transacaoTitular = checkout(titular, pedidoTitular, PIX).statusCode(200)
                .extract().path("idPagamentoGateway");
        long primeiroPedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.PIX);
        long segundoPedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.PIX);
        long terceiroPedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.PIX);
        String documento = Fixtures.cpfValido();

        String transacao = checkout(cliente, primeiroPedido, Map.of("metodo", "PIX", "documentoPagador", usado))
                .statusCode(200).extract().path("idPagamentoGateway");
        given().when().get("/pedidos/{id}", primeiroPedido).then().statusCode(200)
                .body("documentoPagador", equalTo(usado));
        String customer = cobranca(transacaoTitular).statusCode(200).extract().path("customer");
        cobranca(transacao).statusCode(200).body("customer", equalTo(customer));
        como(cliente.token()).when().get("/conta/perfil").then().statusCode(200).body("documento", nullValue());
        checkout(cliente, segundoPedido, Map.of("metodo", "PIX", "documentoPagador", documento)).statusCode(200);
        como(cliente.token()).when().get("/conta/perfil").then().statusCode(200).body("documento", equalTo(documento));

        checkout(cliente, terceiroPedido, PIX).statusCode(200);
        given().when().get("/pedidos/{id}", terceiroPedido).then().statusCode(200)
                .body("documentoPagador", equalTo(documento));
    }

    @Test
    void pixDevolveQrESincronizacaoAprovaUmaVez() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 2, Fixtures.PIX);
        String transacao = checkout(cliente, pedido, PIX).statusCode(200)
                .body("status.nome", equalTo("PENDENTE"))
                .body("qrCode", startsWith("pix-falso-"))
                .body("qrCodeBase64", equalTo(AsaasFalso.IMAGEM_PIX))
                .body("ticketUrl", startsWith("https://pagamento.example/pix/"))
                .extract().path("idPagamentoGateway");
        checkout(cliente, pedido, PIX).statusCode(200).body("idPagamentoGateway", equalTo(transacao));
        aprovarPixNoGateway(transacao);
        Integer id = sincronizar(cliente, pedido, transacao).statusCode(200)
                .body("status.nome", equalTo("APROVADO"))
                .body("metodo.nome", equalTo("PIX"))
                .body("gatewayTransacaoId", equalTo(transacao))
                .extract().path("id");
        sincronizar(cliente, pedido, transacao).statusCode(200)
                .body("status.nome", equalTo("APROVADO")).body("id", equalTo(id));
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PAGO"));
        given().when().get("/pedidos/{id}/historico", pedido).then().statusCode(200)
                .body("findAll { it.statusNovo.nome == 'PAGO' }", hasSize(1))
                .body("find { it.statusNovo.nome == 'PAGO' }.origem.nome", equalTo("INTEGRACAO"))
                .body("find { it.statusNovo.nome == 'PAGO' }.autor", nullValue());
        given().queryParam("idProduto", produto).queryParam("idTipo", Fixtures.MOV_SAIDA).when()
                .get("/estoque/movimentos").then().statusCode(200).body("totalItems", equalTo(1));
        assertEquals(8, estoque(produto));
    }

    @Test
    void webhookAsaasExigeTokenEAplicaStatusDoGatewayUmaVez() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 2, Fixtures.PIX);
        String transacao = checkout(cliente, pedido, PIX).statusCode(200)
                .body("status.nome", equalTo("PENDENTE")).extract().path("idPagamentoGateway");
        String webhook = "/webhooks/asaas";
        var evento = Map.of("event", "PAYMENT_RECEIVED", "payment",
                Map.of("id", transacao, "status", "RECEIVED", "externalReference", Long.toString(pedido)));

        anonimo().header("asaas-access-token", tokenWebhook).contentType(ContentType.JSON).body(evento)
                .when().post(webhook).then().statusCode(200);
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PENDENTE"));

        aprovarPixNoGateway(transacao);
        anonimo().contentType(ContentType.JSON).body(evento).when().post(webhook).then().statusCode(401);
        anonimo().header("asaas-access-token", "incorreto").contentType(ContentType.JSON).body(evento)
                .when().post(webhook).then().statusCode(401);
        anonimo().contentType(ContentType.JSON).body("{").when().post(webhook).then().statusCode(401);
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PENDENTE"));

        anonimo().header("asaas-access-token", tokenWebhook).contentType(ContentType.JSON).body(evento)
                .when().post(webhook).then().statusCode(200);
        anonimo().header("asaas-access-token", tokenWebhook).contentType(ContentType.JSON).body(evento)
                .when().post(webhook).then().statusCode(200);
        given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200)
                .body("$", hasSize(1)).body("[0].status.nome", equalTo("APROVADO"));
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PAGO"));
        given().when().get("/pedidos/{id}/historico", pedido).then().statusCode(200)
                .body("findAll { it.statusNovo.nome == 'PAGO' }", hasSize(1));
        given().queryParam("idProduto", produto).queryParam("idTipo", Fixtures.MOV_SAIDA).when()
                .get("/estoque/movimentos").then().statusCode(200).body("totalItems", equalTo(1));
        assertEquals(8, estoque(produto));
    }

    @ParameterizedTest
    @ValueSource(strings = {"BOLETO", "FATURAMENTO_PJ"})
    void checkoutRejeitaMetodosNaoSuportados(String metodo) {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.BOLETO);
        checkout(cliente, pedido, Map.of("metodo", metodo)).statusCode(400)
                .body("errors.field", hasItem("metodo"));
        checkout(cliente, pedido, PIX).statusCode(400).body("errors.field", hasItem("metodo"));
        given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200).body("$", hasSize(0));
    }

    @Test
    void checkoutRejeitaMetodoDiferenteEParcelasForaDoLimite() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.CARTAO);
        int parcelas = given().when().get("/pedidos/{id}", pedido).then().statusCode(200)
                .extract().jsonPath().getInt("parcelas");
        checkout(cliente, pedido, PIX).statusCode(400).body("errors.field", hasItem("metodo"));
        checkout(cliente, pedido, Map.of("metodo", "DEBITO")).statusCode(400)
                .body("errors.field", hasItem("metodo"));
        var acimaDoLimite = cartao();
        acimaDoLimite.put("parcelas", parcelas + 1);
        checkout(cliente, pedido, acimaDoLimite).statusCode(400).body("errors.field", hasItem("parcelas"));
        checkout(cliente, pedido, Map.of("metodo", "CARTAO_CREDITO", "parcelas", 1)).statusCode(400)
                .body("errors.field", hasItem("cartao"));
        checkout(cliente, pedido, Map.of("metodo", "")).statusCode(400).body("errors.field", hasItem("metodo"));
        given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200).body("$", hasSize(0));
    }

    @Test
    void rejeitaTransacaoDeOutroPedidoEReaproveitaClienteDoGateway() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.PIX);
        long outroPedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.PIX);
        String transacao = checkout(cliente, pedido, PIX).statusCode(200).extract().path("idPagamentoGateway");
        String outraTransacao = checkout(cliente, outroPedido, PIX).statusCode(200).extract().path("idPagamentoGateway");
        String idClienteGateway = cobranca(transacao).statusCode(200).extract().path("customer");
        cobranca(outraTransacao).statusCode(200).body("customer", equalTo(idClienteGateway));

        aprovarPixNoGateway(outraTransacao);
        sincronizar(cliente, pedido, outraTransacao).statusCode(400)
                .body("errors.field", hasItem("idPagamentoGateway"));

        sincronizar(cliente, pedido, transacao).statusCode(200)
                .body("status.nome", equalTo("PENDENTE"))
                .body("gatewayTransacaoId", equalTo(transacao));
        aprovarPixNoGateway(transacao);
        sincronizar(cliente, pedido, transacao).statusCode(200).body("status.nome", equalTo("APROVADO"));
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PAGO"));
    }

    @Test
    void salvaCartaoAprovadoECobraComTokenSemPedirCvv() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.CARTAO);
        var dados = cartao();
        Object cpfTitular = ((Map<?, ?>) dados.get("titular")).get("cpf");
        dados.put("documentoPagador", "ignorado");
        dados.put("salvarCartao", true);
        String idPagamento = checkout(cliente, pedido, dados).statusCode(200)
                .body("status.nome", equalTo("APROVADO")).extract().path("idPagamentoGateway");
        String customer = cobranca(idPagamento).statusCode(200).extract().path("customer");
        int idCartao = como(cliente.token()).when().get("/conta/cartoes").then().statusCode(200)
                .body("$", hasSize(1))
                .body("[0].ultimosDigitos", equalTo("4242"))
                .body("[0].bandeira", equalTo("MASTERCARD"))
                .body("[0].validade", equalTo("12/35"))
                .body("[0].padrao", equalTo(true))
                .body("[0].tokenGateway", nullValue())
                .extract().path("[0].id");
        long outroPedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.CARTAO);
        String transacao = checkout(cliente, outroPedido,
                Map.of("metodo", "CARTAO_CREDITO", "parcelas", 1, "idCartaoSalvo", idCartao, "documentoPagador",
                        Dados.cnpjValido()))
                .statusCode(200).body("status.nome", equalTo("APROVADO")).extract().path("idPagamentoGateway");
        cobranca(transacao).statusCode(200)
                .body("usouToken", equalTo(true)).body("creditCardHolderInfo", nullValue())
                .body("customer", equalTo(customer));
        given().when().get("/pedidos/{id}", outroPedido).then().statusCode(200)
                .body("documentoPagador", equalTo(cpfTitular));
    }

    @Test
    void simulacaoPixFicaDesligadaPorPadrao() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoPendente(cliente, Fixtures.criarAcessorio(300.0, 10).id(), 1, Fixtures.PIX);
        String transacao = checkout(cliente, pedido, PIX).statusCode(200).extract().path("idPagamentoGateway");
        como(cliente.token()).when().post("/pedidos/{id}/pagamentos/simular-pix", pedido).then().statusCode(404);
        sincronizar(cliente, pedido, transacao).statusCode(200).body("status.nome", equalTo("PENDENTE"));
    }

    @Test
    void semTokenDa401() {
        anonimo().when().get("/pedidos/{id}/pagamentos", Dados.ID_INEXISTENTE).then().statusCode(401);
    }

    @Test
    void clienteRecebe403EmRotaAdministrativa() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        como(cliente.token()).when().get("/pedidos/{id}/pagamentos", Dados.ID_INEXISTENTE).then().statusCode(403);
    }

    @Test
    void listaMetodosEStatus() {
        anonimo().when().get("/metodos-pagamento").then().statusCode(200)
                .body("nome", contains("PIX", "CARTAO", "BOLETO", "FATURAMENTO_PJ"));
        anonimo().when().get("/status-pagamento").then().statusCode(200)
                .body("nome", contains("PENDENTE", "APROVADO", "RECUSADO", "ESTORNADO", "ESTORNADO_PARCIAL"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CARTAO_CREDITO", "PIX"})
    @Tag("retentativa-gateway")
    void erro5xxResponde502SemReenviarCobranca(String metodo) {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        boolean pix = "PIX".equals(metodo);
        long pedido = Fixtures.pedidoPendente(cliente, Fixtures.criarAcessorio(300.0, 10).id(), 1,
                pix ? Fixtures.PIX : Fixtures.CARTAO);
        anonimo().when().post("/asaas-falso/teste/{referencia}/falhar-proxima-cobranca", pedido)
                .then().statusCode(204);

        checkout(cliente, pedido, pix ? PIX : cartao()).statusCode(502)
                .body("type", endsWith("/errors/external-service-unavailable"));
        anonimo().when().get("/asaas-falso/teste/{referencia}/requisicoes", pedido).then().statusCode(200)
                .body("total", equalTo(1));
        given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200).body("$", hasSize(0));
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PENDENTE"));
    }

    static int estoque(long idProduto) {
        return given().when().get("/produtos/{id}", idProduto).then().statusCode(200)
                .extract().jsonPath().getInt("estoqueFisico");
    }

    private static Map<String, Object> cartao() {
        return Fixtures.pagamentoComCartao("Cliente Teste");
    }

    private static ValidatableResponse checkout(Fixtures.Cliente cliente, long pedido, Map<String, ?> dados) {
        return como(cliente.token()).contentType(ContentType.JSON).body(dados)
                .when().post("/pedidos/{id}/pagamentos/checkout", pedido).then();
    }

    private static ValidatableResponse sincronizar(Fixtures.Cliente cliente, long pedido, String transacao) {
        return como(cliente.token()).contentType(ContentType.JSON).body(Map.of("idPagamentoGateway", transacao))
                .when().post("/pedidos/{id}/pagamentos/sincronizar", pedido).then();
    }

    private static ValidatableResponse cobranca(String transacao) {
        return anonimo().when().get("/asaas-falso/teste/cobrancas/{id}", transacao).then();
    }

    private static void aprovarPixNoGateway(String id) {
        anonimo().when().post("/asaas-falso/sandbox/payment/{id}/confirm", id).then().statusCode(200);
    }
}
