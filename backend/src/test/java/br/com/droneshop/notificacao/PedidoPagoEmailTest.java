package br.com.droneshop.notificacao;

import static br.com.droneshop.notificacao.NotificacaoResourceTest.notificacoes;
import static br.com.droneshop.testes.Api.anonimo;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import org.eclipse.microprofile.reactive.messaging.Message;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import br.com.droneshop.pedido.service.PedidoPagoMensagem;
import br.com.droneshop.testes.Api;
import br.com.droneshop.testes.Dados;
import br.com.droneshop.testes.Fixtures;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.smallrye.reactive.messaging.memory.InMemoryConnector;
import io.smallrye.reactive.messaging.rabbitmq.OutgoingRabbitMQMetadata;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.inject.Any;
import jakarta.inject.Inject;

@QuarkusTest
@Tag("issue-59")
class PedidoPagoEmailTest {

    private static final String NOTIFICACOES_PAGAMENTO =
            "items.findAll { it.template.codigo == 'PAGAMENTO_APROVADO' }";

    @Inject
    @Any
    InMemoryConnector connector;

    @Inject
    MockMailbox caixaPostal;

    @Inject
    EnvioEmailFalso envioEmail;

    @Test
    void publicaPedidoPagoComIdEChaveDeRoteamento() {
        var saida = connector.<PedidoPagoMensagem>sink("pedido-pago");
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long idPedido = Fixtures.pedidoPago(cliente, Fixtures.criarAcessorio(100.0, 5).id(), 1);

        var mensagens = saida.received().stream()
                .filter(m -> m.getPayload().idPedido().equals(idPedido))
                .toList();
        assertEquals(1, mensagens.size());
        var metadados = mensagens.getFirst().getMetadata(OutgoingRabbitMQMetadata.class).orElseThrow();
        assertEquals("pedido.pago", metadados.getRoutingKey());
    }

    @Test
    void enviaEmailDePagamentoAprovadoAoCliente() throws Exception {
        Fixtures.Cliente cliente = Fixtures.novoCliente();
        long idPedido = Fixtures.pedidoPago(cliente, Fixtures.criarAcessorio(100.0, 5).id(), 1);
        enviarMensagem(idPedido).get(20, TimeUnit.SECONDS);

        String assunto = "Pagamento do pedido AER-%06d aprovado".formatted(idPedido);
        notificacoes(cliente.email())
                .body(NOTIFICACOES_PAGAMENTO + ".size()", equalTo(1))
                .body(NOTIFICACOES_PAGAMENTO + "[0].destinatario.email", equalTo(cliente.email()))
                .body(NOTIFICACOES_PAGAMENTO + "[0].statusEnvio.nome", equalTo("ENVIADA"))
                .body(NOTIFICACOES_PAGAMENTO + "[0].identificadorProvedor", nullValue());
        assertTrue(caixaPostal.getMessagesSentTo(cliente.email()).stream()
                .anyMatch(email -> assunto.equals(email.getSubject())));
    }

    @Test
    void rejeitaMensagemAposTresFalhasDeEnvioComRegistroUnico() {
        String email = "falha-envio-" + Dados.sufixo() + "@cliente.com.br";
        long idCliente = anonimo().contentType(ContentType.JSON).body(Fixtures.novaConta(email))
                .when().post("/auth/cadastro").then().statusCode(200).extract().jsonPath().getLong("id");
        var cliente = new Fixtures.Cliente(idCliente, email, "segredo123", Api.login(email, "segredo123"));
        long idPedido = Fixtures.pedidoPago(cliente, Fixtures.criarAcessorio(100.0, 5).id(), 1);
        int falhasAntes = envioEmail.tentativasComFalha(email);

        var resultado = enviarMensagem(idPedido);
        assertThrows(ExecutionException.class, () -> resultado.get(20, TimeUnit.SECONDS));

        assertEquals(falhasAntes + 3, envioEmail.tentativasComFalha(email));
        notificacoes(email)
                .body(NOTIFICACOES_PAGAMENTO + ".size()", equalTo(1))
                .body(NOTIFICACOES_PAGAMENTO + "[0].statusEnvio.nome", equalTo("FALHA"));
    }

    private CompletableFuture<Void> enviarMensagem(long idPedido) {
        var resultado = new CompletableFuture<Void>();
        var payload = JsonObject.mapFrom(new PedidoPagoMensagem(idPedido));
        var mensagem = Message.of(payload)
                .withAck(() -> {
                    resultado.complete(null);
                    return CompletableFuture.completedFuture(null);
                })
                .withNack(erro -> {
                    resultado.completeExceptionally(erro);
                    return CompletableFuture.completedFuture(null);
                });
        connector.<Object>source("pedido-pago-email").send(mensagem);
        return resultado;
    }
}
