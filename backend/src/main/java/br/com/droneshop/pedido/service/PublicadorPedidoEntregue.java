package br.com.droneshop.pedido.service;

import java.util.concurrent.CompletableFuture;

import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Emitter;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.Metadata;
import org.jboss.logging.Logger;

import br.com.droneshop.pedido.model.StatusPedido;
import io.smallrye.reactive.messaging.rabbitmq.OutgoingRabbitMQMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;

@ApplicationScoped
public class PublicadorPedidoEntregue {

    private static final Logger LOG = Logger.getLogger(PublicadorPedidoEntregue.class);

    @Inject
    @Channel("pedido-entregue")
    Emitter<PedidoEntregueMensagem> emissor;

    void aoMudarStatus(@Observes(during = TransactionPhase.AFTER_SUCCESS) StatusPedidoAlterado evento) {
        if (evento.novo() != StatusPedido.ENTREGUE)
            return;

        publicar(new PedidoEntregueMensagem(evento.pedido().getId()));
    }

    void publicar(@Observes(during = TransactionPhase.AFTER_SUCCESS) PedidoEntregueMensagem mensagem) {
        var metadados = new OutgoingRabbitMQMetadata.Builder().withRoutingKey("pedido.entregue").build();
        emissor.send(Message.of(mensagem, Metadata.of(metadados))
                .withNack(erro -> {
                    LOG.errorf(erro, "Falha ao publicar a entrega do pedido %d", mensagem.idPedido());
                    return CompletableFuture.completedFuture(null);
                }));
    }
}
