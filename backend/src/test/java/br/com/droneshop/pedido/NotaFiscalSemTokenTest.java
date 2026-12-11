package br.com.droneshop.pedido;

import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@Tag("nfe-plugnotas")
class NotaFiscalSemTokenTest {

    @Test
    void emiteNotaSimuladaSemToken() {
        long pedido = Fixtures.pedidoPago(Fixtures.novoCliente(), Fixtures.criarAcessorio(100.0, 5).id(), 1);
        int antes = PlugNotasFalso.emissoes();

        String xml = given().when().post("/pedidos/{id}/nota-fiscal", pedido).then().statusCode(200)
                .body("situacao.nome", equalTo("AUTORIZADA"))
                .body("chaveAcesso", matchesPattern("\\d{44}"))
                .extract().path("xmlUrl");

        given().when().get(xml).then().statusCode(200).contentType("application/xml")
                .body(containsString("NF-e simulada"));
        assertEquals(antes, PlugNotasFalso.emissoes());
    }
}
