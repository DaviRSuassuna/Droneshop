package br.com.droneshop.pedido;

import static br.com.droneshop.testes.Api.como;
import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;

import java.time.LocalDateTime;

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
    void eventosManuaisNaoDeslocamAsEtapasAteAEntrega() {
        var cliente = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoEnviado(cliente, Fixtures.ENTREGA_PADRAO);
        RastreioResourceTest.evento(pedido, "Conferência no depósito", LocalDateTime.now().minusDays(1).toString(), 200);

        simularRastreio();
        rastreio(cliente, pedido)
                .body("codigoRastreio", matchesPattern("AER[0-9]{9}BR"))
                .body("eventos.descricao", contains("Conferência no depósito", "Objeto postado"));
        RastreioResourceTest.evento(pedido, "Pacote conferido", LocalDateTime.now().toString(), 200);

        for (int etapa = 2; etapa <= 5; etapa++)
            simularRastreio();

        rastreio(cliente, pedido)
                .body("eventos.descricao", contains("Conferência no depósito", "Objeto postado", "Pacote conferido",
                        "Em trânsito para o centro de distribuição", "Chegou ao centro de distribuição",
                        "Saiu para entrega", "Entregue"));
        como(cliente.token()).when().get("/conta/pedidos/{id}", pedido).then().statusCode(200)
                .body("status.nome", equalTo("ENTREGUE"));
    }

    @Test
    void ignoraPedidoComRetiradaNoShowroom() {
        var cliente = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoEnviado(cliente, Fixtures.ENTREGA_RETIRADA);

        simularRastreio();

        rastreio(cliente, pedido).body("eventos", empty()).body("codigoRastreio", nullValue());
        como(cliente.token()).when().get("/conta/pedidos/{id}", pedido).then().statusCode(200)
                .body("status.nome", equalTo("ENVIADO"));

        simularRastreio(pedido).statusCode(409)
                .body("detail", equalTo("O pedido não tem uma entrega elegível para simulação de rastreio."));
    }

    @Test
    void avancaSomenteOPedidoInformadoSemAguardarOIntervalo() {
        var cliente = Fixtures.novoCliente();
        var outroCliente = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoEnviado(cliente, Fixtures.ENTREGA_PADRAO);
        long outro = Fixtures.pedidoEnviado(outroCliente, Fixtures.ENTREGA_PADRAO);

        simularRastreio(pedido).statusCode(200).body("processados", equalTo(1));
        rastreio(cliente, pedido).body("eventos.descricao", contains("Objeto postado"));

        simularRastreio(pedido).statusCode(200).body("processados", equalTo(1));
        rastreio(cliente, pedido).body("eventos.descricao",
                contains("Objeto postado", "Em trânsito para o centro de distribuição"));

        for (int etapa = 3; etapa <= 5; etapa++)
            simularRastreio(pedido).statusCode(200).body("processados", equalTo(1));

        como(cliente.token()).when().get("/conta/pedidos/{id}", pedido).then().statusCode(200)
                .body("status.nome", equalTo("ENTREGUE"));
        simularRastreio(pedido).statusCode(409).body("detail", equalTo("O pedido já foi entregue."));
        rastreio(cliente, pedido).body("eventos.size()", equalTo(5));
        rastreio(outroCliente, outro).body("eventos", empty()).body("codigoRastreio", nullValue());
    }

    @Test
    void rejeitaPedidoNaoEnviado() {
        var cliente = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoPago(cliente, Fixtures.criarAcessorio(100.0, 5).id(), 1);

        simularRastreio(pedido).statusCode(409)
                .body("detail", equalTo("O pedido precisa estar enviado para avançar o rastreio."));
    }

    @Test
    void rejeitaPedidoInexistente() {
        simularRastreio(Long.MAX_VALUE).statusCode(404).body("detail", equalTo("Pedido não encontrado."));
    }

    private static void simularRastreio() {
        given().when().post("/admin/rotinas/simular-rastreio").then().statusCode(200);
    }

    private static ValidatableResponse simularRastreio(long pedido) {
        return given().queryParam("idPedido", pedido).when().post("/admin/rotinas/simular-rastreio").then();
    }

    private static ValidatableResponse rastreio(Fixtures.Cliente cliente, long pedido) {
        return como(cliente.token()).when().get("/conta/pedidos/{id}/rastreio", pedido).then().statusCode(200);
    }
}
