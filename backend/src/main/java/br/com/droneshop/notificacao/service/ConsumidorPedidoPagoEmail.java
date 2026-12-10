package br.com.droneshop.notificacao.service;

import java.util.concurrent.TimeUnit;

import org.eclipse.microprofile.reactive.messaging.Incoming;

import br.com.droneshop.notificacao.model.StatusEnvioNotificacao;
import br.com.droneshop.notificacao.service.NotificacaoServiceImpl.EmailRegistrado;
import br.com.droneshop.pedido.service.PedidoPagoMensagem;
import io.smallrye.reactive.messaging.annotations.Blocking;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class ConsumidorPedidoPagoEmail {

    private static final int MAX_TENTATIVAS = 3;

    @Inject
    DisparosNotificacao disparos;

    @Inject
    NotificacaoServiceImpl notificacoes;

    @Incoming("pedido-pago-email")
    @Blocking
    void consumir(JsonObject payload) throws InterruptedException {
        var mensagem = payload.mapTo(PedidoPagoMensagem.class);
        var dados = disparos.dadosDoPedido(mensagem.idPedido());
        var registrado = notificacoes.registrar("PAGAMENTO_APROVADO", dados.email(), dados.idUsuario(),
                dados.variaveis());

        try {
            enviarComTentativas(registrado);
        } catch (RuntimeException | InterruptedException e) {
            notificacoes.atualizarEnvio(registrado.id(), StatusEnvioNotificacao.FALHA);
            throw e;
        }
        notificacoes.atualizarEnvio(registrado.id(), StatusEnvioNotificacao.ENVIADA);
    }

    private void enviarComTentativas(EmailRegistrado registrado) throws InterruptedException {
        for (int tentativa = 1; tentativa < MAX_TENTATIVAS; tentativa++) {
            try {
                notificacoes.enviarEmail(registrado);
                return;
            } catch (RuntimeException e) {
                TimeUnit.SECONDS.sleep(tentativa);
            }
        }
        notificacoes.enviarEmail(registrado);
    }
}
