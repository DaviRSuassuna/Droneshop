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

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    @Test
    void brickCartaoUsaTotalDoPedidoEAplicaSaidaUmaVez() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 2, Fixtures.CARTAO);
        var dados = given().when().get("/pedidos/{id}", pedido).then().statusCode(200).extract().jsonPath();
        String id = brick(cliente, pedido, "visa", Map.of("token", MercadoPagoFalso.CARTAO_APROVADO,
                "installments", 1, "issuerId", "123", "transaction_amount", 1, "amount", 2)).statusCode(200)
                .body("status.id", equalTo(2)).body("status.nome", equalTo("APROVADO"))
                .body("detalheStatus", equalTo("accredited"))
                .extract().path("idPagamentoGateway");
        anonimo().when().get("/mercadopago-falso/v1/payments/{id}", id).then()
                .statusCode(200)
                .body("external_reference", equalTo(Long.toString(pedido)))
                .body("payer.email", equalTo(cliente.email()))
                .body("description", equalTo("Pedido Aeria #" + pedido))
                .body("transaction_amount", equalTo(dados.getFloat("valorTotal")))
                .body("issuer_id", equalTo("123"))
                .body("installments", equalTo(1));
        webhook(id);
        sincronizar(cliente, pedido, id).statusCode(200).body("status.nome", equalTo("APROVADO"));
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PAGO"));
        given().queryParam("idProduto", produto).queryParam("idTipo", Fixtures.MOV_SAIDA).when()
                .get("/estoque/movimentos").then().statusCode(200).body("totalItems", equalTo(1));
        org.junit.jupiter.api.Assertions.assertEquals(8, estoque(produto));
        given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200)
                .body("$", hasSize(1))
                .body("[0].vigente", equalTo(true))
                .body("[0].status.nome", equalTo("APROVADO"))
                .body("[0].gatewayTransacaoId", equalTo(id));
    }

    @Test
    void brickESincronizacaoExigemDonoEBrickRejeitaPedidoPago() {
        Fixtures.Cliente dono = Fixtures.novoCliente();
        Fixtures.Cliente outro = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(dono, produto, 1, Fixtures.CARTAO);
        var cartao = Map.of("token", MercadoPagoFalso.CARTAO_APROVADO, "installments", 1);
        brick(outro, pedido, "visa", cartao).statusCode(404);
        sincronizar(outro, pedido, "123").statusCode(404);

        Fixtures.pagarComCartao(dono, pedido, MercadoPagoFalso.CARTAO_APROVADO).then().statusCode(200);
        brick(dono, pedido, "visa", cartao).statusCode(409);
    }

    @Test
    void brickCartaoRecusadoPermiteNovaTentativaComOutroPagamentoVigente() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.CARTAO);
        String recusado = brick(cliente, pedido, "visa", Map.of("token", MercadoPagoFalso.CARTAO_RECUSADO,
                "installments", 1)).statusCode(200)
                .body("status.nome", equalTo("RECUSADO"))
                .body("detalheStatus", equalTo("cc_rejected_other_reason"))
                .extract().path("idPagamentoGateway");
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PENDENTE"));
        String aprovado = brick(cliente, pedido, "master", Map.of("token", MercadoPagoFalso.CARTAO_APROVADO,
                "installments", 1)).statusCode(200).body("status.nome", equalTo("APROVADO"))
                .extract().path("idPagamentoGateway");
        given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200)
                .body("$", hasSize(2))
                .body("findAll { it.vigente }", hasSize(1))
                .body("find { it.vigente }.gatewayTransacaoId", equalTo(aprovado))
                .body("find { !it.vigente }.gatewayTransacaoId", equalTo(recusado));
    }

    @Test
    void brickPixDevolveQrESincronizacaoAprovaUmaVez() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 2, Fixtures.PIX);
        String transacao = brick(cliente, pedido, "pix", Map.of()).statusCode(200)
                .body("status.nome", equalTo("PENDENTE"))
                .body("qrCode", startsWith("pix-falso-"))
                .body("qrCodeBase64", equalTo("cGl4LWZhbHNv"))
                .body("ticketUrl", startsWith("https://pagamento.example/pix/"))
                .extract().path("idPagamentoGateway");
        aprovarNoGateway(transacao);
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

    @ParameterizedTest
    @ValueSource(strings = {"bolbradesco", "outro_ticket"})
    void brickBoletoDevolveDadosEEnviaEnderecoDoPedido(String metodo) {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.BOLETO);
        var endereco = given().when().get("/pedidos/{id}", pedido).then().statusCode(200)
                .extract().jsonPath().getMap("enderecoEntrega", String.class, String.class);
        String[] nome = endereco.get("destinatario").strip().split("\\s+", 2);
        String transacao = brick(cliente, pedido, metodo, Map.of()).statusCode(200)
                .body("status.nome", equalTo("PENDENTE"))
                .body("ticketUrl", startsWith("https://pagamento.example/boleto/"))
                .body("codigoBarras", equalTo("1234567890"))
                .extract().path("idPagamentoGateway");
        anonimo().when().get("/mercadopago-falso/v1/payments/{id}", transacao).then().statusCode(200)
                .body("payment_method_id", equalTo(metodo))
                .body("payer.first_name", equalTo(nome[0]))
                .body("payer.last_name", equalTo(nome[1]))
                .body("payer.identification.type", equalTo("CPF"))
                .body("payer.identification.number", equalTo("00000000000"))
                .body("payer.address", equalTo(Map.of("zip_code", endereco.get("cep"),
                        "street_name", endereco.get("logradouro"), "street_number", endereco.get("numero"),
                        "neighborhood", endereco.get("bairro"), "city", endereco.get("cidade"),
                        "federal_unit", endereco.get("uf"))));
    }

    @Test
    void brickRejeitaMetodoDiferenteEParcelasForaDoLimite() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.CARTAO);
        int parcelas = given().when().get("/pedidos/{id}", pedido).then().statusCode(200)
                .extract().jsonPath().getInt("parcelas");
        String token = MercadoPagoFalso.CARTAO_APROVADO;
        brick(cliente, pedido, "pix", Map.of("token", token, "installments", 1)).statusCode(400)
                .body("errors.field", hasItem("paymentMethodId"));
        brick(cliente, pedido, "outro_ticket", Map.of("token", token, "installments", 1)).statusCode(400)
                .body("errors.field", hasItem("paymentMethodId"));
        brick(cliente, pedido, "visa", Map.of("token", token, "installments", parcelas + 1)).statusCode(400)
                .body("errors.field", hasItem("installments"));
        brick(cliente, pedido, "visa", Map.of("installments", 1)).statusCode(400)
                .body("errors.field", hasItem("token"));
        brick(cliente, pedido, "", Map.of()).statusCode(400)
                .body("errors.field", hasItem("paymentMethodId"));
        given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200).body("$", hasSize(0));
    }

    @Test
    void rejeitaTransacaoDeOutroPedidoESincronizacaoPendenteHabilitaWebhook() {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.BOLETO);
        long outroPedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.BOLETO);
        String transacao = brick(cliente, pedido, "bolbradesco", Map.of()).statusCode(200)
                .extract().path("idPagamentoGateway");
        String outraTransacao = brick(cliente, outroPedido, "bolbradesco", Map.of()).statusCode(200)
                .extract().path("idPagamentoGateway");
        aprovarNoGateway(outraTransacao);
        sincronizar(cliente, pedido, outraTransacao).statusCode(400)
                .body("errors.field", hasItem("idPagamentoGateway"));

        sincronizar(cliente, pedido, transacao).statusCode(200)
                .body("status.nome", equalTo("PENDENTE"))
                .body("gatewayTransacaoId", equalTo(transacao));
        aprovarNoGateway(transacao);
        webhook(transacao);
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200).body("status.nome", equalTo("PAGO"));
    }

    private static ValidatableResponse brick(Fixtures.Cliente cliente, long pedido, String metodo,
            Map<String, ?> campos) {
        Map<String, Object> corpo = new HashMap<>(campos);
        corpo.put("paymentMethodId", metodo);
        corpo.put("payer", Map.of("email", cliente.email(), "identification",
                Map.of("type", "CPF", "number", "00000000000")));
        return como(cliente.token()).contentType(ContentType.JSON).body(corpo)
                .when().post("/pedidos/{id}/pagamentos/brick", pedido).then();
    }

    private static ValidatableResponse sincronizar(Fixtures.Cliente cliente, long pedido, String transacao) {
        return como(cliente.token()).contentType(ContentType.JSON).body(Map.of("idPagamentoGateway", transacao))
                .when().post("/pedidos/{id}/pagamentos/sincronizar", pedido).then();
    }

    private static void aprovarNoGateway(String id) {
        anonimo().contentType(ContentType.JSON).body(Map.of("status", "approved"))
                .when().post("/mercadopago-falso/teste/{id}/status", id).then().statusCode(204);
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
    @Tag("retentativa-gateway")
    void gatewayInstavelAprovaNaTerceiraTentativa() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoPendente(c, Fixtures.criarAcessorio(300.0, 10).id(), 1, Fixtures.CARTAO);
        Fixtures.pagarComCartao(c, pedido, MercadoPagoFalso.GATEWAY_INSTAVEL).then().statusCode(200)
                .body("status.nome", equalTo("APROVADO"));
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
