package br.com.droneshop.pedido.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import br.com.droneshop.exception.ConflitoException;
import br.com.droneshop.model.OrigemRegistro;
import br.com.droneshop.pedido.model.EnderecoPedido;
import br.com.droneshop.pedido.model.Entrega;
import br.com.droneshop.pedido.model.EventoRastreio;
import br.com.droneshop.pedido.model.ModalidadeEntrega;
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
        avancar(pedidos.enviadosParaRastreioComBloqueio(), false);
    }

    @Transactional
    public int simularAgora(Long idPedido) {
        if (idPedido == null)
            return avancar(pedidos.enviadosParaRastreioComBloqueio(), true);

        Pedido pedido = rastreio.pedidoComBloqueio(idPedido);
        if (pedido.getStatus() == StatusPedido.ENTREGUE)
            throw new ConflitoException("O pedido já foi entregue.");
        if (pedido.getStatus() != StatusPedido.ENVIADO)
            throw new ConflitoException("O pedido precisa estar enviado para avançar o rastreio.");
        Entrega entrega = pedido.getEntrega();
        if (entrega == null || entrega.getModalidade() == ModalidadeEntrega.RETIRADA_SHOWROOM)
            throw new ConflitoException("O pedido não tem uma entrega elegível para simulação de rastreio.");

        int processados = avancar(List.of(pedido), true);
        if (processados == 0)
            throw new ConflitoException("O rastreio do pedido já chegou à última etapa.");
        return processados;
    }

    private int avancar(List<Pedido> pedidosParaRastrear, boolean ignorarIntervalo) {
        LocalDateTime agora = LocalDateTime.now();
        LocalDateTime limite = agora.minus(intervalo);
        int processados = 0;
        for (Pedido pedido : pedidosParaRastrear) {
            Entrega entrega = pedido.getEntrega();
            List<EventoRastreio> eventos = entrega.getEventos();
            int etapa = eventos.reversed().stream()
                    .mapToInt(evento -> ETAPAS.indexOf(evento.getDescricao()))
                    .filter(indice -> indice >= 0)
                    .findFirst().orElse(-1) + 1;
            if (etapa >= ETAPAS.size())
                continue;
            if (!ignorarIntervalo && !eventos.isEmpty() && !eventos.getLast().getDataHora().isBefore(limite))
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
