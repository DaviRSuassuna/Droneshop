package br.com.droneshop.pagamento;

import static br.com.droneshop.testes.Api.anonimo;
import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.ValidatableResponse;

/**
 * #36 Estorno total ou parcial de pagamento (RF25).
 * Contrato: docs/issues/036.md
 */
@QuarkusTest
@Tag("issue-36")
class EstornoResourceTest {

    private record PagamentoAprovado(long id, BigDecimal valor, String idGateway) {
    }

    private static PagamentoAprovado pagamentoAprovado() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoPago(c, Fixtures.criarAcessorio(200.0, 5).id(), 1);
        JsonPath j = given().when().get("/pedidos/{id}/pagamentos", pedido).then().statusCode(200).extract().jsonPath();
        return new PagamentoAprovado(j.getLong("find { it.vigente }.id"),
                new BigDecimal(j.getString("find { it.vigente }.valor")), j.getString("find { it.vigente }.gatewayTransacaoId"));
    }

    static ValidatableResponse estornar(long idPagamento, BigDecimal valor) {
        return given().contentType(ContentType.JSON).body(Map.of("valor", valor, "motivo", "Teste"))
                .when().post("/pagamentos/{id}/estorno", idPagamento).then();
    }

    @Test
    void estornoParcialDepoisTotal() {
        PagamentoAprovado p = pagamentoAprovado();
        BigDecimal parcial = new BigDecimal("50.00");
        estornar(p.id(), parcial).statusCode(200).body("pagamento.status.nome", equalTo("ESTORNADO_PARCIAL"));
        estornar(p.id(), p.valor().subtract(parcial)).statusCode(200).body("pagamento.status.nome", equalTo("ESTORNADO"));
        given().when().get("/pagamentos/{id}/estornos", p.id()).then().statusCode(200).body("$", hasSize(2));
    }

    @Test
    void somaNaoPassaDoValorPago() {
        PagamentoAprovado p = pagamentoAprovado();
        estornar(p.id(), p.valor().add(BigDecimal.ONE)).statusCode(400).body("errors.field", hasItem("valor"));
        estornar(p.id(), BigDecimal.ZERO).statusCode(400).body("errors.field", hasItem("valor"));
    }

    @Test
    void pagamentoTotalmenteEstornadoNaoAceitaOutro() {
        PagamentoAprovado p = pagamentoAprovado();
        estornar(p.id(), p.valor()).statusCode(200);
        anonimo().when().get("/asaas-falso/payments/{id}/status", p.idGateway())
                .then().statusCode(200).body("status", equalTo("REFUNDED"));
        estornar(p.id(), BigDecimal.ONE).statusCode(409);
    }
}
