package br.com.droneshop.pedido;

import static br.com.droneshop.testes.Api.carrinho;
import static br.com.droneshop.testes.Api.como;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.pagamento.model.CondicoesPagamento;
import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;

/** Condições de pagamento do protótipo: Pix com 5% de desconto e cartão em até 12x sem juros. */
@QuarkusTest
@Tag("issue-condicoes-pagamento")
class CondicoesPagamentoResourceTest {

    static Response checkout(Fixtures.Cliente cli, long idProduto, long idMetodo, Integer parcelas) {
        String c = Fixtures.novoCarrinho();
        Fixtures.adicionar(c, idProduto, 1);
        carrinho(cli.token(), c).when().post("/carrinho/vincular").then().statusCode(200);
        carrinho(cli.token(), c).when().post("/carrinho/reservar").then().statusCode(200);
        long idEndereco = Fixtures.enderecoCliente(cli);
        carrinho(cli.token(), c).contentType(ContentType.JSON).body(Map.of("cep", Fixtures.CEP_DESTINO))
                .when().post("/frete/cotacao").then().statusCode(200);
        Map<String, Object> b = new HashMap<>();
        b.put("idEndereco", idEndereco);
        b.put("idModalidadeEntrega", Fixtures.ENTREGA_PADRAO);
        b.put("codigoServicoTransportadora", "PAC");
        b.put("idMetodoPagamento", idMetodo);
        b.put("parcelas", parcelas);
        return carrinho(cli.token(), c).contentType(ContentType.JSON).body(b).when().post("/checkout");
    }

    @Test
    void faixasDeParcelas() {
        assertEquals(1, CondicoesPagamento.maxParcelas(new BigDecimal("189")));
        assertEquals(6, CondicoesPagamento.maxParcelas(new BigDecimal("690")));
        assertEquals(10, CondicoesPagamento.maxParcelas(new BigDecimal("3150")));
        assertEquals(12, CondicoesPagamento.maxParcelas(new BigDecimal("4290")));
        assertEquals(List.of(12, 6, 1), CondicoesPagamento.opcoesParcelas(new BigDecimal("15181")));
        assertEquals(List.of(1), CondicoesPagamento.opcoesParcelas(new BigDecimal("189")));
    }

    @Test
    void pixDaCincoPorCentoSobreOTotalComFrete() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        long pedido = checkout(cli, Fixtures.criarAcessorio(1000.0, 5).id(), Fixtures.PIX, null)
                .then().statusCode(200).extract().jsonPath().getLong("id");
        JsonPath j = como(cli.token()).when().get("/conta/pedidos/{id}", pedido).then().statusCode(200)
                .body("descontos.origem.nome", hasItem("PIX"))
                .body("parcelas", equalTo(1))
                .extract().jsonPath();
        float bruto = j.getFloat("valorProdutos") + j.getFloat("valorFrete");
        assertEquals(bruto * 0.05f, j.getFloat("valorDesconto"), 0.01f);
        assertEquals(bruto * 0.95f, j.getFloat("valorTotal"), 0.01f);
    }

    @Test
    void cartaoGuardaAsParcelasDentroDaFaixa() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        long pedido = checkout(cli, Fixtures.criarAcessorio(5000.0, 5).id(), Fixtures.CARTAO, 12)
                .then().statusCode(200).extract().jsonPath().getLong("id");
        como(cli.token()).when().get("/conta/pedidos/{id}", pedido).then().statusCode(200)
                .body("parcelas", equalTo(12))
                .body("valorDesconto", equalTo(0.0f));
    }

    @Test
    void parcelasAcimaDaFaixaDao400() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        checkout(cli, Fixtures.criarAcessorio(500.0, 5).id(), Fixtures.CARTAO, 12)
                .then().statusCode(400).body("errors.field", hasItem("parcelas"));
    }

    @Test
    void pedidoComDescontoPixSoSePagaNoPix() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        long pedido = checkout(cli, Fixtures.criarAcessorio(1000.0, 5).id(), Fixtures.PIX, null)
                .then().statusCode(200).extract().jsonPath().getLong("id");
        Fixtures.pagarComCartao(cli, pedido, "tok_aprovado").then().statusCode(400)
                .body("errors.field", hasItem("idMetodo"));
    }
}
