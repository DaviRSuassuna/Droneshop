package br.com.droneshop.pagamento;

import static br.com.droneshop.testes.Api.como;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;

import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

/**
 * #28 Cartões salvos por token do gateway (RF24, RN11).
 * Contrato: docs/issues/028.md
 */
@QuarkusTest
@Tag("issue-28")
class CartaoSalvoResourceTest {

    private static final String NUMERO_CARTAO = "4242424242424242";

    private static Map<String, Object> cartao() {
        return cartao("Cliente Teste", NUMERO_CARTAO, "2035");
    }

    private static Map<String, Object> cartao(String nomeNoCartao, String numero, String anoValidade) {
        return Map.of("cartao", Map.of("titular", nomeNoCartao, "numero", numero, "mesValidade", "12",
                "anoValidade", anoValidade, "cvv", "123"),
                "titular", Fixtures.pagamentoComCartao(nomeNoCartao).get("titular"));
    }

    static ValidatableResponse salvar(String token, Map<String, Object> c) {
        return como(token).contentType(ContentType.JSON).body(c).when().post("/conta/cartoes").then();
    }

    @Test
    void salvaEListaSemOToken() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        salvar(cli.token(), cartao()).statusCode(200)
                .body("ultimosDigitos", equalTo("4242"))
                .body("bandeira", equalTo("MASTERCARD"))
                .body("validade", equalTo("12/35"))
                .body(not(containsString("tok_")))
                .body(not(containsString(NUMERO_CARTAO)))
                .body(not(containsString("\"cvv\"")));
        como(cli.token()).when().get("/conta/cartoes")
                .then().statusCode(200)
                .body("$", hasSize(1))
                .body("[0].padrao", equalTo(true))
                .body(not(containsString("tok_")))
                .body(not(containsString(NUMERO_CARTAO)))
                .body(not(containsString("\"cvv\"")));
    }

    @Test
    void tokenizaComCpfDoTitularEPreenchePerfilSemDocumento() {
        var cliente = Fixtures.novoClienteSemDocumento();
        var dados = cartao();
        Object documento = ((Map<?, ?>) dados.get("titular")).get("cpf");
        long idCartao = salvar(cliente.token(), dados).statusCode(200).extract().jsonPath().getLong("id");
        como(cliente.token()).when().get("/conta/perfil").then().statusCode(200)
                .body("documento", equalTo(documento));
        long pedido = Fixtures.pedidoPendente(cliente, Fixtures.criarAcessorio(100.0, 5).id(), 1, Fixtures.CARTAO);

        como(cliente.token()).contentType(ContentType.JSON)
                .body(Map.of("metodo", "CARTAO_CREDITO", "parcelas", 1, "idCartaoSalvo", idCartao))
                .when().post("/pedidos/{id}/pagamentos/checkout", pedido)
                .then().statusCode(200).body("status.nome", equalTo("APROVADO"));
        como(cliente.token()).when().get("/conta/pedidos/{id}", pedido).then().statusCode(200)
                .body("documentoPagador", equalTo(documento));
    }

    @Test
    void recusaNaTokenizacaoRetornaProblemESemCartaoSalvo() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        salvar(cli.token(), cartao("RECUSADO", NUMERO_CARTAO, "2035"))
                .statusCode(400).header("Content-Type", startsWith("application/problem+json"))
                .body("errors.field", hasItem("cartao"));
        como(cli.token()).when().get("/conta/cartoes").then().statusCode(200).body("$", hasSize(0));
    }

    @Test
    void validacoesDeDigitosEValidade() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        salvar(cli.token(), cartao("Cliente Teste", "424", "2035"))
                .statusCode(400).body("errors.field", hasItem("numero"));
        salvar(cli.token(), cartao("Cliente Teste", NUMERO_CARTAO, "2020"))
                .statusCode(400).body("errors.field", hasItem("cartao.anoValidade"));
    }

    @Test
    void trocaOPadraoEExclui() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        salvar(cli.token(), cartao()).statusCode(200);
        long segundo = salvar(cli.token(), cartao()).statusCode(200).extract().jsonPath().getLong("id");
        como(cli.token()).when().patch("/conta/cartoes/{id}/padrao", segundo).then().statusCode(204);
        como(cli.token()).when().get("/conta/cartoes").then().statusCode(200)
                .body("findAll { it.padrao }", hasSize(1))
                .body("find { it.padrao }.id", equalTo((int) segundo));
        como(cli.token()).when().delete("/conta/cartoes/{id}", segundo).then().statusCode(204);
        como(cli.token()).when().get("/conta/cartoes").then().statusCode(200).body("$", hasSize(1));
    }

    @Test
    void cartaoDeOutroClienteResponde404() {
        Fixtures.Cliente dono = Fixtures.novoCliente();
        Fixtures.Cliente outro = Fixtures.novoCliente();
        long id = salvar(dono.token(), cartao()).statusCode(200).extract().jsonPath().getLong("id");
        como(outro.token()).when().delete("/conta/cartoes/{id}", id).then().statusCode(404);
    }

    @Test
    void pagaComCartaoSalvo() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        long idCartao = salvar(cli.token(), cartao()).statusCode(200).extract().jsonPath().getLong("id");
        long pedido = Fixtures.pedidoPendente(cli, Fixtures.criarAcessorio(100.0, 5).id(), 1, Fixtures.CARTAO);
        String transacao = como(cli.token()).contentType(ContentType.JSON)
                .body(Map.of("metodo", "CARTAO_CREDITO", "parcelas", 1, "idCartaoSalvo", idCartao))
                .when().post("/pedidos/{id}/pagamentos/checkout", pedido)
                .then().statusCode(200).body("status.nome", equalTo("APROVADO")).extract().path("idPagamentoGateway");
        given().when().get("/asaas-falso/teste/cobrancas/{id}", transacao)
                .then().statusCode(200).body("usouToken", equalTo(true));
    }
}
