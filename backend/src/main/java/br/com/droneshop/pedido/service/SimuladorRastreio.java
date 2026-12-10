package br.com.droneshop.pedido.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import br.com.droneshop.model.OrigemRegistro;
import br.com.droneshop.pedido.model.EnderecoPedido;
import br.com.droneshop.pedido.model.Entrega;
import br.com.droneshop.pedido.model.EventoRastreio;
import br.com.droneshop.pedido.model.Pedido;
import br.com.droneshop.pedido.model.StatusPedido;
import br.com.droneshop.pedido.repository.PedidoRepository;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class SimuladorRastreio {

    private static final List<String> ETAPAS = List.of(
            "Objeto postado",
            "Em trânsito para o centro de distribuição",
            "Chegou ao centro de distribuição",
            "Saiu para entrega",
            "Entregue");

    @ConfigProperty(name = "aeria.rastreio.intervalo")
    Duration intervalo;

    @Inject
    PedidoRepository pedidos;

    @Inject
    PedidoService pedidoService;

    @Inject
    RastreioService rastreio;

    @Scheduled(every = "${aeria.rastreio.intervalo}", identity = "simular-rastreio")
    @Transactional
    void simular() {
        avancar(false);
    }

    @Transactional
    public int simularAgora() {
        return avancar(true);
    }

    private int avancar(boolean ignorarIntervalo) {
        LocalDateTime agora = LocalDateTime.now();
        LocalDateTime limite = agora.minus(intervalo);
        int processados = 0;
        for (Pedido pedido : pedidos.enviadosParaRastreioComBloqueio()) {
            Entrega entrega = pedido.getEntrega();
            List<EventoRastreio> eventos = entrega.getEventos();
            int etapa = eventos.size();
            if (etapa >= ETAPAS.size())
                continue;
            if (!ignorarIntervalo && etapa > 0 && !eventos.getLast().getDataHora().isBefore(limite))
                continue;

            if (etapa == 0 && (entrega.getCodigoRastreio() == null || entrega.getCodigoRastreio().isBlank())) {
                int numero = ThreadLocalRandom.current().nextInt(100_000_000, 1_000_000_000);
                rastreio.codigo(pedido.getId(), "AER" + numero + "BR");
            }

            String descricao = ETAPAS.get(etapa);
            rastreio.evento(pedido.getId(), descricao, localizacao(pedido, etapa), agora);
            if (etapa == ETAPAS.size() - 1)
                pedidoService.mudarSemAutor(pedido, StatusPedido.ENTREGUE, OrigemRegistro.SISTEMA, descricao);
            processados++;
        }
        return processados;
    }

    private static String localizacao(Pedido pedido, int etapa) {
        return switch (etapa) {
            case 0 -> "CD Aeria, Palmas/TO";
            case 1 -> "Palmas/TO";
            default -> {
                EnderecoPedido destino = pedido.getEnderecoEntrega();
                yield destino.getCidade() + "/" + destino.getUf();
            }
        };
    }
}
