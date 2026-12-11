package br.com.droneshop.notificacao.service;

import org.eclipse.microprofile.reactive.messaging.Incoming;

import br.com.droneshop.pedido.service.PedidoEntregueMensagem;
import io.smallrye.reactive.messaging.annotations.Blocking;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class ConsumidorPedidoEntregueEmail {

    @Inject
    DisparosNotificacao disparos;

    @Inject
    NotificacaoServiceImpl notificacoes;

    @Incoming("pedido-entregue-email")
    @Blocking
    void consumir(JsonObject payload) throws InterruptedException {
        var mensagem = payload.mapTo(PedidoEntregueMensagem.class);
        var dados = disparos.dadosDaNotaFiscal(mensagem.idPedido());
        if (dados != null)
            notificacoes.enviarComTentativas("NOTA_FISCAL_DISPONIVEL", dados.email(), dados.idUsuario(), dados.variaveis());
    }
}
