package br.com.droneshop.pedido.service;

import java.time.LocalDateTime;

import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class RotinasPedido {

    @Inject
    PedidoService pedidos;

    @Scheduled(every = "1h", identity = "pedidos-vencidos")
    void pedidosVencidos() {
        pedidos.cancelarVencidos(LocalDateTime.now());
    }
}
