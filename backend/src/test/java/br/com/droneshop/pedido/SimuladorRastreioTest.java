package br.com.droneshop.pedido;

import static br.com.droneshop.testes.Api.como;
import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.response.ValidatableResponse;

@QuarkusTest
@TestProfile(SimuladorRastreioTest.Perfil.class)
@Tag("rastreio-simulado")
class SimuladorRastreioTest {

    // A rotina também avança os pedidos enviados da carga compartilhada pelos outros testes.
    public static class Perfil implements QuarkusTestProfile {
    }

    @Test
    void simulaCincoEventosEEntregaOPedidoSemAutor() {
        var cliente = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoEnviado(cliente, Fixtures.ENTREGA_PADRAO);

        simularRastreio();
        String codigo = rastreio(cliente, pedido)
                .body("codigoRastreio", matchesPattern("AER[0-9]{9}BR"))
                .body("eventos.descricao", contains("Objeto postado"))
                .body("eventos.localizacao[0]", equalTo("CD Aeria, Palmas/TO"))
                .extract().path("codigoRastreio");

        for (int etapa = 2; etapa <= 5; etapa++)
            simularRastreio();

        rastreio(cliente, pedido)
                .body("codigoRastreio", equalTo(codigo))
                .body("eventos.descricao", contains("Objeto postado", "Em trânsito para o centro de distribuição",
                        "Chegou ao centro de distribuição", "Saiu para entrega", "Entregue"));
        como(cliente.token()).when().get("/conta/pedidos/{id}", pedido).then().statusCode(200)
                .body("status.nome", equalTo("ENTREGUE"));
        given().when().get("/pedidos/{id}/historico", pedido).then().statusCode(200)
                .body("find { it.statusNovo.nome == 'ENTREGUE' }.origem.nome", equalTo("SISTEMA"))
                .body("find { it.statusNovo.nome == 'ENTREGUE' }.autor", nullValue());

        simularRastreio();
        rastreio(cliente, pedido).body("eventos.size()", equalTo(5));
    }

    @Test
    void ignoraPedidoComRetiradaNoShowroom() {
        var cliente = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoEnviado(cliente, Fixtures.ENTREGA_RETIRADA);

        simularRastreio();

        rastreio(cliente, pedido).body("eventos", empty()).body("codigoRastreio", nullValue());
        como(cliente.token()).when().get("/conta/pedidos/{id}", pedido).then().statusCode(200)
                .body("status.nome", equalTo("ENVIADO"));
    }

    private static void simularRastreio() {
        given().when().post("/admin/rotinas/simular-rastreio").then().statusCode(200);
    }

    private static ValidatableResponse rastreio(Fixtures.Cliente cliente, long pedido) {
        return como(cliente.token()).when().get("/conta/pedidos/{id}/rastreio", pedido).then().statusCode(200);
    }
}
