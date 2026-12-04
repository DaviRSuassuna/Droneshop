package br.com.droneshop.pagamento;

import static br.com.droneshop.testes.Api.anonimo;
import static br.com.droneshop.testes.Api.como;
import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.eclipse.microprofile.config.ConfigProvider;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import br.com.droneshop.testes.Dados;
import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

/**
 * #27 Pagamento via Mercado Pago sandbox com webhook (RF22, RF23, RF13, D2, D34).
 * Contrato: docs/issues/027.md. O gateway é o MercadoPagoFalso.
 */
@QuarkusTest
@Tag("issue-27")
class PagamentoResourceTest {

    @ParameterizedTest
    @CsvSource({"1, bank_transfer", "2, credit_card", "3, ticket"})
    void preferenciaUsaMetodoEValorTotalDoPedido(long metodo, String tipo) {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 2, metodo);
        var dados = given().when().get("/pedidos/{id}", pedido).then().statusCode(200).extract().jsonPath();
        float total = dados.getFloat("valorTotal");
        String url = iniciarCheckoutPro(cliente, pedido).statusCode(200)
                .body("urlPagamento", startsWith("https://pagamento.example/pref-"))
                .extract().path("urlPagamento");
        String idPreferencia = url.substring(url.lastIndexOf('/') + 1);
        String retorno = ConfigProvider.getConfig().getValue("aeria.loja.url", String.class)
                .replaceFirst("/+$", "") + "/pedido-confirmado/" + pedido;
        var excluidos = List.of("bank_transfer", "credit_card", "ticket", "prepaid_card", "debit_card",
                "digital_currency").stream().filter(t -> !t.equals(tipo)).toArray(String[]::new);
        anonimo().when().get("/mercadopago-falso/teste/preferencias/{id}", idPreferencia).then()
                .statusCode(200)
                .body("external_reference", equalTo(Long.toString(pedido)))
                .body("payer.email", equalTo(cliente.email()))
                // a URL da loja nos testes é http://localhost, onde o Mercado Pago recusa auto_return
                .body("auto_return", nullValue())
                .body("back_urls", equalTo(Map.of("success", retorno, "failure", retorno, "pending", retorno)))
                .body("items", hasSize(1))
                .body("items[0].title", equalTo("Pedido Aeria #" + pedido))
                .body("items[0].currency_id", equalTo("BRL"))
                .body("items[0].quantity", equalTo(1))
                .body("items[0].unit_price", equalTo(total))
                .body("payment_methods.excluded_payment_types.id", containsInAnyOrder(excluidos))
                .body("payment_methods.installments", metodo == Fixtures.CARTAO
                        ? equalTo(dados.getInt("parcelas")) : nullValue());
        given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200)
                .body("$", hasSize(1))
                .body("[0].vigente", equalTo(true))
                .body("[0].status.nome", equalTo("PENDENTE"))
                .body("[0].gatewayTransacaoId", nullValue());
    }

    @Test
    void checkoutProESincronizacaoExigemDonoECheckoutProRejeitaPedidoPago() {
        Fixtures.Cliente dono = Fixtures.novoCliente();
        Fixtures.Cliente outro = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(dono, produto, 1, Fixtures.CARTAO);
        iniciarCheckoutPro(outro, pedido).statusCode(404);
        sincronizar(outro, pedido, "123").statusCode(404);

        Fixtures.pagarComCartao(dono, pedido, MercadoPagoFalso.CARTAO_APROVADO).then().statusCode(200);
        iniciarCheckoutPro(dono, pedido).statusCode(409);
    }

    @Test
    void sincronizacaoAprovaUmaVezMesmaTransacaoMesmoComSaldoEmConta() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 2, Fixtures.PIX);
        iniciarCheckoutPro(cliente, pedido).statusCode(200);
        String transacao = registrarTransacao(pedido, "approved");
        Integer id = sincronizar(cliente, pedido, transacao).statusCode(200)
                .body("status.nome", equalTo("APROVADO"))
                .body("metodo.nome", equalTo("PIX"))
                .body("gatewayTransacaoId", equalTo(transacao))
                .extract().path("id");
        sincronizar(cliente, pedido, transacao).statusCode(200)
                .body("status.nome", equalTo("APROVADO")).body("id", equalTo(id));
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PAGO"));
        given().queryParam("idProduto", produto).queryParam("idTipo", Fixtures.MOV_SAIDA).when()
                .get("/estoque/movimentos").then().statusCode(200).body("totalItems", equalTo(1));
        org.junit.jupiter.api.Assertions.assertEquals(8, estoque(produto));
    }

    @Test
    void rejeitaTransacaoDeOutroPedidoESincronizacaoPendenteHabilitaWebhook() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.BOLETO);
        long outroPedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.BOLETO);
        iniciarCheckoutPro(cliente, pedido).statusCode(200);
        sincronizar(cliente, pedido, registrarTransacao(outroPedido, "approved")).statusCode(400)
                .body("errors.field", hasItem("idPagamentoGateway"));

        String transacao = registrarTransacao(pedido, "pending");
        sincronizar(cliente, pedido, transacao).statusCode(200)
                .body("status.nome", equalTo("PENDENTE"))
                .body("gatewayTransacaoId", equalTo(transacao));
        anonimo().contentType(ContentType.JSON).body(Map.of("status", "approved"))
                .when().post("/mercadopago-falso/teste/{id}/status", transacao).then().statusCode(204);
        webhook(transacao);
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PAGO"));
    }

    private static ValidatableResponse iniciarCheckoutPro(Fixtures.Cliente cliente, long pedido) {
        return como(cliente.token()).when().post("/pedidos/{id}/pagamentos/checkout-pro", pedido).then();
    }

    private static ValidatableResponse sincronizar(Fixtures.Cliente cliente, long pedido, String transacao) {
        return como(cliente.token()).contentType(ContentType.JSON).body(Map.of("idPagamentoGateway", transacao))
                .when().post("/pedidos/{id}/pagamentos/sincronizar", pedido).then();
    }

    private static String registrarTransacao(long pedido, String status) {
        String id = UUID.randomUUID().toString();
        anonimo().contentType(ContentType.JSON)
                .body(Map.of("status", status, "external_reference", Long.toString(pedido),
                        "payment_type_id", "account_money"))
                .when().post("/mercadopago-falso/teste/pagamentos/{id}", id).then().statusCode(204);
        return id;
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

    static int estoque(long idProduto) {
        return given().when().get("/produtos/{id}", idProduto).then().statusCode(200)
                .extract().jsonPath().getInt("estoqueFisico");
    }

    static void webhook(String gatewayId) {
        anonimo().contentType(ContentType.JSON)
                .body(Map.of("type", "payment", "data", Map.of("id", gatewayId)))
                .when().post("/webhooks/mercadopago").then().statusCode(200);
    }

    @Test
    void listaMetodosEStatus() {
        anonimo().when().get("/metodos-pagamento").then().statusCode(200)
                .body("nome", contains("PIX", "CARTAO", "BOLETO", "FATURAMENTO_PJ"));
        anonimo().when().get("/status-pagamento").then().statusCode(200)
                .body("nome", contains("PENDENTE", "APROVADO", "RECUSADO", "ESTORNADO", "ESTORNADO_PARCIAL"));
    }

    @Test
    void cartaoAprovadoPagaOPedidoEBaixaOEstoque() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        long v = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(c, v, 2, Fixtures.CARTAO);
        Fixtures.pagarComCartao(c, pedido, MercadoPagoFalso.CARTAO_APROVADO).then().statusCode(200)
                .body("status.nome", equalTo("APROVADO"))
                .body("vigente", equalTo(true))
                .body("gatewayTransacaoId", notNullValue());
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PAGO"));
        org.junit.jupiter.api.Assertions.assertEquals(8, estoque(v));
        given().queryParam("idProduto", v).queryParam("idTipo", Fixtures.MOV_SAIDA).when().get("/estoque/movimentos")
                .then().statusCode(200)
                .body("totalItems", equalTo(1))
                .body("items[0].origem.nome", equalTo("SISTEMA"))
                .body("items[0].autor", nullValue());
        given().queryParam("idProduto", v).when().get("/estoque/reservas")
                .then().statusCode(200).body("totalItems", equalTo(0));
    }

    @Test
    void recusaENovaTentativaTrocamOVigente() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoPendente(c, Fixtures.criarAcessorio(300.0, 10).id(), 1, Fixtures.CARTAO);
        Fixtures.pagarComCartao(c, pedido, MercadoPagoFalso.CARTAO_RECUSADO).then().statusCode(200)
                .body("status.nome", equalTo("RECUSADO"));
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PENDENTE"));
        Fixtures.pagarComCartao(c, pedido, MercadoPagoFalso.CARTAO_APROVADO).then().statusCode(200);
        given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200)
                .body("$", hasSize(2))
                .body("findAll { it.vigente }", hasSize(1))
                .body("find { it.vigente }.status.nome", equalTo("APROVADO"));
    }

    @Test
    void pixFicaPendenteAteOWebhookQueEIdempotente() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        long v = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(c, v, 1, Fixtures.PIX);
        String gid = como(c.token()).contentType(ContentType.JSON).body(Map.of("idMetodo", Fixtures.PIX))
                .when().post("/pedidos/{id}/pagamentos", pedido)
                .then().statusCode(200).body("status.nome", equalTo("PENDENTE"))
                .extract().jsonPath().getString("gatewayTransacaoId");

        anonimo().contentType(ContentType.JSON).body(Map.of("status", "approved"))
                .when().post("/mercadopago-falso/teste/{id}/status", gid).then().statusCode(204);
        webhook(gid);
        webhook(gid);

        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PAGO"));
        given().when().get("/pedidos/{id}/historico", pedido).then().statusCode(200)
                .body("findAll { it.statusNovo.nome == 'PAGO' }", hasSize(1))
                .body("find { it.statusNovo.nome == 'PAGO' }.origem.nome", equalTo("INTEGRACAO"))
                .body("find { it.statusNovo.nome == 'PAGO' }.autor", nullValue());
        org.junit.jupiter.api.Assertions.assertEquals(9, estoque(v));
    }

    @Test
    void pedidoJaPagoResponde409() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoPago(c, Fixtures.criarAcessorio(300.0, 10).id(), 1);
        Fixtures.pagarComCartao(c, pedido, MercadoPagoFalso.CARTAO_APROVADO).then().statusCode(409);
    }

    @Test
    void gatewayForaDoArResponde503() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoPendente(c, Fixtures.criarAcessorio(300.0, 10).id(), 1, Fixtures.CARTAO);
        Fixtures.pagarComCartao(c, pedido, MercadoPagoFalso.GATEWAY_FORA).then().statusCode(503)
                .body("type", endsWith("/errors/external-service-unavailable"));
    }

    @Test
    void faturamentoPjNaoValeParaPf() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoPendente(c, Fixtures.criarAcessorio(300.0, 10).id(), 1, Fixtures.PIX);
        como(c.token()).contentType(ContentType.JSON).body(Map.of("idMetodo", Fixtures.FATURAMENTO_PJ))
                .when().post("/pedidos/{id}/pagamentos", pedido)
                .then().statusCode(400).body("errors.field", hasItem("idMetodo"));
    }

    @Test
    void outroClienteNaoPagaOPedido() {
        Fixtures.Cliente dono = Fixtures.novoCliente();
        Fixtures.Cliente outro = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoPendente(dono, Fixtures.criarAcessorio(300.0, 10).id(), 1, Fixtures.CARTAO);
        Fixtures.pagarComCartao(outro, pedido, MercadoPagoFalso.CARTAO_APROVADO).then().statusCode(404);
    }
}
