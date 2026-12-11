package br.com.droneshop.notificacao;

import static br.com.droneshop.notificacao.NotificacaoResourceTest.notificacoes;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.pedido.service.PedidoRastreioMensagem;
import br.com.droneshop.testes.Fixtures;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.reactive.messaging.memory.InMemoryConnector;
import io.smallrye.reactive.messaging.rabbitmq.OutgoingRabbitMQMetadata;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.inject.Any;
import jakarta.inject.Inject;

@QuarkusTest
@Tag("rastreio-simulado")
class PedidoRastreioEmailTest {

    @Inject
    @Any
    InMemoryConnector connector;

    @Inject
    MockMailbox caixaPostal;

    @ConfigProperty(name = "aeria.loja.url")
    String urlLoja;

    @Test
    void publicaEventoComOsIdsEChaveDeRoteamento() {
        var saida = connector.<PedidoRastreioMensagem>sink("pedido-rastreio");
        long pedido = Fixtures.pedidoEnviado(Fixtures.novoCliente(), Fixtures.ENTREGA_PADRAO);
        long evento = Fixtures.criarEventoRastreio(pedido, "Objeto postado", "Palmas/TO");

        var mensagens = saida.received().stream()
                .filter(m -> m.getPayload().idPedido().equals(pedido))
                .toList();
        assertEquals(1, mensagens.size());
        var mensagem = mensagens.getFirst();
        assertEquals(new PedidoRastreioMensagem(pedido, evento), mensagem.getPayload());
        assertEquals("pedido.rastreio",
                mensagem.getMetadata(OutgoingRabbitMQMetadata.class).orElseThrow().getRoutingKey());
    }

    @Test
    void enviaEmailComADescricaoDoEventoAoCliente() throws Exception {
        var cliente = Fixtures.novoCliente();
        long pedido = Fixtures.pedidoEnviado(cliente, Fixtures.ENTREGA_PADRAO);
        String descricao = "Saiu para entrega";
        String localizacao = "Palmas/TO";
        String codigo = "AER123456789BR";
        Fixtures.informarCodigoRastreio(pedido, codigo);
        long evento = Fixtures.criarEventoRastreio(pedido, descricao, localizacao);

        var resultado = new CompletableFuture<Void>();
        var payload = JsonObject.mapFrom(new PedidoRastreioMensagem(pedido, evento));
        var mensagem = Message.of(payload)
                .withAck(() -> {
                    resultado.complete(null);
                    return CompletableFuture.completedFuture(null);
                })
                .withNack(erro -> {
                    resultado.completeExceptionally(erro);
                    return CompletableFuture.completedFuture(null);
                });
        connector.<Object>source("pedido-rastreio-email").send(mensagem);
        resultado.get(20, TimeUnit.SECONDS);

        String rastreios = "items.findAll { it.template.codigo == 'RASTREIO_ATUALIZADO' }";
        notificacoes(cliente.email())
                .body(rastreios + ".size()", equalTo(1))
                .body(rastreios + "[0].statusEnvio.nome", equalTo("ENVIADA"));
        String assunto = "Pedido AER-%06d: %s".formatted(pedido, descricao);
        var email = caixaPostal.getMessagesSentTo(cliente.email()).stream()
                .filter(enviado -> assunto.equals(enviado.getSubject()))
                .findFirst().orElseThrow();
        String html = email.getHtml();
        assertTrue(html.contains(descricao));
        assertTrue(html.contains(localizacao));
        assertTrue(html.contains(codigo));
        assertTrue(html.contains("href=\"" + urlLoja + "/conta/pedidos/" + pedido + "\""));
    }
}
