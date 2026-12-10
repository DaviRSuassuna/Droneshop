package br.com.droneshop.pedido.service;

import org.eclipse.microprofile.reactive.messaging.Incoming;

import io.smallrye.reactive.messaging.annotations.Blocking;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class ConsumidorPedidoPagoNfe {

    @Inject
    NotaFiscalService notas;

    @Incoming("pedido-pago-nfe")
    @Blocking
    void consumir(JsonObject payload) {
        notas.emitirVendaPelaFila(payload.mapTo(PedidoPagoMensagem.class).idPedido());
    }
}
