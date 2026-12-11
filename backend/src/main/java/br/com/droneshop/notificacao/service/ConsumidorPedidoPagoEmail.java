package br.com.droneshop.notificacao.service;

import org.eclipse.microprofile.reactive.messaging.Incoming;

import br.com.droneshop.pedido.service.PedidoPagoMensagem;
import io.smallrye.reactive.messaging.annotations.Blocking;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class ConsumidorPedidoPagoEmail {

    @Inject
    DisparosNotificacao disparos;

    @Inject
    NotificacaoServiceImpl notificacoes;

    @Incoming("pedido-pago-email")
    @Blocking
    void consumir(JsonObject payload) throws InterruptedException {
        var mensagem = payload.mapTo(PedidoPagoMensagem.class);
        var dados = disparos.dadosDoPedido(mensagem.idPedido());
        notificacoes.enviarComTentativas("PAGAMENTO_APROVADO", dados.email(), dados.idUsuario(), dados.variaveis());
    }
}
