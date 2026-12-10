package br.com.droneshop.pedido.service;

import java.util.concurrent.CompletableFuture;

import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Emitter;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.Metadata;
import org.jboss.logging.Logger;

import io.smallrye.reactive.messaging.rabbitmq.OutgoingRabbitMQMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;

@ApplicationScoped
public class PublicadorPedidoRastreio {

    private static final Logger LOG = Logger.getLogger(PublicadorPedidoRastreio.class);

    @Inject
    @Channel("pedido-rastreio")
    Emitter<PedidoRastreioMensagem> emissor;

    void aoCriarEvento(@Observes(during = TransactionPhase.AFTER_SUCCESS) PedidoRastreioMensagem evento) {
        var metadados = new OutgoingRabbitMQMetadata.Builder().withRoutingKey("pedido.rastreio").build();
        emissor.send(Message.of(evento, Metadata.of(metadados))
                .withNack(erro -> {
                    LOG.errorf(erro, "Falha ao publicar o evento de rastreio %d do pedido %d",
                            evento.idEvento(), evento.idPedido());
                    return CompletableFuture.completedFuture(null);
                }));
    }
}
