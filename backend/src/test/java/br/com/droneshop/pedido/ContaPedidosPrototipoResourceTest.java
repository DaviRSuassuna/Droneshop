package br.com.droneshop.pedido;

import static br.com.droneshop.testes.Api.como;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.notNullValue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;

/** "Meus pedidos" no protótipo (conta-pedidos.html): miniaturas dos itens e linha do tempo. */
@QuarkusTest
@Tag("issue-pedidos-prototipo")
class ContaPedidosPrototipoResourceTest {

    @Test
    void listagemTrazOsItensParaAsMiniaturas() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        Fixtures.ProdutoCriado p = Fixtures.criarAcessorio(500.0, 5);
        Fixtures.pedidoPendente(cli, p.id(), 2, Fixtures.CARTAO);
        como(cli.token()).when().get("/conta/pedidos").then().statusCode(200)
                .body("items[0].itens[0].idProduto", equalTo((int) p.id()))
                .body("items[0].itens[0].quantidade", equalTo(2))
                .body("items[0].itens[0].nome", notNullValue());
    }

    @Test
    void historicoDoClienteMostraAsEtapasSemAutor() {
        Fixtures.Cliente cli = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoPago(cli, Fixtures.criarAcessorio(500.0, 5).id(), 1);
        como(cli.token()).when().get("/conta/pedidos/{id}/historico", pedido).then().statusCode(200)
                .body("statusNovo.nome", hasItems("PENDENTE", "PAGO"))
                .body("autor.findAll { it != null }.size()", equalTo(0));
    }

    @Test
    void historicoDePedidoDeOutroClienteDa404() {
        long pedido = Fixtures.pedidoPago(Fixtures.novoCliente(), Fixtures.criarAcessorio(500.0, 5).id(), 1);
        como(Fixtures.novoCliente().token()).when().get("/conta/pedidos/{id}/historico", pedido)
                .then().statusCode(404);
    }
}
