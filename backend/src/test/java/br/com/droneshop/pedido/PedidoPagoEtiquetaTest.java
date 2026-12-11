package br.com.droneshop.pedido;

import static br.com.droneshop.pedido.FreteFalso.EtapaEtiqueta.CARRINHO;
import static br.com.droneshop.pedido.FreteFalso.EtapaEtiqueta.CHECKOUT;
import static br.com.droneshop.pedido.FreteFalso.EtapaEtiqueta.GERACAO;
import static br.com.droneshop.pedido.FreteFalso.EtapaEtiqueta.IMPRESSAO;
import static br.com.droneshop.testes.Api.como;
import static br.com.droneshop.testes.Api.given;
import static java.util.Map.entry;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import org.eclipse.microprofile.reactive.messaging.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.pedido.client.RemetenteConfig;
import br.com.droneshop.pedido.repository.PedidoRepository;
import br.com.droneshop.pedido.service.PedidoPagoMensagem;
import br.com.droneshop.testes.Fixtures;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.smallrye.reactive.messaging.memory.InMemoryConnector;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.inject.Any;
import jakarta.inject.Inject;

@QuarkusTest
@Tag("etiqueta-melhorenvio")
class PedidoPagoEtiquetaTest {

    @Inject
    @Any
    InMemoryConnector connector;

    @Inject
    PedidoRepository pedidos;

    @Inject
    RemetenteConfig remetente;

    @BeforeEach
    void limparFalso() {
        FreteFalso.limparEtiquetas();
    }

    @Test
    void gravaEtiquetaDoAgregadorEExibeUrlNoDetalheAdministrativo() throws Exception {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoPago(cliente, Fixtures.criarAcessorio(100.0, 5).id(), 1);

        enviarMensagem(pedido).get(20, TimeUnit.SECONDS);

        String etiqueta = idEtiqueta(pedido);
        assertNotNull(etiqueta);
        var detalhe = detalhe(pedido)
                .body("entrega.codigoServicoTransportadora", equalTo("PAC"))
                .body("entrega.urlEtiquetaFrete", equalTo(FreteFalso.urlImpressao(etiqueta)))
                .extract().jsonPath();
        var perfil = como(cliente.token()).when().get("/conta/perfil").then().statusCode(200).extract().jsonPath();
        String documentoPagador = detalhe.getString("documentoPagador");
        assertNotNull(documentoPagador);
        assertNotEquals(perfil.getString("documento"), documentoPagador);
        var carrinho = FreteFalso.ultimoCorpo(CARRINHO);
        assertEquals(1, carrinho.get("service"));
        var opcoes = (Map<?, ?>) carrinho.get("options");
        assertEquals(Boolean.TRUE, opcoes.get("non_commercial"));
        var tags = (List<?>) opcoes.get("tags");
        assertEquals(1, tags.size());
        var tag = (Map<?, ?>) tags.getFirst();
        assertEquals("AERIA-PED-" + pedido, tag.get("tag"));
        assertTrue(tag.containsKey("url"));
        assertNull(tag.get("url"));
        assertEquals(Map.ofEntries(
                entry("name", remetente.nome().orElseThrow()),
                entry("company_document", remetente.cnpj().orElseThrow()),
                entry("state_register", ""),
                entry("phone", remetente.telefone().orElseThrow()),
                entry("email", remetente.email().orElseThrow()),
                entry("address", remetente.endereco().orElseThrow()),
                entry("number", remetente.numero().orElseThrow()),
                entry("complement", remetente.complemento().orElseThrow()),
                entry("district", remetente.bairro().orElseThrow()),
                entry("city", remetente.cidade().orElseThrow()),
                entry("state_abbr", remetente.uf().orElseThrow()),
                entry("country_id", "BR"),
                entry("postal_code", remetente.cep().orElseThrow())), carrinho.get("from"));
        assertEquals(Map.ofEntries(
                entry("name", detalhe.getString("cliente.nome")),
                entry("document", documentoPagador),
                entry("phone", perfil.getString("telefone")),
                entry("email", cliente.email()),
                entry("address", detalhe.getString("enderecoEntrega.logradouro")),
                entry("number", detalhe.getString("enderecoEntrega.numero")),
                entry("district", detalhe.getString("enderecoEntrega.bairro")),
                entry("city", detalhe.getString("enderecoEntrega.cidade")),
                entry("state_abbr", detalhe.getString("enderecoEntrega.uf")),
                entry("country_id", "BR"),
                entry("postal_code", Fixtures.CEP_DESTINO)), carrinho.get("to"));
        assertEquals(Map.of("orders", List.of(etiqueta)), FreteFalso.ultimoCorpo(CHECKOUT));
        assertEquals(Map.of("orders", List.of(etiqueta)), FreteFalso.ultimoCorpo(GERACAO));
        assertEquals(Map.of("mode", "public", "orders", List.of(etiqueta)), FreteFalso.ultimoCorpo(IMPRESSAO));
    }

    @Test
    void enviaTelefoneDoEnderecoQuandoPerfilNaoTemTelefone() throws Exception {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        String telefone = "63988887777";
        como(cliente.token()).contentType(ContentType.JSON).body(Map.of("nome", "Cliente Teste"))
                .when().put("/conta/perfil").then().statusCode(204);
        como(cliente.token()).when().get("/conta/perfil")
                .then().statusCode(200).body("telefone", nullValue());

        long produto = Fixtures.criarAcessorio(100.0, 5).id();
        long pedido = Fixtures.pedidoPendenteComTelefoneNoEndereco(cliente, produto, telefone);
        Fixtures.pagarComCartao(cliente, pedido).then().statusCode(200).body("status.nome", equalTo("APROVADO"));

        enviarMensagem(pedido).get(20, TimeUnit.SECONDS);

        detalhe(pedido).body("enderecoEntrega.telefone", equalTo(telefone));
        var destinatario = (Map<?, ?>) FreteFalso.ultimoCorpo(CARRINHO).get("to");
        assertEquals(telefone, destinatario.get("phone"));
    }

    @Test
    void retiradaNoShowroomNaoSolicitaEtiqueta() throws Exception {
        long pedido = Fixtures.pedidoPago(Fixtures.novoCliente(), Fixtures.criarAcessorio(100.0, 5).id(), 1,
                Fixtures.ENTREGA_RETIRADA);

        enviarMensagem(pedido).get(20, TimeUnit.SECONDS);

        for (var etapa : FreteFalso.EtapaEtiqueta.values())
            assertEquals(0, FreteFalso.chamadas(etapa), etapa.name());
        assertNull(idEtiqueta(pedido));
        detalhe(pedido).body("entrega.modalidade.nome", equalTo("RETIRADA_SHOWROOM"))
                .body("entrega.urlEtiquetaFrete", nullValue());
    }

    @Test
    void segundaMensagemNaoCriaOutroCarrinho() throws Exception {
        long pedido = Fixtures.pedidoPago(Fixtures.novoCliente(), Fixtures.criarAcessorio(100.0, 5).id(), 1);
        enviarMensagem(pedido).get(20, TimeUnit.SECONDS);
        String etiqueta = idEtiqueta(pedido);
        assertNotNull(etiqueta);

        enviarMensagem(pedido).get(20, TimeUnit.SECONDS);

        for (var etapa : FreteFalso.EtapaEtiqueta.values())
            assertEquals(1, FreteFalso.chamadas(etapa), etapa.name());
        assertEquals(etiqueta, idEtiqueta(pedido));
        detalhe(pedido).body("entrega.urlEtiquetaFrete", equalTo(FreteFalso.urlImpressao(etiqueta)));
    }

    @Test
    void recuperaItemPelaTagAposFalhaAoPrepararCarrinho() throws Exception {
        long pedido = Fixtures.pedidoPago(Fixtures.novoCliente(), Fixtures.criarAcessorio(100.0, 5).id(), 1);
        String etiqueta = falharAposCriarItem(pedido);

        enviarMensagem(pedido).get(20, TimeUnit.SECONDS);

        assertEquals(1, FreteFalso.chamadas(CARRINHO));
        assertEquals(etiqueta, idEtiqueta(pedido));
        detalhe(pedido).body("entrega.urlEtiquetaFrete", equalTo(FreteFalso.urlImpressao(etiqueta)));
    }

    @Test
    void recuperaCandidatoUnicoQuandoListagemNaoRetornaTags() throws Exception {
        long pedido = Fixtures.pedidoPago(Fixtures.novoCliente(), Fixtures.criarAcessorio(100.0, 5).id(), 1);
        String etiqueta = falharAposCriarItem(pedido);
        FreteFalso.omitirTagsNaListagem();

        enviarMensagem(pedido).get(20, TimeUnit.SECONDS);

        assertEquals(1, FreteFalso.chamadas(CARRINHO));
        assertEquals(etiqueta, idEtiqueta(pedido));
    }

    @Test
    void criaItemQuandoHaCandidatosSemTagEmDuasPaginas() throws Exception {
        long produto = Fixtures.criarAcessorio(100.0, 5).id();
        falharAposCriarItem(Fixtures.pedidoPago(Fixtures.novoCliente(), produto, 1));
        falharAposCriarItem(Fixtures.pedidoPago(Fixtures.novoCliente(), produto, 1));
        FreteFalso.omitirTagsNaListagem();
        long pedido = Fixtures.pedidoPago(Fixtures.novoCliente(), produto, 1);

        enviarMensagem(pedido).get(20, TimeUnit.SECONDS);

        assertEquals(3, FreteFalso.chamadas(CARRINHO));
        assertEquals(FreteFalso.ultimaRemessa(), idEtiqueta(pedido));
    }

    @Test
    void retomaPeloCheckoutAposFalhaNaGeracao() throws Exception {
        long pedido = Fixtures.pedidoPago(Fixtures.novoCliente(), Fixtures.criarAcessorio(100.0, 5).id(), 1);
        FreteFalso.falharProximaGeracao();

        var primeiraMensagem = enviarMensagem(pedido);
        assertThrows(ExecutionException.class, () -> primeiraMensagem.get(20, TimeUnit.SECONDS));
        String etiqueta = idEtiqueta(pedido);
        assertNotNull(etiqueta);
        assertEquals(1, FreteFalso.chamadas(GERACAO));
        assertEquals(0, FreteFalso.chamadas(IMPRESSAO));
        detalhe(pedido).body("entrega.urlEtiquetaFrete", nullValue());

        enviarMensagem(pedido).get(20, TimeUnit.SECONDS);

        assertEquals(1, FreteFalso.chamadas(CARRINHO));
        assertEquals(2, FreteFalso.chamadas(CHECKOUT));
        assertEquals(2, FreteFalso.chamadas(GERACAO));
        assertEquals(1, FreteFalso.chamadas(IMPRESSAO));
        assertEquals(etiqueta, idEtiqueta(pedido));
        detalhe(pedido).body("entrega.urlEtiquetaFrete", equalTo(FreteFalso.urlImpressao(etiqueta)));
    }

    private String falharAposCriarItem(long pedido) {
        FreteFalso.omitirIdDaProximaRespostaDeCarrinho();
        var mensagem = enviarMensagem(pedido);
        assertThrows(ExecutionException.class, () -> mensagem.get(20, TimeUnit.SECONDS));
        String etiqueta = FreteFalso.ultimaRemessa();
        assertNotNull(etiqueta);
        assertNull(idEtiqueta(pedido));
        return etiqueta;
    }

    private CompletableFuture<Void> enviarMensagem(long pedido) {
        var resultado = new CompletableFuture<Void>();
        var mensagem = Message.of(JsonObject.mapFrom(new PedidoPagoMensagem(pedido)))
                .withAck(() -> {
                    resultado.complete(null);
                    return CompletableFuture.completedFuture(null);
                })
                .withNack(erro -> {
                    resultado.completeExceptionally(erro);
                    return CompletableFuture.completedFuture(null);
                });
        connector.<Object>source("pedido-pago-etiqueta").send(mensagem);
        return resultado;
    }

    private String idEtiqueta(long pedido) {
        return QuarkusTransaction.requiringNew().call(() -> pedidos.findById(pedido).getEntrega().getIdEtiquetaFrete());
    }

    private ValidatableResponse detalhe(long pedido) {
        return given().when().get("/pedidos/{id}", pedido).then().statusCode(200);
    }
}
