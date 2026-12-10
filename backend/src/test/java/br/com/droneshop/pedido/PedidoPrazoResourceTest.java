package br.com.droneshop.pedido;

import static br.com.droneshop.testes.Api.como;
import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.testes.Fixtures;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

@QuarkusTest
@TestProfile(PedidoPrazoResourceTest.Perfil.class)
@Tag("pedido-prazo")
class PedidoPrazoResourceTest {

    private static final String ROTINA = "/admin/rotinas/pedidos-vencidos";

    // A referência futura cancela também os pendentes da carga usados por outras suítes.
    public static class Perfil implements QuarkusTestProfile {
    }

    @Test
    void pedidoRecenteContinuaPendenteComReservaDeTresDias() {
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        LocalDateTime antes = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        long pedido = Fixtures.pedidoPendente(cliente, produto, 2, Fixtures.CARTAO);
        LocalDateTime depois = LocalDateTime.now();

        given().when().post(ROTINA).then().statusCode(200);

        verificarStatus(pedido, "PENDENTE");
        verificarDisponivel(produto, 8);
        String vencimento = given().queryParam("idProduto", produto).when().get("/estoque/reservas")
                .then().statusCode(200).body("totalItems", equalTo(1))
                .extract().path("items[0].expiraEm");
        LocalDateTime expiraEm = LocalDateTime.parse(vencimento);
        assertFalse(expiraEm.isBefore(antes.plusDays(3)));
        assertFalse(expiraEm.isAfter(depois.plusDays(3)));
    }

    @Test
    void pedidoVencidoEhCanceladoPeloSistemaEDevolveEstoque() {
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPendente(Fixtures.novoCliente(), produto, 2, Fixtures.CARTAO);
        verificarDisponivel(produto, 8);

        given().queryParam("referencia", LocalDateTime.now().plusDays(4).toString())
                .when().post(ROTINA).then().statusCode(200)
                .body("processados", greaterThanOrEqualTo(1));

        verificarStatus(pedido, "CANCELADO");
        verificarDisponivel(produto, 10);
        given().when().get("/pedidos/{id}/historico", pedido).then().statusCode(200)
                .body("[1].statusAnterior.nome", equalTo("PENDENTE"))
                .body("[1].statusNovo.nome", equalTo("CANCELADO"))
                .body("[1].origem.nome", equalTo("SISTEMA"))
                .body("[1].autor", nullValue());
    }

    @Test
    void pedidoPagoContinuaPagoAposOPrazo() {
        long produto = Fixtures.criarAcessorio(300.0, 10).id();
        long pedido = Fixtures.pedidoPago(Fixtures.novoCliente(), produto, 2);

        given().queryParam("referencia", LocalDateTime.now().plusDays(4).toString())
                .when().post(ROTINA).then().statusCode(200);

        verificarStatus(pedido, "PAGO");
        verificarDisponivel(produto, 8);
    }

    @Test
    void rotinaEhExclusivaParaAdmin() {
        como(Fixtures.novoCliente().token()).when().post(ROTINA).then().statusCode(403);
        como(Fixtures.adminComPapel(Fixtures.PAPEL_OPERADOR)).when().post(ROTINA).then().statusCode(403);
    }

    private static void verificarStatus(long pedido, String status) {
        given().when().get("/pedidos/{id}", pedido).then().statusCode(200)
                .body("status.nome", equalTo(status));
    }

    private static void verificarDisponivel(long produto, int disponivel) {
        given().when().get("/produtos/{id}", produto).then().statusCode(200)
                .body("disponivel", equalTo(disponivel));
    }
}
