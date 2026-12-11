package br.com.droneshop.notificacao.service;

import org.eclipse.microprofile.reactive.messaging.Incoming;

import br.com.droneshop.pedido.service.PedidoRastreioMensagem;
import io.smallrye.reactive.messaging.annotations.Blocking;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class ConsumidorPedidoRastreioEmail {

    @Inject
    DisparosNotificacao disparos;

    @Inject
    NotificacaoServiceImpl notificacoes;

    @Incoming("pedido-rastreio-email")
    @Blocking
    void consumir(JsonObject payload) throws InterruptedException {
        var mensagem = payload.mapTo(PedidoRastreioMensagem.class);
        var dados = disparos.dadosDoRastreio(mensagem.idPedido(), mensagem.idEvento());
        notificacoes.enviarComTentativas("RASTREIO_ATUALIZADO", dados.email(), dados.idUsuario(), dados.variaveis());
    }
}
