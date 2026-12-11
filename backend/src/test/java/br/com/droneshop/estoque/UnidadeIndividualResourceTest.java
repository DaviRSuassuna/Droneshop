package br.com.droneshop.estoque;

import static br.com.droneshop.testes.Api.given;
import static br.com.droneshop.testes.Fixtures.cadastrarUnidade;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Dados;
import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

/**
 * #34 Unidade individual por número de série na expedição (RF15, RN12, RN14, D10).
 * Contrato: docs/issues/034.md
 */
@QuarkusTest
@Tag("issue-34")
class UnidadeIndividualResourceTest {

    static long novaUnidade(long idProduto) {
        return cadastrarUnidade(idProduto, "SN-" + Dados.sufixo().toUpperCase()).statusCode(200)
                .extract().jsonPath().getLong("id");
    }

    static ValidatableResponse vincular(long pedido, long item, List<Long> unidades) {
        return given().contentType(ContentType.JSON).body(Map.of("idsUnidades", unidades))
                .when().post("/pedidos/{id}/itens/{idItem}/unidades", pedido, item).then();
    }

    /** Pedido PAGO de 2 unidades de um drone, já em SEPARACAO. Devolve [pedido, item, produto]. */
    static long[] pedidoDeDroneEmSeparacao() {
        Fixtures.Cliente c = Fixtures.novoCliente();
        long v = Fixtures.criarDrone(3000.0, 5).id();
        long pedido = Fixtures.pedidoPago(c, v, 2);
        Fixtures.mudarStatus(pedido, Fixtures.PEDIDO_SEPARACAO).then().statusCode(204);
        long item = given().when().get("/pedidos/{id}", pedido).then().statusCode(200)
                .extract().jsonPath().getLong("itens[0].id");
        return new long[] { pedido, item, v };
    }

    @Test
    void listaStatusDaUnidade() {
        given().when().get("/status-unidade").then().statusCode(200)
                .body("nome", contains("DISPONIVEL", "RESERVADA", "VENDIDA", "DEVOLVIDA"));
    }

    @Test
    void numeroDeSerieUnicoESoParaDrone() {
        long v = Fixtures.criarDrone(3000.0, 1).id();
        String serie = "SN-" + Dados.sufixo().toUpperCase();
        cadastrarUnidade(v, serie).statusCode(200).body("status.nome", equalTo("DISPONIVEL"));
        cadastrarUnidade(v, serie).statusCode(400).body("errors.field", hasItem("numeroSerie"));
        long acessorio = Fixtures.criarAcessorio(100.0, 1).id();
        cadastrarUnidade(acessorio, "SN-" + Dados.sufixo()).statusCode(400)
                .body("errors.field", hasItem("idProduto"));
    }

    @Test
    void listaUnidadesPorOrdemDeEntradaNoEstoque() {
        long produto = Fixtures.criarDrone(3000.0, 3).id();
        int primeira = (int) novaUnidade(produto);
        int segunda = (int) novaUnidade(produto);
        int terceira = (int) novaUnidade(produto);

        given().queryParam("idProduto", produto).when().get("/unidades")
                .then().statusCode(200).body("items.id", contains(terceira, segunda, primeira));
        given().queryParam("idProduto", produto).queryParam("ordem", "antigas").queryParam("pageSize", 2)
                .when().get("/unidades").then().statusCode(200).body("items.id", contains(primeira, segunda));
        given().queryParam("idProduto", produto).queryParam("ordem", "outra").when().get("/unidades")
                .then().statusCode(200).body("items.id", contains(terceira, segunda, primeira));
    }

    @Test
    void naoEnviaDroneSemSerie() {
        long[] p = pedidoDeDroneEmSeparacao();
        Fixtures.mudarStatus(p[0], Fixtures.PEDIDO_ENVIADO).then().statusCode(409);
    }

    @Test
    void quantidadeDeUnidadesTemQueBaterComOItem() {
        long[] p = pedidoDeDroneEmSeparacao();
        long u1 = novaUnidade(p[2]);
        vincular(p[0], p[1], List.of(u1)).statusCode(400).body("errors.field", hasItem("idsUnidades"));
        vincular(p[0], p[1], List.of(u1, u1)).statusCode(400).body("errors.field", hasItem("idsUnidades"));
    }

    @Test
    void unidadeDeOutroProdutoNaoServe() {
        long[] p = pedidoDeDroneEmSeparacao();
        long outra = novaUnidade(Fixtures.criarDrone(3000.0, 1).id());
        vincular(p[0], p[1], List.of(novaUnidade(p[2]), outra)).statusCode(400)
                .body("errors.field", hasItem("idsUnidades"));
    }

    @Test
    void detalheMostraAsSeriesEMantemAUnidadeReaproveitadaNaTroca() {
        long[] p = pedidoDeDroneEmSeparacao();
        String serie = "SN-%_" + Dados.sufixo();
        long preservada = cadastrarUnidade(p[2], serie).statusCode(200).extract().jsonPath().getLong("id");
        long removida = novaUnidade(p[2]);
        long nova = novaUnidade(p[2]);

        given().queryParam("idProduto", p[2]).queryParam("serie", serie).when().get("/unidades")
                .then().statusCode(200).body("items.id", contains((int) preservada));
        vincular(p[0], p[1], List.of(preservada, removida)).statusCode(204);
        vincular(p[0], p[1], List.of(preservada, nova)).statusCode(204);

        given().when().get("/pedidos/{id}", p[0]).then().statusCode(200)
                .body("itens[0].exigeNumeroSerie", equalTo(true))
                .body("itens[0].unidades.id", containsInAnyOrder((int) preservada, (int) nova))
                .body("itens[0].unidades.numeroSerie", hasItem(serie));
        given().queryParam("idProduto", p[2]).queryParam("idStatus", 1).when().get("/unidades")
                .then().statusCode(200).body("items.id", contains((int) removida));
    }

    @Test
    void comSeriesOPedidoSaiEAsUnidadesViramVendidas() {
        long[] p = pedidoDeDroneEmSeparacao();
        long u1 = novaUnidade(p[2]);
        long u2 = novaUnidade(p[2]);
        vincular(p[0], p[1], List.of(u1, u2)).statusCode(204);
        Fixtures.mudarStatus(p[0], Fixtures.PEDIDO_ENVIADO).then().statusCode(204);
        given().queryParam("idProduto", p[2]).when().get("/unidades")
                .then().statusCode(200)
                .body("items.status.nome", everyItem(equalTo("VENDIDA")))
                .body("items.validadeGarantia", everyItem(notNullValue()));
    }
}
