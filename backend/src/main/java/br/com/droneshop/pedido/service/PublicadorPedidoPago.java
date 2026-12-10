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
public class PublicadorPedidoPago {

    private static final Logger LOG = Logger.getLogger(PublicadorPedidoPago.class);

    @Inject
    @Channel("pedido-pago")
    Emitter<PedidoPagoMensagem> emissor;

    void aoMudarStatus(@Observes(during = TransactionPhase.AFTER_SUCCESS) StatusPedidoAlterado evento) {
        if (evento.novo() != StatusPedido.PAGO)
            return;

        Long idPedido = evento.pedido().getId();
        var metadados = new OutgoingRabbitMQMetadata.Builder().withRoutingKey("pedido.pago").build();
        emissor.send(Message.of(new PedidoPagoMensagem(idPedido), Metadata.of(metadados))
                .withNack(erro -> {
                    LOG.errorf(erro, "Falha ao publicar pagamento aprovado do pedido %d", idPedido);
                    return CompletableFuture.completedFuture(null);
                }));
    }
}
